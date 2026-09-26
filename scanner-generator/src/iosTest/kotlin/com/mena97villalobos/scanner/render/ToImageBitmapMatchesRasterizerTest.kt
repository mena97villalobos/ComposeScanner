// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.render

import androidx.compose.ui.graphics.Color
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.raster.rasterize
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.toImageBitmap
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Spec F.4: `toImageBitmap` (CanvasDrawScope + drawBarcode, drawn by Skia) and the pure-Kotlin
 * [rasterize] behind `toPng` give the same pixels at integral module sizes, for real encoder
 * output in every format. Both coerce through the one export geometry, so a PNG and an ImageBitmap
 * of the same symbol are interchangeable.
 */
class ToImageBitmapMatchesRasterizerTest {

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

    @Test
    fun everyFormatMatchesTheRasterizerAtIntegralModuleSizes() {
        assertEquals(BarcodeFormat.allFormats.toSet(), samples.keys, "one sample per generatable format")
        for ((format, contents) in samples) {
            val matrix = encodeBarcode(contents, format).assertSuccess(format.name)
            for (module in listOf(1, 2, 3)) assertSamePixelsAsRasterizer(matrix, module, BarcodeStyle.Default, null)
            assertSamePixelsAsRasterizer(matrix, 2, BarcodeStyle(quietZone = 1), barHeight = if (matrix.isLinear) 7 else null)
        }
    }

    @Test
    fun coloursAndCoercionMatchTheRasterizer() {
        val qr = encodeBarcode("coercion", BarcodeFormat.QR_CODE).assertSuccess()
        val ean = encodeBarcode("590123412345", BarcodeFormat.EAN_13).assertSuccess()
        val branded = BarcodeStyle(foreground = Color(0xFF0B1F4B), background = Color(0xFFFFF4CC))
        assertSamePixelsAsRasterizer(qr, 3, branded, null)
        assertSamePixelsAsRasterizer(ean, 2, branded, 16)
        // Out-of-range arguments are coerced identically by both exporters.
        assertSamePixelsAsRasterizer(qr, 0, BarcodeStyle(quietZone = -3), null)
        assertSamePixelsAsRasterizer(ean, -5, BarcodeStyle.Default, 0)
    }

    private fun assertSamePixelsAsRasterizer(matrix: BarcodeMatrix, module: Int, style: BarcodeStyle, barHeight: Int?) {
        val label = "${matrix.format} at $module px, $style, barHeight=$barHeight"
        val bitmap = matrix.toImageBitmap(module, style, barHeight)
        val raster = rasterize(matrix, module, style, barHeight)
        assertEquals(raster.width, bitmap.width, "$label: width")
        assertEquals(raster.height, bitmap.height, "$label: height")
        val dark = argbOf(style.foreground)
        val light = if (style.background.alpha == 0f) TRANSPARENT else argbOf(style.background)
        val expected = IntArray(raster.width * raster.height) { i ->
            if (raster[i % raster.width, i / raster.width]) dark else light
        }
        assertSamePixels(expected, bitmap.argb(), raster.width, label)
    }
}
