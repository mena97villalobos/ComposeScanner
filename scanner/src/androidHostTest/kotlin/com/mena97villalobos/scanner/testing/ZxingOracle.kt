package com.mena97villalobos.scanner.testing

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.Reader
import com.google.zxing.ReaderException
import com.google.zxing.Result
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.aztec.AztecReader
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.datamatrix.DataMatrixReader
import com.google.zxing.oned.CodaBarReader
import com.google.zxing.oned.Code128Reader
import com.google.zxing.oned.Code39Reader
import com.google.zxing.oned.Code93Reader
import com.google.zxing.oned.EAN13Reader
import com.google.zxing.oned.EAN8Reader
import com.google.zxing.oned.ITFReader
import com.google.zxing.oned.UPCAReader
import com.google.zxing.oned.UPCEReader
import com.google.zxing.pdf417.PDF417Reader
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.encoder.ByteMatrix
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * ZXing 3.5.4 as a decoding oracle and parity reference for the generator (JVM host tests only;
 * ZXing is a test-only dependency).
 *
 * The oracle rasterises a [BarcodeMatrix] with its **own** rasteriser, independent of the
 * library's renderers, and decodes it with the format-specific reader, asserting the reported
 * format:
 * ```kotlin
 * val matrix = encodeBarcode("HELLO", BarcodeFormat.QR_CODE).assertSuccess()
 * assertEquals("HELLO", ZxingOracle.decode(matrix).text)
 * ```
 */
object ZxingOracle {

    /** Default pixels per module of the rasteriser. */
    const val PIXELS_PER_MODULE: Int = 4

    /** Bar height of rasterised linear symbols, in modules. */
    const val LINEAR_BAR_HEIGHT: Int = 60

    /** Largest symbol side, in modules, for which [DecodeOptions.detectorPath] is attempted. */
    const val DETECTOR_PATH_MAX_MODULES: Int = 49

    /**
     * Scale of the [DecodeOptions.detectorPath] raster. At 3 px per module ZXing's own detectors
     * miss valid symbols, ZXing's writer output included: about 1 % of random 12×12..48×48 Data
     * Matrix symbols (28 of 3,000), and some QR symbols (e.g. v4 digits at M with mask 6). None of
     * those misses happen at 4 px, so a detector-path failure here means a real finder/timing defect.
     */
    const val DETECTOR_PIXELS_PER_MODULE: Int = 4

    /**
     * How to decode.
     *
     * @property pixelsPerModule module size of the rasterised image.
     * @property characterSet ZXing's `CHARACTER_SET` hint for byte segments without an ECI. `null`
     *   means ISO-8859-1 for a 2-D matrix whose `encodedContents` is `null` (a `ByteArray` round trip,
     *   or a matrix straight from an internal 2-D encoder), so every byte maps to one char; otherwise
     *   ZXing guesses the charset. An ECI in the symbol always wins over this hint.
     * @property code39CheckDigit construct `Code39Reader(usingCheckDigit = true, …)`.
     * @property code39FullAscii construct `Code39Reader(…, extendedMode = true)`.
     * @property itfLength the digit count for ITF's `ALLOWED_LENGTHS` (on both paths); defaults to
     *   the length of the matrix's `encodedContents`.
     * @property detectorPath also decode through `MultiFormatReader` at
     *   [DETECTOR_PIXELS_PER_MODULE] px per module without `PURE_BARCODE` and require the same text. It runs only for symbols of at most
     *   [DETECTOR_PATH_MAX_MODULES] modules per side and is silently skipped for larger ones (every
     *   EAN/UPC symbol, for example). `MultiFormatReader` cannot enable Code 39 extended mode, but
     *   a Full ASCII symbol that differs from its base reading is always wider than that limit.
     */
    data class DecodeOptions(
        val pixelsPerModule: Int = PIXELS_PER_MODULE,
        val characterSet: String? = null,
        val code39CheckDigit: Boolean = false,
        val code39FullAscii: Boolean = false,
        val itfLength: Int? = null,
        val detectorPath: Boolean = false,
    )

    /** A rasterised symbol: ARGB pixels, row-major. */
    class Raster(val width: Int, val height: Int, val argb: IntArray)

    /** The ZXing format of each generator format. */
    fun zxingFormat(format: BarcodeFormat): com.google.zxing.BarcodeFormat = when (format) {
        BarcodeFormat.QR_CODE -> com.google.zxing.BarcodeFormat.QR_CODE
        BarcodeFormat.DATA_MATRIX -> com.google.zxing.BarcodeFormat.DATA_MATRIX
        BarcodeFormat.AZTEC -> com.google.zxing.BarcodeFormat.AZTEC
        BarcodeFormat.PDF_417 -> com.google.zxing.BarcodeFormat.PDF_417
        BarcodeFormat.CODE_128 -> com.google.zxing.BarcodeFormat.CODE_128
        BarcodeFormat.CODE_39 -> com.google.zxing.BarcodeFormat.CODE_39
        BarcodeFormat.CODE_93 -> com.google.zxing.BarcodeFormat.CODE_93
        BarcodeFormat.CODABAR -> com.google.zxing.BarcodeFormat.CODABAR
        BarcodeFormat.ITF -> com.google.zxing.BarcodeFormat.ITF
        BarcodeFormat.EAN_13 -> com.google.zxing.BarcodeFormat.EAN_13
        BarcodeFormat.EAN_8 -> com.google.zxing.BarcodeFormat.EAN_8
        BarcodeFormat.UPC_A -> com.google.zxing.BarcodeFormat.UPC_A
        BarcodeFormat.UPC_E -> com.google.zxing.BarcodeFormat.UPC_E
        BarcodeFormat.UNKNOWN -> error("UNKNOWN has no ZXing format")
    }

    /**
     * Rasterises [matrix] at [pixelsPerModule]: black on white, a quiet zone of max(the matrix's
     * value, 4 for 2-D or 10 for linear formats) on every side, and linear symbols
     * [LINEAR_BAR_HEIGHT] modules tall.
     */
    fun rasterize(matrix: BarcodeMatrix, pixelsPerModule: Int = PIXELS_PER_MODULE): Raster {
        val minimum = if (matrix.isLinear) 10 else 4
        val qz = matrix.quietZone
        val left = maxOf(qz.left, minimum)
        val right = maxOf(qz.right, minimum)
        val top = maxOf(qz.top, minimum)
        val bottom = maxOf(qz.bottom, minimum)
        val symbolRows = if (matrix.isLinear) LINEAR_BAR_HEIGHT else matrix.height
        val widthModules = left + matrix.width + right
        val heightModules = top + symbolRows + bottom
        val width = widthModules * pixelsPerModule
        val height = heightModules * pixelsPerModule
        val argb = IntArray(width * height) { WHITE }
        for (my in 0 until symbolRows) {
            val sourceRow = if (matrix.isLinear) 0 else my
            for (mx in 0 until matrix.width) {
                if (!matrix[mx, sourceRow]) continue
                val px0 = (left + mx) * pixelsPerModule
                val py0 = (top + my) * pixelsPerModule
                for (py in py0 until py0 + pixelsPerModule) {
                    argb.fill(BLACK, py * width + px0, py * width + px0 + pixelsPerModule)
                }
            }
        }
        return Raster(width, height, argb)
    }

    /**
     * Decodes [matrix] with the reader for its format and asserts the reported format. Fails the
     * test with the reader's exception if the symbol does not decode.
     *
     * @return ZXing's result (text, raw bytes and metadata such as `SYMBOLOGY_IDENTIFIER`).
     */
    fun decode(matrix: BarcodeMatrix, options: DecodeOptions = DecodeOptions()): Result {
        val result = try {
            decodeWithReader(matrix, options)
        } catch (e: ReaderException) {
            fail("ZXing could not decode $matrix: ${e::class.simpleName}", e)
        }
        assertEquals(zxingFormat(matrix.format), result.barcodeFormat, "ZXing reported another format")
        if (options.detectorPath && matrix.width <= DETECTOR_PATH_MAX_MODULES && matrix.height <= DETECTOR_PATH_MAX_MODULES) {
            val detected = try {
                decodeWithDetector(matrix, options)
            } catch (e: ReaderException) {
                fail("ZXing's detector path could not decode $matrix: ${e::class.simpleName}", e)
            }
            assertEquals(result.text, detected.text, "the detector path decoded different text")
        }
        return result
    }

    /** Like [decode], but returns `null` instead of failing when the symbol does not decode. */
    fun decodeOrNull(matrix: BarcodeMatrix, options: DecodeOptions = DecodeOptions()): Result? =
        try {
            decodeWithReader(matrix, options).takeIf { it.barcodeFormat == zxingFormat(matrix.format) }
        } catch (_: ReaderException) {
            null
        }

    /** [matrix] as a ZXing [BitMatrix] at 1 pixel per module with no margin, for bit-exact comparison. */
    fun toBitMatrix(matrix: BarcodeMatrix): BitMatrix {
        val bits = BitMatrix(matrix.width, matrix.height)
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) if (matrix[x, y]) bits.set(x, y)
        return bits
    }

    /** ZXing's QR [ByteMatrix] (0/1 cells) as a [BitMatrix]. */
    fun toBitMatrix(byteMatrix: ByteMatrix): BitMatrix {
        val bits = BitMatrix(byteMatrix.width, byteMatrix.height)
        for (y in 0 until byteMatrix.height) {
            for (x in 0 until byteMatrix.width) if (byteMatrix.get(x, y).toInt() == 1) bits.set(x, y)
        }
        return bits
    }

    /** A 1-row [BitMatrix] of ZXing's `OneDimensionalCodeWriter.encode(String)` output. */
    fun toBitMatrix(oneD: BooleanArray): BitMatrix {
        val bits = BitMatrix(oneD.size, 1)
        oneD.forEachIndexed { x, dark -> if (dark) bits.set(x, 0) }
        return bits
    }

    /**
     * Asserts that [actual] has exactly the modules of [expected] (same size, no margin), listing
     * the first differing modules on failure.
     */
    fun assertSameModules(expected: BitMatrix, actual: BarcodeMatrix, label: String = "") {
        assertEquals(expected.width to expected.height, actual.width to actual.height, "$label size")
        val diffs = mutableListOf<String>()
        for (y in 0 until actual.height) {
            for (x in 0 until actual.width) {
                if (expected.get(x, y) != actual[x, y]) diffs += "($x,$y)"
            }
        }
        if (diffs.isNotEmpty()) {
            fail("$label: ${diffs.size} modules differ from ZXing, first: ${diffs.take(12).joinToString()}")
        }
    }

    private fun bitmap(matrix: BarcodeMatrix, pixelsPerModule: Int): BinaryBitmap {
        val raster = rasterize(matrix, pixelsPerModule)
        return BinaryBitmap(HybridBinarizer(RGBLuminanceSource(raster.width, raster.height, raster.argb)))
    }

    /**
     * The `CHARACTER_SET` hint: [DecodeOptions.characterSet], else ISO-8859-1 for a 2-D matrix
     * without `encodedContents` (binary input), else none.
     */
    private fun characterSet(matrix: BarcodeMatrix, options: DecodeOptions): String? =
        options.characterSet ?: if (!matrix.isLinear && matrix.encodedContents == null) "ISO-8859-1" else null

    /** The ITF `ALLOWED_LENGTHS` value: [DecodeOptions.itfLength], else the length of `encodedContents`. */
    private fun itfLength(matrix: BarcodeMatrix, options: DecodeOptions): Int? =
        options.itfLength ?: matrix.encodedContents?.length

    private fun decodeWithReader(matrix: BarcodeMatrix, options: DecodeOptions): Result {
        val hints = mutableMapOf<DecodeHintType, Any>()
        characterSet(matrix, options)?.let { hints[DecodeHintType.CHARACTER_SET] = it }
        val reader: Reader = when (matrix.format) {
            BarcodeFormat.QR_CODE -> QRCodeReader().also { hints[DecodeHintType.PURE_BARCODE] = true }
            BarcodeFormat.DATA_MATRIX -> DataMatrixReader().also { hints[DecodeHintType.PURE_BARCODE] = true }
            BarcodeFormat.AZTEC -> AztecReader()
            BarcodeFormat.PDF_417 -> PDF417Reader()
            BarcodeFormat.CODE_128 -> Code128Reader()
            BarcodeFormat.CODE_39 -> Code39Reader(options.code39CheckDigit, options.code39FullAscii)
            BarcodeFormat.CODE_93 -> Code93Reader()
            BarcodeFormat.CODABAR -> CodaBarReader().also { hints[DecodeHintType.RETURN_CODABAR_START_END] = true }
            BarcodeFormat.ITF -> ITFReader().also {
                itfLength(matrix, options)?.let { hints[DecodeHintType.ALLOWED_LENGTHS] = intArrayOf(it) }
            }
            BarcodeFormat.EAN_13 -> EAN13Reader()
            BarcodeFormat.EAN_8 -> EAN8Reader()
            BarcodeFormat.UPC_A -> UPCAReader()
            BarcodeFormat.UPC_E -> UPCEReader()
            BarcodeFormat.UNKNOWN -> error("UNKNOWN cannot be decoded")
        }
        return reader.decode(bitmap(matrix, options.pixelsPerModule), hints)
    }

    private fun decodeWithDetector(matrix: BarcodeMatrix, options: DecodeOptions): Result {
        val hints = mutableMapOf<DecodeHintType, Any>(
            DecodeHintType.POSSIBLE_FORMATS to listOf(zxingFormat(matrix.format)),
            DecodeHintType.TRY_HARDER to true,
        )
        characterSet(matrix, options)?.let { hints[DecodeHintType.CHARACTER_SET] = it }
        if (matrix.format == BarcodeFormat.CODABAR) hints[DecodeHintType.RETURN_CODABAR_START_END] = true
        if (matrix.format == BarcodeFormat.ITF) {
            // Without it ITFReader accepts only 6, 8, 10, 12 or 14 digits, and short ITF symbols
            // (27 modules for 2 digits, 45 for 4) are within the detector-path size limit.
            itfLength(matrix, options)?.let { hints[DecodeHintType.ALLOWED_LENGTHS] = intArrayOf(it) }
        }
        if (matrix.format == BarcodeFormat.CODE_39 && options.code39CheckDigit) {
            hints[DecodeHintType.ASSUME_CODE_39_CHECK_DIGIT] = true
        }
        return MultiFormatReader().decode(bitmap(matrix, DETECTOR_PIXELS_PER_MODULE), hints)
    }

    private const val WHITE: Int = 0xFFFFFFFF.toInt()
    private const val BLACK: Int = 0xFF000000.toInt()
}
