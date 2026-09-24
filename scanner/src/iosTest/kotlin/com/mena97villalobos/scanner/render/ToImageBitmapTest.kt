// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.render

import androidx.compose.ui.graphics.Color
import com.mena97villalobos.scanner.BarcodeScaling
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.toImageBitmap
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec F.4 WP7 (iosTest, Skia): toImageBitmap rasterises through CanvasDrawScope + drawBarcode and
 * its pixels equal an independent reference raster at integral module sizes.
 */
class ToImageBitmapTest {

    private val qr = KnownSymbols.qrAbcdefH
    private val ean13 = KnownSymbols.ean13

    private fun assertMatchesReference(
        matrix: com.mena97villalobos.scanner.BarcodeMatrix,
        module: Int,
        style: BarcodeStyle = BarcodeStyle.Default,
        barHeight: Int? = null,
    ) {
        val label = "${matrix.format} at $module px, $style, barHeight=$barHeight"
        val bitmap = matrix.toImageBitmap(module, style, barHeight)
        val (width, expected) = referenceRaster(matrix, module, style, barHeight)
        assertEquals(width, bitmap.width, "$label: width")
        assertEquals(expected.size / width, bitmap.height, "$label: height")
        assertSamePixels(expected, bitmap.argb(), width, label)
    }

    @Test
    fun twoDimensionalPixelsMatchTheReferenceRaster() {
        for (module in listOf(1, 2, 3, 8)) assertMatchesReference(qr, module)
        assertMatchesReference(qr, 5, BarcodeStyle(quietZone = 1))
        assertMatchesReference(qr, 4, BarcodeStyle(quietZone = 0))
        assertMatchesReference(qr, 4, BarcodeStyle(quietZone = -7))
    }

    @Test
    fun linearPixelsMatchTheReferenceRaster() {
        assertMatchesReference(ean13, 2) // nominal bar height 69
        assertMatchesReference(ean13, 3, barHeight = 12)
        assertMatchesReference(ean13, 1, BarcodeStyle(quietZone = 4), barHeight = 5)
    }

    @Test
    fun coloursAndATransparentBackground() {
        val branded = BarcodeStyle(foreground = Color(0xFF0B1F4B), background = Color(0xFFFFF4CC))
        assertMatchesReference(qr, 3, branded)
        assertMatchesReference(ean13, 2, branded, barHeight = 20)
        // Transparent light modules really are transparent (the bitmap is cleared first).
        val transparent = BarcodeStyle(background = Color.Transparent)
        assertMatchesReference(qr, 3, transparent)
        assertMatchesReference(ean13, 2, transparent, barHeight = 10)
    }

    @Test
    fun translucentForegroundKeepsItsAlpha() {
        val bitmap = qr.toImageBitmap(2, BarcodeStyle(foreground = Color(0x80FF0000), background = Color.Transparent))
        val pixels = bitmap.argb()
        // Module (0, 0) of the symbol is dark; it starts after the 4-module quiet zone.
        val dark = pixels[(4 * 2) * bitmap.width + 4 * 2]
        assertTrue(abs(((dark ushr 24) and 0xFF) - 0x80) <= 1, "alpha of ${dark.toUInt().toString(16)}")
        assertTrue(abs(((dark shr 16) and 0xFF) - 0xFF) <= 1, "red of ${dark.toUInt().toString(16)}")
        assertEquals(TRANSPARENT, pixels[0])
    }

    @Test
    fun scalingDoesNotChangeTheExport() {
        for (matrix in listOf(qr, ean13)) {
            val whole = matrix.toImageBitmap(3).argb()
            val fill = matrix.toImageBitmap(3, BarcodeStyle(scaling = BarcodeScaling.FILL)).argb()
            assertTrue(whole.contentEquals(fill), "${matrix.format}")
        }
    }

    @Test
    fun moduleSizeAndBarHeightAreCoerced() {
        for (module in listOf(0, -5, Int.MIN_VALUE)) {
            val bitmap = qr.toImageBitmap(module)
            assertEquals(29 to 29, bitmap.width to bitmap.height, "moduleSizePx $module → 1")
        }
        val big = qr.toImageBitmap(10_000)
        assertEquals(29 * 64 to 29 * 64, big.width to big.height, "moduleSizePx 10000 → 64")
        // barHeight is capped at 16384 modules, which then forces 1 px per module.
        val tall = ean13.toImageBitmap(8, barHeight = Int.MAX_VALUE)
        assertEquals(113 to 16_384, tall.width to tall.height)
        assertMatchesReference(ean13, 1, barHeight = 16_384)
        // barHeight below 1 is 1 module; it is ignored for 2-D symbols.
        val flat = ean13.toImageBitmap(3, barHeight = 0)
        assertEquals(113 * 3 to 3, flat.width to flat.height)
        val ignored = qr.toImageBitmap(3, barHeight = 500)
        assertEquals(87 to 87, ignored.width to ignored.height)
    }
}
