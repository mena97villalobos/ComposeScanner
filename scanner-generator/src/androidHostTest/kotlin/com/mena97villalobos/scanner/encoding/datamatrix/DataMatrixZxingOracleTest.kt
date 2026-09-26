package com.mena97villalobos.scanner.encoding.datamatrix

import com.google.zxing.ResultMetadataType
import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.DataMatrixOptions
import com.mena97villalobos.scanner.DataMatrixShape
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Round trips through ZXing's `DataMatrixReader` on rasterised symbols (spec F.3): 300 seeded
 * inputs per encodation mode and character set, every one of the 30 sizes filled to capacity,
 * ECI (B.3 #7) with the `]d4` symbology identifier, and the Macro 05/06 forms (B.3 #13).
 */
class DataMatrixZxingOracleTest {

    private val dm = BarcodeFormat.DATA_MATRIX

    @Test
    fun asciiDigits() = roundTrips(0xD1_0001) { it.digits(it.int(1..120)) }

    @Test
    fun c40UpperCase() = roundTrips(0xD1_0002) { from(UPPER + " 0123456789", it, it.int(1..90)) }

    @Test
    fun textLowerCase() = roundTrips(0xD1_0003) { from(LOWER + " 0123456789", it, it.int(1..90)) }

    @Test
    fun x12() = roundTrips(0xD1_0004) { from("\r*> 0123456789$UPPER", it, it.int(1..90)) }

    @Test
    fun edifact() = roundTrips(0xD1_0005) { inputs ->
        CharArray(inputs.int(1..90)) { (0x20 + inputs.random.nextInt(0x3F)).toChar() }.concatToString()
    }

    @Test
    fun printableAsciiMixedShapes() = roundTrips(0xD1_0006) { it.printableAscii(it.int(1..60)) }

    /** `ByteArray` input: Base 256 and Upper Shift, no ECI; the oracle reads it as ISO-8859-1. */
    @Test
    fun base256Bytes() {
        withSeed(0xD1_0007) { inputs ->
            repeat(300) { i ->
                val bytes = inputs.bytes(inputs.int(1..120))
                val matrix = encodeInShape(i) { encodeBarcode(bytes, dm, options(it)) }
                val result = ZxingOracle.decode(matrix)
                if (i % 10 == 0) assertEquals(result.text, DataMatrixZxingReference.decodeWithDetector(matrix).text, "detector, input $i")
                assertEquals(latin1View(bytes), result.text, "input $i")
                assertEquals("]d1", result.resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER], "input $i")
            }
        }
    }

    /** UTF-8 text with ECI 26 (the default for non-ASCII text): `]d4` and the exact text. */
    @Test
    fun unicodeWithEci26() {
        withSeed(0xD1_0008) { inputs ->
            repeat(300) { i ->
                val text = inputs.unicode(inputs.int(1..40))
                val matrix = encodeInShape(i) { encodeBarcode(text, dm, options(it)) }
                val result = ZxingOracle.decode(matrix)
                if (i % 10 == 0) assertEquals(result.text, DataMatrixZxingReference.decodeWithDetector(matrix).text, "detector, input $i")
                assertEquals(text, result.text, "input $i")
                val nonAscii = text.any { it.code > 0x7F }
                assertEquals(if (nonAscii) "]d4" else "]d1", result.resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER], "input $i")
            }
        }
    }

    /** ISO-8859-1 text with ECI 3. */
    @Test
    fun latin1WithEci3() {
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
        withSeed(0xD1_0009) { inputs ->
            repeat(300) { i ->
                val text = inputs.latin1(inputs.int(1..80))
                val matrix = encodeBarcode(text, dm, latin1).assertSuccess()
                val result = ZxingOracle.decode(matrix)
                assertEquals(text, result.text, "input $i")
            }
        }
    }

    @Test
    fun eciSymbologyIdentifiers() {
        fun decode(text: String, options: BarcodeOptions) =
            ZxingOracle.decode(encodeBarcode(text, dm, options).assertSuccess(), ZxingOracle.DecodeOptions(detectorPath = true))
        val utf8 = decode("héllo 日本 😀", BarcodeOptions())
        assertEquals("héllo 日本 😀", utf8.text)
        assertEquals("]d4", utf8.resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER])

        val iso = decode("é", BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1))
        assertEquals("é", iso.text)
        assertEquals("]d4", iso.resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER])

        val ascii = decode("hello", BarcodeOptions())
        assertEquals("hello", ascii.text)
        assertEquals("]d1", ascii.resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER])

        // Without the ECI a reader falls back to ISO-8859-1: the two UTF-8 bytes of é read as "Ã©".
        val noEci = decode("é", BarcodeOptions(emitEci = false))
        assertEquals("\u00C3\u00A9", noEci.text)
        assertEquals("]d1", noEci.resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER])
    }

    @Test
    fun macroMessagesRoundTrip() {
        val macro05 = "[)>\u001E05\u001D5555\u001C6666\u001E\u0004"
        val macro06 = "[)>\u001E06\u001DABC-123\u001E\u0004"
        for (text in listOf(macro05, macro06)) {
            assertEquals(text, ZxingOracle.decode(encodeBarcode(text, dm).assertSuccess()).text)
        }
        // With an ECI the macro is not compressed (B.3 #13), and the text still round trips.
        val eciMacro = "[)>\u001E05\u001Dhéllo\u001E\u0004"
        val result = ZxingOracle.decode(encodeBarcode(eciMacro, dm).assertSuccess())
        assertEquals(eciMacro, result.text)
        assertEquals("]d4", result.resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER])
    }

    /** Every size, square and rectangular, filled to its data capacity with digit pairs. */
    @Test
    fun everySizeDecodesAtFullCapacity() {
        withSeed(0xD1_0010) { inputs ->
            for (info in DM_PROD_SYMBOLS) {
                val text = inputs.digits(2 * info.dataCapacity)
                val shape = if (info.rectangular) DataMatrixShape.RECTANGLE else DataMatrixShape.SQUARE
                val matrix = encodeBarcode(text, dm, options(shape)).assertSuccess()
                assertEquals(info.symbolWidth to info.symbolHeight, matrix.width to matrix.height)
                assertEquals(text, ZxingOracle.decode(matrix, ZxingOracle.DecodeOptions(detectorPath = true)).text, info.toString())
            }
        }
    }

    /** The inputs on which ZXing 3.5.4's writer throws "Illegal character" encode and decode here. */
    @Test
    fun lookAheadVetoInputsDecode() {
        val inputs = listOf(
            "a" + " ".repeat(30) + "+".repeat(12),
            "a" + " ".repeat(10) + "+".repeat(14),
            "a     \r \r\r0\r\rAA \r  aAAa\r00 A ",
            "\raA 0*A *Aa 0  *0A0> >>>**0A Aa **AA*0>* >0>*\r0 \r0A AA0Aa a",
        )
        for (text in inputs) {
            for (shape in DataMatrixShape.entries) {
                assertEquals(DataMatrixZxingReference.Outcome.IllegalCharacter, DataMatrixZxingReference.encode(text, shape))
                val result = encodeBarcode(text, dm, options(shape))
                if (shape == DataMatrixShape.RECTANGLE && result is BarcodeEncodingResult.Failure) {
                    assertEquals(BarcodeEncodingError.ContentTooLong(dm), result.error)
                    continue
                }
                assertEquals(text, ZxingOracle.decode(result.assertSuccess()).text, "$shape")
            }
        }
    }

    private fun roundTrips(seed: Long, generate: (SeededInputs) -> String) {
        withSeed(seed) { inputs ->
            repeat(300) { i ->
                val text = generate(inputs)
                val matrix: BarcodeMatrix = encodeInShape(i) { encodeBarcode(text, dm, options(it)) }
                val result = ZxingOracle.decode(matrix)
                assertEquals(text, result.text, "input $i (${text.length} chars, ${matrix.width}x${matrix.height})")
                if (i % 10 == 0) assertEquals(text, DataMatrixZxingReference.decodeWithDetector(matrix).text, "detector, input $i")
            }
        }
    }

    /**
     * Encodes in the shape [shapeFor] picks for input [i]; a rectangle that cannot hold the data
     * (the largest holds 49 codewords) falls back to the default square.
     */
    private fun encodeInShape(i: Int, encode: (DataMatrixShape) -> BarcodeEncodingResult): BarcodeMatrix {
        val shape = shapeFor(i)
        val result = encode(shape)
        if (shape == DataMatrixShape.RECTANGLE && result is BarcodeEncodingResult.Failure) {
            assertEquals(BarcodeEncodingError.ContentTooLong(dm), result.error)
            return encode(DataMatrixShape.SQUARE).assertSuccess()
        }
        return result.assertSuccess()
    }

    /** Mostly squares; every third input ANY and every seventh a rectangle (when it fits). */
    private fun shapeFor(i: Int): DataMatrixShape = when {
        i % 7 == 3 -> DataMatrixShape.RECTANGLE
        i % 3 == 1 -> DataMatrixShape.ANY
        else -> DataMatrixShape.SQUARE
    }

    private fun options(shape: DataMatrixShape) = BarcodeOptions(dataMatrix = DataMatrixOptions(shape))

    private fun from(alphabet: String, inputs: SeededInputs, length: Int): String =
        CharArray(length) { alphabet[inputs.random.nextInt(alphabet.length)] }.concatToString()

    private companion object {
        const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    }
}
