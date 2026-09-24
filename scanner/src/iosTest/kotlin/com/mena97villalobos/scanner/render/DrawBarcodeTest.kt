// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodePainter
import com.mena97villalobos.scanner.BarcodeScaling
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.barcodeIntrinsicSize
import com.mena97villalobos.scanner.drawBarcode
import com.mena97villalobos.scanner.encoding.render.computeBarcodeLayout
import com.mena97villalobos.scanner.testing.KnownSymbols
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * drawBarcode on Skia: the pixels follow the layout maths exactly (no anti-aliased module edges,
 * even at fractional FILL sizes), FILL covers the whole area, the margin left by WHOLE_PIXELS
 * centring is untouched, and a right-to-left layout direction changes nothing.
 */
class DrawBarcodeTest {

    private val qr = KnownSymbols.qrAbcdefH
    private val ean13 = KnownSymbols.ean13
    private val branded = BarcodeStyle(foreground = Color(0xFF0B1F4B), background = Color(0xFFFFF4CC))

    /**
     * Draws [matrix] into a canvas of [canvasWidth] × [canvasHeight] at [topLeft]/[size] and checks
     * every pixel against the layout: dark modules in the foreground, the rest of the background
     * rectangle in the background, everything else untouched (transparent).
     */
    private fun assertDrawsTheLayout(
        matrix: BarcodeMatrix,
        style: BarcodeStyle,
        canvasWidth: Int,
        canvasHeight: Int,
        topLeft: Offset = Offset.Zero,
        size: Size = Size(canvasWidth - topLeft.x, canvasHeight - topLeft.y),
    ) {
        val label = "${matrix.format} ${style.scaling} in ${canvasWidth}x$canvasHeight at $topLeft size $size"
        val bitmap = renderToBitmap(canvasWidth, canvasHeight) { drawBarcode(matrix, style, topLeft, size) }
        val layout = computeBarcodeLayout(matrix, style, topLeft.x, topLeft.y, size.width, size.height)
        val dark = argbOf(style.foreground)
        val light = argbOf(style.background)
        val expected = IntArray(canvasWidth * canvasHeight) { i ->
            val x = (i % canvasWidth) + 0.5f
            val y = (i / canvasWidth) + 0.5f
            val inBackground = x > layout.backgroundLeft && x < layout.backgroundRight &&
                y > layout.backgroundTop && y < layout.backgroundBottom
            if (!inBackground) return@IntArray TRANSPARENT
            val column = layout.columnEdges.indexOfLast { it < x }
            val row = layout.rowEdges.indexOfLast { it < y }
            val inSymbol = column in 0 until matrix.width && row in 0 until matrix.height
            if (inSymbol && matrix[column, row]) dark else light
        }
        assertSamePixels(expected, bitmap.argb(), canvasWidth, label)
    }

    @Test
    fun wholePixelsDrawsExactlyTheLayout() {
        for (style in listOf(BarcodeStyle.Default, branded)) {
            assertDrawsTheLayout(qr, style, 100, 100) // 3 px per module, 6 px margin
            assertDrawsTheLayout(qr, style, 300, 200) // centred horizontally
            assertDrawsTheLayout(ean13, style, 250, 80)
            assertDrawsTheLayout(qr, style, 120, 120, topLeft = Offset(10f, 7f), size = Size(90f, 100f))
            assertDrawsTheLayout(qr, style, 20, 20) // below 1 px per module: FILL
        }
    }

    @Test
    fun fillDrawsOnlyPureColoursAtFractionalModuleSizes() {
        val fill = branded.copy(scaling = BarcodeScaling.FILL)
        assertDrawsTheLayout(qr, fill, 100, 100) // 3.45 px per module
        assertDrawsTheLayout(qr, fill, 77, 53)
        assertDrawsTheLayout(ean13, fill, 250, 31)
        assertDrawsTheLayout(ean13, fill, 173, 40, topLeft = Offset(3f, 2f), size = Size(160.5f, 33.25f))
        assertDrawsTheLayout(qr, fill, 64, 64, topLeft = Offset(2.5f, 1.25f), size = Size(55.3f, 60f))
        // FILL covers the whole area, whatever its shape: no pixel is left undrawn.
        for ((width, height) in listOf(77 to 53, 40 to 90, 250 to 31)) {
            val pixels = renderToBitmap(width, height) { drawBarcode(qr, fill) }.argb()
            assertTrue(pixels.none { it == TRANSPARENT }, "FILL ${width}x$height left pixels undrawn")
        }
    }

    @Test
    fun styleQuietZoneIsDrawnInTheBackgroundColour() {
        assertDrawsTheLayout(qr, branded.copy(quietZone = 1), 92, 92)
        assertDrawsTheLayout(ean13, branded.copy(quietZone = 0), 190, 30)
    }

    @Test
    fun rightToLeftDrawsTheSamePixels() {
        for ((matrix, width, height) in listOf(Triple(ean13, 250, 60), Triple(qr, 100, 70))) {
            for (scaling in BarcodeScaling.entries) {
                val style = branded.copy(scaling = scaling)
                val ltr = renderToBitmap(width, height, LayoutDirection.Ltr) { drawBarcode(matrix, style) }.argb()
                val rtl = renderToBitmap(width, height, LayoutDirection.Rtl) { drawBarcode(matrix, style) }.argb()
                assertSamePixels(ltr, rtl, width, "${matrix.format} $scaling RTL")
            }
        }
    }

    @Test
    fun emptyAreasDrawNothing() {
        val nothing = IntArray(40 * 40)
        for (size in listOf(Size.Zero, Size(-10f, 20f), Size(20f, 0f))) {
            val pixels = renderToBitmap(40, 40) { drawBarcode(qr, size = size) }.argb()
            assertSamePixels(nothing, pixels, 40, "size $size")
        }
        // The default size is the rest of the scope after topLeft: nothing when topLeft is past it.
        val past = renderToBitmap(40, 40) { drawBarcode(qr, topLeft = Offset(50f, 0f)) }.argb()
        assertSamePixels(nothing, past, 40, "topLeft past the scope")
    }

    @Test
    fun painterDrawsTheSamePixelsAsDrawBarcode() {
        for ((matrix, width, height) in listOf(Triple(qr, 100, 100), Triple(ean13, 250, 60), Triple(qr, 61, 97))) {
            for (style in listOf(BarcodeStyle.Default, branded.copy(scaling = BarcodeScaling.FILL))) {
                val painter = BarcodePainter(matrix, style, barcodeIntrinsicSize(matrix, style, Dp.Unspecified, Density(1f)))
                val direct = renderToBitmap(width, height) { drawBarcode(matrix, style) }.argb()
                val painted = renderToBitmap(width, height) {
                    with(painter) { draw(this@renderToBitmap.size) }
                    // A second draw at the same size reuses the cached path and changes nothing.
                    with(painter) { draw(this@renderToBitmap.size) }
                }.argb()
                assertSamePixels(direct, painted, width, "${matrix.format} ${style.scaling} painter")
            }
        }
    }

    @Test
    fun painterIntrinsicSizeFollowsTheDefaults() {
        val painter = BarcodePainter(qr, BarcodeStyle.Default, barcodeIntrinsicSize(qr, BarcodeStyle.Default, Dp.Unspecified, Density(2f)))
        assertEquals(Size(29f * 8, 29f * 8), painter.intrinsicSize)
        val linear = barcodeIntrinsicSize(ean13, BarcodeStyle.Default, Dp.Unspecified, Density(2f))
        assertEquals(Size(113f * 4, 69f * 4), linear)
        assertTrue(linear.width > linear.height)
    }
}
