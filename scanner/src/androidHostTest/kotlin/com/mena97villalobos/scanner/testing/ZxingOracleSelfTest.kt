package com.mena97villalobos.scanner.testing

import com.google.zxing.oned.EAN13Writer
import com.google.zxing.oned.ITFWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Proves the ZXing oracle works before any encoder exists: it decodes the hand-built
 * [KnownSymbols], its bit-exact helpers agree with ZXing's own encoders, and it rejects garbage.
 */
class ZxingOracleSelfTest {

    @Test
    fun decodesTheKnownQrCode() {
        val result = ZxingOracle.decode(KnownSymbols.qrAbcdefH, ZxingOracle.DecodeOptions(detectorPath = true))
        assertEquals(KnownSymbols.QR_ABCDEF_TEXT, result.text)
        assertEquals(com.google.zxing.BarcodeFormat.QR_CODE, result.barcodeFormat)
    }

    @Test
    fun decodesTheKnownEan13() {
        // No detectorPath: at 95 modules EAN-13 is above DETECTOR_PATH_MAX_MODULES, so it would be skipped.
        val result = ZxingOracle.decode(KnownSymbols.ean13)
        assertEquals(KnownSymbols.EAN_13_TEXT, result.text)
    }

    @Test
    fun detectorPathDecodesShortItf() {
        // 2 and 4 digits are outside ITFReader's default lengths (6..14) and small enough (27 and
        // 45 modules at 3:1) for the detector path, so both paths need ALLOWED_LENGTHS.
        for (digits in listOf("12", "1234")) {
            val modules = ITFWriter().encode(digits)
            assertEquals(4 + 9 * digits.length + 5, modules.size)
            assertTrue(modules.size <= ZxingOracle.DETECTOR_PATH_MAX_MODULES)
            val matrix = barcodeMatrixOf(BarcodeFormat.ITF, modules.size, 1, modules, digits)
            assertEquals(digits, ZxingOracle.decode(matrix, ZxingOracle.DecodeOptions(detectorPath = true)).text)
        }
    }

    @Test
    fun binaryMatricesDecodeAsLatin1ByDefault() {
        // The bytes C3 A9 in a QR code with no ECI (ZXing's default ISO-8859-1 byte mode) and no
        // encodedContents, as a ByteArray round trip produces. ZXing alone would guess UTF-8 for
        // these bytes and return "é"; the oracle's ISO-8859-1 default maps each byte to one char.
        val zxing = Encoder.encode("\u00C3\u00A9", ErrorCorrectionLevel.M)
        val size = zxing.matrix.width
        val modules = BooleanArray(size * size) { i -> zxing.matrix.get(i % size, i / size).toInt() == 1 }
        val matrix = barcodeMatrixOf(BarcodeFormat.QR_CODE, size, size, modules, null)
        assertEquals("\u00C3\u00A9", ZxingOracle.decode(matrix, ZxingOracle.DecodeOptions(detectorPath = true)).text)
        assertEquals("\u00E9", ZxingOracle.decode(matrix, ZxingOracle.DecodeOptions(characterSet = "UTF-8")).text)
    }

    @Test
    fun decodesEveryKnownSymbolAtSeveralModuleSizes() {
        for ((matrix, text) in KnownSymbols.all) {
            for (pixels in listOf(2, 3, 4, 8)) {
                assertEquals(text, ZxingOracle.decode(matrix, ZxingOracle.DecodeOptions(pixelsPerModule = pixels)).text)
            }
        }
    }

    @Test
    fun knownQrCodeIsBitExactWithZxingsEncoder() {
        // Confirms both the transcription of the golden and the orientation of toBitMatrix.
        val zxing = Encoder.encode(KnownSymbols.QR_ABCDEF_TEXT, ErrorCorrectionLevel.H)
        assertEquals(0, zxing.maskPattern)
        assertEquals(1, zxing.version.versionNumber)
        ZxingOracle.assertSameModules(ZxingOracle.toBitMatrix(zxing.matrix), KnownSymbols.qrAbcdefH, "ABCDEF-H")
        assertEquals(ZxingOracle.toBitMatrix(zxing.matrix), ZxingOracle.toBitMatrix(KnownSymbols.qrAbcdefH))
    }

    @Test
    fun knownEan13IsBitExactWithZxingsWriter() {
        val zxing = EAN13Writer().encode(KnownSymbols.EAN_13_TEXT)
        ZxingOracle.assertSameModules(ZxingOracle.toBitMatrix(zxing), KnownSymbols.ean13, "EAN-13")
    }

    @Test
    fun rasterHasTheDocumentedGeometry() {
        val qr = ZxingOracle.rasterize(KnownSymbols.qrAbcdefH)
        assertEquals((4 + 21 + 4) * 4, qr.width)
        assertEquals((4 + 21 + 4) * 4, qr.height)
        val ean = ZxingOracle.rasterize(KnownSymbols.ean13, pixelsPerModule = 2)
        assertEquals((11 + 95 + 10) * 2, ean.width) // left 11 from the matrix, right max(7, 10)
        assertEquals((10 + ZxingOracle.LINEAR_BAR_HEIGHT + 10) * 2, ean.height)
    }

    @Test
    fun garbageDoesNotDecode() {
        // Negative controls: a blank symbol and a QR code with its timing and data scrambled.
        val blank = barcodeMatrixOf(BarcodeFormat.QR_CODE, 21, 21, BooleanArray(21 * 21), null)
        assertNull(ZxingOracle.decodeOrNull(blank))
        val known = KnownSymbols.qrAbcdefH.modules()
        val scrambled = BooleanArray(known.size) { i ->
            val x = i % 21
            val y = i / 21
            val inFinder = (x < 8 && y < 8) || (x >= 13 && y < 8) || (x < 8 && y >= 13)
            if (inFinder) known[i] else (x * 7 + y * 3) % 5 < 2
        }
        assertNull(ZxingOracle.decodeOrNull(barcodeMatrixOf(BarcodeFormat.QR_CODE, 21, 21, scrambled, null)))
        // A symbol decoded as the wrong format is not accepted either.
        val eanAsCode128 = parseZxingOneD(
            KnownSymbols.ean13.toAsciiArt('1', '0'),
            BarcodeFormat.CODE_128,
        )
        assertNull(ZxingOracle.decodeOrNull(eanAsCode128))
    }
}
