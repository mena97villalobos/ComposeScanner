package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.DataMatrixOptions
import com.mena97villalobos.scanner.DataMatrixShape
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.ECI_ISO_8859_1
import com.mena97villalobos.scanner.encoding.ECI_UTF_8
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.textToSymbolInput
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertMessageHasNoPayload
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Data Matrix encoder through the public API and its internal entry points: ECI (B.3 #7),
 * Macro 05/06 with and without ECI (B.3 #13), shapes, capacities, the structure of the symbol, and
 * the X12/EDIFACT look-ahead veto (a deviation from ZXing, see [DmHighLevelEncoder.lookAheadTest]).
 */
class DataMatrixEncoderTest {

    private val dm = BarcodeFormat.DATA_MATRIX

    // ---- ECI (B.3 #7) ----

    @Test
    fun utf8NonAsciiStartsWithEci26() {
        val codewords = dataCodewords("é", BarcodeOptions())
        assertContentEquals(intArrayOf(241, 27), codewords.copyOf(2))
    }

    @Test
    fun iso88591NonAsciiStartsWithEci3() {
        val codewords = dataCodewords("é", BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1))
        assertContentEquals(intArrayOf(241, 4), codewords.copyOf(2))
        // After the ECI, é (0xE9) is an Upper Shift and 0xE9 - 127 in ASCII encodation.
        assertContentEquals(intArrayOf(241, 4, 235, 0xE9 - 127), codewords.copyOf(4))
    }

    @Test
    fun asciiNeverCarriesAnEci() {
        for (text in listOf("hello", "123456", "AIMAIMAIM", "[)>\u001E05\u001D5555\u001E\u0004", "\u0000\u007F")) {
            assertNotEquals(DmHighLevelEncoder.ECI, dataCodewords(text, BarcodeOptions())[0], text)
        }
        // emitEci = false: the bytes go out as they are.
        val noEci = dataCodewords("é", BarcodeOptions(emitEci = false))
        assertNotEquals(DmHighLevelEncoder.ECI, noEci[0])
    }

    @Test
    fun eciDesignatorForms() {
        fun eciCodewords(eci: Int): List<Int> {
            val codewords = DmHighLevelEncoder.encodeHighLevel("A", DmShapeHint.FORCE_SQUARE, eci)
            val length = when {
                eci <= 126 -> 2
                eci <= 16_382 -> 3
                else -> 4
            }
            return codewords.copyOf(length).toList()
        }
        assertEquals(listOf(241, 1), eciCodewords(0))
        assertEquals(listOf(241, 4), eciCodewords(ECI_ISO_8859_1))
        assertEquals(listOf(241, 27), eciCodewords(ECI_UTF_8))
        assertEquals(listOf(241, 127), eciCodewords(126))
        // ISO/IEC 16022 5.4.1: 127..16382 as two codewords, 16383..999999 as three.
        assertEquals(listOf(241, 128, 1), eciCodewords(127))
        assertEquals(listOf(241, 191, 254), eciCodewords(16_382))
        assertEquals(listOf(241, 192, 1, 1), eciCodewords(16_383))
        assertEquals(listOf(241, 207, 63, 129), eciCodewords(999_999))
        assertFailsWith<IllegalArgumentException> { DmHighLevelEncoder.encodeHighLevel("A", eci = 1_000_000) }
    }

    // ---- Macro 05/06 (B.3 #13) ----

    @Test
    fun macroHeaderIsCompressedWithoutEci() {
        assertEquals(DmHighLevelEncoder.MACRO_05, dataCodewords("[)>\u001E05\u001D5555\u001C6666\u001E\u0004", BarcodeOptions())[0])
        assertEquals(DmHighLevelEncoder.MACRO_06, dataCodewords("[)>\u001E06\u001DABC\u001E\u0004", BarcodeOptions())[0])
        // Header without the trailer, or the trailer missing its EOT: no compression.
        assertEquals('['.code + 1, dataCodewords("[)>\u001E05\u001D5555", BarcodeOptions())[0])
        assertEquals('['.code + 1, dataCodewords("[)>\u001E05\u001D5555\u001E", BarcodeOptions())[0])
    }

    @Test
    fun eciDisablesMacroCompression() {
        val macroText = "[)>\u001E05\u001Dé\u001E\u0004"
        val utf8 = dataCodewords(macroText, BarcodeOptions())
        assertContentEquals(intArrayOf(241, 27), utf8.copyOf(2))
        assertFalse(DmHighLevelEncoder.MACRO_05 in utf8.copyOf(3), "no macro codeword after an ECI")
        assertEquals('['.code + 1, utf8[2], "the header is encoded as data")

        val latin1 = dataCodewords(macroText.replace("05", "06"), BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1))
        assertContentEquals(intArrayOf(241, 4, '['.code + 1), latin1.copyOf(3))

        // The same payload without an ECI keeps the compression.
        val noEci = dataCodewords(macroText, BarcodeOptions(emitEci = false))
        assertEquals(DmHighLevelEncoder.MACRO_05, noEci[0])
    }

    // ---- Shapes ----

    @Test
    fun rectangleGivesOneOfTheSixIsoRectangles() {
        val rectangles = setOf(18 to 8, 32 to 8, 26 to 12, 36 to 12, 36 to 16, 48 to 16)
        val hello = encode("Hello", DataMatrixShape.RECTANGLE)
        assertEquals(18 to 8, hello.width to hello.height)
        for (text in listOf("Hello World!", "ComposeScanner 2026", "1".repeat(60), "1".repeat(98))) {
            val m = encode(text, DataMatrixShape.RECTANGLE)
            assertTrue((m.width to m.height) in rectangles, "${m.width}x${m.height} for ${text.length} chars")
        }
        assertEquals(48 to 16, encode("1".repeat(98), DataMatrixShape.RECTANGLE).let { it.width to it.height })
        // 99 digits need 50 codewords; the largest rectangle holds 49.
        assertEquals(
            BarcodeEncodingError.ContentTooLong(dm),
            encodeBarcode("1".repeat(99), dm, options(DataMatrixShape.RECTANGLE)).assertFailure<BarcodeEncodingError.ContentTooLong>(),
        )
    }

    @Test
    fun squareIsTheDefaultAndAlwaysSquare() {
        assertEquals(DataMatrixShape.SQUARE, DataMatrixOptions.Default.shape)
        val hello = encodeBarcode("Hello", dm).assertSuccess()
        assertEquals(12 to 12, hello.width to hello.height)
        for (text in listOf("123456789012345678", "abcdefghijklm", "ComposeScanner 2026", "A".repeat(500))) {
            val m = encode(text, DataMatrixShape.SQUARE)
            assertEquals(m.width, m.height, text)
        }
    }

    @Test
    fun anyTakesTheFirstSizeInTableOrder() {
        // 9 data codewords: the 32×8 rectangle (10) comes before the 16×16 square (12).
        val digits = "123456789012345678"
        assertEquals(32 to 8, encode(digits, DataMatrixShape.ANY).let { it.width to it.height })
        assertEquals(16 to 16, encode(digits, DataMatrixShape.SQUARE).let { it.width to it.height })
        // 5 codewords: the 12×12 square comes before the 18×8 rectangle.
        assertEquals(12 to 12, encode("Hello", DataMatrixShape.ANY).let { it.width to it.height })
    }

    /**
     * ANY takes the first size, in ISO table order, that holds the data as encoded for ANY. The
     * greedy encodation depends on the candidate sizes, so ANY is not always the smallest symbol
     * of either shape (spec F.3 says it is): in about 1 in 10,000 random printable-ASCII inputs it
     * is one size larger. ZXing's FORCE_NONE does the same (`DataMatrixZxingParityTest`), and
     * parity with it is kept. What holds for every seeded input: ANY is never bigger than the
     * larger of the SQUARE and RECTANGLE symbols, never more than one table position after the
     * smaller one, and the smallest in nearly all cases.
     */
    @Test
    fun anyIsAtMostOneSizeLargerThanTheBestSingleShape() {
        val x12 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 *>\r"
        var compared = 0
        var smallest = 0
        withSeed(0xD0A_5A9E) { inputs ->
            repeat(400) { i ->
                val length = inputs.int(1..60)
                val text = if (i % 2 == 0) {
                    inputs.printableAscii(length)
                } else {
                    CharArray(length) { x12[inputs.random.nextInt(x12.length)] }.concatToString()
                }
                val any = symbol(text, DataMatrixShape.ANY).symbolInfo
                val singles = listOfNotNull(symbolOrNull(text, DataMatrixShape.SQUARE), symbolOrNull(text, DataMatrixShape.RECTANGLE))
                val best = singles.minBy { DM_PROD_SYMBOLS.indexOf(it) }
                val label = "'$text': ANY $any, SQUARE/RECTANGLE $singles"
                assertTrue(any.dataCapacity <= singles.maxOf { it.dataCapacity }, label)
                assertTrue(DM_PROD_SYMBOLS.indexOf(any) <= DM_PROD_SYMBOLS.indexOf(best) + 1, label)
                compared++
                if (any.dataCapacity <= best.dataCapacity) smallest++
            }
        }
        assertEquals(400, compared)
        assertTrue(smallest >= 390, "ANY was the smallest for only $smallest of $compared inputs")
    }

    /** Pinned inputs where ANY is not the smallest symbol of either shape (ZXing FORCE_NONE agrees). */
    @Test
    fun anyIsNotAlwaysTheSmallest() {
        fun sizes(text: String) = DataMatrixShape.entries.associateWith { shape -> encode(text, shape).let { it.width to it.height } }
        // ANY takes the rectangle's size although the square is smaller.
        assertEquals(
            mapOf(DataMatrixShape.SQUARE to (16 to 16), DataMatrixShape.RECTANGLE to (26 to 12), DataMatrixShape.ANY to (26 to 12)),
            sizes(ANY_LARGER_THAN_SQUARE),
        )
        // ANY takes a size that neither shape alone takes, larger than the square's.
        assertEquals(
            mapOf(DataMatrixShape.SQUARE to (18 to 18), DataMatrixShape.RECTANGLE to (36 to 12), DataMatrixShape.ANY to (20 to 20)),
            sizes(ANY_NEITHER_SHAPE),
        )
    }

    // ---- Capacity (spec F.3) ----

    @Test
    fun capacityDigits() {
        val max = encodeBarcode("1".repeat(3116), dm).assertSuccess()
        assertEquals(144 to 144, max.width to max.height)
        assertContentTooLong(encodeBarcode("1".repeat(3117), dm))
    }

    @Test
    fun capacityC40() {
        val max = encodeBarcode("A".repeat(2335), dm).assertSuccess()
        assertEquals(144 to 144, max.width to max.height)
        assertEquals(DmHighLevelEncoder.LATCH_TO_C40, dataCodewords("A".repeat(2335), BarcodeOptions())[0])
        assertContentTooLong(encodeBarcode("A".repeat(2336), dm))
    }

    @Test
    fun capacityBytes() {
        val max = encodeBarcode(ByteArray(1556) { 0xE9.toByte() }, dm).assertSuccess()
        assertEquals(144 to 144, max.width to max.height)
        assertNull(max.encodedContents)
        assertContentTooLong(encodeBarcode(ByteArray(1557) { 0xE9.toByte() }, dm))
        // The same through text, ISO-8859-1 without ECI.
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1, emitEci = false)
        assertEquals(144, encodeBarcode("é".repeat(1556), dm, latin1).assertSuccess().width)
        assertContentTooLong(encodeBarcode("é".repeat(1557), dm, latin1))
    }

    /** [DM_MAX_INPUT_BYTES] is exact: a Macro 05 message of 3,123 chars fills 144×144 exactly. */
    @Test
    fun fastFailBoundIsExact() {
        val macro = "[)>\u001E05\u001D" + "1".repeat(3114) + "\u001E\u0004"
        assertEquals(DM_MAX_INPUT_BYTES, macro.length)
        val symbol = symbol(macro, DataMatrixShape.SQUARE)
        assertEquals(1558, symbol.dataCodewords.size)
        assertEquals(DmHighLevelEncoder.MACRO_05, symbol.dataCodewords[0])
        assertContentTooLong(encodeBarcode(macro.replace("\u001D1", "\u001D11"), dm))
        // Bytes are capped at 2,953 by the dispatcher first, so the byte bound is checked on the
        // internal entry point.
        val failure = assertFailsWith<EncodeFailure> {
            encodeDmSymbol(SymbolInput(ByteArray(DM_MAX_INPUT_BYTES + 1) { '1'.code.toByte() }, null), DataMatrixShape.SQUARE)
        }
        assertEquals(BarcodeEncodingError.ContentTooLong(dm), failure.error)
    }

    /**
     * A Base 256 run of 1,556 bytes right after the latch, followed by more data, needs a 2-byte
     * length field: 1 + 2 + 1,556 = 1,559 codewords, one more than 144×144 holds. ZXing 3.5.4
     * throws IllegalStateException there, which would surface as `Unexpected`.
     */
    @Test
    fun base256RunTooLongForItsLengthFieldIsContentTooLong() {
        val bytes1556 = ByteArray(1556) { 0xE9.toByte() }
        for (tail in listOf("00", "0000", "0" + "1".repeat(20))) {
            assertContentTooLong(encodeBarcode(bytes1556 + tail.encodeToByteArray(), dm))
        }
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1, emitEci = false)
        assertContentTooLong(encodeBarcode("é".repeat(1556) + "00", dm, latin1))
        assertContentTooLong(encodeBarcode("é".repeat(1556) + "0000", dm, latin1))
        // UTF-8 without ECI: 778 × é is 1,556 bytes.
        assertContentTooLong(encodeBarcode("é".repeat(778) + "00", dm, BarcodeOptions(emitEci = false)))
        // The largest such message that fits: 1 + 2 + 1,554 bytes + one digit-pair codeword.
        val fits = symbol(ByteArray(1554) { 0xE9.toByte() } + "00".encodeToByteArray(), DataMatrixShape.SQUARE)
        assertEquals(144 to 144, fits.symbolInfo.symbolWidth to fits.symbolInfo.symbolHeight)
        assertEquals(DmHighLevelEncoder.LATCH_TO_BASE256, fits.dataCodewords[0])
        assertEquals(1558, fits.dataCodewords.size)
    }

    // ---- Public contract ----

    @Test
    fun matrixCarriesFormatQuietZoneAndContents() {
        val m = encodeBarcode("ComposeScanner 2026", dm).assertSuccess()
        assertEquals(dm, m.format)
        assertEquals(QuietZone(2, 2, 2, 2), m.quietZone)
        assertEquals("ComposeScanner 2026", m.encodedContents)
        assertFalse(m.isLinear)
        val bytes = encodeBarcode(byteArrayOf(1, 2, 3, -1), dm).assertSuccess()
        assertNull(bytes.encodedContents)
    }

    @Test
    fun failuresNeverQuoteThePayload() {
        val payload = "SECRET-" + "9".repeat(3200)
        val error = encodeBarcode(payload, dm).assertFailure<BarcodeEncodingError.ContentTooLong>()
        assertEquals(dm, error.format)
        assertMessageHasNoPayload("SECRET-", error)
    }

    @Test
    fun symbolStructureHasFinderAndTimingPatterns() {
        val samples = listOf(
            "A" to DataMatrixShape.SQUARE, "Hello" to DataMatrixShape.RECTANGLE,
            "1".repeat(98) to DataMatrixShape.RECTANGLE, "1".repeat(3116) to DataMatrixShape.SQUARE,
            "ComposeScanner 2026 ".repeat(20) to DataMatrixShape.SQUARE,
        )
        for ((text, shape) in samples) {
            val symbol = symbol(text, shape)
            assertFinderAndTimingPatterns(symbol)
        }
        for (info in DM_PROD_SYMBOLS) {
            val data = IntArray(info.dataCapacity) { DmHighLevelEncoder.PAD }
            val placement = DmPlacement(DmErrorCorrection.encodeEcc200(data, info), info.symbolDataWidth, info.symbolDataHeight)
            placement.place()
            assertFinderAndTimingPatterns(DmSymbol(info, data, data, dmLayoutSymbol(placement, info)))
        }
    }

    // ---- The X12/EDIFACT look-ahead veto (deviation from ZXing 3.5.4) ----

    @Test
    fun lookAheadNeverLatchesIntoX12OrEdifactBeforeAForeignChar() {
        val edifact = "a" + " ".repeat(30) + "+".repeat(12)
        assertEquals(DmHighLevelEncoder.EDIFACT_ENCODATION, DmHighLevelEncoder.lookAheadTestIntern(edifact, 0, DmHighLevelEncoder.ASCII_ENCODATION))
        assertEquals(DmHighLevelEncoder.ASCII_ENCODATION, DmHighLevelEncoder.lookAheadTest(edifact, 0, DmHighLevelEncoder.ASCII_ENCODATION))

        val x12 = "a     \r \r\r0\r\rAA \r  aAAa\r00 A "
        assertEquals(DmHighLevelEncoder.X12_ENCODATION, DmHighLevelEncoder.lookAheadTestIntern(x12, 0, DmHighLevelEncoder.ASCII_ENCODATION))
        assertEquals(DmHighLevelEncoder.ASCII_ENCODATION, DmHighLevelEncoder.lookAheadTest(x12, 0, DmHighLevelEncoder.ASCII_ENCODATION))

        // ZXing 3.5.4 throws "Illegal character" on both; here 'a' goes out in ASCII and the
        // rest latches once the next chars allow it.
        assertEquals("98 240", DmHighLevelEncoder.encodeHighLevel(edifact).copyOf(2).joinToString(" "))
        assertEquals("98 238", DmHighLevelEncoder.encodeHighLevel(x12).copyOf(2).joinToString(" "))
        for (text in listOf(edifact, x12)) {
            for (shape in DataMatrixShape.entries) encodeBarcode(text, dm, options(shape)).assertSuccess()
        }
    }

    @Test
    fun lookAheadVetoKeepsEveryOtherDecision() {
        // Already in X12 or EDIFACT, the veto is ZXing's own check.
        val inX12 = "0A+ \r* *"
        assertEquals(DmHighLevelEncoder.X12_ENCODATION, DmHighLevelEncoder.lookAheadTestIntern(inX12, 0, DmHighLevelEncoder.X12_ENCODATION))
        assertEquals(DmHighLevelEncoder.ASCII_ENCODATION, DmHighLevelEncoder.lookAheadTest(inX12, 0, DmHighLevelEncoder.X12_ENCODATION))
        val inEdifact = "ABA\rB00A0+* 0+  AA0"
        assertEquals(DmHighLevelEncoder.EDIFACT_ENCODATION, DmHighLevelEncoder.lookAheadTestIntern(inEdifact, 0, DmHighLevelEncoder.EDIFACT_ENCODATION))
        assertEquals(DmHighLevelEncoder.ASCII_ENCODATION, DmHighLevelEncoder.lookAheadTest(inEdifact, 0, DmHighLevelEncoder.EDIFACT_ENCODATION))
        // All native: the look-ahead's choice stands.
        val x12 = "*".repeat(30)
        assertEquals(DmHighLevelEncoder.X12_ENCODATION, DmHighLevelEncoder.lookAheadTest(x12, 0, DmHighLevelEncoder.ASCII_ENCODATION))
        val edifact = "+".repeat(30)
        assertEquals(DmHighLevelEncoder.EDIFACT_ENCODATION, DmHighLevelEncoder.lookAheadTest(edifact, 0, DmHighLevelEncoder.ASCII_ENCODATION))
    }

    @Test
    fun lookAheadAtTheEndReturnsTheCurrentMode() {
        for (mode in 0..5) assertEquals(mode, DmHighLevelEncoder.lookAheadTest("abc", 3, mode))
    }

    // ---- helpers ----

    private fun options(shape: DataMatrixShape) = BarcodeOptions(dataMatrix = DataMatrixOptions(shape))

    private fun encode(text: String, shape: DataMatrixShape): BarcodeMatrix =
        encodeBarcode(text, dm, options(shape)).assertSuccess()

    private fun symbol(text: String, shape: DataMatrixShape): DmSymbol =
        encodeDmSymbol(textToSymbolInput(text, dm, options(shape)), shape)

    private fun symbol(bytes: ByteArray, shape: DataMatrixShape): DmSymbol = encodeDmSymbol(SymbolInput(bytes, null), shape)

    private fun symbolOrNull(text: String, shape: DataMatrixShape): DmSymbolInfo? = try {
        symbol(text, shape).symbolInfo
    } catch (e: EncodeFailure) {
        assertEquals(BarcodeEncodingError.ContentTooLong(dm), e.error)
        null
    }

    private fun dataCodewords(text: String, options: BarcodeOptions): IntArray {
        val input: SymbolInput = textToSymbolInput(text, dm, options)
        return encodeDmSymbol(input, options.dataMatrix.shape).dataCodewords
    }

    private fun assertContentTooLong(result: com.mena97villalobos.scanner.BarcodeEncodingResult) {
        assertEquals(BarcodeEncodingError.ContentTooLong(dm), result.assertFailure<BarcodeEncodingError.ContentTooLong>())
    }

    /**
     * Every data region has a solid left column and bottom row (the "L" finder) and an
     * alternating top row and right column (the timing pattern), dark at the corner they share
     * with the finder.
     */
    private fun assertFinderAndTimingPatterns(symbol: DmSymbol) {
        val info = symbol.symbolInfo
        val width = info.symbolWidth
        fun dark(x: Int, y: Int) = symbol.modules[y * width + x]
        val regionW = info.matrixWidth + 2
        val regionH = info.matrixHeight + 2
        for (ry in 0 until info.verticalDataRegions) {
            for (rx in 0 until info.horizontalDataRegions) {
                val x0 = rx * regionW
                val y0 = ry * regionH
                val label = "$info region ($rx,$ry)"
                for (y in 0 until regionH) {
                    assertTrue(dark(x0, y0 + y), "$label: left finder column at row $y")
                    assertEquals(y % 2 == 1, dark(x0 + regionW - 1, y0 + y), "$label: right timing column at row $y")
                }
                for (x in 0 until regionW) {
                    assertTrue(dark(x0 + x, y0 + regionH - 1), "$label: bottom finder row at column $x")
                    assertEquals(x % 2 == 0, dark(x0 + x, y0), "$label: top timing row at column $x")
                }
            }
        }
    }

    companion object {

        /** SQUARE 16×16, RECTANGLE 26×12, ANY 26×12. */
        const val ANY_LARGER_THAN_SQUARE: String = "RUqr|PYZ3MRFC"

        /** SQUARE 18×18, RECTANGLE 36×12, ANY 20×20. */
        const val ANY_NEITHER_SHAPE: String = "BCY727Y00BA3TS5US\r FQK"
    }
}
