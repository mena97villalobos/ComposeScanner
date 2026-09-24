// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import androidx.compose.ui.graphics.Color
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeScaling
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.parseAsciiArt
import com.mena97villalobos.scanner.toSvg
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec F.4 WP7: SVG goldens (2-D and 1-D, alpha as fill-opacity, transparent background) and coercion. */
class SvgWriterTest {

    /** Columns 0 and 2 of rows 0–1 merge vertically; row 2 is one run of two. */
    private val threeByThree = parseAsciiArt("X X\nX X\nXX", BarcodeFormat.QR_CODE, encodedContents = "s3cr3t")

    /** Bars of 1, 2 and 1 modules: `X.XX.X`. */
    private val sixModuleLinear = parseAsciiArt("X XX X", BarcodeFormat.CODE_128, encodedContents = "s3cr3t")

    @Test
    fun twoDimensionalGolden() {
        assertEquals(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"11\" height=\"11\" viewBox=\"0 0 11 11\" shape-rendering=\"crispEdges\">\n" +
                "<rect width=\"11\" height=\"11\" fill=\"#FFFFFF\"/>\n" +
                "<path fill=\"#000000\" d=\"M4 4h1v2h-1zM6 4h1v2h-1zM4 6h2v1h-2z\"/>\n" +
                "</svg>\n",
            threeByThree.toSvg(),
        )
    }

    @Test
    fun twoDimensionalGoldenWithModuleSizeColoursAndQuietZone() {
        val style = BarcodeStyle(foreground = Color(0xFF1B1B1F), background = Color(0xFFFFF8E1), quietZone = 1)
        assertEquals(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"50\" height=\"50\" viewBox=\"0 0 50 50\" shape-rendering=\"crispEdges\">\n" +
                "<rect width=\"50\" height=\"50\" fill=\"#FFF8E1\"/>\n" +
                "<path fill=\"#1B1B1F\" d=\"M10 10h10v20h-10zM30 10h10v20h-10zM10 30h20v10h-20z\"/>\n" +
                "</svg>\n",
            threeByThree.toSvg(moduleSize = 10, style = style),
        )
    }

    @Test
    fun linearGolden() {
        // 6 modules + 10 + 10 quiet zone = 26 wide; nominal bar height max(32, ceil(0.15 × 6)) = 32.
        assertEquals(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"52\" height=\"64\" viewBox=\"0 0 52 64\" shape-rendering=\"crispEdges\">\n" +
                "<rect width=\"52\" height=\"64\" fill=\"#FFFFFF\"/>\n" +
                "<path fill=\"#000000\" d=\"M20 0h2v64h-2zM24 0h4v64h-4zM30 0h2v64h-2z\"/>\n" +
                "</svg>\n",
            sixModuleLinear.toSvg(moduleSize = 2),
        )
    }

    @Test
    fun alphaIsWrittenAsFillOpacityAndATransparentBackgroundHasNoRect() {
        val style = BarcodeStyle(foreground = Color(0x80FF0000), background = Color.Transparent)
        assertEquals(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"26\" height=\"5\" viewBox=\"0 0 26 5\" shape-rendering=\"crispEdges\">\n" +
                "<path fill=\"#FF0000\" fill-opacity=\"0.502\" d=\"M10 0h1v5h-1zM12 0h2v5h-2zM15 0h1v5h-1z\"/>\n" +
                "</svg>\n",
            sixModuleLinear.toSvg(style = style, barHeight = 5),
        )
        val translucentBackground = threeByThree.toSvg(style = BarcodeStyle(background = Color(0x40FFFFFF)))
        assertTrue("<rect width=\"11\" height=\"11\" fill=\"#FFFFFF\" fill-opacity=\"0.251\"/>" in translucentBackground)
        assertFalse("<rect" in threeByThree.toSvg(style = BarcodeStyle(background = Color.Unspecified)))
    }

    @Test
    fun opacityAndColourFormatting() {
        val expected = mapOf(0 to "0", 1 to "0.004", 51 to "0.2", 64 to "0.251", 128 to "0.502", 191 to "0.749", 254 to "0.996", 255 to "1")
        for ((alpha, text) in expected) assertEquals(text, svgOpacity(alpha), "alpha $alpha")
        assertEquals(256, (0..255).map { svgOpacity(it) }.toSet().size, "every alpha level stays distinct")
        assertEquals("#1B1B1F", svgColor(0xFF1B1B1F.toInt()))
        assertEquals("#00FF7F", svgColor(0x0000FF7F))
    }

    @Test
    fun zeroArgumentOverloadIsModuleSizeOneWithTheDefaultStyle() {
        assertEquals(KnownSymbols.qrAbcdefH.toSvg(1, BarcodeStyle.Default, null), KnownSymbols.qrAbcdefH.toSvg())
        assertEquals(KnownSymbols.ean13.toSvg(1, BarcodeStyle.Default, null), KnownSymbols.ean13.toSvg())
    }

    @Test
    fun outputIsDeterministicAndNeverContainsThePayload() {
        for ((matrix, text) in KnownSymbols.all + listOf(threeByThree to "s3cr3t", sixModuleLinear to "s3cr3t")) {
            val svg = matrix.toSvg(moduleSize = 3)
            assertEquals(svg, matrix.toSvg(moduleSize = 3), "${matrix.format}")
            assertFalse(text in svg, "${matrix.format} leaks its contents")
        }
    }

    @Test
    fun scalingDoesNotAffectVectorOutput() {
        assertEquals(
            KnownSymbols.qrAbcdefH.toSvg(),
            KnownSymbols.qrAbcdefH.toSvg(style = BarcodeStyle(scaling = BarcodeScaling.FILL)),
        )
    }

    @Test
    fun argumentsAreCoerced() {
        val qr = KnownSymbols.qrAbcdefH
        assertEquals(qr.toSvg(moduleSize = 1), qr.toSvg(moduleSize = 0))
        assertEquals(qr.toSvg(moduleSize = 1), qr.toSvg(moduleSize = Int.MIN_VALUE))
        assertTrue("width=\"29000\" height=\"29000\"" in qr.toSvg(moduleSize = 5000))
        assertTrue("width=\"29000\" height=\"29000\"" in qr.toSvg(moduleSize = Int.MAX_VALUE))
        // barHeight is ignored for 2-D formats and coerced to 1..16384 for linear ones.
        assertEquals(qr.toSvg(), qr.toSvg(barHeight = 7))
        assertTrue("width=\"26\" height=\"1\"" in sixModuleLinear.toSvg(barHeight = 0))
        assertTrue("width=\"26\" height=\"1\"" in sixModuleLinear.toSvg(barHeight = -9))
        assertTrue("width=\"26\" height=\"16384\"" in sixModuleLinear.toSvg(barHeight = Int.MAX_VALUE))
        // A negative quiet zone is 0; an absurd one is capped so a side stays within 16384 modules.
        assertTrue("width=\"3\" height=\"3\"" in threeByThree.toSvg(style = BarcodeStyle(quietZone = -1)))
        assertTrue("width=\"16383\" height=\"16383\"" in threeByThree.toSvg(style = BarcodeStyle(quietZone = Int.MAX_VALUE)))
        // Linear: the style quiet zone is horizontal only.
        assertTrue("width=\"8\" height=\"32\"" in sixModuleLinear.toSvg(style = BarcodeStyle(quietZone = 1)))
    }

    @Test
    fun darkModulesRoundTripThroughThePath() {
        // Parse the subpaths back into modules; they must reproduce the matrix exactly.
        for ((matrix, _) in KnownSymbols.all) {
            val zone = effectiveQuietZone(matrix, BarcodeStyle.Default)
            val svg = matrix.toSvg(moduleSize = 2, barHeight = 1)
            val d = Regex("d=\"([^\"]*)\"").find(svg)?.groupValues?.get(1) ?: error("no path")
            val dark = BooleanArray(matrix.width * matrix.height)
            for (m in Regex("M(\\d+) (\\d+)h(\\d+)v(\\d+)h-(\\d+)z").findAll(d)) {
                val (x, y, w, h, back) = m.destructured
                assertEquals(w, back)
                val column = x.toInt() / 2 - zone.left
                val row = y.toInt() / 2 - zone.top
                for (yy in row until row + h.toInt() / 2) {
                    for (xx in column until column + w.toInt() / 2) {
                        assertFalse(dark[yy * matrix.width + xx], "${matrix.format}: ($xx, $yy) drawn twice")
                        dark[yy * matrix.width + xx] = true
                    }
                }
            }
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) assertEquals(matrix[x, y], dark[y * matrix.width + x], "${matrix.format} ($x, $y)")
            }
        }
    }
}
