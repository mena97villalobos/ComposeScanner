// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.render

import androidx.compose.ui.graphics.Color
import com.mena97villalobos.scanner.BarcodeScaling
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.drawBarcode
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.VisionOracle
import com.mena97villalobos.scanner.toImageBitmap
import kotlin.test.Test

/**
 * Apple Vision reads what the renderers draw: toImageBitmap at whole-pixel sizes, drawBarcode at
 * fractional (and non-square) FILL sizes, custom colours and a style quiet zone. Mandatory on a
 * booted simulator (`-Pscanner.iosSimulator`), a no-op otherwise.
 */
class RenderVisionTest {

    private val qr = KnownSymbols.qrAbcdefH
    private val ean13 = KnownSymbols.ean13

    @Test
    fun visionReadsToImageBitmap() {
        if (!VisionOracle.availableOrSkip()) return
        for (module in listOf(2, 4, 8)) {
            RenderedImageVision.assertDecodes(qr.toImageBitmap(module), qr, KnownSymbols.QR_ABCDEF_TEXT, "QR at $module px")
        }
        for (module in listOf(2, 3)) {
            RenderedImageVision.assertDecodes(ean13.toImageBitmap(module), ean13, KnownSymbols.EAN_13_TEXT, "EAN-13 at $module px")
        }
    }

    @Test
    fun visionReadsCustomColoursAndQuietZones() {
        if (!VisionOracle.availableOrSkip()) return
        val branded = BarcodeStyle(foreground = Color(0xFF0B1F4B), background = Color(0xFFFFF4CC), quietZone = 2)
        RenderedImageVision.assertDecodes(qr.toImageBitmap(4, branded), qr, KnownSymbols.QR_ABCDEF_TEXT, "branded QR")
        RenderedImageVision.assertDecodes(
            ean13.toImageBitmap(3, branded.copy(quietZone = 9), barHeight = 40),
            ean13,
            KnownSymbols.EAN_13_TEXT,
            "branded EAN-13",
        )
        // Transparent light modules, composited onto white by the decoder helper.
        RenderedImageVision.assertDecodes(
            qr.toImageBitmap(4, BarcodeStyle(background = Color.Transparent)),
            qr,
            KnownSymbols.QR_ABCDEF_TEXT,
            "transparent QR",
        )
    }

    @Test
    fun visionReadsFractionalFillAndCentredWholePixels() {
        if (!VisionOracle.availableOrSkip()) return
        val fill = BarcodeStyle(scaling = BarcodeScaling.FILL)
        // 4.6 px per module for the QR code, 3.5 px for EAN-13: module sizes alternate by 1 px.
        RenderedImageVision.assertDecodes(renderToBitmap(133, 133) { drawBarcode(qr, fill) }, qr, KnownSymbols.QR_ABCDEF_TEXT, "FILL QR")
        RenderedImageVision.assertDecodes(renderToBitmap(396, 90) { drawBarcode(ean13, fill) }, ean13, KnownSymbols.EAN_13_TEXT, "FILL EAN-13")
        // A non-square FILL area stretches the QR code (4.6 px across, 3.4 px down per module).
        RenderedImageVision.assertDecodes(renderToBitmap(133, 100) { drawBarcode(qr, fill) }, qr, KnownSymbols.QR_ABCDEF_TEXT, "stretched FILL QR")
        // WHOLE_PIXELS centred in a larger, transparent area.
        RenderedImageVision.assertDecodes(renderToBitmap(300, 180) { drawBarcode(qr) }, qr, KnownSymbols.QR_ABCDEF_TEXT, "centred QR")
    }
}
