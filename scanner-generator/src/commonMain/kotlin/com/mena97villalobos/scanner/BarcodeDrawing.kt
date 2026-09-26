package com.mena97villalobos.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.mena97villalobos.scanner.encoding.render.BarcodeLayout
import com.mena97villalobos.scanner.encoding.render.MAX_INTRINSIC_PX
import com.mena97villalobos.scanner.encoding.render.ModuleRects
import com.mena97villalobos.scanner.encoding.render.computeBarcodeLayout
import com.mena97villalobos.scanner.encoding.render.intrinsicHeightModules
import com.mena97villalobos.scanner.encoding.render.intrinsicModulePixels
import com.mena97villalobos.scanner.encoding.render.intrinsicWidthModules
import com.mena97villalobos.scanner.encoding.render.isFullyTransparent
import com.mena97villalobos.scanner.encoding.render.mergeDarkModules
import com.mena97villalobos.scanner.encoding.render.painterIntrinsicSize
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC

/**
 * Draws [matrix] into [size] at [topLeft], including the quiet zone, in [style].
 *
 * This is the single rendering primitive behind [BarcodeImage], [rememberBarcodePainter] and
 * [toImageBitmap], so all of them produce the same pixels. It draws in absolute coordinates and
 * never reads the layout direction, so it is never mirrored in a right-to-left layout.
 *
 * How the symbol is placed in the area depends on [BarcodeStyle.scaling]:
 * - [BarcodeScaling.WHOLE_PIXELS] (the default): every module is the same whole number of pixels,
 *   the largest that fits, and the symbol is centred on whole pixels. The background colour covers
 *   the symbol and its quiet zone; the margin left over by centring is not drawn, as with an
 *   `Image`. With less than one pixel per module it falls back to [BarcodeScaling.FILL].
 * - [BarcodeScaling.FILL]: the symbol and its quiet zone fill the area exactly, with every module
 *   edge snapped to the pixel grid, so module sizes differ by at most one pixel along each axis.
 *   The horizontal and vertical scales are independent, so a 2-D symbol in a non-square area has
 *   non-square modules; give it a square area (for example `Modifier.aspectRatio(1f)`) to avoid
 *   that.
 *
 * Linear symbols are stretched to the full height of [size] and only get a left and right quiet
 * zone.
 *
 * For Kotlin callers only. It is hidden from Objective-C and Swift, where its Compose receiver and
 * `Offset`/`Size` value classes cannot be used, and exporting it would put Compose UI and Skiko
 * types into the scannerKit header.
 *
 * ```kotlin
 * Canvas(Modifier.size(200.dp)) {
 *     drawBarcode(matrix, BarcodeStyle(quietZone = 2))
 * }
 * ```
 *
 * @param matrix the symbol to draw.
 * @param style colours, quiet zone and pixel scaling.
 * @param topLeft where the symbol's quiet zone starts, in pixels (with
 *   [BarcodeScaling.WHOLE_PIXELS], the top-left corner of the area the symbol is centred in).
 * @param size the area the symbol and its quiet zone fill, in pixels. Defaults to the rest of the
 *   draw scope. Nothing is drawn when it is empty.
 */
@OptIn(ExperimentalObjCRefinement::class)
@HiddenFromObjC
fun DrawScope.drawBarcode(
    matrix: BarcodeMatrix,
    style: BarcodeStyle = BarcodeStyle.Default,
    topLeft: Offset = Offset.Zero,
    size: Size = Size(this.size.width - topLeft.x, this.size.height - topLeft.y),
) {
    val layout = computeBarcodeLayout(matrix, style, topLeft.x, topLeft.y, size.width, size.height)
    if (layout.isEmpty) return
    drawBarcodeLayout(layout, barcodePath(layout, mergeDarkModules(matrix)), style)
}

/**
 * Returns a [Painter] that draws [matrix] with [drawBarcode], for `Image`, `Icon` or
 * `Modifier.paint`.
 *
 * Its intrinsic size is the total module count, quiet zone included, times [moduleSize]. With
 * [Dp.Unspecified] a 2-D symbol uses 4.dp per module and a linear symbol 2.dp per module, with the
 * format's nominal bar height; like [BarcodeImage], that default is rounded to whole pixels (at
 * least one per module), so the symbol drawn at its default intrinsic size is pixel-exact. An
 * absurd size (a huge [moduleSize] or [BarcodeStyle.quietZone]) is shrunk, keeping the aspect
 * ratio, to at most 32 766 px a side.
 *
 * ```kotlin
 * Image(rememberBarcodePainter(matrix), contentDescription = "Coupon", Modifier.fillMaxWidth())
 * ```
 *
 * @param matrix the symbol to draw.
 * @param style colours, quiet zone and pixel scaling.
 * @param moduleSize the size of one module in the intrinsic size, or [Dp.Unspecified] for the
 *   default.
 * @return a painter remembered on ([matrix], [style], [moduleSize]) and the current density.
 */
@Composable
fun rememberBarcodePainter(
    matrix: BarcodeMatrix,
    style: BarcodeStyle = BarcodeStyle.Default,
    moduleSize: Dp = Dp.Unspecified,
): Painter {
    val density = LocalDensity.current
    return remember(matrix, style, moduleSize, density) {
        BarcodePainter(matrix, style, barcodeIntrinsicSize(matrix, style, moduleSize, density))
    }
}

/**
 * The [Painter] returned by [rememberBarcodePainter]. Draws like [drawBarcode] into the painter's
 * destination size, and keeps the path of the last size it drew at, so an unchanged size never
 * rebuilds it. Painters are only drawn on the UI thread, so the one-entry cache needs no locking.
 */
internal class BarcodePainter(
    private val matrix: BarcodeMatrix,
    private val style: BarcodeStyle,
    override val intrinsicSize: Size,
) : Painter() {
    private val rects: ModuleRects = mergeDarkModules(matrix)
    private var cachedSize: Size = Size.Unspecified
    private var cachedLayout: BarcodeLayout = BarcodeLayout.Empty
    private var cachedPath: Path? = null

    override fun DrawScope.onDraw() {
        if (size != cachedSize) {
            cachedSize = size
            cachedLayout = computeBarcodeLayout(matrix, style, 0f, 0f, size.width, size.height)
            cachedPath = if (cachedLayout.isEmpty) null else barcodePath(cachedLayout, rects)
        }
        val path = cachedPath ?: return
        drawBarcodeLayout(cachedLayout, path, style)
    }
}

/** The default module size of the intrinsic size: 2.dp for a linear symbol, 4.dp for a 2-D one. */
internal fun defaultModuleSize(matrix: BarcodeMatrix): Dp = if (matrix.isLinear) 2.dp else 4.dp

/**
 * Pixel size of [matrix] plus its quiet zone at exactly [moduleSize] per module, or at
 * [defaultModuleSize] rounded to whole pixels by [intrinsicModulePixels] (as [BarcodeImage]
 * measures) when unspecified. A linear symbol is its nominal bar height tall. A style quiet zone
 * overrides the matrix's, on the left and right only for linear formats; negatives count as 0.
 * Shrunk by [painterIntrinsicSize], keeping the aspect ratio, to at most [MAX_INTRINSIC_PX] a side,
 * so an absurd quiet zone cannot break layout.
 */
internal fun barcodeIntrinsicSize(matrix: BarcodeMatrix, style: BarcodeStyle, moduleSize: Dp, density: Density): Size {
    val modulePx = with(density) {
        if (moduleSize.isSpecified) moduleSize.toPx().toDouble() else intrinsicModulePixels(defaultModuleSize(matrix).toPx()).toDouble()
    }
    return painterIntrinsicSize(intrinsicWidthModules(matrix, style), intrinsicHeightModules(matrix, style), modulePx)
}

/**
 * One [Path] of every dark-module rectangle of [rects], placed by [layout]. Rectangles that snap
 * to zero width or height (FILL below one pixel per module) are left out.
 */
internal fun barcodePath(layout: BarcodeLayout, rects: ModuleRects): Path {
    val path = Path()
    if (layout.isEmpty) return path
    val columns = layout.columnEdges
    val rows = layout.rowEdges
    for (i in 0 until rects.count) {
        val left = columns[rects.x(i)]
        val right = columns[rects.x(i) + rects.width(i)]
        val top = rows[rects.y(i)]
        val bottom = rows[rects.y(i) + rects.height(i)]
        if (right > left && bottom > top) path.addRect(Rect(left, top, right, bottom))
    }
    return path
}

/**
 * Draws a laid-out symbol: the background over the symbol and its quiet zone (skipped when fully
 * transparent), then [path] in the foreground colour. Shared by [drawBarcode], [BarcodePainter] and
 * [BarcodeImage], which is what makes their pixels identical.
 */
internal fun DrawScope.drawBarcodeLayout(layout: BarcodeLayout, path: Path, style: BarcodeStyle) {
    if (layout.isEmpty) return
    if (!style.background.isFullyTransparent()) {
        drawRect(
            color = style.background,
            topLeft = Offset(layout.backgroundLeft, layout.backgroundTop),
            size = Size(layout.backgroundRight - layout.backgroundLeft, layout.backgroundBottom - layout.backgroundTop),
        )
    }
    if (!style.foreground.isFullyTransparent()) drawPath(path, style.foreground)
}
