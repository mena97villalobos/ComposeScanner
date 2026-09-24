// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import androidx.compose.ui.graphics.Color
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Reader
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.oned.EAN13Reader
import com.google.zxing.qrcode.QRCodeReader
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.toSvg
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The SVG export end to end on the JVM: the document is well-formed XML (parsed with the JDK's
 * parser), and a minimal SVG rasteriser written here, independent of the library's layout code
 * (it only understands the `<rect>` and `M x y h w v h h -w z` subpaths the writer emits), turns
 * it into pixels that ZXing decodes back to the original text.
 */
class SvgZxingRoundTripTest {

    /** A parsed SVG: its size, background (null when absent) and dark rectangles, in user units. */
    private class ParsedSvg(val width: Int, val height: Int, val background: Int?, val foreground: Int, val rects: List<IntArray>)

    private fun parse(svg: String): ParsedSvg {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        }
        val root = factory.newDocumentBuilder().parse(ByteArrayInputStream(svg.toByteArray())).documentElement
        assertEquals("svg", root.localName)
        assertEquals("http://www.w3.org/2000/svg", root.namespaceURI)
        assertEquals("crispEdges", root.getAttribute("shape-rendering"))
        val width = root.getAttribute("width").toInt()
        val height = root.getAttribute("height").toInt()
        assertEquals("0 0 $width $height", root.getAttribute("viewBox"))
        val children = (0 until root.childNodes.length).map { root.childNodes.item(it) }.filterIsInstance<Element>()
        val rect = children.singleOrNull { it.localName == "rect" }
        val path = children.single { it.localName == "path" }
        assertEquals(children.size, if (rect == null) 1 else 2, "only a rect and a path")
        rect?.let {
            assertEquals(width.toString(), it.getAttribute("width"))
            assertEquals(height.toString(), it.getAttribute("height"))
        }
        val rects = Regex("M(\\d+) (\\d+)h(\\d+)v(\\d+)h-(\\d+)z").findAll(path.getAttribute("d")).map { m ->
            val (x, y, w, h, back) = m.destructured
            assertEquals(w, back)
            intArrayOf(x.toInt(), y.toInt(), w.toInt(), h.toInt())
        }.toList()
        // Nothing but those subpaths is in d.
        assertEquals(path.getAttribute("d"), rects.joinToString("") { (x, y, w, h) -> "M$x ${y}h${w}v${h}h-${w}z" })
        return ParsedSvg(width, height, rect?.let { paint(it) }, paint(path), rects)
    }

    /** The opaque ARGB of an element's `fill` (this test only uses opaque colours). */
    private fun paint(element: Element): Int {
        assertEquals("", element.getAttribute("fill-opacity"))
        return (0xFF000000.toInt()) or element.getAttribute("fill").removePrefix("#").toInt(16)
    }

    /** Rasterises at one pixel per user unit onto a white backdrop. */
    private fun rasterize(svg: ParsedSvg): IntArray {
        val pixels = IntArray(svg.width * svg.height) { svg.background ?: 0xFFFFFFFF.toInt() }
        for ((x, y, w, h) in svg.rects) {
            assertTrue(x >= 0 && y >= 0 && x + w <= svg.width && y + h <= svg.height, "subpath outside the viewBox")
            for (yy in y until y + h) for (xx in x until x + w) pixels[yy * svg.width + xx] = svg.foreground
        }
        return pixels
    }

    private fun decode(svg: String, reader: Reader, pure: Boolean): String {
        val parsed = parse(svg)
        val source = RGBLuminanceSource(parsed.width, parsed.height, rasterize(parsed))
        val hints = if (pure) mapOf(DecodeHintType.PURE_BARCODE to true) else mapOf(DecodeHintType.TRY_HARDER to true)
        return reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    }

    private fun decodeQr(matrix: BarcodeMatrix, moduleSize: Int, style: BarcodeStyle = BarcodeStyle.Default) =
        decode(matrix.toSvg(moduleSize, style), QRCodeReader(), pure = true)

    @Test
    fun qrSvgDecodesInZxing() {
        val qr = KnownSymbols.qrAbcdefH
        for (moduleSize in listOf(1, 3, 8)) {
            assertEquals(KnownSymbols.QR_ABCDEF_TEXT, decodeQr(qr, moduleSize), "moduleSize $moduleSize")
        }
        val branded = BarcodeStyle(foreground = Color(0xFF0B1F4B), background = Color(0xFFFFF4CC), quietZone = 2)
        assertEquals(KnownSymbols.QR_ABCDEF_TEXT, decodeQr(qr, 4, branded))
        // Also through the detector (no PURE_BARCODE) with the default quiet zone.
        assertEquals(KnownSymbols.QR_ABCDEF_TEXT, decode(qr.toSvg(moduleSize = 4), QRCodeReader(), pure = false))
    }

    @Test
    fun transparentBackgroundSvgDecodesOnAWhiteBackdrop() {
        val svg = KnownSymbols.qrAbcdefH.toSvg(moduleSize = 4, style = BarcodeStyle(background = Color.Transparent))
        assertTrue("<rect" !in svg)
        assertEquals(KnownSymbols.QR_ABCDEF_TEXT, decode(svg, QRCodeReader(), pure = true))
    }

    @Test
    fun ean13SvgDecodesInZxing() {
        for ((moduleSize, barHeight) in listOf(2 to null, 3 to 20, 1 to 69)) {
            val svg = KnownSymbols.ean13.toSvg(moduleSize = moduleSize, barHeight = barHeight)
            assertEquals(KnownSymbols.EAN_13_TEXT, decode(svg, EAN13Reader(), pure = false), "moduleSize $moduleSize")
        }
    }
}
