package com.mena97villalobos.scanner

import androidx.compose.ui.graphics.toArgb
import com.mena97villalobos.scanner.encoding.png.encodePng
import com.mena97villalobos.scanner.encoding.raster.rasterize

/**
 * Returns this symbol as a PNG file at 8 pixels per module, in [BarcodeStyle.Default].
 *
 * Same as `toPng(moduleSizePx = 8)`; see the full overload. Swift sees both overloads, because
 * Objective-C export drops default arguments:
 * ```swift
 * let png = matrix.toPng()   // KotlinByteArray
 * ```
 *
 * @return the bytes of a PNG file.
 */
fun BarcodeMatrix.toPng(): ByteArray = toPng(moduleSizePx = 8)

/**
 * Returns this symbol as a PNG file.
 *
 * The image is a 1-bit indexed PNG (a `PLTE` chunk with two entries, plus `tRNS` when a colour has
 * alpha below 255) compressed with fixed-Huffman DEFLATE. It is produced by pure common code, so
 * the bytes are identical on every platform, and the output is deterministic. Never throws;
 * out-of-range arguments are coerced. The image is compressed row by row as it is produced, so
 * its uncompressed pixels (up to 33.5 MB at 16 384 × 16 384 px) are never held in memory.
 *
 * The layout is the one [toImageBitmap] draws with the same arguments: every module is
 * [moduleSizePx] × [moduleSizePx] pixels, the quiet zone surrounds the symbol, and a linear symbol
 * is [barHeight] modules tall with no top or bottom margin. So are the colours, written as sRGB:
 * light pixels are [BarcodeStyle.background], and dark pixels are [BarcodeStyle.foreground]
 * drawn over the background, as [drawBarcode] and [toSvg] show them. A translucent foreground
 * therefore comes out as the opaque blend on an opaque background; the image has transparent
 * pixels (`tRNS`) only when the background is not opaque.
 *
 * Prefer opaque colours: Apple's ImageIO decodes PNG colours with partial alpha (a translucent
 * background, or a translucent foreground on a transparent background) too dark.
 *
 * ```kotlin
 * val png: ByteArray = matrix.toPng(moduleSizePx = 10, style = BarcodeStyle(quietZone = 4))
 * ```
 *
 * @param moduleSizePx pixels per module, coerced to 1..64 and then reduced until each side of the
 *   image is at most 16 384 px.
 * @param style colours and quiet zone ([BarcodeStyle.scaling] does not apply: modules are always
 *   whole pixels). An absurd [BarcodeStyle.quietZone] is capped, uniformly, so that no side
 *   exceeds 16 384 modules.
 * @param barHeight bar height of a linear symbol, in modules (coerced to 1..16 384), or `null` for
 *   the format's nominal height. Ignored for 2-D formats.
 * @return the bytes of a PNG file.
 */
fun BarcodeMatrix.toPng(
    moduleSizePx: Int = 8,
    style: BarcodeStyle = BarcodeStyle.Default,
    barHeight: Int? = null,
): ByteArray = encodePng(
    raster = rasterize(this, moduleSizePx, style, barHeight),
    foregroundArgb = style.foreground.toArgb(),
    backgroundArgb = style.background.toArgb(),
)
