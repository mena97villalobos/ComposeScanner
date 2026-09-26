package com.mena97villalobos.scanner.encoding.upcean

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.oned.EAN13Reader
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * ZXing 3.5.4 as a decoding oracle (spec F.3): the known-answer vectors and 300 seeded symbols per
 * format, half with the check digit left out and half with it supplied, rasterised by the
 * oracle's own renderer and read by the format-specific reader, which must return
 * `encodedContents` exactly (UPC-E as its 8 digits, UPC-A as 12).
 */
class UpcEanZxingOracleTest {

    private fun assertZxingReads(matrix: BarcodeMatrix, pixelsPerModule: Int = ZxingOracle.PIXELS_PER_MODULE) {
        val expected = matrix.encodedContents ?: error("linear symbols carry their contents")
        val result = ZxingOracle.decode(matrix, ZxingOracle.DecodeOptions(pixelsPerModule = pixelsPerModule))
        assertEquals(expected, result.text, "$matrix at $pixelsPerModule px")
    }

    @Test
    fun specVectorsDecode() {
        val vectors = listOf(
            BarcodeFormat.EAN_13 to "590123412345", BarcodeFormat.EAN_13 to "400638133393",
            BarcodeFormat.EAN_13 to "5901234123457", BarcodeFormat.EAN_8 to "9638507",
            BarcodeFormat.EAN_8 to "96385074", BarcodeFormat.UPC_A to "03600029145",
            BarcodeFormat.UPC_A to "036000291452", BarcodeFormat.UPC_A to "12345678901",
            BarcodeFormat.UPC_E to "0123450", BarcodeFormat.UPC_E to "0123451", BarcodeFormat.UPC_E to "0123452",
            BarcodeFormat.UPC_E to "0123453", BarcodeFormat.UPC_E to "0123454", BarcodeFormat.UPC_E to "0123455",
            BarcodeFormat.UPC_E to "0123456", BarcodeFormat.UPC_E to "0123459", BarcodeFormat.UPC_E to "0543213",
            BarcodeFormat.UPC_E to "1123456", BarcodeFormat.UPC_E to "0509689", BarcodeFormat.UPC_E to "12345670",
        )
        for ((format, contents) in vectors) {
            val matrix = encodeBarcode(contents, format).assertSuccess("$format $contents")
            for (pixels in listOf(2, 3, 4)) assertZxingReads(matrix, pixels)
        }
    }

    @Test
    fun ean13ReaderReadsUpcAAsEan13WithALeadingZero() {
        for (data in listOf("03600029145", "12345678901", "99999999999")) {
            val upcA = encodeBarcode(data, BarcodeFormat.UPC_A).assertSuccess()
            val raster = ZxingOracle.rasterize(upcA)
            val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(raster.width, raster.height, raster.argb)))
            val result = EAN13Reader().decode(bitmap)
            assertEquals(com.google.zxing.BarcodeFormat.EAN_13, result.barcodeFormat)
            assertEquals("0${upcA.encodedContents}", result.text)
        }
    }

    private fun seeded(format: BarcodeFormat, seed: Long, data: (SeededInputs) -> String) = withSeed(seed) { inputs ->
        repeat(SYMBOLS_PER_FORMAT) { i ->
            val computed = encodeBarcode(data(inputs), format).assertSuccess("$format")
            val matrix = if (i % 2 == 0) {
                computed
            } else {
                // The same symbol from the full contents, check digit supplied.
                encodeBarcode(computed.encodedContents ?: error("no contents"), format).assertSuccess("$format")
            }
            assertZxingReads(matrix)
        }
    }

    @Test
    fun seededEan13Decode() = seeded(BarcodeFormat.EAN_13, 0x5EED_1513) { it.digits(12) }

    @Test
    fun seededEan8Decode() = seeded(BarcodeFormat.EAN_8, 0x5EED_1508) { it.digits(7) }

    @Test
    fun seededUpcADecode() = seeded(BarcodeFormat.UPC_A, 0x5EED_150A) { it.digits(11) }

    @Test
    fun seededUpcEDecode() = seeded(BarcodeFormat.UPC_E, 0x5EED_150E) { it.pick(listOf("0", "1")) + it.digits(6) }

    private companion object {
        const val SYMBOLS_PER_FORMAT = 300
    }
}
