// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeScaling
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.testing.KnownSymbols
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec F.4 WP7: the layout tables of drawBarcode (whole pixels, fallback, 1-D, quiet zones, FILL snapping). */
class BarcodeLayoutTest {

    private val qr = KnownSymbols.qrAbcdefH // 21×21, quiet zone 4: 29 modules a side
    private val ean13 = KnownSymbols.ean13 // 95×1, quiet zone 11/7: 113 modules wide

    private fun layout(
        width: Float,
        height: Float,
        left: Float = 0f,
        top: Float = 0f,
        matrix: com.mena97villalobos.scanner.BarcodeMatrix = qr,
        style: BarcodeStyle = BarcodeStyle.Default,
    ) = computeBarcodeLayout(matrix, style, left, top, width, height)

    private fun BarcodeLayout.background() = listOf(backgroundLeft, backgroundTop, backgroundRight, backgroundBottom)

    /** Row of the whole-pixel table: area → module px and where the background lands. */
    private class WholePixelCase(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
        val module: Int,
        val backgroundLeft: Float,
        val backgroundTop: Float,
    )

    @Test
    fun wholePixelsFloorsTheModuleSizeAndCentresOnWholePixels() {
        val cases = listOf(
            // 100 / 29 = 3.45 → 3 px; 87 px symbol, (100 − 87) / 2 = 6.5 → 6.
            WholePixelCase(0f, 0f, 100f, 100f, module = 3, backgroundLeft = 6f, backgroundTop = 6f),
            // The shorter side decides: min(300, 200) / 29 → 6 px; 174 px symbol.
            WholePixelCase(0f, 0f, 300f, 200f, module = 6, backgroundLeft = 63f, backgroundTop = 13f),
            // Exactly 29 px: 1 px per module, no margin.
            WholePixelCase(0f, 0f, 29f, 29f, module = 1, backgroundLeft = 0f, backgroundTop = 0f),
            // An exact multiple: 8 px per module, no margin.
            WholePixelCase(0f, 0f, 232f, 232f, module = 8, backgroundLeft = 0f, backgroundTop = 0f),
            // A fractional topLeft: only the pixel-aligned part [11, 110) × [4, 103) is used.
            WholePixelCase(10.5f, 3.25f, 100f, 100f, module = 3, backgroundLeft = 17f, backgroundTop = 10f),
        )
        for (case in cases) {
            val label = "area ${case.left},${case.top} ${case.width}x${case.height}"
            val l = layout(case.width, case.height, case.left, case.top)
            assertEquals(case.module, l.modulePixels, label)
            val side = 29f * case.module
            assertEquals(
                listOf(case.backgroundLeft, case.backgroundTop, case.backgroundLeft + side, case.backgroundTop + side),
                l.background(),
                label,
            )
            assertEquals(case.backgroundLeft + 4 * case.module, l.columnEdges.first(), label)
            assertEquals(case.backgroundTop + 4 * case.module, l.rowEdges.first(), label)
            for (i in 1 until l.columnEdges.size) {
                assertEquals(case.module.toFloat(), l.columnEdges[i] - l.columnEdges[i - 1], "$label column $i")
            }
            for (j in 1 until l.rowEdges.size) {
                assertEquals(case.module.toFloat(), l.rowEdges[j] - l.rowEdges[j - 1], "$label row $j")
            }
        }
    }

    @Test
    fun wholePixelsFallsBackToFillBelowOnePixelPerModule() {
        for (size in listOf(28f, 20f, 7.5f, 1f)) {
            val whole = layout(size, size)
            val fill = layout(size, size, style = BarcodeStyle(scaling = BarcodeScaling.FILL))
            assertEquals(0, whole.modulePixels, "$size px")
            assertContentEquals(fill.columnEdges, whole.columnEdges, "$size px")
            assertContentEquals(fill.rowEdges, whole.rowEdges, "$size px")
            assertEquals(fill.background(), whole.background(), "$size px")
            assertAllIntegral(whole.columnEdges, "$size px")
        }
        // Just enough for one pixel per module: whole pixels again.
        assertEquals(1, layout(29f, 29f).modulePixels)
        // A linear symbol only needs the width: 113 px wide is enough even at 1 px tall.
        assertEquals(1, layout(113f, 1f, matrix = ean13).modulePixels)
        assertEquals(0, layout(112f, 50f, matrix = ean13).modulePixels)
    }

    @Test
    fun linearSymbolsFillTheHeightWithHorizontalQuietZonesOnly() {
        // 250 / 113 = 2.2 → 2 px; 226 px, (250 − 226) / 2 = 12.
        val l = layout(250f, 80f, matrix = ean13)
        assertEquals(2, l.modulePixels)
        assertEquals(listOf(12f, 0f, 238f, 80f), l.background())
        assertEquals(12f + 11 * 2, l.columnEdges.first())
        assertEquals(12f + (11 + 95) * 2, l.columnEdges.last())
        assertContentEquals(floatArrayOf(0f, 80f), l.rowEdges)

        // FILL: the full width and height, no margin at all.
        val fill = layout(250f, 80f, matrix = ean13, style = BarcodeStyle(scaling = BarcodeScaling.FILL))
        assertEquals(listOf(0f, 0f, 250f, 80f), fill.background())
        assertContentEquals(floatArrayOf(0f, 80f), fill.rowEdges)

        // A style quiet zone applies to the left and right only.
        val zoned = layout(101f, 40f, matrix = ean13, style = BarcodeStyle(quietZone = 3))
        assertEquals(1, zoned.modulePixels)
        assertEquals(listOf(0f, 0f, 101f, 40f), zoned.background())
        assertEquals(3f, zoned.columnEdges.first())
    }

    @Test
    fun styleQuietZoneOverridesTheMatrixAndNegativesCountAsZero() {
        assertEquals(QuietZone(4, 4, 4, 4), effectiveQuietZone(qr, BarcodeStyle.Default))
        assertEquals(QuietZone(2, 2, 2, 2), effectiveQuietZone(qr, BarcodeStyle(quietZone = 2)))
        assertEquals(QuietZone(0, 0, 0, 0), effectiveQuietZone(qr, BarcodeStyle(quietZone = 0)))
        assertEquals(QuietZone(0, 0, 0, 0), effectiveQuietZone(qr, BarcodeStyle(quietZone = -5)))
        assertEquals(QuietZone(11, 0, 7, 0), effectiveQuietZone(ean13, BarcodeStyle.Default))
        assertEquals(QuietZone(1, 0, 1, 0), effectiveQuietZone(ean13, BarcodeStyle(quietZone = 1)))
        assertEquals(QuietZone(0, 0, 0, 0), effectiveQuietZone(ean13, BarcodeStyle(quietZone = Int.MIN_VALUE)))

        // quietZone = 0: the 21 modules fill 21 px exactly.
        val bare = layout(21f, 21f, style = BarcodeStyle(quietZone = 0))
        assertEquals(1, bare.modulePixels)
        assertEquals(0f, bare.columnEdges.first())
        assertEquals(21f, bare.columnEdges.last())
        // A negative quiet zone is laid out exactly like 0.
        val negative = layout(100f, 100f, style = BarcodeStyle(quietZone = -3))
        val zero = layout(100f, 100f, style = BarcodeStyle(quietZone = 0))
        assertContentEquals(zero.columnEdges, negative.columnEdges)
        assertEquals(zero.background(), negative.background())
    }

    @Test
    fun fillSnapsEveryModuleEdgeToAWholePixel() {
        val fill = BarcodeStyle(scaling = BarcodeScaling.FILL)
        val areas = listOf(
            floatArrayOf(0f, 0f, 100f, 100f),
            floatArrayOf(0f, 0f, 173.3f, 173.3f),
            floatArrayOf(3.7f, 9.2f, 240.5f, 120.25f),
            floatArrayOf(0f, 0f, 29.5f, 1000f),
            floatArrayOf(0.49f, 0.51f, 50f, 50f),
        )
        for (matrix in listOf(qr, ean13)) {
            for ((left, top, width, height) in areas) {
                val label = "${matrix.format} at $left,$top ${width}x$height"
                val l = computeBarcodeLayout(matrix, fill, left, top, width, height)
                assertAllIntegral(l.columnEdges, label)
                assertAllIntegral(l.rowEdges, label)
                assertAllIntegral(l.background().toFloatArray(), label)
                assertVaryByAtMostOnePixel(l.columnEdges, label)
                if (!matrix.isLinear) assertVaryByAtMostOnePixel(l.rowEdges, label)
            }
        }
    }

    @Test
    fun fillStretchesTwoDimensionalSymbolsOverTheWholeArea() {
        // BarcodeScaling.FILL "fills the available space exactly": 100 × 60 is covered edge to
        // edge, with 100 / 29 px per module across and 60 / 29 px down.
        val l = layout(100f, 60f, style = BarcodeStyle(scaling = BarcodeScaling.FILL))
        assertEquals(listOf(0f, 0f, 100f, 60f), l.background())
        assertEquals(0, l.modulePixels)
        assertEquals(14f, l.columnEdges.first()) // 4 × 100 / 29 = 13.8
        assertEquals(86f, l.columnEdges.last()) // 25 × 100 / 29 = 86.2
        assertEquals(8f, l.rowEdges.first()) // 4 × 60 / 29 = 8.3
        assertEquals(52f, l.rowEdges.last()) // 25 × 60 / 29 = 51.7
        // Columns are 3 or 4 px, rows 2 or 3 px: the two axes scale independently.
        assertEquals(setOf(3f, 4f), (1 until l.columnEdges.size).map { l.columnEdges[it] - l.columnEdges[it - 1] }.toSet())
        assertEquals(setOf(2f, 3f), (1 until l.rowEdges.size).map { l.rowEdges[it] - l.rowEdges[it - 1] }.toSet())

        // A fractional area is covered to the nearest pixel on every side.
        val offset = layout(55.3f, 60f, left = 2.5f, top = 1.25f, style = BarcodeStyle(scaling = BarcodeScaling.FILL))
        assertEquals(listOf(3f, 1f, 58f, 61f), offset.background())

        // WHOLE_PIXELS in the same area stays square and centred; its fallback below 1 px per
        // module is FILL, so it covers the whole area too.
        val whole = layout(100f, 60f)
        assertEquals(2, whole.modulePixels)
        assertEquals(listOf(21f, 1f, 79f, 59f), whole.background())
        assertEquals(listOf(0f, 0f, 200f, 20f), layout(200f, 20f).background())
    }

    @Test
    fun degenerateAreasDrawNothing() {
        val areas = listOf(
            floatArrayOf(0f, 0f, 0f, 10f),
            floatArrayOf(0f, 0f, 10f, 0f),
            floatArrayOf(0f, 0f, -5f, 10f),
            floatArrayOf(0f, 0f, Float.NaN, 10f),
            floatArrayOf(0f, 0f, Float.POSITIVE_INFINITY, 10f),
            floatArrayOf(Float.NaN, 0f, 10f, 10f),
        )
        for (scaling in BarcodeScaling.entries) {
            for ((left, top, width, height) in areas) {
                val l = computeBarcodeLayout(qr, BarcodeStyle(scaling = scaling), left, top, width, height)
                assertTrue(l.isEmpty, "$scaling at $left,$top ${width}x$height")
            }
        }
        assertFalse(layout(1f, 1f).isEmpty)
    }

    @Test
    fun anAbsurdQuietZoneOnlyShrinksTheSymbol() {
        for (scaling in BarcodeScaling.entries) {
            val l = layout(500f, 500f, style = BarcodeStyle(quietZone = Int.MAX_VALUE, scaling = scaling))
            assertEquals(0, l.modulePixels, "$scaling")
            assertAllIntegral(l.columnEdges, "$scaling")
            assertTrue(l.columnEdges.all { it in 0f..500f }, "$scaling")
            // The symbol collapses into (at most) one pixel in the middle.
            assertTrue(l.columnEdges.last() - l.columnEdges.first() <= 1f, "$scaling")
        }
    }

    @Test
    fun linearRowsSplitTheHeightEvenlyWhenAMatrixHasSeveralRows() {
        // Not produced by any encoder (linear matrices have one row), but must not break the layout.
        val twoRows = barcodeMatrixOf(BarcodeFormat.CODE_128, 3, 2, BooleanArray(6) { it % 2 == 0 }, "x")
        val l = layout(26f, 10f, matrix = twoRows, style = BarcodeStyle(quietZone = 0))
        assertContentEquals(floatArrayOf(0f, 5f, 10f), l.rowEdges)
    }

    @Test
    fun snappingRoundsHalvesUp() {
        assertEquals(1f, snapToPixel(0.5))
        assertEquals(0f, snapToPixel(0.49999))
        assertEquals(-1f, snapToPixel(-1.5))
        assertEquals(3f, snapToPixel(2.5))
    }

    private fun assertAllIntegral(values: FloatArray, label: String) {
        for ((i, v) in values.withIndex()) assertEquals(floor(v), v, "$label: edge $i = $v is not a whole pixel")
    }

    private fun assertVaryByAtMostOnePixel(edges: FloatArray, label: String) {
        val sizes = (1 until edges.size).map { edges[it] - edges[it - 1] }
        assertTrue(sizes.all { it >= 0f }, "$label: edges must not go backwards: $sizes")
        assertTrue(sizes.max() - sizes.min() <= 1f, "$label: module sizes vary by more than 1 px: $sizes")
    }
}
