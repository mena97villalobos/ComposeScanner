package com.mena97villalobos.scanner

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.mena97villalobos.scanner.encoding.render.exportGeometry
import com.mena97villalobos.scanner.encoding.render.exportModulePixels
import com.mena97villalobos.scanner.encoding.render.writeSvg
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC

/**
 * Returns this symbol as an SVG document at one user unit per module, in [BarcodeStyle.Default].
 *
 * Same as `toSvg(moduleSize = 1)`; see the full overload. Swift sees both overloads, because
 * Objective-C export drops default arguments:
 * ```swift
 * let svg = matrix.toSvg()
 * ```
 *
 * @return a standalone SVG document.
 */
fun BarcodeMatrix.toSvg(): String = toSvg(moduleSize = 1)

/**
 * Returns this symbol as an SVG document.
 *
 * The document has a viewBox in module units scaled by [moduleSize] (the quiet zone included, so
 * every coordinate is an integer), `shape-rendering="crispEdges"`, one background `<rect>` (left
 * out when the background is fully transparent) and one `<path>` of merged horizontal runs of dark
 * modules (identical runs in consecutive rows are merged into one rectangle). Colours are written
 * as sRGB `#RRGGBB`, and a colour with alpha below 255 gets a `fill-opacity`. A linear symbol is
 * [barHeight] modules tall with a left and right quiet zone only. The output never contains
 * [BarcodeMatrix.encodedContents] and is deterministic: the same matrix and arguments always give
 * the same string, on every platform. Never throws; out-of-range arguments are coerced (an absurd
 * [BarcodeStyle.quietZone] is capped so that no side exceeds 16 384 modules).
 *
 * ```kotlin
 * val svg = matrix.toSvg(moduleSize = 4, style = BarcodeStyle(quietZone = 2))
 * ```
 *
 * @param moduleSize SVG user units per module, coerced to 1..1000.
 * @param style colours and quiet zone ([BarcodeStyle.scaling] does not apply to vector output).
 * @param barHeight bar height of a linear symbol, in modules (coerced to 1..16 384), or `null` for
 *   the format's nominal height. Ignored for 2-D formats.
 * @return a standalone SVG document.
 */
fun BarcodeMatrix.toSvg(
    moduleSize: Int = 1,
    style: BarcodeStyle = BarcodeStyle.Default,
    barHeight: Int? = null,
): String = writeSvg(this, moduleSize, style, barHeight)

/**
 * Rasterises this symbol into an [ImageBitmap] through the same [drawBarcode] primitive as
 * [BarcodeImage], so the pixels match the composable. For Kotlin callers only: it is hidden from
 * Objective-C and Swift, where [ImageBitmap] cannot be used (exporting it would put Compose UI and
 * Skiko types into the scannerKit header). Swift callers use [toPng] instead.
 *
 * ```kotlin
 * val bitmap = matrix.toImageBitmap(moduleSizePx = 6)
 * Image(bitmap, contentDescription = "Coupon")
 * ```
 *
 * The bitmap is exactly the symbol plus its quiet zone at a whole number of pixels per module
 * (ARGB 8888; a transparent [BarcodeStyle.background] leaves those pixels transparent). A linear
 * symbol is [barHeight] modules tall with a left and right quiet zone only.
 * [BarcodeStyle.scaling] makes no difference, because the size is an exact multiple of the module
 * grid.
 *
 * Never throws; out-of-range arguments are coerced (an absurd [BarcodeStyle.quietZone] is capped
 * so that no side exceeds 16 384 modules).
 *
 * @param moduleSizePx pixels per module, coerced to 1..64 and then reduced until each side of the
 *   bitmap is at most 16 384 px.
 * @param style colours and quiet zone.
 * @param barHeight bar height of a linear symbol, in modules (coerced to 1..16 384), or `null` for
 *   the format's nominal height. Ignored for 2-D formats.
 * @return a new bitmap containing the symbol and its quiet zone.
 */
@OptIn(ExperimentalObjCRefinement::class)
@HiddenFromObjC
fun BarcodeMatrix.toImageBitmap(
    moduleSizePx: Int = 8,
    style: BarcodeStyle = BarcodeStyle.Default,
    barHeight: Int? = null,
): ImageBitmap {
    val geometry = exportGeometry(this, style, barHeight)
    val module = exportModulePixels(geometry, moduleSizePx)
    val width = geometry.widthModules * module
    val height = geometry.heightModules * module
    // The capped quiet zone goes back into the style, so drawBarcode lays out the same grid.
    val drawStyle = if (geometry.uniformQuietZone == style.quietZone) style else style.copy(quietZone = geometry.uniformQuietZone)
    val bitmap = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(width.toFloat(), height.toFloat())) {
        // A new bitmap is not guaranteed to be zeroed on every platform; clear it so a transparent
        // background really is transparent.
        drawRect(Color.Transparent, blendMode = BlendMode.Clear)
        drawBarcode(this@toImageBitmap, drawStyle)
    }
    return bitmap
}
