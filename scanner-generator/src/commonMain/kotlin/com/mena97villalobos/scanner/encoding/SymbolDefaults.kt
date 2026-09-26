// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.QuietZone

/**
 * The recommended quiet zone of [format] in modules (spec C.4): QR 4 on every side; Data Matrix
 * and Aztec 2 (above their ISO minima of 1 and 0, which helps on dark app backgrounds); PDF417 2
 * (its ISO minimum); EAN-13 11/7, EAN-8 7/7, UPC-A 9/9, UPC-E 9/7 and the other linear formats
 * 10/10, left/right only. [BarcodeFormat.UNKNOWN] cannot be generated and gets no quiet zone.
 */
internal fun recommendedQuietZone(format: BarcodeFormat): QuietZone = when (format) {
    BarcodeFormat.QR_CODE -> QuietZone(4, 4, 4, 4)
    BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417 -> QuietZone(2, 2, 2, 2)
    BarcodeFormat.EAN_13 -> QuietZone(11, 0, 7, 0)
    BarcodeFormat.EAN_8 -> QuietZone(7, 0, 7, 0)
    BarcodeFormat.UPC_A -> QuietZone(9, 0, 9, 0)
    BarcodeFormat.UPC_E -> QuietZone(9, 0, 7, 0)
    BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93,
    BarcodeFormat.CODABAR, BarcodeFormat.ITF,
    -> QuietZone(10, 0, 10, 0)
    BarcodeFormat.UNKNOWN -> QuietZone(0, 0, 0, 0)
}

/**
 * The nominal bar height of a linear [format] symbol that is [widthModules] wide, in modules, or 0
 * for the 2-D formats (spec C.4). EAN/UPC use their nominal symbol heights (69 for EAN-13, UPC-A
 * and UPC-E, 55 for EAN-8); the other linear formats use max(32, ceil(0.15 × width)), computed in
 * integers so every platform gets the same value.
 */
internal fun nominalBarHeight(format: BarcodeFormat, widthModules: Int): Int = when (format) {
    BarcodeFormat.EAN_13, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E -> 69
    BarcodeFormat.EAN_8 -> 55
    BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93,
    BarcodeFormat.CODABAR, BarcodeFormat.ITF,
    -> maxOf(32, (widthModules * 15 + 99) / 100)
    BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417,
    BarcodeFormat.UNKNOWN,
    -> 0
}

/**
 * Builds the [BarcodeMatrix] a format encoder returns, filling in [recommendedQuietZone].
 *
 * [modules] is row-major (`width * height` entries, `true` = dark) and is taken over without a
 * copy: the caller must not touch it afterwards. The 2-D encoders pass `encodedContents = null`;
 * the dispatcher fills in the text for `String` input.
 *
 * @throws IllegalArgumentException if [modules] does not hold `width * height` entries.
 */
internal fun barcodeMatrixOf(
    format: BarcodeFormat,
    width: Int,
    height: Int,
    modules: BooleanArray,
    encodedContents: String?,
): BarcodeMatrix = BarcodeMatrix(format, width, height, recommendedQuietZone(format), encodedContents, modules)

/** `true` for the nine linear formats ([BarcodeFormat.all1D]). */
internal val BarcodeFormat.isLinearFormat: Boolean
    get() = this in BarcodeFormat.all1D
