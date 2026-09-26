package com.mena97villalobos.scanner

import androidx.compose.runtime.Immutable

/**
 * An immutable grid of modules produced by [encodeBarcode]; `true` means a dark module.
 *
 * The origin is the top-left module and x grows to the right. No quiet zone is included: the
 * recommended light margin is in [quietZone][BarcodeMatrix.quietZone] and is added by the renderers
 * ([BarcodeImage], [toSvg], [toPng]).
 *
 * Linear formats have a [height][BarcodeMatrix.height] of 1 and are stretched vertically by
 * renderers. PDF417 rows are already repeated [Pdf417Options.rowHeight] times, so every cell of
 * every format is square.
 *
 * ```kotlin
 * val matrix = encodeBarcode("hello", BarcodeFormat.QR_CODE).getOrNull() ?: return
 * for (y in 0 until matrix.height) {
 *     println((0 until matrix.width).joinToString("") { x -> if (matrix[x, y]) "██" else "  " })
 * }
 * ```
 *
 * Two matrices are equal when they have the same format, size, quiet zone, encoded contents and
 * modules. Comparing two different matrices is O(1) in the common case because the hash code is
 * precomputed. [toString][BarcodeMatrix.toString] never includes the contents.
 *
 * @property format the symbology of this symbol.
 * @property width width in modules.
 * @property height height in modules; 1 for linear formats.
 * @property quietZone the recommended minimum light margin on each side, in modules.
 * @property encodedContents what the symbol carries, for human-readable text: the contents with a
 *   computed EAN/UPC check digit appended, UPC-E as 8 digits, Codabar start/stop characters
 *   included and normalised to A–D, and the Code 39 mod-43 check character included when it was
 *   requested. `null` when the symbol was encoded from a `ByteArray`.
 */
@Immutable
class BarcodeMatrix internal constructor(
    val format: BarcodeFormat,
    val width: Int,
    val height: Int,
    val quietZone: QuietZone,
    val encodedContents: String?,
    /** Row-major, `width * height` entries. Owned by this instance and never mutated. */
    private val modules: BooleanArray,
) {
    init {
        require(width > 0 && height > 0 && modules.size == width * height) {
            "A ${width}x$height matrix needs ${width * height} modules, got ${modules.size}"
        }
    }

    /** `true` for the nine linear formats ([BarcodeFormat.all1D]), whose [height] is 1. */
    val isLinear: Boolean
        get() = format in BarcodeFormat.all1D

    private val hash: Int = run {
        var h = format.hashCode()
        h = 31 * h + width
        h = 31 * h + height
        h = 31 * h + quietZone.hashCode()
        h = 31 * h + (encodedContents?.hashCode() ?: 0)
        31 * h + modules.contentHashCode()
    }

    /**
     * Returns `true` if the module at column [x], row [y] is dark. Swift: `matrix.get(x:y:)`.
     *
     * @param x column, `0 until width`.
     * @param y row, `0 until height`.
     * @return whether the module is dark.
     * @throws IndexOutOfBoundsException if the coordinates are outside the matrix, which is a
     *   programming error.
     */
    operator fun get(x: Int, y: Int): Boolean {
        if (x !in 0..<width || y !in 0..<height) {
            throw IndexOutOfBoundsException("($x, $y) is outside the ${width}x$height matrix")
        }
        return modules[y * width + x]
    }

    /** Returns a matrix with the same modules and [encodedContents] replaced; shares the module array. */
    internal fun withEncodedContents(encodedContents: String?): BarcodeMatrix =
        if (encodedContents == this.encodedContents) {
            this
        } else {
            BarcodeMatrix(format, width, height, quietZone, encodedContents, modules)
        }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BarcodeMatrix) return false
        return format == other.format &&
            width == other.width &&
            height == other.height &&
            hash == other.hash &&
            quietZone == other.quietZone &&
            encodedContents == other.encodedContents &&
            modules.contentEquals(other.modules)
    }

    override fun hashCode(): Int = hash

    /** For example `BarcodeMatrix(QR_CODE, 25x25)`. Never includes the contents. */
    override fun toString(): String = "BarcodeMatrix($format, ${width}x$height)"
}

/**
 * Quiet-zone (light margin) widths in modules, as recommended for a [BarcodeMatrix].
 *
 * QR codes use 4 modules on every side; Data Matrix, Aztec and PDF417 use 2; the linear formats use
 * only [left][QuietZone.left] and [right][QuietZone.right] (for example 11 and 7 for EAN-13, 10 and
 * 10 for Code 128).
 *
 * @property left margin before the first column, in modules.
 * @property top margin above the first row, in modules.
 * @property right margin after the last column, in modules.
 * @property bottom margin below the last row, in modules.
 */
@ConsistentCopyVisibility
data class QuietZone internal constructor(val left: Int, val top: Int, val right: Int, val bottom: Int)
