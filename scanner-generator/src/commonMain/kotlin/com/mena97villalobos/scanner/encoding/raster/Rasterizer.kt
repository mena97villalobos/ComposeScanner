// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.raster

import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encoding.nominalBarHeight
import com.mena97villalobos.scanner.encoding.render.MAX_EXPORT_MODULE_PX
import com.mena97villalobos.scanner.encoding.render.MAX_EXPORT_SIDE
import com.mena97villalobos.scanner.encoding.render.exportGeometry
import com.mena97villalobos.scanner.encoding.render.exportModulePixels

/** Largest width or height of a raster export, in pixels (spec C.4); the same limit as every export. */
internal const val MAX_RASTER_SIDE_PX: Int = MAX_EXPORT_SIDE

/** Largest module size of a raster export, in pixels, before the [MAX_RASTER_SIDE_PX] reduction. */
internal const val MAX_MODULE_SIZE_PX: Int = MAX_EXPORT_MODULE_PX

/**
 * The pixel layout of a rasterised symbol after every argument has been coerced: whole-pixel
 * modules of [moduleSizePx], a light margin of [quietLeft]/[quietTop]/[quietRight]/[quietBottom]
 * modules, and [symbolColumns] × [symbolRows] modules of symbol. For a linear symbol
 * [symbolRows] is the bar height and the top and bottom margins are 0.
 *
 * @property moduleSizePx pixels per module, 1..[MAX_MODULE_SIZE_PX].
 * @property quietLeft light modules left of the symbol.
 * @property quietTop light modules above the symbol.
 * @property quietRight light modules right of the symbol.
 * @property quietBottom light modules below the symbol.
 * @property symbolColumns the matrix width.
 * @property symbolRows the matrix height (2-D) or the bar height (linear), in modules.
 */
internal data class RasterGeometry(
    val moduleSizePx: Int,
    val quietLeft: Int,
    val quietTop: Int,
    val quietRight: Int,
    val quietBottom: Int,
    val symbolColumns: Int,
    val symbolRows: Int,
) {
    /** Image width in modules, margins included. */
    val widthModules: Int get() = quietLeft + symbolColumns + quietRight

    /** Image height in modules, margins included. */
    val heightModules: Int get() = quietTop + symbolRows + quietBottom

    /** Image width in pixels. */
    val widthPx: Int get() = widthModules * moduleSizePx

    /** Image height in pixels. */
    val heightPx: Int get() = heightModules * moduleSizePx
}

/**
 * Coerces the raster-export arguments of [matrix] into a [RasterGeometry], with the same rules as
 * `toImageBitmap` and `toSvg`:
 * - a linear symbol is [barHeight] modules tall, or [nominalBarHeight] when it is `null`, coerced
 *   to 1..[MAX_RASTER_SIDE_PX], with no top or bottom margin ([barHeight] is ignored for 2-D);
 * - the quiet zone is [quietZone] on every side (left and right only for a linear symbol), or
 *   [BarcodeMatrix.quietZone] when it is `null`. The override counts as 0 when negative and is
 *   capped at ([MAX_RASTER_SIDE_PX] − the longer side of the matrix) / 2, so it stays uniform
 *   and no side exceeds [MAX_RASTER_SIDE_PX] modules; only an absurd quiet zone (thousands of
 *   modules) is affected;
 * - [moduleSizePx] is coerced to 1..[MAX_MODULE_SIZE_PX] and then reduced until each side is at
 *   most [MAX_RASTER_SIDE_PX] pixels.
 *
 * Only a matrix that is itself (with its recommended quiet zone) wider or taller than the limit,
 * which no encoder produces, gives a larger image, at 1 px per module.
 */
internal fun rasterGeometry(
    matrix: BarcodeMatrix,
    moduleSizePx: Int,
    quietZone: Int?,
    barHeight: Int?,
): RasterGeometry {
    // Single source of truth: toSvg and toImageBitmap coerce through the same two functions, so a
    // PNG, an ImageBitmap and an SVG of one symbol always share their geometry.
    val export = exportGeometry(matrix, BarcodeStyle.Default.copy(quietZone = quietZone), barHeight)
    val zone = export.quietZone
    return RasterGeometry(
        moduleSizePx = exportModulePixels(export, moduleSizePx),
        quietLeft = zone.left,
        quietTop = zone.top,
        quietRight = zone.right,
        quietBottom = zone.bottom,
        symbolColumns = matrix.width,
        symbolRows = export.symbolHeight,
    )
}

/**
 * A rasterised symbol: 1 bit per pixel, packed 8 pixels per byte with the leftmost pixel in the
 * most significant bit and a set bit for a dark pixel, as PNG stores 1-bit rows. Padding bits at
 * the end of a row are 0.
 *
 * Only the distinct rows are stored (one per module row, plus a light quiet-zone row), because
 * every module row repeats [RasterGeometry.moduleSizePx] times and a linear symbol has a single
 * row. The memory is the matrix height times the packed row: about 45 KB for a QR code with a
 * quiet zone that fills 16 384 px, and 1.2 MB for the largest PDF417 at 18 px per module
 * (10 494 × 16 272 px), against 21 MB for that image unpacked.
 */
internal class Raster internal constructor(
    /** The layout this raster was built with. */
    val geometry: RasterGeometry,
    /** The packed pixel row of each module row (a single row for a linear symbol). */
    private val moduleRows: Array<ByteArray>,
    private val isLinear: Boolean,
) {
    /** Width in pixels. */
    val width: Int = geometry.widthPx

    /** Height in pixels. */
    val height: Int = geometry.heightPx

    /** Bytes per packed row: `ceil(width / 8)`. */
    val rowBytes: Int = (width + 7) ushr 3

    private val quietRow = ByteArray(rowBytes)

    private fun rowAt(y: Int): ByteArray {
        if (y !in 0..<height) throw IndexOutOfBoundsException("row $y is outside the ${width}x$height raster")
        if (isLinear) return moduleRows[0]
        val moduleRow = y / geometry.moduleSizePx - geometry.quietTop
        return if (moduleRow in moduleRows.indices) moduleRows[moduleRow] else quietRow
    }

    /**
     * Returns `true` if the pixel at column [x], row [y] is dark.
     *
     * @throws IndexOutOfBoundsException if the coordinates are outside the raster.
     */
    operator fun get(x: Int, y: Int): Boolean {
        if (x !in 0..<width) throw IndexOutOfBoundsException("column $x is outside the ${width}x$height raster")
        return (rowAt(y)[x ushr 3].toInt() shr (7 - (x and 7))) and 1 == 1
    }

    /**
     * Copies bytes [startByte] until [endByte] of the packed row [y] (by default all [rowBytes]
     * of them) into [destination] at [offset].
     */
    fun copyRowInto(y: Int, destination: ByteArray, offset: Int, startByte: Int = 0, endByte: Int = rowBytes) {
        rowAt(y).copyInto(destination, offset, startByte, endByte)
    }

    /** A copy of the packed bytes of row [y]. */
    fun packedRow(y: Int): ByteArray = rowAt(y).copyOf()
}

/**
 * Rasterises [matrix] into whole-pixel modules with the geometry of [rasterGeometry]: the pixel
 * layout the PNG export writes and that `toImageBitmap` draws for an integral module size.
 * Colours and [BarcodeStyle.scaling] do not matter here; only [BarcodeStyle.quietZone] is read.
 */
internal fun rasterize(
    matrix: BarcodeMatrix,
    moduleSizePx: Int,
    style: BarcodeStyle,
    barHeight: Int?,
): Raster {
    val geometry = rasterGeometry(matrix, moduleSizePx, style.quietZone, barHeight)
    val rowBytes = (geometry.widthPx + 7) ushr 3
    val module = geometry.moduleSizePx
    val rowCount = if (matrix.isLinear) 1 else matrix.height
    val rows = Array(rowCount) { y ->
        val row = ByteArray(rowBytes)
        var x = 0
        while (x < matrix.width) {
            if (!matrix[x, y]) {
                x++
                continue
            }
            val runStart = x
            while (x < matrix.width && matrix[x, y]) x++
            fillBits(row, (geometry.quietLeft + runStart) * module, (geometry.quietLeft + x) * module)
        }
        row
    }
    return Raster(geometry, rows, matrix.isLinear)
}

/** Sets bits [start] until [end] of the MSB-first packed [row]: partial edge bytes, then whole bytes. */
internal fun fillBits(row: ByteArray, start: Int, end: Int) {
    var bit = start
    while (bit < end && bit and 7 != 0) {
        row[bit ushr 3] = (row[bit ushr 3].toInt() or (0x80 ushr (bit and 7))).toByte()
        bit++
    }
    while (bit + 8 <= end) {
        row[bit ushr 3] = 0xFF.toByte()
        bit += 8
    }
    while (bit < end) {
        row[bit ushr 3] = (row[bit ushr 3].toInt() or (0x80 ushr (bit and 7))).toByte()
        bit++
    }
}
