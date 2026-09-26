// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.raster

import com.mena97villalobos.scanner.BarcodeMatrix

/**
 * Whether pixel ([x], [y]) of [matrix] laid out with [geometry] is dark, computed straight from
 * the matrix (no packed rows): the reference the rasteriser and the decoded PNGs are compared with.
 * Pixels in the quiet zone are light; a linear symbol repeats its single row over the bar height.
 */
internal fun referenceDark(matrix: BarcodeMatrix, geometry: RasterGeometry, x: Int, y: Int): Boolean {
    val moduleX = x / geometry.moduleSizePx - geometry.quietLeft
    val moduleY = y / geometry.moduleSizePx - geometry.quietTop
    if (moduleX !in 0 until matrix.width || moduleY !in 0 until geometry.symbolRows) return false
    return matrix[moduleX, if (matrix.isLinear) 0 else moduleY]
}
