// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encoding.nominalBarHeight
import kotlin.math.max
import kotlin.math.min

/** Largest side of an exported image, in pixels, and of any export, in modules (spec C.4). */
internal const val MAX_EXPORT_SIDE: Int = 16_384

/** Pixels per module of a raster export are coerced into 1..this (spec C.4). */
internal const val MAX_EXPORT_MODULE_PX: Int = 64

/** SVG user units per module are coerced into 1..this (spec C.4). */
internal const val MAX_SVG_MODULE_SIZE: Int = 1_000

/**
 * The module grid of an exported symbol (toSvg, toImageBitmap), after coercion.
 *
 * @property quietZone the quiet zone, in modules; linear symbols have none at the top or bottom.
 * @property uniformQuietZone the coerced [BarcodeStyle.quietZone], or `null` when the style has
 *   none and [BarcodeMatrix.quietZone] applies. Rasterising exporters pass it back to drawBarcode.
 * @property symbolHeight rows of the symbol itself: the matrix height for a 2-D symbol, the bar
 *   height for a linear one.
 * @property widthModules total width, quiet zone included.
 * @property heightModules total height, quiet zone included.
 */
internal class ExportGeometry(
    val quietZone: QuietZone,
    val uniformQuietZone: Int?,
    val symbolHeight: Int,
    val widthModules: Int,
    val heightModules: Int,
)

/**
 * Coerces the export parameters of [matrix] so that every side is at most [MAX_EXPORT_SIDE]
 * modules, which keeps every coordinate within `Int` and lets a raster export always fit at one
 * pixel per module:
 * - a linear symbol's bar height is [barHeight], or its nominal height when `null`, coerced to
 *   1..[MAX_EXPORT_SIDE] ([barHeight] is ignored for 2-D symbols);
 * - a [BarcodeStyle.quietZone] override is treated as 0 when negative and is capped at
 *   (MAX_EXPORT_SIDE − the longer symbol side) / 2 modules. Only an absurd quiet zone (thousands of
 *   modules) is affected; the recommended ones never are.
 *
 * A matrix wider than [MAX_EXPORT_SIDE] (no encoder produces one) is exported as is.
 */
internal fun exportGeometry(matrix: BarcodeMatrix, style: BarcodeStyle, barHeight: Int?): ExportGeometry {
    val linear = matrix.isLinear
    val symbolHeight = if (linear) {
        (barHeight ?: nominalBarHeight(matrix.format, matrix.width)).coerceIn(1, MAX_EXPORT_SIDE)
    } else {
        matrix.height
    }
    val longestSide = if (linear) matrix.width else max(matrix.width, matrix.height)
    val uniform = style.quietZone?.let { it.coerceAtLeast(0).coerceAtMost(((MAX_EXPORT_SIDE - longestSide) / 2).coerceAtLeast(0)) }
    val zone = effectiveQuietZone(matrix, if (uniform == style.quietZone) style else style.copy(quietZone = uniform))
    return ExportGeometry(
        quietZone = zone,
        uniformQuietZone = uniform,
        symbolHeight = symbolHeight,
        widthModules = zone.left + matrix.width + zone.right,
        heightModules = zone.top + symbolHeight + zone.bottom,
    )
}

/**
 * Pixels per module of a raster export of [geometry]: [requested] coerced to
 * 1..[MAX_EXPORT_MODULE_PX], then reduced until each side is at most [MAX_EXPORT_SIDE] pixels
 * (never below 1).
 */
internal fun exportModulePixels(geometry: ExportGeometry, requested: Int): Int {
    val module = requested.coerceIn(1, MAX_EXPORT_MODULE_PX)
    return min(module, min(MAX_EXPORT_SIDE / geometry.widthModules, MAX_EXPORT_SIDE / geometry.heightModules))
        .coerceAtLeast(1)
}
