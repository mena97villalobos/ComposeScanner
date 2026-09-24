// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

import androidx.compose.ui.graphics.Color
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Reader
import com.google.zxing.ReaderException
import com.google.zxing.aztec.AztecReader
import com.google.zxing.aztec.AztecWriter
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.datamatrix.DataMatrixReader
import com.google.zxing.datamatrix.DataMatrixWriter
import com.google.zxing.oned.CodaBarReader
import com.google.zxing.oned.CodaBarWriter
import com.google.zxing.oned.Code128Reader
import com.google.zxing.oned.Code128Writer
import com.google.zxing.oned.Code39Reader
import com.google.zxing.oned.Code39Writer
import com.google.zxing.oned.Code93Reader
import com.google.zxing.oned.Code93Writer
import com.google.zxing.oned.EAN13Reader
import com.google.zxing.oned.EAN13Writer
import com.google.zxing.oned.EAN8Reader
import com.google.zxing.oned.EAN8Writer
import com.google.zxing.oned.ITFReader
import com.google.zxing.oned.ITFWriter
import com.google.zxing.oned.UPCAReader
import com.google.zxing.oned.UPCEReader
import com.google.zxing.oned.UPCEWriter
import com.google.zxing.pdf417.PDF417Reader
import com.google.zxing.pdf417.PDF417Writer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.modules
import com.mena97villalobos.scanner.toPng
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.fail

/**
 * The full export chain on the JVM: `toPng` → `javax.imageio` → ZXing's reader for the format,
 * for one symbol per format. The symbols are hand-made ([PngTestSymbols]); this test first proves
 * they are exactly what ZXing's writers produce.
 */
class PngZxingChainTest {

    private fun zxingOneD(modules: BooleanArray): String = modules.joinToString("") { if (it) "1" else "0" }

    private fun assertSameAsZxing(expected: com.google.zxing.common.BitMatrix, symbol: PngTestSymbols.Symbol) {
        ZxingOracle.assertSameModules(expected, symbol.matrix, symbol.toString())
    }

    @Test
    fun theHandMadeSymbolsAreZxingWriterOutput() {
        val qr = Encoder.encode("ABCDEF", ErrorCorrectionLevel.H).matrix
        assertSameAsZxing(ZxingOracle.toBitMatrix(qr), PngTestSymbols.qrCode)
        assertSameAsZxing(DataMatrixWriter().encode("PNG", com.google.zxing.BarcodeFormat.DATA_MATRIX, 0, 0), PngTestSymbols.dataMatrix)
        assertSameAsZxing(AztecWriter().encode("PNG", com.google.zxing.BarcodeFormat.AZTEC, 0, 0), PngTestSymbols.aztec)
        val pdf = PDF417Writer().encode("PNG", com.google.zxing.BarcodeFormat.PDF_417, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
        assertSameAsZxing(pdf, PngTestSymbols.pdf417)

        assertEquals(PngTestSymbols.CODE_128_BITS, zxingOneD(Code128Writer().encode("PNG-128")))
        assertEquals(PngTestSymbols.CODE_39_BITS_2_TO_1, zxingOneD(Code39Writer().encode("PNG39")))
        assertEquals(PngTestSymbols.CODE_93_BITS, zxingOneD(Code93Writer().encode("PNG93")))
        assertEquals(PngTestSymbols.CODABAR_BITS_2_TO_1, zxingOneD(CodaBarWriter().encode("A40156B")))
        assertEquals(PngTestSymbols.ITF_BITS, zxingOneD(ITFWriter().encode("00012345678905")))
        assertEquals(PngTestSymbols.EAN_8_BITS, zxingOneD(EAN8Writer().encode("96385074")))
        assertEquals(PngTestSymbols.UPC_A_BITS, zxingOneD(EAN13Writer().encode("0036000291452")))
        assertEquals(PngTestSymbols.UPC_E_BITS, zxingOneD(UPCEWriter().encode("01234565")))
        assertEquals(zxingOneD(EAN13Writer().encode("5901234123457")), zxingOneD(PngTestSymbols.ean13.matrix.modules()))
        for (symbol in listOf(PngTestSymbols.code128, PngTestSymbols.code93, PngTestSymbols.itf, PngTestSymbols.ean8, PngTestSymbols.upcA, PngTestSymbols.upcE)) {
            assertEquals(symbol.matrix.width, zxingOneD(symbol.matrix.modules()).length, "$symbol is trimmed to its bars")
        }
        // The 3:1 forms keep every narrow element and widen every wide one.
        assertEquals(PngTestSymbols.widenToThreeToOne(PngTestSymbols.CODE_39_BITS_2_TO_1), zxingOneD(PngTestSymbols.code39.matrix.modules()))
        assertEquals(31 + 16 * 5, PngTestSymbols.code39.matrix.width, "Code 39 at 3:1 is 31 + 16n modules")
        assertEquals("1110001", PngTestSymbols.widenToThreeToOne("11001"))
        assertEquals(PngTestSymbols.all.map { it.matrix.format }.toSet(), BarcodeFormat.allFormats.toSet())
    }

    /** Decodes [image] with ZXing's reader for [format] and returns the text, failing if nothing decodes. */
    private fun decode(image: BufferedImage, format: BarcodeFormat, expectedLength: Int): String {
        val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width, image.height, pixels)))
        val hints = mutableMapOf<DecodeHintType, Any>()
        val reader: Reader = when (format) {
            BarcodeFormat.QR_CODE -> QRCodeReader().also { hints[DecodeHintType.PURE_BARCODE] = true }
            BarcodeFormat.DATA_MATRIX -> DataMatrixReader().also { hints[DecodeHintType.PURE_BARCODE] = true }
            BarcodeFormat.AZTEC -> AztecReader()
            BarcodeFormat.PDF_417 -> PDF417Reader()
            BarcodeFormat.CODE_128 -> Code128Reader()
            BarcodeFormat.CODE_39 -> Code39Reader()
            BarcodeFormat.CODE_93 -> Code93Reader()
            BarcodeFormat.CODABAR -> CodaBarReader().also { hints[DecodeHintType.RETURN_CODABAR_START_END] = true }
            BarcodeFormat.ITF -> ITFReader().also { hints[DecodeHintType.ALLOWED_LENGTHS] = intArrayOf(expectedLength) }
            BarcodeFormat.EAN_13 -> EAN13Reader()
            BarcodeFormat.EAN_8 -> EAN8Reader()
            BarcodeFormat.UPC_A -> UPCAReader()
            BarcodeFormat.UPC_E -> UPCEReader()
            BarcodeFormat.UNKNOWN -> fail("UNKNOWN cannot be decoded")
        }
        val result = try {
            reader.decode(bitmap, hints)
        } catch (e: ReaderException) {
            fail("ZXing could not decode the ${format.name} PNG (${image.width}x${image.height}): ${e::class.simpleName}")
        }
        assertEquals(ZxingOracle.zxingFormat(format), result.barcodeFormat, "reported format")
        return result.text
    }

    private fun readPng(png: ByteArray): BufferedImage = assertNotNull(ImageIO.read(ByteArrayInputStream(png)))

    @Test
    fun everyFormatDecodesThroughPngAndImageIo() {
        for (symbol in PngTestSymbols.all) {
            for (module in listOf(2, 4, 8)) {
                val png = symbol.matrix.toPng(module)
                assertEquals(symbol.text, decode(readPng(png), symbol.matrix.format, symbol.text.length), "$symbol at $module px")
            }
            // The zero-argument overload (8 px per module, default style).
            assertEquals(symbol.text, decode(readPng(symbol.matrix.toPng()), symbol.matrix.format, symbol.text.length), "$symbol toPng()")
        }
    }

    @Test
    fun styledPngsDecode() {
        val style = BarcodeStyle(foreground = Color(0xFF0D1B4C), background = Color(0xFFFFF4C4))
        val tightStyle = BarcodeStyle(quietZone = 1)
        for (symbol in PngTestSymbols.all) {
            assertEquals(symbol.text, decode(readPng(symbol.matrix.toPng(3, style, null)), symbol.matrix.format, symbol.text.length), "$symbol navy on cream")
            if (!symbol.matrix.isLinear) {
                assertEquals(symbol.text, decode(readPng(symbol.matrix.toPng(4, tightStyle, null)), symbol.matrix.format, symbol.text.length), "$symbol quiet zone 1")
            } else {
                assertEquals(symbol.text, decode(readPng(symbol.matrix.toPng(2, BarcodeStyle.Default, 12)), symbol.matrix.format, symbol.text.length), "$symbol 12 modules tall")
            }
        }
    }

    /** A sample per format, as the demo app uses them (spec H). */
    private val samples: Map<BarcodeFormat, String> = mapOf(
        BarcodeFormat.QR_CODE to "https://github.com/mena97villalobos/ComposeScanner",
        BarcodeFormat.DATA_MATRIX to "ComposeScanner 2026",
        BarcodeFormat.AZTEC to "Hello, Aztec!",
        BarcodeFormat.PDF_417 to "PDF417 boarding pass sample 1234567890",
        BarcodeFormat.EAN_13 to "590123412345",
        BarcodeFormat.EAN_8 to "9638507",
        BarcodeFormat.UPC_A to "03600029145",
        BarcodeFormat.UPC_E to "0123456",
        BarcodeFormat.CODE_128 to "ComposeScanner-128",
        BarcodeFormat.CODE_39 to "CODE39",
        BarcodeFormat.CODE_93 to "TEST93",
        BarcodeFormat.CODABAR to "A40156B",
        BarcodeFormat.ITF to "00012345678905",
    )

    /**
     * `encodeBarcode` → `toPng` → ImageIO → ZXing for the demo sample of every format.
     *
     * All or nothing: in the WP8 work-package copy every encoder is still the WP0 stub (each reports
     * `UnsupportedFormat`), so there is nothing to export and the test says so and passes. WP8
     * merges after every encoder package (spec G, WP11 merge order), so from then on any encoder
     * is present, and then every format must encode, export and decode: a stub or a missing
     * encoder fails the test instead of being skipped.
     */
    @Test
    fun encodedSymbolsDecodeThroughPng() {
        val results = samples.mapValues { (format, sample) -> encodeBarcode(sample, format) }
        val stubbed = results.filterValues { (it as? BarcodeEncodingResult.Failure)?.error is BarcodeEncodingError.UnsupportedFormat }.keys
        if (stubbed == samples.keys) {
            println("PngZxingChainTest: every encoder is still the WP0 stub; the encodeBarcode → PNG chain runs once they are merged")
            return
        }
        assertEquals(emptySet(), stubbed, "encoders still stubbed while others are merged")
        for ((format, result) in results) {
            val matrix: BarcodeMatrix = when (result) {
                is BarcodeEncodingResult.Success -> result.matrix
                is BarcodeEncodingResult.Failure -> fail("$format sample failed to encode: ${result.error}")
            }
            val expected = matrix.encodedContents ?: samples.getValue(format)
            assertEquals(expected, decode(readPng(matrix.toPng(4)), format, expected.length), "$format sample")
        }
    }
}
