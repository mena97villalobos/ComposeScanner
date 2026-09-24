// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.testing.KnownSymbols
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spec C.4 coercion of the exporters: module size, bar height, quiet zone and the 16 384 px cap. */
class ExportGeometryTest {

    private val qr = KnownSymbols.qrAbcdefH
    private val ean13 = KnownSymbols.ean13

    private fun ExportGeometry.summary() = listOf(widthModules, heightModules, symbolHeight)

    @Test
    fun defaultsUseTheMatrixQuietZoneAndTheNominalBarHeight() {
        val g = exportGeometry(qr, BarcodeStyle.Default, barHeight = null)
        assertEquals(listOf(29, 29, 21), g.summary())
        assertEquals(QuietZone(4, 4, 4, 4), g.quietZone)
        assertNull(g.uniformQuietZone)
        // EAN-13: 11 + 95 + 7 wide, 69 modules tall, no vertical quiet zone.
        val linear = exportGeometry(ean13, BarcodeStyle.Default, barHeight = null)
        assertEquals(listOf(113, 69, 69), linear.summary())
        assertEquals(QuietZone(11, 0, 7, 0), linear.quietZone)
    }

    @Test
    fun barHeightAppliesToLinearSymbolsOnlyAndIsCoerced() {
        assertEquals(listOf(29, 29, 21), exportGeometry(qr, BarcodeStyle.Default, barHeight = 7).summary())
        assertEquals(listOf(113, 10, 10), exportGeometry(ean13, BarcodeStyle.Default, barHeight = 10).summary())
        assertEquals(1, exportGeometry(ean13, BarcodeStyle.Default, barHeight = 0).symbolHeight)
        assertEquals(1, exportGeometry(ean13, BarcodeStyle.Default, barHeight = Int.MIN_VALUE).symbolHeight)
        assertEquals(MAX_EXPORT_SIDE, exportGeometry(ean13, BarcodeStyle.Default, barHeight = Int.MAX_VALUE).symbolHeight)
    }

    @Test
    fun styleQuietZoneIsCoercedAndCapped() {
        assertEquals(QuietZone(0, 0, 0, 0), exportGeometry(qr, BarcodeStyle(quietZone = -4), null).quietZone)
        assertEquals(0, exportGeometry(qr, BarcodeStyle(quietZone = -4), null).uniformQuietZone)
        assertEquals(QuietZone(2, 0, 2, 0), exportGeometry(ean13, BarcodeStyle(quietZone = 2), null).quietZone)
        // Capped at (16384 − 21) / 2 = 8181 so the side stays within 16384 modules.
        val huge = exportGeometry(qr, BarcodeStyle(quietZone = Int.MAX_VALUE), null)
        assertEquals(8181, huge.uniformQuietZone)
        assertEquals(16383, huge.widthModules)
        assertEquals(16383, huge.heightModules)
        // A tall 2-D symbol caps by its longer side.
        val tall = barcodeMatrixOf(BarcodeFormat.PDF_417, 100, 900, BooleanArray(90_000), null)
        val capped = exportGeometry(tall, BarcodeStyle(quietZone = 1_000_000), null)
        assertEquals((16384 - 900) / 2, capped.uniformQuietZone)
        assertTrue(capped.widthModules <= MAX_EXPORT_SIDE && capped.heightModules <= MAX_EXPORT_SIDE)
    }

    @Test
    fun modulePixelsAreCoercedThenReducedToFitTheSideCap() {
        val g = exportGeometry(qr, BarcodeStyle.Default, null)
        assertEquals(1, exportModulePixels(g, 0))
        assertEquals(1, exportModulePixels(g, Int.MIN_VALUE))
        assertEquals(8, exportModulePixels(g, 8))
        assertEquals(64, exportModulePixels(g, 64))
        assertEquals(64, exportModulePixels(g, 10_000))
        // A 900-module linear symbol: 920 modules wide, so 16384 / 920 = 17 px at most.
        val wide = barcodeMatrixOf(BarcodeFormat.CODE_128, 900, 1, BooleanArray(900) { it % 2 == 0 }, "x")
        assertEquals(17, exportModulePixels(exportGeometry(wide, BarcodeStyle.Default, null), 64))
        assertEquals(5, exportModulePixels(exportGeometry(wide, BarcodeStyle.Default, null), 5))
        // A 16384-module bar height forces 1 px per module.
        assertEquals(1, exportModulePixels(exportGeometry(ean13, BarcodeStyle.Default, Int.MAX_VALUE), 64))
        // Every coerced geometry fits at the returned module size.
        for (style in listOf(BarcodeStyle.Default, BarcodeStyle(quietZone = Int.MAX_VALUE))) {
            for (matrix in listOf(qr, ean13, wide)) {
                val geometry = exportGeometry(matrix, style, Int.MAX_VALUE)
                val module = exportModulePixels(geometry, 64)
                assertTrue(geometry.widthModules * module <= MAX_EXPORT_SIDE, "${matrix.format} $style")
                assertTrue(geometry.heightModules * module <= MAX_EXPORT_SIDE, "${matrix.format} $style")
            }
        }
    }
}
