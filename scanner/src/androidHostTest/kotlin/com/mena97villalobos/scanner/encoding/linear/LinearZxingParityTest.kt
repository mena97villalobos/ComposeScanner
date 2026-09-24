package com.mena97villalobos.scanner.encoding.linear

import com.google.zxing.EncodeHintType
import com.google.zxing.oned.CodaBarReader
import com.google.zxing.oned.CodaBarWriter
import com.google.zxing.oned.Code128Reader
import com.google.zxing.oned.Code128Writer
import com.google.zxing.oned.Code39Reader
import com.google.zxing.oned.Code39Writer
import com.google.zxing.oned.Code93Reader
import com.google.zxing.oned.Code93Writer
import com.google.zxing.oned.ITFReader
import com.google.zxing.oned.ITFWriter
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.Code128CodeSet
import com.mena97villalobos.scanner.Code128Options
import com.mena97villalobos.scanner.Code39Options
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Bit-exact parity of the linear encoders with the ZXing 3.5.4 writers (spec F.3), 1,000 seeded
 * inputs per writer: Code 39 and Codabar at ZXing's wide:narrow ratio 2 (through the internal
 * `wideToNarrow` hook), Code 128, Code 93 and ITF as they ship. Also checks the ported tables
 * against ZXing's readers.
 */
class LinearZxingParityTest {

    @Test
    fun code128AutoMatchesEncodeFast() {
        withSeed(0x0128_0100) { inputs ->
            repeat(PARITY_COUNT) { i ->
                val contents = code128Input(inputs)
                assertEquals(
                    bitsOf(Code128Writer().encode(contents)),
                    encodeCode128(contents, Code128Options.Default).rowBits(),
                    "input $i (${contents.length} chars)",
                )
            }
        }
    }

    @Test
    fun code128ForcedSetsMatchZxing() {
        withSeed(0x0128_0200) { inputs ->
            repeat(PARITY_COUNT) { i ->
                val codeSet = inputs.pick(listOf(Code128CodeSet.A, Code128CodeSet.B, Code128CodeSet.C))
                val contents = when (codeSet) {
                    Code128CodeSet.A -> charsIn(0..95, inputs.int(1..80), inputs)
                    Code128CodeSet.B -> charsIn(32..127, inputs.int(1..80), inputs)
                    else -> inputs.digits(2 * inputs.int(1..40))
                }
                val hints = mapOf(EncodeHintType.FORCE_CODE_SET to codeSet.name)
                assertEquals(
                    bitsOf(Code128Writer().encode(contents, hints)),
                    encodeCode128(contents, Code128Options(codeSet)).rowBits(),
                    "input $i in set $codeSet",
                )
            }
        }
    }

    @Test
    fun code39MatchesZxingAtTwoToOne() {
        withSeed(0x0039_0100) { inputs ->
            repeat(PARITY_COUNT) { i ->
                val contents = CharArray(inputs.int(1..80)) { inputs.pick(CODE39_BASE) }.concatToString()
                assertEquals(
                    bitsOf(Code39Writer().encode(contents)),
                    encodeCode39(contents, Code39Options.Default, wideToNarrow = 2).rowBits(),
                    "input $i",
                )
            }
        }
    }

    @Test
    fun code39FullAsciiMatchesZxingWhenACharacterIsOutsideTheBaseSet() {
        // ZXing converts to Full ASCII only when some character is outside the base set; then it
        // converts every character, exactly as fullAscii = true does (spec B.3 #4).
        withSeed(0x0039_0200) { inputs ->
            var compared = 0
            while (compared < PARITY_COUNT) {
                val chars = inputs.ascii(inputs.int(1..60)).toCharArray()
                chars[inputs.random.nextInt(chars.size)] = inputs.pick(NON_CODE39_BASE)
                val contents = chars.concatToString()
                // Every ASCII input is valid in Full ASCII, so the only rejection is the cap after
                // expansion, which ZXing's writer applies too.
                try {
                    code39SymbolCharacters(contents, Code39Options(fullAscii = true))
                } catch (e: EncodeFailure) {
                    assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.CODE_39), e.error, "input $compared")
                    assertFalse(zxingAccepts { Code39Writer().encode(contents) }, "ZXing rejects input $compared too")
                    continue
                }
                assertEquals(
                    bitsOf(Code39Writer().encode(contents)),
                    encodeCode39(contents, Code39Options(fullAscii = true), wideToNarrow = 2).rowBits(),
                    "input $compared",
                )
                compared++
            }
        }
    }

    @Test
    fun code93MatchesZxing() {
        withSeed(0x0093_0100) { inputs ->
            var compared = 0
            while (compared < PARITY_COUNT) {
                val contents = if (inputs.random.nextBoolean()) {
                    inputs.ascii(inputs.int(1..60))
                } else {
                    CharArray(inputs.int(1..80)) { inputs.pick(CODE39_BASE) }.concatToString()
                }
                if (convertToExtended(contents).length > MAX_LINEAR_CHARACTERS) continue
                assertEquals(
                    bitsOf(Code93Writer().encode(contents)),
                    encodeCode93(contents).rowBits(),
                    "input $compared",
                )
                compared++
            }
        }
    }

    @Test
    fun codabarMatchesZxingAtTwoToOne() {
        withSeed(0x0CBA_0100) { inputs ->
            repeat(PARITY_COUNT) { i ->
                // ZXing takes no guards, or both guards from the same family (A-D or T/N/*/E). Up to
                // the cap: 80 bare data characters, or 78 (possibly none) between guards.
                val guards = inputs.pick(listOf("", "ABCDabcd", "TN*Etne")).toList()
                val dataLength = if (guards.isEmpty()) inputs.int(1..80) else inputs.int(0..78)
                val data = CharArray(dataLength) { CODABAR_ALPHABET[inputs.random.nextInt(16)] }.concatToString()
                val contents = if (guards.isEmpty()) data else "${inputs.pick(guards)}$data${inputs.pick(guards)}"
                val ours = encodeCodabar(contents, wideToNarrow = 2)
                assertEquals(bitsOf(CodaBarWriter().encode(contents)), ours.rowBits(), "input $i")
                val normalised = ours.encodedContents.orEmpty()
                assertEquals(bitsOf(CodaBarWriter().encode(normalised)), ours.rowBits(), "normalised input $i")
            }
        }
    }

    @Test
    fun codabarMixedGuardFamiliesMatchZxingOnTheNormalisedText() {
        // spec B.3 #11: ZXing rejects A…N; the port normalises it to A…B first.
        withSeed(0x0CBA_0200) { inputs ->
            repeat(200) { i ->
                val data = CharArray(inputs.int(1..20)) { CODABAR_ALPHABET[inputs.random.nextInt(16)] }.concatToString()
                val contents = "${inputs.pick("ABCD".toList())}$data${inputs.pick("TN*E".toList())}"
                val normalised = codabarSymbolCharacters(contents)
                val ours = encodeCodabar(contents, wideToNarrow = 2).rowBits()
                assertEquals(bitsOf(CodaBarWriter().encode(normalised)), ours, "input $i")
            }
        }
    }

    @Test
    fun codabarGuardPairsWithoutDataMatchZxing() {
        // Every pair of guards with nothing between them: ZXing writes these symbols, and so do we.
        val guards = "ABCDabcdTN*Etne"
        for (start in guards) {
            for (stop in guards) {
                val contents = "$start$stop"
                val ours = encodeCodabar(contents, wideToNarrow = 2)
                assertEquals(2, ours.encodedContents?.length, contents)
                assertEquals(bitsOf(CodaBarWriter().encode(ours.encodedContents.orEmpty())), ours.rowBits(), contents)
                if ((start in "ABCDabcd") == (stop in "ABCDabcd")) {
                    assertEquals(bitsOf(CodaBarWriter().encode(contents)), ours.rowBits(), "$contents as given")
                }
            }
        }
    }

    @Test
    fun itfMatchesZxing() {
        withSeed(0x0171_0100) { inputs ->
            repeat(PARITY_COUNT) { i ->
                val contents = inputs.digits(2 * inputs.int(1..40))
                assertEquals(bitsOf(ITFWriter().encode(contents)), encodeItf(contents).rowBits(), "input $i")
            }
        }
    }

    @Test
    fun acceptAndRejectLikeZxingWhereTheRulesAgree() {
        // Code 93 and ITF have the same input rules as ZXing; Code 128 too, below 81 characters
        // and without ZXing's U+00F1..U+00F4 escapes.
        withSeed(0x0171_0200) { inputs ->
            repeat(PARITY_COUNT) { i ->
                val contents = mostlyAscii(inputs)
                val code93 = accepts { encodeCode93(contents) }
                assertEquals(zxingAccepts { Code93Writer().encode(contents) }, code93, "Code 93 input $i")
                assertEquals(zxingAccepts { ITFWriter().encode(contents) }, accepts { encodeItf(contents) }, "ITF input $i")
                if (contents.length <= MAX_LINEAR_CHARACTERS && contents.none { it in '\u00F1'..'\u00F4' }) {
                    assertEquals(
                        zxingAccepts { Code128Writer().encode(contents) },
                        accepts { encodeCode128(contents, Code128Options.Default) },
                        "Code 128 input $i",
                    )
                }
                val digits = inputs.digits(inputs.int(1..90))
                assertEquals(zxingAccepts { ITFWriter().encode(digits) }, accepts { encodeItf(digits) }, "ITF digits $i")
            }
        }
    }

    @Test
    fun tablesMatchZxingReaders() {
        val code128 = staticField<Array<IntArray>>(Code128Reader::class.java, "CODE_PATTERNS")
        assertEquals(107, code128.size)
        for (value in code128.indices) assertContentEquals(code128[value], code128Pattern(value), "Code 128 value $value")

        assertEquals(staticField<String>(Code39Reader::class.java, "ALPHABET_STRING"), CODE39_ALPHABET)
        val code39 = staticField<IntArray>(Code39Reader::class.java, "CHARACTER_ENCODINGS")
        assertContentEquals(code39, IntArray(43) { code39Encoding(it) })
        assertEquals(staticField<Int>(Code39Reader::class.java, "ASTERISK_ENCODING"), CODE39_ASTERISK_ENCODING)

        assertEquals(staticField<String>(Code93Reader::class.java, "ALPHABET_STRING"), CODE93_ALPHABET)
        val code93 = staticField<IntArray>(Code93Reader::class.java, "CHARACTER_ENCODINGS")
        assertContentEquals(code93, IntArray(48) { code93Encoding(it) })
        assertEquals(staticField<Int>(Code93Reader::class.java, "ASTERISK_ENCODING"), CODE93_ASTERISK_ENCODING)

        assertEquals(staticField<String>(CodaBarReader::class.java, "ALPHABET_STRING"), CODABAR_ALPHABET)
        val codabar = staticField<IntArray>(CodaBarReader::class.java, "CHARACTER_ENCODINGS")
        assertContentEquals(codabar, IntArray(20) { codabarEncoding(it) })

        // ITFReader.PATTERNS: rows 0-9 use w = 2 for wide, rows 10-19 use W = 3.
        val itf = staticField<Array<IntArray>>(ITFReader::class.java, "PATTERNS")
        for (digit in 0 until 10) {
            val wide = IntArray(5) { if (itfIsWide(digit, it)) 1 else 0 }
            assertContentEquals(itf[digit].map { if (it == 2) 1 else 0 }.toIntArray(), wide, "ITF digit $digit (2x)")
            assertContentEquals(itf[digit + 10].map { if (it == 3) 1 else 0 }.toIntArray(), wide, "ITF digit $digit (3x)")
        }
    }

    private fun code128Input(inputs: SeededInputs): String {
        val length = inputs.int(1..80)
        return when (inputs.random.nextInt(5)) {
            0 -> inputs.printableAscii(length)
            1 -> inputs.ascii(length)
            2 -> inputs.digits(length)
            // Digit runs of every length between letters and control characters, to exercise the
            // switching heuristic.
            3 -> buildString {
                while (this.length < length) {
                    append(inputs.digits(inputs.int(1..9)))
                    append(inputs.int(0..127).toChar())
                }
            }.take(length)
            else -> charsIn(0..95, length, inputs)
        }
    }

    private fun mostlyAscii(inputs: SeededInputs): String {
        val chars = inputs.ascii(inputs.int(1..100)).toCharArray()
        if (inputs.random.nextInt(4) == 0) chars[inputs.random.nextInt(chars.size)] = inputs.int(0x80..0x2FF).toChar()
        return chars.concatToString()
    }

    private fun charsIn(codes: IntRange, length: Int, inputs: SeededInputs): String =
        CharArray(length) { inputs.int(codes).toChar() }.concatToString()

    private fun zxingAccepts(block: () -> Unit): Boolean =
        try {
            block()
            true
        } catch (_: IllegalArgumentException) {
            false
        }

    private fun accepts(block: () -> Unit): Boolean =
        try {
            block()
            true
        } catch (_: EncodeFailure) {
            false
        }

    @Suppress("UNCHECKED_CAST")
    private fun <T> staticField(type: Class<*>, name: String): T {
        val field = type.getDeclaredField(name)
        field.isAccessible = true
        val value = field.get(null)
        assertTrue(value != null, "${type.simpleName}.$name")
        return value as T
    }

    private companion object {
        const val PARITY_COUNT = 1_000
        val CODE39_BASE: List<Char> = CODE39_ALPHABET.toList()
        val NON_CODE39_BASE: List<Char> = (0..127).map { it.toChar() }.filter { it !in CODE39_ALPHABET }
    }
}
