package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Pdf417Options
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertMessageHasNoPayload
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Pdf417EncoderTest {

    private fun pdf417(contents: String, options: Pdf417Options = Pdf417Options.Default): BarcodeMatrix =
        encodeBarcode(contents, BarcodeFormat.PDF_417, BarcodeOptions(pdf417 = options)).assertSuccess()

    private fun symbol(input: ByteArray, level: Int? = null, dataColumns: Int? = null): Pdf417Symbol =
        buildPdf417Symbol(
            input = SymbolInput(input, null),
            errorCorrectionLevel = level,
            dimensions = Pdf417Dimensions.forDataColumns(dataColumns),
            compact = false,
        )

    private fun letters(count: Int): ByteArray = ByteArray(count) { ('A'.code + it % 26).toByte() }

    @Test
    fun pdf417EncodesAndReadsBack() {
        val matrix = pdf417("PDF417")
        val read = Pdf417SymbolReader.read(matrix)
        assertContentEquals(intArrayOf(453, 178, 121, 239), read.sourceCodewords)
        assertEquals(2, read.errorCorrectionLevel)
        assertEquals(3, read.rowHeight)
        assertEquals("PDF417", matrix.encodedContents)
        assertEquals(QuietZone(2, 2, 2, 2), matrix.quietZone)
        assertTrue(!matrix.isLinear)
    }

    @Test
    fun geometryFollowsColumnsRowsAndRowHeight() {
        withSeed(0x417_0101) { inputs ->
            repeat(300) {
                val contents = inputs.printableAscii(inputs.int(1..400))
                val options = Pdf417Options(
                    errorCorrectionLevel = if (inputs.random.nextBoolean()) null else inputs.int(0..5),
                    dataColumns = if (inputs.random.nextBoolean()) null else inputs.int(1..30),
                    compact = inputs.random.nextBoolean(),
                    rowHeight = inputs.int(3..10),
                )
                val result = encodeBarcode(contents, BarcodeFormat.PDF_417, BarcodeOptions(pdf417 = options))
                if (result is BarcodeEncodingResult.Failure) {
                    // Only a fixed column count can make printable ASCII of this length not fit, and
                    // only when the chosen level (never lowered for the columns) does not fit them.
                    assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.PDF_417), result.error)
                    val columns = options.dataColumns
                    assertTrue(columns != null, "automatic columns must always fit: $options")
                    val m = pdf417EncodeHighLevel(contents.encodeToByteArray(), Pdf417Compaction.AUTO, null).size
                    val level = options.errorCorrectionLevel ?: automaticErrorCorrectionLevel(m)
                    assertTrue(level != null, "$m source codewords fit no level")
                    val k = errorCorrectionCodewordCount(level)
                    // c columns hold c × min(90, ⌊928 / c⌋) codewords.
                    val capacity = columns * minOf(PDF417_MAX_ROWS, PDF417_MAX_CODEWORDS / columns)
                    assertTrue(m + 1 + k > capacity, "$options: $m + 1 + $k codewords fit $capacity")
                    return@repeat
                }
                val matrix = result.assertSuccess()
                val read = Pdf417SymbolReader.read(matrix)
                val label = "$options, ${contents.length} chars"
                assertEquals(options.compact, read.compact, label)
                val expectedWidth = if (options.compact) 17 * read.columns + 35 else 17 * read.columns + 69
                assertEquals(expectedWidth, matrix.width, label)
                assertEquals(read.rows * options.rowHeight, matrix.height, label)
                assertEquals(options.rowHeight, read.rowHeight, label)
                assertTrue(read.rows in 3..90, label)
                assertTrue(read.rows * read.columns <= 928, label)
                options.dataColumns?.let { assertEquals(it, read.columns, label) }
                options.errorCorrectionLevel?.let { assertEquals(it, read.errorCorrectionLevel, label) }
            }
        }
    }

    @Test
    fun automaticErrorCorrectionFollowsTheIsoTable() {
        // Upper-case letters pack two per codeword, so 2(n − 1) letters give n data codewords.
        val expected = mapOf(
            40 to 2, 41 to 3, 160 to 3, 161 to 4, 320 to 4, 321 to 5, 863 to 5,
            // Beyond 863: the highest level at or below 5 that still fits 928 codewords.
            864 to 5, 865 to 4, 896 to 4, 897 to 3, 912 to 3, 913 to 2, 920 to 2, 921 to 1, 924 to 1, 925 to 0,
            926 to 0,
        )
        for ((n, level) in expected) {
            val input = letters(2 * (n - 1))
            assertEquals(n, pdf417EncodeHighLevel(input, Pdf417Compaction.AUTO, null).size + 1)
            assertEquals(level, symbol(input).errorCorrectionLevel, "n=$n")
        }
    }

    @Test
    fun automaticLevelOnlyStepsDownToFit928Codewords() {
        // n = m + 1: the ISO level while m + 1 + k ≤ 928, then the highest lower level that fits.
        assertEquals(2, automaticErrorCorrectionLevel(1))
        assertEquals(5, automaticErrorCorrectionLevel(863))
        assertEquals(4, automaticErrorCorrectionLevel(864))
        assertEquals(0, automaticErrorCorrectionLevel(925))
        assertNull(automaticErrorCorrectionLevel(926))
    }

    @Test
    fun automaticErrorCorrectionIsNotLoweredForFixedColumns() {
        // 1 column holds 90 codewords. 79 source codewords (n = 80) want level 3: 80 + 16 = 96 do
        // not fit, and the level is not lowered to make them fit, so this is ContentTooLong.
        assertTooLong(letters(2 * 79), dataColumns = 1)
        // Asking for level 2 explicitly fits: 80 + 8 = 88 rows.
        val level2 = symbol(letters(2 * 79), level = 2, dataColumns = 1)
        assertEquals(Pdf417Size(1, 88), Pdf417Size(level2.columns, level2.rows))
        // n = 60 at level 3 is 76 codewords, which fits.
        assertEquals(3, symbol(letters(2 * 59), dataColumns = 1).errorCorrectionLevel)
        // The same through the public API: 86 source codewords want level 3 (103 codewords).
        val oneColumn = BarcodeOptions(pdf417 = Pdf417Options(dataColumns = 1))
        encodeBarcode("A".repeat(172), BarcodeFormat.PDF_417, oneColumn)
            .assertFailure<BarcodeEncodingError.ContentTooLong>()
        val explicit = BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 0, dataColumns = 1))
        assertEquals(89, Pdf417SymbolReader.read(pdf417("A".repeat(172), explicit.pdf417)).rows)
    }

    @Test
    fun explicitErrorCorrectionLevelIsUsed() {
        for (level in 0..8) {
            val read = Pdf417SymbolReader.read(pdf417("PDF417 level", Pdf417Options(errorCorrectionLevel = level)))
            assertEquals(level, read.errorCorrectionLevel)
        }
    }

    @Test
    fun capacitiesMatchIso() {
        // 925 data codewords + length descriptor + 2 EC codewords (level 0) = 928.
        assertEquals(0, symbol(letters(1850)).errorCorrectionLevel)
        assertTooLong(letters(1851))
        val digits = ByteArray(2710) { ('0'.code + it % 10).toByte() }
        assertEquals(0, symbol(digits).errorCorrectionLevel)
        assertTooLong(ByteArray(2711) { ('0'.code + it % 10).toByte() })
        val binary = ByteArray(1108) { (0x80 + it % 128).toByte() }
        assertEquals(0, symbol(binary).errorCorrectionLevel)
        assertTooLong(ByteArray(1109) { (0x80 + it % 128).toByte() })
    }

    @Test
    fun capacityThroughThePublicApi() {
        assertEquals(1850, pdf417("A".repeat(1850)).encodedContents?.length)
        encodeBarcode("A".repeat(1851), BarcodeFormat.PDF_417)
            .assertFailure<BarcodeEncodingError.ContentTooLong>()
        encodeBarcode(ByteArray(1109) { 0xE9.toByte() }, BarcodeFormat.PDF_417)
            .assertFailure<BarcodeEncodingError.ContentTooLong>()
        val bytes = encodeBarcode(ByteArray(1108) { 0xE9.toByte() }, BarcodeFormat.PDF_417).assertSuccess()
        assertNull(bytes.encodedContents)
    }

    @Test
    fun explicitLevelThatDoesNotFitIsContentTooLong() {
        // 880 data codewords + 64 (level 5) > 928
        val level5 = BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 5))
        encodeBarcode("A".repeat(1758), BarcodeFormat.PDF_417, level5)
            .assertFailure<BarcodeEncodingError.ContentTooLong>()
        encodeBarcode("A".repeat(1726), BarcodeFormat.PDF_417, level5).assertSuccess()
        encodeBarcode("HELLO", BarcodeFormat.PDF_417, BarcodeOptions(pdf417 = Pdf417Options(8, dataColumns = 1)))
            .assertFailure<BarcodeEncodingError.ContentTooLong>()
    }

    @Test
    fun unsatisfiableDataColumnsIsContentTooLong() {
        val payload = "UNSATISFIABLE-" + "X".repeat(200)
        val oneColumn = BarcodeOptions(pdf417 = Pdf417Options(dataColumns = 1))
        val error = encodeBarcode(payload, BarcodeFormat.PDF_417, oneColumn)
            .assertFailure<BarcodeEncodingError.ContentTooLong>()
        assertEquals(BarcodeFormat.PDF_417, error.format)
        assertMessageHasNoPayload(payload, error)
    }

    @Test
    fun dataColumnsAreHonoured() {
        for (columns in listOf(1, 2, 5, 17, 30)) {
            val read = Pdf417SymbolReader.read(pdf417("Data columns $columns", Pdf417Options(dataColumns = columns)))
            assertEquals(columns, read.columns)
        }
    }

    @Test
    fun compactSymbolsAreNarrowerAndEndWithOneBar() {
        val full = pdf417("Compact PDF417")
        val compact = pdf417("Compact PDF417", Pdf417Options(compact = true))
        assertEquals(full.width - 34, compact.width)
        assertEquals(full.height, compact.height)
        val read = Pdf417SymbolReader.read(compact)
        assertTrue(read.compact)
        for (y in 0 until compact.height) {
            assertTrue(compact[compact.width - 1, y])
            assertTrue(!compact[compact.width - 2, y])
        }
        assertContentEquals(Pdf417SymbolReader.read(full).codewords, read.codewords)
    }

    @Test
    fun rowHeightRepeatsEveryRow() {
        val one = symbol("row height".encodeToByteArray())
        for (rowHeight in 3..10) {
            val matrix = pdf417("row height", Pdf417Options(rowHeight = rowHeight))
            assertEquals(one.rows * rowHeight, matrix.height)
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    assertEquals(one[x, y / rowHeight], matrix[x, y], "($x, $y) at $rowHeight")
                }
            }
        }
    }

    @Test
    fun utf8NonAsciiStartsWithEci26() {
        val read = Pdf417SymbolReader.read(pdf417("héllo 日本 😀"))
        assertContentEquals(intArrayOf(ECI_CHARSET, 26), read.sourceCodewords.copyOf(2))
    }

    @Test
    fun latin1NonAsciiStartsWithEci3() {
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
        val matrix = encodeBarcode("é", BarcodeFormat.PDF_417, latin1).assertSuccess()
        assertContentEquals(
            intArrayOf(ECI_CHARSET, 3, SHIFT_TO_BYTE, 0xE9),
            Pdf417SymbolReader.read(matrix).sourceCodewords,
        )
    }

    @Test
    fun asciiAndEmitEciFalseCarryNoEci() {
        assertTrue(ECI_CHARSET !in Pdf417SymbolReader.read(pdf417("plain ASCII")).sourceCodewords)
        val noEci = encodeBarcode("héllo", BarcodeFormat.PDF_417, BarcodeOptions(emitEci = false)).assertSuccess()
        assertTrue(ECI_CHARSET !in Pdf417SymbolReader.read(noEci).sourceCodewords)
        val bytes = encodeBarcode(byteArrayOf(0xC3.toByte(), 0xA9.toByte()), BarcodeFormat.PDF_417).assertSuccess()
        assertTrue(ECI_CHARSET !in Pdf417SymbolReader.read(bytes).sourceCodewords)
    }

    @Test
    fun codewordsInTheSymbolAreTheLaidOutCodewords() {
        withSeed(0x417_0102) { inputs ->
            repeat(100) {
                val bytes = inputs.bytes(inputs.int(1..300))
                val built = symbol(bytes)
                val matrix = encodeBarcode(bytes, BarcodeFormat.PDF_417).assertSuccess()
                val read = Pdf417SymbolReader.read(matrix)
                assertContentEquals(built.codewords, read.codewords)
                assertEquals(built.errorCorrectionLevel, read.errorCorrectionLevel)
                // The high-level codewords, then pad codewords (900), fill the data region.
                val highLevel = pdf417EncodeHighLevel(bytes, Pdf417Compaction.AUTO, null)
                assertContentEquals(highLevel, read.dataCodewords.copyOfRange(1, 1 + highLevel.size))
                assertTrue(read.dataCodewords.drop(1 + highLevel.size).all { it == 900 })
            }
        }
    }

    @Test
    fun encoderReturnsNoEncodedContents() {
        val matrix = encodePdf417(SymbolInput("abc".encodeToByteArray(), null), Pdf417Options.Default)
        assertNull(matrix.encodedContents)
        assertEquals(BarcodeFormat.PDF_417, matrix.format)
    }

    @Test
    fun encodingIsDeterministic() {
        withSeed(0x417_0103) { inputs ->
            repeat(50) {
                val contents = inputs.unicode(inputs.int(1..80))
                assertEquals(pdf417(contents), pdf417(contents))
            }
        }
    }

    private fun assertTooLong(input: ByteArray, dataColumns: Int? = null) {
        val options = BarcodeOptions(pdf417 = Pdf417Options(dataColumns = dataColumns))
        val error = encodeBarcode(input, BarcodeFormat.PDF_417, options)
            .assertFailure<BarcodeEncodingError.ContentTooLong>()
        assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.PDF_417), error)
    }
}
