// Original code: not derived from ZXing.
@file:OptIn(ExperimentalForeignApi::class)

package com.mena97villalobos.scanner.encoding.png

import androidx.compose.ui.graphics.Color
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.encoding.raster.rasterGeometry
import com.mena97villalobos.scanner.encoding.raster.referenceDark
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.withSeed
import com.mena97villalobos.scanner.toPng
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The PNG export read back by Apple's ImageIO (`CGImageSourceCreateWithData`): every file decodes
 * and every pixel, alpha from `tRNS` included, equals the matrix: the background colour for light
 * modules and the foreground drawn over it for dark ones.
 */
class PngImageSourceTest {

    /**
     * Whether [actual], as ImageIO decoded it, is the colour [expected]. Alpha must be exact; so
     * must the colour channels of an opaque pixel. A fully transparent pixel's channels carry no
     * colour (ImageIO zeroes them). A translucent pixel's channels are premultiplied, round(c × a /
     * 255) ± 1, when the layout says so, and otherwise either straight or premultiplied, because
     * ImageIO premultiplies indexed PNGs without saying so (see [translucentColoursKeepTheirAlphaThroughImageIo]).
     */
    private fun matches(expected: Int, actual: Int, premultiplied: Boolean): Boolean {
        val alpha = expected ushr 24
        if (actual ushr 24 != alpha) return false
        if (alpha == 255) return actual and 0xFFFFFF == expected and 0xFFFFFF
        if (alpha == 0) return true
        val straight = actual and 0xFFFFFF == expected and 0xFFFFFF
        return if (premultiplied) isPremultipliedFrom(expected, actual) else straight || isPremultipliedFrom(expected, actual)
    }

    private fun isPremultipliedFrom(expected: Int, actual: Int): Boolean {
        val alpha = expected ushr 24
        for (shift in listOf(16, 8, 0)) {
            val channel = (expected shr shift) and 0xFF
            val stored = (actual shr shift) and 0xFF
            if (abs(stored - (channel * alpha + 127) / 255) > 1) return false
        }
        return true
    }

    private fun assertImageIoPixels(matrix: BarcodeMatrix, module: Int, style: BarcodeStyle, barHeight: Int?, label: String): String {
        val decoded = decodeWithImageIo(matrix.toPng(module, style, barHeight))
        val geometry = rasterGeometry(matrix, module, style.quietZone, barHeight)
        assertEquals(geometry.widthPx to geometry.heightPx, decoded.width to decoded.height, "$label: size")
        val dark = darkArgb(style)
        val light = lightArgb(style)
        for (y in 0 until decoded.height) {
            for (x in 0 until decoded.width) {
                val expected = if (referenceDark(matrix, geometry, x, y)) dark else light
                val actual = decoded.argb[y * decoded.width + x]
                if (!matches(expected, actual, decoded.premultiplied)) {
                    throw AssertionError(
                        "$label: ImageIO pixel ($x, $y) is ${actual.toUInt().toString(16)}, expected " +
                            "${expected.toUInt().toString(16)} [${decoded.format}]",
                    )
                }
            }
        }
        return decoded.format
    }

    /**
     * Apple's ImageIO decodes an indexed PNG whose `tRNS` has a partial alpha into premultiplied
     * RGBA but tags it `kCGImageAlphaLast` (straight alpha), so CoreGraphics premultiplies it a
     * second time when drawing (probed on the iOS 26.5 simulator: 0x801B1B1F reads back as
     * 0x800E0E10 and draws as 0x80070708). An 8-bit RGBA PNG with the same colours is tagged
     * `kCGImageAlphaPremultipliedLast` and draws correctly. Because the export draws the foreground
     * over the background, only a background that is not opaque produces such a palette entry (here
     * a translucent foreground on a transparent background). This test keeps the facts visible:
     * alpha always survives exactly, and the colour channels are either straight or premultiplied.
     */
    @Test
    fun translucentColoursKeepTheirAlphaThroughImageIo() {
        // Python zlib-made 2 × 1 RGBA PNG: FFF8E1 at alpha FF, then 1B1B1F at alpha 80.
        val rgba = hexToBytes(
            "89504E470D0A1A0A0000000D4948445200000002000000010806000000F4227F8A0000001149444154789C63F8FFE3E17F6969F906" +
                "001A8504AD0878A9E20000000049454E44AE426082",
        )
        val twoModules = barcodeMatrixOf(BarcodeFormat.QR_CODE, 2, 1, booleanArrayOf(false, true), null)
        val onTransparent = BarcodeStyle(foreground = Color(0x801B1B1F), background = Color.Transparent, quietZone = 0)
        val palette = twoModules.toPng(1, onTransparent, null)
        val cases = listOf(
            Triple("rgba8", rgba, intArrayOf(0xFFFFF8E1.toInt(), 0x801B1B1F.toInt())),
            Triple("palette", palette, intArrayOf(0x00000000, 0x801B1B1F.toInt())),
        )
        for ((name, png, expected) in cases) {
            val raw = decodeWithImageIo(png)
            val drawn = decodeWithImageIo(png, draw = true)
            println(
                "PngImageSourceTest: $name decodes to ${raw.argb.map { it.toUInt().toString(16) }} [${raw.format}], " +
                    "draws as ${drawn.argb.map { it.toUInt().toString(16) }}",
            )
            for (i in expected.indices) {
                assertTrue(matches(expected[i], raw.argb[i], raw.premultiplied), "$name pixel $i: ${raw.argb[i].toUInt().toString(16)}")
            }
        }
    }

    /** A translucent foreground on an opaque background is blended into an opaque palette, which ImageIO decodes exactly. */
    @Test
    fun translucentForegroundOnAnOpaqueBackgroundDecodesExactly() {
        val twoModules = barcodeMatrixOf(BarcodeFormat.QR_CODE, 2, 1, booleanArrayOf(false, true), null)
        val png = twoModules.toPng(1, PngGoldenCases.translucentForegroundStyle.copy(quietZone = 0), null)
        for (draw in listOf(false, true)) {
            val decoded = decodeWithImageIo(png, draw)
            assertEquals(listOf(0xFFFFF8E1.toInt(), 0xFF8D8980.toInt()), decoded.argb.toList(), "draw=$draw [${decoded.format}]")
        }
    }

    @Test
    fun goldenCasesDecodeWithImageIo() {
        val formats = mutableSetOf<String>()
        for (case in PngGoldenCases.all) {
            formats += assertImageIoPixels(case.matrix, case.moduleSizePx ?: 8, case.style, case.barHeight, case.name)
        }
        println("PngImageSourceTest: ImageIO layouts seen: $formats")
    }

    @Test
    fun coloursAndAlphaSurviveImageIo() {
        val styles = listOf(
            BarcodeStyle(foreground = Color(0xFF0D47A1), background = Color(0xFFFFFDE7)),
            BarcodeStyle(foreground = Color(0xFF000000), background = Color(0x00FFFFFF)),
            BarcodeStyle(foreground = Color(0x40123456), background = Color(0xC0FEDCBA)),
        BarcodeStyle(foreground = Color(0x80123456), background = Color(0xFFFEDCBA)),
            BarcodeStyle(foreground = Color(0x00000000), background = Color(0xFFFFFFFF)),
        )
        for (style in styles) {
            assertImageIoPixels(KnownSymbols.qrAbcdefH, 2, style, null, "$style")
            assertImageIoPixels(KnownSymbols.ean13, 1, style, 4, "$style")
        }
    }

    @Test
    fun seededMatricesDecodeWithImageIo() {
        withSeed(0x5EED_1052L) { inputs ->
            repeat(25) {
                val linear = inputs.random.nextBoolean()
                val format = inputs.pick(if (linear) BarcodeFormat.all1D else BarcodeFormat.all2D)
                val width = inputs.int(1..if (linear) 100 else 30)
                val height = if (linear) 1 else inputs.int(1..30)
                val matrix = barcodeMatrixOf(format, width, height, BooleanArray(width * height) { inputs.random.nextBoolean() }, null)
                val style = BarcodeStyle(
                    foreground = Color(inputs.random.nextInt() or (0xFF shl 24)),
                    background = Color(inputs.random.nextInt() or (0xFF shl 24)),
                    quietZone = if (inputs.random.nextBoolean()) null else inputs.int(0..5),
                )
                val module = inputs.int(1..4)
                val barHeight = if (inputs.random.nextBoolean()) null else inputs.int(1..20)
                assertImageIoPixels(matrix, module, style, barHeight, "$matrix module=$module $style barHeight=$barHeight")
            }
        }
    }

    @Test
    fun theLargestImageDecodes() {
        val png = PngTestSymbols.dataMatrix.matrix.toPng(8, BarcodeStyle(quietZone = Int.MAX_VALUE), null)
        val image = assertNotNull(cgImageFromPng(png), "CGImageSource could not decode the 16 384 × 16 384 PNG")
        try {
            assertEquals(16_384uL, CGImageGetWidth(image))
            assertEquals(16_384uL, CGImageGetHeight(image))
        } finally {
            CGImageRelease(image)
        }
    }
}
