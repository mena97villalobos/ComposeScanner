// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle

/**
 * Writes [matrix] as a standalone SVG document (the body of `toSvg`).
 *
 * - The viewBox, `width` and `height` are the module grid (quiet zone included) times
 *   [moduleSize], coerced to 1..[MAX_SVG_MODULE_SIZE]; the other parameters are coerced by
 *   [exportGeometry]. Every coordinate is an integer.
 * - `shape-rendering="crispEdges"` asks renderers not to anti-alias module edges.
 * - One background `<rect>`, left out when [BarcodeStyle.background] is fully transparent, then
 *   one `<path>` whose subpaths are the [mergeDarkModules] rectangles.
 * - Colours are written as sRGB `#RRGGBB`, plus `fill-opacity` when alpha is below 255.
 * - Nothing from [BarcodeMatrix.encodedContents] is written, and the output depends only on the
 *   arguments, so it is byte-for-byte deterministic on every platform.
 */
internal fun writeSvg(matrix: BarcodeMatrix, moduleSize: Int, style: BarcodeStyle, barHeight: Int?): String {
    val unit = moduleSize.coerceIn(1, MAX_SVG_MODULE_SIZE)
    val geometry = exportGeometry(matrix, style, barHeight)
    val width = geometry.widthModules * unit
    val height = geometry.heightModules * unit
    val rects = mergeDarkModules(matrix)
    val rowHeight = if (matrix.isLinear) geometry.symbolHeight else 1
    val originX = geometry.quietZone.left
    val originY = geometry.quietZone.top

    return buildString(160 + rects.count * 24) {
        append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(width)
        append("\" height=\"").append(height)
        append("\" viewBox=\"0 0 ").append(width).append(' ').append(height)
        append("\" shape-rendering=\"crispEdges\">\n")
        if (!style.background.isFullyTransparent()) {
            append("<rect width=\"").append(width).append("\" height=\"").append(height).append('"')
            appendPaint(style.background)
            append("/>\n")
        }
        append("<path")
        appendPaint(style.foreground)
        append(" d=\"")
        for (i in 0 until rects.count) {
            val w = rects.width(i) * unit
            val h = rects.height(i) * rowHeight * unit
            append('M').append((originX + rects.x(i)) * unit)
            append(' ').append((originY + rects.y(i) * rowHeight) * unit)
            append('h').append(w).append('v').append(h).append("h-").append(w).append('z')
        }
        append("\"/>\n</svg>\n")
    }
}

/** `true` when [this] colour draws nothing: alpha 0, including [Color.Unspecified]. */
internal fun Color.isFullyTransparent(): Boolean = alpha <= 0f

/** Appends ` fill="#RRGGBB"` and, for alpha below 255, ` fill-opacity="…"` for [color]. */
private fun StringBuilder.appendPaint(color: Color) {
    val argb = if (color.isFullyTransparent()) 0 else color.toArgb()
    append(" fill=\"").append(svgColor(argb)).append('"')
    val alpha = (argb ushr 24) and 0xFF
    if (alpha < 0xFF) append(" fill-opacity=\"").append(svgOpacity(alpha)).append('"')
}

/** `#RRGGBB` (upper-case hex) of an sRGB [argb] value; alpha is ignored. */
internal fun svgColor(argb: Int): String {
    val hex = "0123456789ABCDEF"
    return buildString(7) {
        append('#')
        for (shift in intArrayOf(20, 16, 12, 8, 4, 0)) append(hex[(argb ushr shift) and 0xF])
    }
}

/**
 * [alpha] (0..255) as an SVG opacity with at most three decimals, computed in integers so every
 * platform prints the same string: 128 → "0.502", 64 → "0.251", 0 → "0". Three decimals are
 * enough to keep all 256 alpha levels distinct (1/255 > 0.001).
 */
internal fun svgOpacity(alpha: Int): String {
    val a = alpha.coerceIn(0, 255)
    if (a == 255) return "1"
    val thousandths = (a * 1000 + 127) / 255
    if (thousandths == 0) return "0"
    return "0." + thousandths.toString().padStart(3, '0').trimEnd('0')
}
