package com.mena97villalobos.scanner.encoding.datamatrix

import com.google.zxing.datamatrix.decoder.Decoder
import com.google.zxing.datamatrix.encoder.HighLevelEncoder
import com.google.zxing.datamatrix.encoder.SymbolShapeHint
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.DataMatrixShape
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Bit-exact parity with ZXing 3.5.4's `DataMatrixWriter` (spec F.3): 1,000 seeded Latin-1 inputs
 * from 8 generators × 3 shapes, without ECI, compared codeword for codeword and module for module.
 * The 144×144 symbol is compared after applying the EC rotation (B.3 #1) to ZXing's codewords.
 * Inputs on which ZXing throws "Illegal character" (its X12/EDIFACT latch bug, fixed here by the
 * look-ahead veto) are not comparable; they must decode instead.
 */
class DataMatrixZxingParityTest {

    private class Tally {
        var compared = 0
        var tooLong = 0
        var zxingIllegal = 0
        val sizes = mutableSetOf<Pair<Int, Int>>()
        val firstCodewords = mutableSetOf<Int>()
    }

    @Test
    fun matchesDataMatrixWriterOnSeededLatin1Inputs() {
        val tally = Tally()
        withSeed(0x0D4A_7A21L) { inputs ->
            repeat(1000) { i ->
                val text = GENERATORS[i % GENERATORS.size](inputs, length(inputs))
                for (shape in DataMatrixShape.entries) compare(text, shape, tally)
            }
            // The largest symbol in every encodation, whatever the random lengths above reached.
            val fullSymbols = listOf(
                inputs.digits(3116), GENERATORS[1](inputs, 2335), GENERATORS[3](inputs, 2335),
                GENERATORS[4](inputs, 2074), GENERATORS[5](inputs, 1556),
                DmHighLevelEncoder.MACRO_05_HEADER + inputs.digits(3114) + DmHighLevelEncoder.MACRO_TRAILER,
            )
            for (text in fullSymbols) {
                compare(text, DataMatrixShape.SQUARE, tally)
                compare(text, DataMatrixShape.ANY, tally)
            }
        }
        println(
            "DM parity: ${tally.compared} symbols identical, ${tally.tooLong} too long for both, " +
                "${tally.zxingIllegal} ZXing 'Illegal character' (decoded instead), sizes ${tally.sizes.size}",
        )
        assertTrue(tally.compared >= 2300, "too few comparable symbols: ${tally.compared}")
        assertTrue(144 to 144 in tally.sizes, "no 144×144 symbol among the inputs")
        assertTrue(48 to 16 in tally.sizes && 18 to 8 in tally.sizes, "rectangles missing: ${tally.sizes}")
        assertTrue(tally.sizes.size >= 25, "only ${tally.sizes.size} of 30 sizes covered: ${tally.sizes}")
        // Every latch was exercised: C40, Base 256, X12, Text, EDIFACT, and the macros.
        val latches = setOf(230, 231, 238, 239, 240, 236, 237)
        assertTrue(tally.firstCodewords.containsAll(latches), "first codewords seen: ${tally.firstCodewords}")
    }

    /**
     * Small alphabets mixing X12 terminators, lower case, EDIFACT punctuation, controls and
     * Latin-1: the inputs that drive the C40/X12/EDIFACT end-of-data branches and ZXing's latch bug.
     */
    @Test
    fun matchesDataMatrixWriterOnAdversarialAlphabets() {
        val tally = Tally()
        withSeed(0x0D4A_BAD5L) { inputs ->
            repeat(1500) {
                val size = inputs.int(2..POOL.length)
                val offset = inputs.int(0..POOL.length - size)
                val alphabet = POOL.substring(offset, offset + size)
                val length = if (inputs.int(0..7) == 0) inputs.int(41..600) else inputs.int(1..40)
                val text = CharArray(length) { alphabet[inputs.random.nextInt(alphabet.length)] }.concatToString()
                for (shape in DataMatrixShape.entries) compare(text, shape, tally)
            }
        }
        println("DM adversarial parity: ${tally.compared} identical, ${tally.tooLong} too long, ${tally.zxingIllegal} ZXing 'Illegal character'")
        assertTrue(tally.compared >= 4000, "too few comparable symbols: ${tally.compared}")
    }

    /** The reflective step-by-step reference is the public writer, for every size below 144×144. */
    @Test
    fun stepByStepReferenceEqualsThePublicWriter() {
        withSeed(0x0D4A_5EF0L) { inputs ->
            repeat(120) { i ->
                val text = GENERATORS[i % GENERATORS.size](inputs, inputs.int(1..400))
                for (shape in DataMatrixShape.entries) {
                    val outcome = DataMatrixZxingReference.encode(text, shape)
                    if (outcome !is DataMatrixZxingReference.Outcome.Encoded || outcome.matrix.width == 144) continue
                    assertEquals(DataMatrixZxingReference.writerEncode(text, shape), outcome.matrix, "$shape, ${text.length} chars")
                }
            }
        }
    }

    /**
     * A Base 256 run of 1,556 bytes after the latch, followed by more data: ZXing 3.5.4 throws
     * IllegalStateException, we report `ContentTooLong` (it needs 1,559 codewords). Two bytes
     * fewer, the same shape of message fills 144×144 exactly, identical to ZXing.
     */
    @Test
    fun base256LengthFieldOverflowIsTooLongWhereZxingThrows() {
        val overflow = "\u00E9".repeat(1556) + "00"
        assertFailsWith<IllegalStateException> {
            HighLevelEncoder.encodeHighLevel(overflow, SymbolShapeHint.FORCE_SQUARE, null, null)
        }
        val tally = Tally()
        for (shape in DataMatrixShape.entries) compare(overflow, shape, tally)
        assertEquals(3, tally.tooLong)

        val fits = "\u00E9".repeat(1554) + "00"
        for (shape in DataMatrixShape.entries) compare(fits, shape, tally)
        assertEquals(2, tally.compared, "SQUARE and ANY fill 144×144; RECTANGLE is too long")
        assertEquals(setOf(144 to 144), tally.sizes)
        val symbol = encodeDmSymbol(SymbolInput(ByteArray(fits.length) { fits[it].code.toByte() }, null), DataMatrixShape.SQUARE)
        assertEquals(fits, Decoder().decode(DataMatrixZxingReference.toBitMatrix(symbol)).text)
    }

    /**
     * ANY is not always the smallest symbol of either shape (spec F.3 says it is): ZXing's
     * FORCE_NONE makes the same choices on the inputs pinned in `DataMatrixEncoderTest`.
     */
    @Test
    fun anyIsNotAlwaysTheSmallestInZxingEither() {
        val expected = mapOf(
            DataMatrixEncoderTest.ANY_LARGER_THAN_SQUARE to listOf(16 to 16, 26 to 12, 26 to 12),
            DataMatrixEncoderTest.ANY_NEITHER_SHAPE to listOf(18 to 18, 36 to 12, 20 to 20),
        )
        for ((text, sizes) in expected) {
            val tally = Tally()
            val zxingSizes = DataMatrixShape.entries.map { shape ->
                compare(text, shape, tally)
                val theirs = DataMatrixZxingReference.encode(text, shape) as DataMatrixZxingReference.Outcome.Encoded
                theirs.symbolInfo.symbolWidth to theirs.symbolInfo.symbolHeight
            }
            assertEquals(3, tally.compared)
            assertEquals(sizes, zxingSizes, text)
        }
    }

    private fun compare(text: String, shape: DataMatrixShape, tally: Tally) {
        val input = SymbolInput(ByteArray(text.length) { text[it].code.toByte() }, null)
        val ours = try {
            encodeDmSymbol(input, shape)
        } catch (e: EncodeFailure) {
            assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.DATA_MATRIX), e.error)
            null
        }
        val label = "$shape, ${text.length} chars"
        when (val theirs = DataMatrixZxingReference.encode(text, shape)) {
            is DataMatrixZxingReference.Outcome.TooLong -> {
                if (ours != null) fail("$label: ZXing found no symbol, we made ${ours.symbolInfo}")
                tally.tooLong++
            }
            is DataMatrixZxingReference.Outcome.IllegalCharacter -> {
                tally.zxingIllegal++
                // Our look-ahead veto encodes these; the symbol must hold the text (or not fit).
                if (ours != null) {
                    assertEquals(text, Decoder().decode(DataMatrixZxingReference.toBitMatrix(ours)).text, "$label: vetoed input")
                }
            }
            is DataMatrixZxingReference.Outcome.Encoded -> {
                if (ours == null) fail("$label: ZXing made ${theirs.symbolInfo}, we reported ContentTooLong")
                assertEquals(theirs.codewords.toList(), ours.dataCodewords.toList(), "$label: high-level codewords")
                assertEquals(theirs.symbolInfo.toString(), ours.symbolInfo.toString(), "$label: symbol size")
                val width = ours.symbolInfo.symbolWidth
                for (y in 0 until theirs.matrix.height) {
                    for (x in 0 until width) {
                        if (theirs.matrix.get(x, y) != ours.modules[y * width + x]) fail("$label: module ($x,$y) differs")
                    }
                }
                tally.compared++
                tally.sizes += width to ours.symbolInfo.symbolHeight
                tally.firstCodewords += ours.dataCodewords[0]
            }
        }
    }

    private fun length(inputs: SeededInputs): Int = when (inputs.int(0..19)) {
        0 -> inputs.int(1200..3200)
        1, 2, 3 -> inputs.int(120..1200)
        else -> inputs.int(1..120)
    }

    companion object {

        private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
        private const val X12 = "\r*> 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

        /** Small alphabets are cut from this pool by [matchesDataMatrixWriterOnAdversarialAlphabets]. */
        private const val POOL = "*>\r aA0.+`{~éÿ\u0000\u001D\u001E\u0004[)^_@Zz9"

        private fun from(alphabet: String, inputs: SeededInputs, length: Int): String =
            CharArray(length) { alphabet[inputs.random.nextInt(alphabet.length)] }.concatToString()

        /**
         * The 8 generators of spec F.3: digits, upper case, lower case, the X12 set, EDIFACT
         * (U+0020..U+005E), bytes 128–255, a mix of all of them, and Macro 05/06-wrapped text.
         */
        val GENERATORS: List<(SeededInputs, Int) -> String> = listOf(
            { inputs, n -> inputs.digits(n) },
            { inputs, n -> from(UPPER, inputs, n) },
            { inputs, n -> from(LOWER, inputs, n) },
            { inputs, n -> from(X12, inputs, n) },
            { inputs, n -> CharArray(n) { (0x20 + inputs.random.nextInt(0x3F)).toChar() }.concatToString() },
            { inputs, n -> CharArray(n) { (0x80 + inputs.random.nextInt(0x80)).toChar() }.concatToString() },
            { inputs, n ->
                buildString {
                    while (length < n) {
                        val run = inputs.int(1..12)
                        append(
                            when (inputs.int(0..6)) {
                                0 -> inputs.digits(run)
                                1 -> from(UPPER, inputs, run)
                                2 -> from(LOWER, inputs, run)
                                3 -> from(X12, inputs, run)
                                4 -> inputs.printableAscii(run)
                                5 -> inputs.latin1(run)
                                else -> inputs.ascii(run)
                            },
                        )
                    }
                }.take(n)
            },
            { inputs, n ->
                val header = if (inputs.random.nextBoolean()) DmHighLevelEncoder.MACRO_05_HEADER else DmHighLevelEncoder.MACRO_06_HEADER
                header + inputs.printableAscii(maxOf(0, n - 9)) + DmHighLevelEncoder.MACRO_TRAILER
            },
        )
    }
}
