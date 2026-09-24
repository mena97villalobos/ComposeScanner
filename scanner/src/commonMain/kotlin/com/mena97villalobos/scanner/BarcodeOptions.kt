package com.mena97villalobos.scanner

import androidx.compose.runtime.Immutable

/**
 * Settings for [encodeBarcode] and [BarcodeImage], for every format at once.
 *
 * Each format reads only [characterSet][BarcodeOptions.characterSet],
 * [emitEci][BarcodeOptions.emitEci] and its own sub-options (for example [BarcodeFormat.QR_CODE]
 * reads [qrCode][BarcodeOptions.qrCode]); the linear formats ignore
 * [characterSet][BarcodeOptions.characterSet] and [emitEci][BarcodeOptions.emitEci]. The
 * constructor never throws: an out-of-range value is reported by [encodeBarcode] as
 * [BarcodeEncodingError.InvalidOption], and only when the requested format reads it.
 *
 * ```kotlin
 * val options = BarcodeOptions(
 *     qrCode = QrCodeOptions(errorCorrection = QrErrorCorrection.H),   // room for a logo overlay
 *     code39 = Code39Options(fullAscii = true),
 * )
 * BarcodeImage("https://example.com", BarcodeFormat.QR_CODE, "Example link", options = options)
 * ```
 *
 * Instances are immutable; use [copy][BarcodeOptions.copy] to derive a variant. Equal instances are
 * interchangeable (`BarcodeImage` does not re-encode when it receives an equal, newly allocated
 * instance).
 *
 * @property characterSet how text becomes bytes in the 2-D formats. Ignored by the linear formats
 *   and by `ByteArray` input.
 * @property emitEci write an ECI designator (26 for UTF-8, 3 for ISO-8859-1) when the encoded bytes
 *   contain a value above 0x7F. Pure ASCII never carries an ECI. Turn this off only for legacy
 *   readers that reject ECI; they may then misread non-ASCII text.
 * @property qrCode options for [BarcodeFormat.QR_CODE].
 * @property dataMatrix options for [BarcodeFormat.DATA_MATRIX].
 * @property aztec options for [BarcodeFormat.AZTEC].
 * @property pdf417 options for [BarcodeFormat.PDF_417].
 * @property code128 options for [BarcodeFormat.CODE_128].
 * @property code39 options for [BarcodeFormat.CODE_39].
 */
@Immutable
class BarcodeOptions(
    val characterSet: BarcodeCharacterSet = BarcodeCharacterSet.UTF_8,
    val emitEci: Boolean = true,
    val qrCode: QrCodeOptions = QrCodeOptions.Default,
    val dataMatrix: DataMatrixOptions = DataMatrixOptions.Default,
    val aztec: AztecOptions = AztecOptions.Default,
    val pdf417: Pdf417Options = Pdf417Options.Default,
    val code128: Code128Options = Code128Options.Default,
    val code39: Code39Options = Code39Options.Default,
) {

    /**
     * Returns a copy with the given values replaced; every parameter defaults to this instance's
     * value.
     *
     * @param characterSet replaces [BarcodeOptions.characterSet].
     * @param emitEci replaces [BarcodeOptions.emitEci].
     * @param qrCode replaces [BarcodeOptions.qrCode].
     * @param dataMatrix replaces [BarcodeOptions.dataMatrix].
     * @param aztec replaces [BarcodeOptions.aztec].
     * @param pdf417 replaces [BarcodeOptions.pdf417].
     * @param code128 replaces [BarcodeOptions.code128].
     * @param code39 replaces [BarcodeOptions.code39].
     * @return a new [BarcodeOptions].
     */
    fun copy(
        characterSet: BarcodeCharacterSet = this.characterSet,
        emitEci: Boolean = this.emitEci,
        qrCode: QrCodeOptions = this.qrCode,
        dataMatrix: DataMatrixOptions = this.dataMatrix,
        aztec: AztecOptions = this.aztec,
        pdf417: Pdf417Options = this.pdf417,
        code128: Code128Options = this.code128,
        code39: Code39Options = this.code39,
    ): BarcodeOptions = BarcodeOptions(characterSet, emitEci, qrCode, dataMatrix, aztec, pdf417, code128, code39)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BarcodeOptions) return false
        return characterSet == other.characterSet &&
            emitEci == other.emitEci &&
            qrCode == other.qrCode &&
            dataMatrix == other.dataMatrix &&
            aztec == other.aztec &&
            pdf417 == other.pdf417 &&
            code128 == other.code128 &&
            code39 == other.code39
    }

    override fun hashCode(): Int {
        var result = characterSet.hashCode()
        result = 31 * result + emitEci.hashCode()
        result = 31 * result + qrCode.hashCode()
        result = 31 * result + dataMatrix.hashCode()
        result = 31 * result + aztec.hashCode()
        result = 31 * result + pdf417.hashCode()
        result = 31 * result + code128.hashCode()
        result = 31 * result + code39.hashCode()
        return result
    }

    override fun toString(): String =
        "BarcodeOptions(characterSet=$characterSet, emitEci=$emitEci, qrCode=$qrCode, " +
            "dataMatrix=$dataMatrix, aztec=$aztec, pdf417=$pdf417, code128=$code128, code39=$code39)"

    /** Holds [Default]. */
    companion object {
        /** UTF-8 with ECI, and every format's default options. */
        val Default: BarcodeOptions = BarcodeOptions()
    }
}

/** How [encodeBarcode] turns text into bytes for the 2-D formats. */
enum class BarcodeCharacterSet {
    /** UTF-8, the default. Any well-formed text can be encoded. */
    UTF_8,

    /**
     * ISO-8859-1 (Latin-1). A code point above U+00FF gives
     * [BarcodeEncodingError.InvalidCharacter]. Use it for readers that expect Latin-1 bytes.
     */
    ISO_8859_1,
}
