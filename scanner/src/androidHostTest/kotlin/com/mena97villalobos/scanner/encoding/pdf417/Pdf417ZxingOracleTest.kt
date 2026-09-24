package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Pdf417Options
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.modules
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Round trips of generated PDF417 symbols through ZXing's `PDF417Reader`. */
class Pdf417ZxingOracleTest {

    private fun encode(contents: String, options: BarcodeOptions = BarcodeOptions.Default): BarcodeMatrix =
        encodeBarcode(contents, BarcodeFormat.PDF_417, options).assertSuccess()

    private fun assertRoundTrip(contents: String, options: BarcodeOptions = BarcodeOptions.Default) {
        val matrix = encode(contents, options)
        assertEquals(contents, ZxingOracle.decode(matrix).text, "${contents.length} chars, ${options.pdf417}")
    }

    @Test
    fun textRoundTrips() {
        withSeed(0x417_0301) { inputs ->
            repeat(300) { assertRoundTrip(inputs.printableAscii(inputs.int(1..120))) }
        }
    }

    @Test
    fun digitRoundTrips() {
        withSeed(0x417_0302) { inputs ->
            repeat(300) { assertRoundTrip(inputs.digits(inputs.int(1..250))) }
        }
    }

    @Test
    fun mixedTextAndDigitRunsRoundTrip() {
        withSeed(0x417_0303) { inputs ->
            repeat(300) {
                val text = buildString {
                    repeat(inputs.int(1..5)) {
                        val digits = inputs.random.nextBoolean()
                        append(if (digits) inputs.digits(inputs.int(10..30)) else inputs.ascii(inputs.int(1..15)))
                    }
                }
                assertRoundTrip(text)
            }
        }
    }

    @Test
    fun binaryRoundTrips() {
        withSeed(0x417_0304) { inputs ->
            repeat(300) {
                val bytes = inputs.bytes(inputs.int(1..120))
                val matrix = encodeBarcode(bytes, BarcodeFormat.PDF_417).assertSuccess()
                // The oracle decodes binary 2-D matrices as ISO-8859-1: one char per byte.
                assertEquals(String(bytes, Charsets.ISO_8859_1), ZxingOracle.decode(matrix).text)
            }
        }
    }

    @Test
    fun unicodeWithEci26RoundTrips() {
        withSeed(0x417_0305) { inputs ->
            repeat(300) { assertRoundTrip(inputs.unicode(inputs.int(1..40))) }
        }
    }

    @Test
    fun latin1WithEci3RoundTrips() {
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
        withSeed(0x417_0306) { inputs ->
            repeat(300) { assertRoundTrip(inputs.latin1(inputs.int(1..100)), latin1) }
        }
        assertRoundTrip("Ünïcödé ÿ", latin1)
    }

    @Test
    fun eci26DecodesExactlyAndIsNeeded() {
        val text = "héllo 日本 😀"
        assertRoundTrip(text)
        val withoutEci = encode(text, BarcodeOptions(emitEci = false))
        assertNotEquals(text, ZxingOracle.decode(withoutEci).text, "without ECI 26 ZXing should not guess UTF-8")
    }

    @Test
    fun everyOptionCombinationDecodes() {
        val text = "PDF417 options 0123456789012345 !@#"
        for (level in 0..8) {
            assertRoundTrip(text, BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = level)))
        }
        for (columns in 1..30) assertRoundTrip(text, BarcodeOptions(pdf417 = Pdf417Options(dataColumns = columns)))
        for (rowHeight in 3..10) assertRoundTrip(text, BarcodeOptions(pdf417 = Pdf417Options(rowHeight = rowHeight)))
    }

    @Test
    fun compactSymbolsDecode() {
        withSeed(0x417_0307) { inputs ->
            repeat(100) {
                val options = BarcodeOptions(
                    pdf417 = Pdf417Options(
                        compact = true,
                        dataColumns = if (inputs.random.nextBoolean()) null else inputs.int(1..12),
                    ),
                )
                assertRoundTrip(inputs.printableAscii(inputs.int(1..80)), options)
            }
        }
    }

    @Test
    fun largestSymbolsDecode() {
        assertRoundTrip("A".repeat(1850))
        assertRoundTrip("0123456789".repeat(271))
        val bytes = ByteArray(1108) { (0x80 + it % 128).toByte() }
        val matrix = encodeBarcode(bytes, BarcodeFormat.PDF_417).assertSuccess()
        assertEquals(String(bytes, Charsets.ISO_8859_1), ZxingOracle.decode(matrix).text)
    }

    /**
     * Replaces ⌊k/2⌋ − 1 data-region codewords with other codewords of the same cluster (clean
     * substitution errors, within what Reed-Solomon over GF(929) corrects), and ZXing still reads
     * the original text.
     */
    @Test
    fun damagedSymbolsStillDecode() {
        withSeed(0x417_0308) { inputs ->
            repeat(30) {
                val level = inputs.int(2..5)
                val text = inputs.printableAscii(inputs.int(20..120))
                val matrix = encode(text, BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = level)))
                val read = Pdf417SymbolReader.read(matrix)
                val errors = errorCorrectionCodewordCount(level) / 2 - 1
                // Position 0 (the length descriptor) stays intact so the reader's own check holds.
                val positions = (1 until read.rows * read.columns).shuffled(inputs.random).take(errors)
                val modules = matrix.modules()
                for (position in positions) {
                    val row = position / read.columns
                    val column = position % read.columns
                    val cluster = row % 3
                    val replacement = (read.codewords[position] + inputs.int(1..928)) % 929
                    val pattern = PDF417_CODEWORD_TABLE[cluster][replacement]
                    val x0 = 34 + 17 * column
                    for (dy in 0 until read.rowHeight) {
                        val y = row * read.rowHeight + dy
                        for (bit in 0 until 17) {
                            modules[y * matrix.width + x0 + bit] = (pattern shr (16 - bit)) and 1 == 1
                        }
                    }
                }
                val damaged = barcodeMatrixOf(BarcodeFormat.PDF_417, matrix.width, matrix.height, modules, text)
                val damagedCodewords = Pdf417SymbolReader.read(damaged).codewords
                assertEquals(errors, damagedCodewords.indices.count { damagedCodewords[it] != read.codewords[it] })
                assertEquals(text, ZxingOracle.decode(damaged).text, "level $level with $errors substituted codewords")
            }
        }
    }

    @Test
    fun goldensDecode() {
        for (golden in PDF417_GOLDEN_INPUTS) {
            val matrix = golden.encode().assertSuccess()
            val expected = golden.text ?: String(golden.bytes ?: ByteArray(0), Charsets.ISO_8859_1)
            assertEquals(expected, ZxingOracle.decode(matrix).text, golden.name)
            assertTrue(matrix.height % golden.options.pdf417.rowHeight == 0)
        }
    }
}
