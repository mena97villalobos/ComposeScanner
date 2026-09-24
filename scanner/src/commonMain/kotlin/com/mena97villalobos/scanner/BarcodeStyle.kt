package com.mena97villalobos.scanner

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * How a [BarcodeMatrix] becomes pixels in [BarcodeImage], [drawBarcode], [rememberBarcodePainter]
 * and the exporters ([toSvg], [toImageBitmap], [toPng]).
 *
 * The defaults are the scan-safe choice: black on white, the format's recommended quiet zone and
 * whole-pixel modules. Colours are never taken from the theme, because dark mode would invert the
 * symbol and many readers reject inverted symbols. Keep a dark
 * [foreground][BarcodeStyle.foreground] on a light [background][BarcodeStyle.background].
 *
 * ```kotlin
 * val style = BarcodeStyle(foreground = Color(0xFF1B1B1F), quietZone = 2)
 * BarcodeImage(ticket.token, BarcodeFormat.AZTEC, "Ticket", style = style)
 * ```
 *
 * The constructor never throws; a negative [quietZone][BarcodeStyle.quietZone] is treated as 0 when
 * drawing.
 *
 * From Swift, start from `BarcodeStyle.companion.Default` and change it with `doCopy(...)`.
 * [foreground][BarcodeStyle.foreground] and [background][BarcodeStyle.background] are Compose
 * `Color` values, which Swift sees as their packed `UInt64` form: an sRGB colour is its 32-bit ARGB
 * value shifted left by 32 bits.
 * ```swift
 * let style = BarcodeStyle.companion.Default.doCopy(
 *     foreground: UInt64(0xFF1B1B1F) << 32, background: UInt64(0xFFFFFFFF) << 32,
 *     quietZone: KotlinInt(int: 2), scaling: .wholePixels)
 * ```
 *
 * @property foreground colour of the dark modules.
 * @property background colour of the light modules and the quiet zone. Transparent is allowed only
 *   when the symbol is shown on a light backdrop.
 * @property quietZone a uniform quiet zone in modules (applied to the left and right only for
 *   linear formats), or `null` to use [BarcodeMatrix.quietZone]. Negative values are treated as 0.
 * @property scaling how modules are mapped to device pixels.
 */
@Immutable
class BarcodeStyle(
    val foreground: Color = Color.Black,
    val background: Color = Color.White,
    val quietZone: Int? = null,
    val scaling: BarcodeScaling = BarcodeScaling.WHOLE_PIXELS,
) {

    /**
     * Returns a copy with the given values replaced; every parameter defaults to this instance's
     * value.
     *
     * @param foreground replaces [BarcodeStyle.foreground].
     * @param background replaces [BarcodeStyle.background].
     * @param quietZone replaces [BarcodeStyle.quietZone].
     * @param scaling replaces [BarcodeStyle.scaling].
     * @return a new [BarcodeStyle].
     */
    fun copy(
        foreground: Color = this.foreground,
        background: Color = this.background,
        quietZone: Int? = this.quietZone,
        scaling: BarcodeScaling = this.scaling,
    ): BarcodeStyle = BarcodeStyle(foreground, background, quietZone, scaling)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BarcodeStyle) return false
        return foreground == other.foreground &&
            background == other.background &&
            quietZone == other.quietZone &&
            scaling == other.scaling
    }

    override fun hashCode(): Int {
        var result = foreground.hashCode()
        result = 31 * result + background.hashCode()
        result = 31 * result + (quietZone ?: -1)
        result = 31 * result + scaling.hashCode()
        return result
    }

    override fun toString(): String =
        "BarcodeStyle(foreground=$foreground, background=$background, quietZone=$quietZone, scaling=$scaling)"

    /** Holds [Default]. */
    companion object {
        /** Black on white, the format's recommended quiet zone, [BarcodeScaling.WHOLE_PIXELS]. */
        val Default: BarcodeStyle = BarcodeStyle()
    }
}

/** How [drawBarcode] maps modules to device pixels. */
enum class BarcodeScaling {
    /**
     * Every module is the same whole number of device pixels and the symbol is centred in the
     * available space. Keeps the width ratios of linear formats exact. The margin left over by the
     * centring is not painted, so the caller's background shows there. Falls back to [FILL] when
     * there is less than one pixel per module. The default.
     */
    WHOLE_PIXELS,

    /**
     * Fills the available space exactly. Module edges are snapped to the pixel grid, so module
     * widths vary by at most one pixel. The two axes are scaled independently, so a 2-D symbol in a
     * non-square area gets non-square modules; give 2-D symbols a square area (for example
     * `Modifier.aspectRatio(1f)`) when using it.
     */
    FILL,
}
