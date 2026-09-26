// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.barcodeIntrinsicSize
import com.mena97villalobos.scanner.testing.KnownSymbols
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Spec C.3: the intrinsic size of BarcodeImage(matrix) and rememberBarcodePainter (4.dp per module
 * for 2-D, 2.dp per module by the nominal bar height for 1-D) and how it meets constraints.
 */
class IntrinsicSizeTest {

    private val qr = KnownSymbols.qrAbcdefH // 29 × 29 modules with its quiet zone
    private val ean13 = KnownSymbols.ean13 // 113 modules wide, nominal bar height 69

    private val inf = Constraints.Infinity

    @Test
    fun defaultModuleSizes() {
        assertEquals(Size(116f, 116f), barcodeIntrinsicSize(qr, BarcodeStyle.Default, Dp.Unspecified, Density(1f)))
        assertEquals(Size(226f, 138f), barcodeIntrinsicSize(ean13, BarcodeStyle.Default, Dp.Unspecified, Density(1f)))
        assertEquals(Size(348f, 348f), barcodeIntrinsicSize(qr, BarcodeStyle.Default, Dp.Unspecified, Density(3f)))
        // 4.dp at 2.625 is 10.5 px: rounded per module to 11 px, so 29 × 11.
        assertEquals(Size(319f, 319f), barcodeIntrinsicSize(qr, BarcodeStyle.Default, Dp.Unspecified, Density(2.625f)))
        // 2.dp at 2.625 is 5.25 px: 5 px per module.
        assertEquals(Size(565f, 345f), barcodeIntrinsicSize(ean13, BarcodeStyle.Default, Dp.Unspecified, Density(2.625f)))
    }

    @Test
    fun explicitModuleSizeAndStyleQuietZone() {
        assertEquals(Size(87f, 87f), barcodeIntrinsicSize(qr, BarcodeStyle.Default, 3.dp, Density(1f)))
        assertEquals(Size(84f, 84f), barcodeIntrinsicSize(qr, BarcodeStyle(quietZone = 0), Dp.Unspecified, Density(1f)))
        assertEquals(Size(84f, 84f), barcodeIntrinsicSize(qr, BarcodeStyle(quietZone = -2), Dp.Unspecified, Density(1f)))
        // Linear: the style quiet zone is horizontal only; the height stays the nominal bar height.
        assertEquals(Size(198f, 138f), barcodeIntrinsicSize(ean13, BarcodeStyle(quietZone = 2), Dp.Unspecified, Density(1f)))
    }

    @Test
    fun anExplicitModuleSizeIsExactlyModulesTimesModuleSize() {
        // Spec C.3: "Intrinsic size = total modules × moduleSize"; only the default is rounded.
        assertEquals(Size(43.5f, 43.5f), barcodeIntrinsicSize(qr, BarcodeStyle.Default, 1.5.dp, Density(1f)))
        assertEquals(Size(7.25f, 7.25f), barcodeIntrinsicSize(qr, BarcodeStyle.Default, 0.25.dp, Density(1f)))
        assertEquals(Size(29 * 10.5f, 29 * 10.5f), barcodeIntrinsicSize(qr, BarcodeStyle.Default, 4.dp, Density(2.625f)))
        assertEquals(Size(113 * 5.25f, 69 * 5.25f), barcodeIntrinsicSize(ean13, BarcodeStyle.Default, 2.dp, Density(2.625f)))
        // A zero or negative module size is an empty intrinsic size, never negative.
        for (none in listOf(0.dp, (-4).dp)) {
            assertEquals(Size.Zero, barcodeIntrinsicSize(qr, BarcodeStyle.Default, none, Density(1f)), "$none")
        }
    }

    @Test
    fun absurdSizesAreCappedKeepingTheAspectRatio() {
        val max = MAX_INTRINSIC_PX.toFloat()
        assertEquals(Size(max, max), barcodeIntrinsicSize(qr, BarcodeStyle(quietZone = Int.MAX_VALUE), Dp.Unspecified, Density(1f)))
        assertEquals(Size(max, max), barcodeIntrinsicSize(qr, BarcodeStyle.Default, Dp.Infinity, Density(1f)))
        assertEquals(Size(max, max), barcodeIntrinsicSize(qr, BarcodeStyle.Default, 5_000.dp, Density(1f)))
        val wide = barcodeIntrinsicSize(ean13, BarcodeStyle(quietZone = Int.MAX_VALUE), Dp.Unspecified, Density(1f))
        assertEquals(max, wide.width)
        // 69 × 32766 / (2 × Int.MAX_VALUE + 95): the aspect ratio is kept, however thin.
        assertEquals(69.0 * MAX_INTRINSIC_PX / (2.0 * Int.MAX_VALUE + 95), wide.height.toDouble(), 1e-9)
        val tall = barcodeIntrinsicSize(ean13, BarcodeStyle.Default, Dp.Infinity, Density(1f))
        assertEquals(max, tall.width)
        assertEquals(69.0 * MAX_INTRINSIC_PX / 113, tall.height.toDouble(), 0.01)
    }

    @Test
    fun modulePixelsRoundToWholePixels() {
        val expected = mapOf(4f to 4, 10.5f to 11, 10.49f to 10, 5.25f to 5, 0.6f to 1, 0.2f to 1, 0f to 1, -3f to 1)
        for ((px, whole) in expected) assertEquals(whole, intrinsicModulePixels(px), "$px px")
        assertEquals(1, intrinsicModulePixels(Float.NaN))
        assertEquals(MAX_INTRINSIC_PX, intrinsicModulePixels(Float.POSITIVE_INFINITY))
        assertEquals(MAX_INTRINSIC_PX, intrinsicModulePixels(1e9f))
    }

    @Test
    fun measurementTakesTheIntrinsicSizeWhereConstraintsAllow() {
        // Unconstrained: the intrinsic size.
        assertEquals(IntSize(116, 116), measureBarcodeSize(116, 116, 0, inf, 0, inf))
        // Loose constraints larger than the intrinsic size: still the intrinsic size.
        assertEquals(IntSize(116, 116), measureBarcodeSize(116, 116, 0, 1080, 0, 1920))
        // A fixed size from the modifier always wins.
        assertEquals(IntSize(240, 240), measureBarcodeSize(116, 116, 240, 240, 240, 240))
        assertEquals(IntSize(50, 30), measureBarcodeSize(116, 116, 50, 50, 30, 30))
        // fillMaxWidth(): the width is fixed, the height is the intrinsic one.
        assertEquals(IntSize(400, 116), measureBarcodeSize(116, 116, 400, 400, 0, inf))
        // Minimums above the intrinsic size win.
        assertEquals(IntSize(200, 150), measureBarcodeSize(116, 116, 200, 300, 150, 300))
    }

    @Test
    fun measurementShrinksKeepingTheAspectRatioWhenTheMaximumIsSmaller() {
        assertEquals(IntSize(100, 100), measureBarcodeSize(116, 116, 0, 100, 0, inf))
        assertEquals(IntSize(90, 90), measureBarcodeSize(116, 116, 0, 1000, 0, 90))
        // A 226 × 138 2-D symbol in 200 px: 138 × 200 / 226 = 122.1 → 122.
        assertEquals(IntSize(200, 122), measureBarcodeSize(226, 138, 0, 200, 0, inf))
        // Shrunk below a minimum: the minimum wins on that axis.
        assertEquals(IntSize(100, 110), measureBarcodeSize(116, 116, 0, 100, 110, inf))
        // A zero maximum.
        assertEquals(IntSize(0, 0), measureBarcodeSize(116, 116, 0, 0, 0, inf))
        // Never larger than MAX_INTRINSIC_PX on an unbounded axis.
        assertEquals(IntSize(MAX_INTRINSIC_PX, 1), measureBarcodeSize(Long.MAX_VALUE, 1, 0, inf, 0, inf))
        assertEquals(IntSize(MAX_INTRINSIC_PX, MAX_INTRINSIC_PX), measureBarcodeSize(1L shl 50, 1L shl 50, 0, inf, 0, inf))
    }

    @Test
    fun aLinearSymbolShrinksOnlyAlongTheLimitedAxis() {
        // EAN-13 at density 1 is 226 × 138. Modifier.height(96.dp) keeps the full intrinsic width
        // (2 px per module), where a uniform shrink would have left 157 px (1 px per module).
        assertEquals(IntSize(226, 96), measureBarcodeSize(226, 138, 0, 1080, 96, 96, linear = true))
        // The same at density 2.625 (5 px per module): 565 × 345 under a 252 px (96.dp) height.
        assertEquals(IntSize(565, 252), measureBarcodeSize(565, 345, 0, 1080, 252, 252, linear = true))
        // A narrow width keeps the intrinsic height.
        assertEquals(IntSize(200, 138), measureBarcodeSize(226, 138, 0, 200, 0, inf, linear = true))
        // Unconstrained or roomy: the intrinsic size; fixed sizes and minimums still win.
        assertEquals(IntSize(226, 138), measureBarcodeSize(226, 138, 0, inf, 0, inf, linear = true))
        assertEquals(IntSize(300, 90), measureBarcodeSize(226, 138, 300, 300, 90, 90, linear = true))
        assertEquals(IntSize(250, 150), measureBarcodeSize(226, 138, 250, 400, 150, 400, linear = true))
        // Each axis is capped at MAX_INTRINSIC_PX on its own.
        assertEquals(IntSize(MAX_INTRINSIC_PX, 138), measureBarcodeSize(Long.MAX_VALUE, 138, 0, inf, 0, inf, linear = true))
        assertEquals(IntSize(0, 0), measureBarcodeSize(226, 138, 0, 0, 0, 0, linear = true))
    }
}
