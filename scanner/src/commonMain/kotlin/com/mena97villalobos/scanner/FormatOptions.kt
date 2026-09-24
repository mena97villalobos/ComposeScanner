package com.mena97villalobos.scanner

import androidx.compose.runtime.Immutable
import kotlin.experimental.ExperimentalObjCName
import kotlin.native.ObjCName

/**
 * QR code options, read only for [BarcodeFormat.QR_CODE].
 *
 * The smallest version in
 * [minVersion][QrCodeOptions.minVersion]..[maxVersion][QrCodeOptions.maxVersion] that fits the data
 * is chosen, and the mask is always chosen by the ISO/IEC 18004 penalty rules. Values outside `1 ≤
 * minVersion ≤ maxVersion ≤ 40` are reported by [encodeBarcode] as
 * [BarcodeEncodingError.InvalidOption]; the constructor never throws.
 *
 * ```kotlin
 * // At least version 5, for a logo overlay that needs room and high error correction.
 * QrCodeOptions(errorCorrection = QrErrorCorrection.H, minVersion = 5)
 * ```
 *
 * @property errorCorrection the error-correction level.
 * @property minVersion the smallest version (size) to use, 1..40. Version V is 4V + 17 modules wide.
 * @property maxVersion the largest version to use, 1..40. Data that does not fit gives
 *   [BarcodeEncodingError.ContentTooLong].
 */
@Immutable
class QrCodeOptions(
    val errorCorrection: QrErrorCorrection = QrErrorCorrection.M,
    val minVersion: Int = 1,
    val maxVersion: Int = 40,
) {

    /**
     * Returns a copy with the given values replaced; every parameter defaults to this instance's
     * value.
     *
     * @param errorCorrection replaces [QrCodeOptions.errorCorrection].
     * @param minVersion replaces [QrCodeOptions.minVersion].
     * @param maxVersion replaces [QrCodeOptions.maxVersion].
     * @return a new [QrCodeOptions].
     */
    fun copy(
        errorCorrection: QrErrorCorrection = this.errorCorrection,
        minVersion: Int = this.minVersion,
        maxVersion: Int = this.maxVersion,
    ): QrCodeOptions = QrCodeOptions(errorCorrection, minVersion, maxVersion)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QrCodeOptions) return false
        return errorCorrection == other.errorCorrection &&
            minVersion == other.minVersion &&
            maxVersion == other.maxVersion
    }

    override fun hashCode(): Int {
        var result = errorCorrection.hashCode()
        result = 31 * result + minVersion
        result = 31 * result + maxVersion
        return result
    }

    override fun toString(): String =
        "QrCodeOptions(errorCorrection=$errorCorrection, minVersion=$minVersion, maxVersion=$maxVersion)"

    /** Holds [Default]. */
    companion object {
        /** Level M, versions 1..40. */
        val Default: QrCodeOptions = QrCodeOptions()
    }
}

/**
 * QR code error-correction level: the share of the symbol that can be damaged or covered and still
 * decode. Higher levels make the symbol larger for the same data.
 */
enum class QrErrorCorrection {
    /** About 7 % recovery. The most compact. */
    L,

    /** About 15 % recovery. The default. */
    M,

    /** About 25 % recovery. */
    Q,

    /** About 30 % recovery. Use it under a logo overlay. */
    H,
}

/**
 * Data Matrix (ECC 200) options, read only for [BarcodeFormat.DATA_MATRIX].
 *
 * @property shape which symbol shapes may be chosen.
 */
@Immutable
class DataMatrixOptions(val shape: DataMatrixShape = DataMatrixShape.SQUARE) {

    /**
     * Returns a copy with the given values replaced; every parameter defaults to this instance's
     * value.
     *
     * @param shape replaces [DataMatrixOptions.shape].
     * @return a new [DataMatrixOptions].
     */
    fun copy(shape: DataMatrixShape = this.shape): DataMatrixOptions = DataMatrixOptions(shape)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DataMatrixOptions) return false
        return shape == other.shape
    }

    override fun hashCode(): Int = shape.hashCode()

    override fun toString(): String = "DataMatrixOptions(shape=$shape)"

    /** Holds [Default]. */
    companion object {
        /** Square symbols. */
        val Default: DataMatrixOptions = DataMatrixOptions()
    }
}

/** The Data Matrix symbol shapes [encodeBarcode] may choose from. */
enum class DataMatrixShape {
    /** The 24 square sizes, 10×10 to 144×144. The default. */
    SQUARE,

    /** The 6 ISO/IEC 16022 rectangles, 8×18 to 16×48 (no DMRE extended rectangles). */
    RECTANGLE,

    /**
     * Either shape: the first size, in ISO/IEC 16022 table order, that holds the data as encoded for
     * this shape. Usually the smallest symbol of either shape, but for rare inputs one table
     * position larger than what [SQUARE] or [RECTANGLE] alone would give, because the compaction
     * look-ahead is run for both shapes at once (the same result as ZXing's `FORCE_NONE`).
     */
    ANY,
}

/**
 * Aztec options, read only for [BarcodeFormat.AZTEC].
 *
 * Invalid combinations (a percentage outside 5..95, [layers][AztecOptions.layers] outside the range
 * of [form][AztecOptions.form], or a non-zero [layers][AztecOptions.layers] with [AztecForm.AUTO])
 * are reported by [encodeBarcode] as [BarcodeEncodingError.InvalidOption]; the constructor never
 * throws.
 *
 * ```kotlin
 * AztecOptions(form = AztecForm.COMPACT)                 // compact only, smallest that fits
 * AztecOptions(form = AztecForm.FULL_RANGE, layers = 8)  // exactly 8 full-range layers
 * ```
 *
 * @property errorCorrectionPercent 5..95, with ZXing semantics: error-correction bits = data bits ×
 *   percent / 100 + 11. The default 33 gives about 25 % of the symbol, roughly ISO/IEC 24778's
 *   recommended "23 % + 3 codewords".
 * @property form which symbol forms may be chosen. [AztecForm.AUTO] picks the smallest compact or
 *   full-range symbol that fits.
 * @property layers 0 to use the smallest number of layers that fits. Otherwise 1..4 with
 *   [AztecForm.COMPACT] or 1..32 with [AztecForm.FULL_RANGE]. Non-zero with [AztecForm.AUTO] is
 *   invalid.
 */
@Immutable
class AztecOptions(
    val errorCorrectionPercent: Int = 33,
    val form: AztecForm = AztecForm.AUTO,
    val layers: Int = 0,
) {

    /**
     * Returns a copy with the given values replaced; every parameter defaults to this instance's
     * value.
     *
     * @param errorCorrectionPercent replaces [AztecOptions.errorCorrectionPercent].
     * @param form replaces [AztecOptions.form].
     * @param layers replaces [AztecOptions.layers].
     * @return a new [AztecOptions].
     */
    fun copy(
        errorCorrectionPercent: Int = this.errorCorrectionPercent,
        form: AztecForm = this.form,
        layers: Int = this.layers,
    ): AztecOptions = AztecOptions(errorCorrectionPercent, form, layers)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AztecOptions) return false
        return errorCorrectionPercent == other.errorCorrectionPercent &&
            form == other.form &&
            layers == other.layers
    }

    override fun hashCode(): Int {
        var result = errorCorrectionPercent
        result = 31 * result + form.hashCode()
        result = 31 * result + layers
        return result
    }

    override fun toString(): String =
        "AztecOptions(errorCorrectionPercent=$errorCorrectionPercent, form=$form, layers=$layers)"

    /** Holds [Default]. */
    companion object {
        /** 33 % error correction, automatic form and size. */
        val Default: AztecOptions = AztecOptions()
    }
}

/** The Aztec symbol forms [encodeBarcode] may choose from. */
enum class AztecForm {
    /**
     * The smallest compact or full-range symbol that fits. The default. Swift sees it as
     * `.automatic`, since Kotlin/Native would otherwise rename it `auto_` around the C keyword.
     */
    @OptIn(ExperimentalObjCName::class)
    @ObjCName(swiftName = "automatic")
    AUTO,

    /** Compact symbols only: 1..4 layers, 15×15 to 27×27 modules, at most 64 data words. */
    COMPACT,

    /** Full-range symbols only: 1..32 layers, 19×19 to 151×151 modules. */
    FULL_RANGE,
}

/**
 * PDF417 options, read only for [BarcodeFormat.PDF_417].
 *
 * Out-of-range values are reported by [encodeBarcode] as [BarcodeEncodingError.InvalidOption]; the
 * constructor never throws.
 *
 * ```kotlin
 * // A boarding-pass style symbol: level 5, 6 data columns, taller rows.
 * Pdf417Options(errorCorrectionLevel = 5, dataColumns = 6, rowHeight = 4)
 * ```
 *
 * @property errorCorrectionLevel 0..8 (2^(level+1) error-correction codewords), or `null` for the
 *   ISO/IEC 15438 recommended minimum by data codeword count n (including the length descriptor):
 *   n ≤ 40 → 2, n ≤ 160 → 3, n ≤ 320 → 4, otherwise 5. Automatic mode falls back to the highest
 *   level at or below that minimum that still fits 928 codewords. It is never lowered to fit a
 *   fixed [dataColumns][Pdf417Options.dataColumns]; pass a lower level explicitly for that.
 * @property dataColumns 1..30 data columns, or `null` to let the encoder pick an aspect ratio of
 *   about 3:1 over 3..90 rows. A value the data cannot fit at the chosen (or automatic)
 *   error-correction level gives [BarcodeEncodingError.ContentTooLong].
 * @property compact truncated (compact) PDF417: no right row indicator, and the stop pattern is a
 *   single module. Narrower, but not every reader supports it.
 * @property rowHeight the height of each row in modules, 3..10 (the ISO minimum is 3). Built into
 *   the matrix, so [BarcodeMatrix.height] is rows × rowHeight.
 */
@Immutable
class Pdf417Options(
    val errorCorrectionLevel: Int? = null,
    val dataColumns: Int? = null,
    val compact: Boolean = false,
    val rowHeight: Int = 3,
) {

    /**
     * Returns a copy with the given values replaced; every parameter defaults to this instance's
     * value.
     *
     * @param errorCorrectionLevel replaces [Pdf417Options.errorCorrectionLevel].
     * @param dataColumns replaces [Pdf417Options.dataColumns].
     * @param compact replaces [Pdf417Options.compact].
     * @param rowHeight replaces [Pdf417Options.rowHeight].
     * @return a new [Pdf417Options].
     */
    fun copy(
        errorCorrectionLevel: Int? = this.errorCorrectionLevel,
        dataColumns: Int? = this.dataColumns,
        compact: Boolean = this.compact,
        rowHeight: Int = this.rowHeight,
    ): Pdf417Options = Pdf417Options(errorCorrectionLevel, dataColumns, compact, rowHeight)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Pdf417Options) return false
        return errorCorrectionLevel == other.errorCorrectionLevel &&
            dataColumns == other.dataColumns &&
            compact == other.compact &&
            rowHeight == other.rowHeight
    }

    override fun hashCode(): Int {
        var result = errorCorrectionLevel ?: -1
        result = 31 * result + (dataColumns ?: -1)
        result = 31 * result + compact.hashCode()
        result = 31 * result + rowHeight
        return result
    }

    override fun toString(): String =
        "Pdf417Options(errorCorrectionLevel=$errorCorrectionLevel, dataColumns=$dataColumns, " +
            "compact=$compact, rowHeight=$rowHeight)"

    /** Holds [Default]. */
    companion object {
        /** Automatic error-correction level and columns, full (not compact) symbol, row height 3. */
        val Default: Pdf417Options = Pdf417Options()
    }
}

/**
 * Code 128 options, read only for [BarcodeFormat.CODE_128].
 *
 * @property codeSet [Code128CodeSet.AUTO] switches between code sets to keep the symbol short;
 *   [Code128CodeSet.A], [Code128CodeSet.B] or [Code128CodeSet.C] forces a single code set.
 */
@Immutable
class Code128Options(val codeSet: Code128CodeSet = Code128CodeSet.AUTO) {

    /**
     * Returns a copy with the given values replaced; every parameter defaults to this instance's
     * value.
     *
     * @param codeSet replaces [Code128Options.codeSet].
     * @return a new [Code128Options].
     */
    fun copy(codeSet: Code128CodeSet = this.codeSet): Code128Options = Code128Options(codeSet)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Code128Options) return false
        return codeSet == other.codeSet
    }

    override fun hashCode(): Int = codeSet.hashCode()

    override fun toString(): String = "Code128Options(codeSet=$codeSet)"

    /** Holds [Default]. */
    companion object {
        /** Automatic code-set switching. */
        val Default: Code128Options = Code128Options()
    }
}

/** A Code 128 code set. Characters outside a forced set give [BarcodeEncodingError.InvalidCharacter]. */
enum class Code128CodeSet {
    /**
     * Switch between A, B and C to keep the symbol short (ZXing's heuristic). The default. Swift
     * sees it as `.automatic`, since Kotlin/Native would otherwise rename it `auto_` around the C
     * keyword.
     */
    @OptIn(ExperimentalObjCName::class)
    @ObjCName(swiftName = "automatic")
    AUTO,

    /** ASCII 0..95: control characters, digits, upper case and punctuation. */
    A,

    /** ASCII 32..127: digits, upper and lower case and punctuation. */
    B,

    /** Digit pairs only; needs an even number of digits ([BarcodeEncodingError.InvalidLength] otherwise). */
    C,
}

/**
 * Code 39 options, read only for [BarcodeFormat.CODE_39].
 *
 * @property fullAscii encode any ASCII 0..127 character with the Full ASCII character pairs (for
 *   example `a` becomes `+A` and `$` becomes `/D`). The reader must be in Full ASCII mode to
 *   restore the text. When off, only `0-9 A-Z space - . $ / + %` are accepted.
 * @property checkDigit append the mod-43 check character. It is included in
 *   [BarcodeMatrix.encodedContents].
 */
@Immutable
class Code39Options(val fullAscii: Boolean = false, val checkDigit: Boolean = false) {

    /**
     * Returns a copy with the given values replaced; every parameter defaults to this instance's
     * value.
     *
     * @param fullAscii replaces [Code39Options.fullAscii].
     * @param checkDigit replaces [Code39Options.checkDigit].
     * @return a new [Code39Options].
     */
    fun copy(fullAscii: Boolean = this.fullAscii, checkDigit: Boolean = this.checkDigit): Code39Options =
        Code39Options(fullAscii, checkDigit)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Code39Options) return false
        return fullAscii == other.fullAscii && checkDigit == other.checkDigit
    }

    override fun hashCode(): Int = 31 * fullAscii.hashCode() + checkDigit.hashCode()

    override fun toString(): String = "Code39Options(fullAscii=$fullAscii, checkDigit=$checkDigit)"

    /** Holds [Default]. */
    companion object {
        /** The base character set, no check character. */
        val Default: Code39Options = Code39Options()
    }
}
