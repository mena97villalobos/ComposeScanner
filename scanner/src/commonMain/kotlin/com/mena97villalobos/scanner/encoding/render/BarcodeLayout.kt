// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeScaling
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encoding.nominalBarHeight
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/*
 * Pure layout maths for drawBarcode: where every module edge of a symbol lands in pixels, and how
 * big a BarcodeImage or barcode painter wants to be. No Compose drawing here, so all of it is
 * testable on the JVM host as well as on iOS.
 */

/**
 * The quiet zone [matrix] is drawn with under [style]: [BarcodeStyle.quietZone] (a negative value
 * counts as 0) on every side, or on the left and right only for a linear symbol; without an
 * override, [BarcodeMatrix.quietZone]. Linear symbols never get a top or bottom quiet zone, because
 * their bars are stretched to the full height.
 */
internal fun effectiveQuietZone(matrix: BarcodeMatrix, style: BarcodeStyle): QuietZone {
    val uniform = style.quietZone?.coerceAtLeast(0)
    val zone = matrix.quietZone
    return when {
        matrix.isLinear -> QuietZone(uniform ?: zone.left, 0, uniform ?: zone.right, 0)
        uniform != null -> QuietZone(uniform, uniform, uniform, uniform)
        else -> zone
    }
}

/**
 * Where a symbol lands in a draw area, in absolute pixels.
 *
 * Module (x, y) of the matrix covers `[columnEdges[x], columnEdges[x + 1])` by
 * `[rowEdges[y], rowEdges[y + 1])`. A linear symbol's rows split the full height of the area. The
 * background rectangle is the symbol plus its quiet zone: the whole (snapped) area under
 * [BarcodeScaling.FILL]; under [BarcodeScaling.WHOLE_PIXELS], pixels of the draw area outside it
 * (the margin left by centring) are left untouched.
 *
 * @property modulePixels the whole number of pixels per module when [BarcodeScaling.WHOLE_PIXELS]
 *   applied, or 0 when the edges come from [BarcodeScaling.FILL] (requested, or the fallback below
 *   one pixel per module).
 */
internal class BarcodeLayout(
    val backgroundLeft: Float,
    val backgroundTop: Float,
    val backgroundRight: Float,
    val backgroundBottom: Float,
    val columnEdges: FloatArray,
    val rowEdges: FloatArray,
    val modulePixels: Int,
) {
    /** `true` when there is nothing to draw (an empty, negative or non-finite area). */
    val isEmpty: Boolean
        get() = columnEdges.isEmpty()

    internal companion object {
        /** The layout of a degenerate draw area. */
        val Empty: BarcodeLayout = BarcodeLayout(0f, 0f, 0f, 0f, FloatArray(0), FloatArray(0), 0)
    }
}

/** [computeBarcodeLayout] for [matrix] drawn with [style]. */
internal fun computeBarcodeLayout(
    matrix: BarcodeMatrix,
    style: BarcodeStyle,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
): BarcodeLayout = computeBarcodeLayout(
    matrixWidth = matrix.width,
    matrixHeight = matrix.height,
    linear = matrix.isLinear,
    quietZone = effectiveQuietZone(matrix, style),
    scaling = style.scaling,
    left = left,
    top = top,
    width = width,
    height = height,
)

/**
 * Lays out a [matrixWidth] × [matrixHeight] symbol with [quietZone] in the area at ([left], [top])
 * of [width] × [height] pixels.
 *
 * - [BarcodeScaling.WHOLE_PIXELS]: every module is the same whole number of pixels, the largest
 *   that fits the pixel-aligned part of the area, and the symbol is centred on whole pixels. Below
 *   one pixel per module it falls back to FILL.
 * - [BarcodeScaling.FILL]: the symbol and its quiet zone fill the area exactly, as the public
 *   KDoc of FILL promises: the horizontal and vertical scales are independent, so a 2-D symbol in
 *   a non-square area gets non-square modules. Every edge is snapped to the nearest pixel, so
 *   modules differ by at most 1 px along each axis.
 * - A [linear] symbol is stretched to the full height of the area and only [QuietZone.left] and
 *   [QuietZone.right] apply.
 *
 * All maths is in `Double` so a huge quiet zone (up to `Int.MAX_VALUE`) cannot overflow; it only
 * shrinks the symbol.
 */
internal fun computeBarcodeLayout(
    matrixWidth: Int,
    matrixHeight: Int,
    linear: Boolean,
    quietZone: QuietZone,
    scaling: BarcodeScaling,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
): BarcodeLayout {
    if (matrixWidth <= 0 || matrixHeight <= 0) return BarcodeLayout.Empty
    if (!left.isFinite() || !top.isFinite() || !width.isFinite() || !height.isFinite()) return BarcodeLayout.Empty
    if (width <= 0f || height <= 0f) return BarcodeLayout.Empty
    val zone = QuietZone(
        left = quietZone.left.coerceAtLeast(0),
        top = if (linear) 0 else quietZone.top.coerceAtLeast(0),
        right = quietZone.right.coerceAtLeast(0),
        bottom = if (linear) 0 else quietZone.bottom.coerceAtLeast(0),
    )
    val geometry = ModuleGeometry(matrixWidth, matrixHeight, linear, zone)
    if (scaling == BarcodeScaling.WHOLE_PIXELS) {
        wholePixelLayout(geometry, left.toDouble(), top.toDouble(), width.toDouble(), height.toDouble())
            ?.let { return it }
    }
    return fillLayout(geometry, left.toDouble(), top.toDouble(), width.toDouble(), height.toDouble())
}

/** Module counts of a symbol with its quiet zone; the totals are `Double` so they cannot overflow. */
private class ModuleGeometry(val width: Int, val height: Int, val linear: Boolean, val zone: QuietZone) {
    val totalWidth: Double = zone.left.toDouble() + width + zone.right
    val totalHeight: Double = zone.top.toDouble() + height + zone.bottom
}

/** Rounds to the nearest pixel, halves up, identically on every platform. */
internal fun snapToPixel(value: Double): Float = floor(value + 0.5).toFloat()

/** The WHOLE_PIXELS layout, or `null` when fewer than one pixel per module is available. */
private fun wholePixelLayout(g: ModuleGeometry, left: Double, top: Double, width: Double, height: Double): BarcodeLayout? {
    // Only the pixel-aligned part of the area is used, so every edge lands on a whole pixel even
    // when topLeft is fractional.
    val areaLeft = ceil(left)
    val areaTop = ceil(top)
    val areaWidth = floor(left + width) - areaLeft
    val areaHeight = floor(top + height) - areaTop
    if (areaWidth < 1.0 || areaHeight < 1.0) return null
    val module = if (g.linear) {
        floor(areaWidth / g.totalWidth)
    } else {
        floor(min(areaWidth / g.totalWidth, areaHeight / g.totalHeight))
    }
    if (module < 1.0) return null

    val symbolLeft = areaLeft + floor((areaWidth - module * g.totalWidth) / 2)
    val columnEdges = FloatArray(g.width + 1) { i -> (symbolLeft + (g.zone.left.toDouble() + i) * module).toFloat() }
    val symbolTop: Double
    val symbolBottom: Double
    val rowEdges: FloatArray
    if (g.linear) {
        symbolTop = areaTop
        symbolBottom = areaTop + areaHeight
        rowEdges = FloatArray(g.height + 1) { j -> snapToPixel(areaTop + j * areaHeight / g.height) }
    } else {
        symbolTop = areaTop + floor((areaHeight - module * g.totalHeight) / 2)
        symbolBottom = symbolTop + module * g.totalHeight
        rowEdges = FloatArray(g.height + 1) { j -> (symbolTop + (g.zone.top.toDouble() + j) * module).toFloat() }
    }
    return BarcodeLayout(
        backgroundLeft = symbolLeft.toFloat(),
        backgroundTop = symbolTop.toFloat(),
        backgroundRight = (symbolLeft + module * g.totalWidth).toFloat(),
        backgroundBottom = symbolBottom.toFloat(),
        columnEdges = columnEdges,
        rowEdges = rowEdges,
        modulePixels = module.toInt(),
    )
}

/**
 * The FILL layout: the symbol and its quiet zone stretched over the whole area, with independent
 * horizontal and vertical fractional module sizes and every edge snapped to the nearest pixel. A
 * linear symbol has no top or bottom quiet zone, so its rows split the full height.
 */
private fun fillLayout(g: ModuleGeometry, left: Double, top: Double, width: Double, height: Double): BarcodeLayout {
    val scaleX = width / g.totalWidth
    val scaleY = height / g.totalHeight
    val columnEdges = FloatArray(g.width + 1) { i -> snapToPixel(left + (g.zone.left.toDouble() + i) * scaleX) }
    val rowEdges = FloatArray(g.height + 1) { j -> snapToPixel(top + (g.zone.top.toDouble() + j) * scaleY) }
    return BarcodeLayout(
        backgroundLeft = snapToPixel(left),
        backgroundTop = snapToPixel(top),
        backgroundRight = snapToPixel(left + width),
        backgroundBottom = snapToPixel(top + height),
        columnEdges = columnEdges,
        rowEdges = rowEdges,
        modulePixels = 0,
    )
}

/**
 * Width of [matrix] drawn with [style], quiet zone included, in modules. `Long`, because a style
 * quiet zone can be as large as `Int.MAX_VALUE` on both sides.
 */
internal fun intrinsicWidthModules(matrix: BarcodeMatrix, style: BarcodeStyle): Long {
    val zone = effectiveQuietZone(matrix, style)
    return zone.left.toLong() + matrix.width + zone.right
}

/**
 * Height of [matrix] drawn with [style] at its intrinsic size, in modules: the quiet zone plus the
 * matrix for a 2-D symbol, the format's nominal bar height for a linear one.
 */
internal fun intrinsicHeightModules(matrix: BarcodeMatrix, style: BarcodeStyle): Long {
    if (matrix.isLinear) return nominalBarHeight(matrix.format, matrix.width).coerceAtLeast(1).toLong()
    val zone = effectiveQuietZone(matrix, style)
    return zone.top.toLong() + matrix.height + zone.bottom
}

/**
 * Largest intrinsic side, in pixels, that a barcode composable or painter reports. Any two sides up
 * to this value fit in one Compose `Constraints` (15 bits each), so an absurd style quiet zone can
 * never make layout throw.
 */
internal const val MAX_INTRINSIC_PX: Int = 32_766

/** Largest intrinsic size [measureBarcodeSize] accepts before shrinking (2^47 px); larger inputs are capped. */
private const val MAX_INTRINSIC_INPUT: Long = 1L shl 47

/**
 * Whole pixels per module for an intrinsic module size of [modulePx] pixels: rounded, at least 1,
 * and at most [MAX_INTRINSIC_PX]. Rounding per module (not per symbol) means that a symbol shown at
 * its intrinsic size gets exactly this many pixels per module under WHOLE_PIXELS, with no leftover.
 */
internal fun intrinsicModulePixels(modulePx: Float): Int {
    if (modulePx.isNaN() || modulePx <= 0.5f) return 1
    if (modulePx >= MAX_INTRINSIC_PX) return MAX_INTRINSIC_PX
    return floor(modulePx + 0.5f).toInt().coerceIn(1, MAX_INTRINSIC_PX)
}

/**
 * The intrinsic size of a barcode painter, in pixels: [widthModules] × [heightModules] at exactly
 * [modulePx] per module (a negative or NaN module size counts as 0). An absurd size (a huge module
 * size or style quiet zone) is shrunk, keeping the aspect ratio, so that the longer side is at most
 * [MAX_INTRINSIC_PX] and any layout can use it.
 */
internal fun painterIntrinsicSize(widthModules: Long, heightModules: Long, modulePx: Double): Size {
    val longest = max(widthModules, heightModules).coerceAtLeast(1L).toDouble()
    val module = if (modulePx.isNaN() || modulePx <= 0.0) 0.0 else min(modulePx, MAX_INTRINSIC_PX / longest)
    return Size((widthModules * module).toFloat(), (heightModules * module).toFloat())
}

/**
 * The size a barcode composable takes: its intrinsic [intrinsicWidth] × [intrinsicHeight] pixels
 * when the constraints allow, and finally coerced into the min..max constraints on each axis, so a
 * size set by the modifier always wins. When the intrinsic size exceeds [maxWidth], [maxHeight] or
 * [MAX_INTRINSIC_PX]:
 * - a 2-D symbol shrinks uniformly, keeping its aspect ratio, like an `Image`;
 * - a [linear] symbol, whose bars stretch to any height, shrinks each axis on its own, so a height
 *   limit (say `Modifier.height(96.dp)`) never narrows it and costs no pixels per module.
 */
internal fun measureBarcodeSize(
    intrinsicWidth: Long,
    intrinsicHeight: Long,
    minWidth: Int,
    maxWidth: Int,
    minHeight: Int,
    maxHeight: Int,
    linear: Boolean = false,
): IntSize {
    val boundWidth = min(maxWidth, MAX_INTRINSIC_PX).coerceAtLeast(0).toLong()
    val boundHeight = min(maxHeight, MAX_INTRINSIC_PX).coerceAtLeast(0).toLong()
    // Capped at 2^47 so the cross products below (at most 2^47 × 2^15) cannot overflow.
    var width = intrinsicWidth.coerceIn(1L, MAX_INTRINSIC_INPUT)
    var height = intrinsicHeight.coerceIn(1L, MAX_INTRINSIC_INPUT)
    if (linear) {
        width = min(width, boundWidth)
        height = min(height, boundHeight)
    } else if (width > boundWidth || height > boundHeight) {
        // Exact integer shrink: the limiting axis gets exactly its bound, the other is floored.
        if (width * boundHeight >= height * boundWidth) {
            height = height * boundWidth / width
            width = boundWidth
        } else {
            width = width * boundHeight / height
            height = boundHeight
        }
        // A very thin symbol keeps at least one pixel on its short side, unless an axis has no room.
        if (boundWidth > 0 && boundHeight > 0) {
            width = width.coerceAtLeast(1L)
            height = height.coerceAtLeast(1L)
        }
    }
    return IntSize(width.toInt().coerceIn(minWidth, maxWidth), height.toInt().coerceIn(minHeight, maxHeight))
}
