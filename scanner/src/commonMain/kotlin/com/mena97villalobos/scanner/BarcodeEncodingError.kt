package com.mena97villalobos.scanner

/**
 * Why [encodeBarcode] produced no symbol.
 *
 * [message][BarcodeEncodingError.message] is a developer-facing English diagnostic. It **never
 * contains the encoded contents** (payloads may be Wi-Fi passwords, one-time-password secrets or
 * ticket tokens), so it is safe to log. It may name a single check digit. Log
 * [message][BarcodeEncodingError.message], not the error itself: the data-class `toString()` also
 * prints properties taken from the contents, such as [InvalidCharacter.codePoint]. Map the subtype
 * to your own localized UI instead of showing [message][BarcodeEncodingError.message] to users:
 *
 * ```kotlin
 * fun errorText(error: BarcodeEncodingError): String = when (error) {
 *     is BarcodeEncodingError.InvalidCheckDigit -> "Check digit should be ${error.expected}"
 *     is BarcodeEncodingError.InvalidLength -> "Wrong number of characters"
 *     is BarcodeEncodingError.InvalidCharacter -> "Character ${error.index + 1} can't be encoded"
 *     else -> "This value can't be shown as a ${error.format.name} code"
 * }
 * ```
 *
 * Subtypes may be added in minor releases, so keep an `else` branch in `when` expressions over
 * this type.
 */
sealed interface BarcodeEncodingError {

    /** The format that was requested. */
    val format: BarcodeFormat

    /** Developer diagnostic in English. Never contains the encoded contents. */
    val message: String

    /**
     * The contents (or bytes) were empty. Rejected for every format.
     *
     * @property format the format that was requested.
     */
    @ConsistentCopyVisibility
    data class EmptyContents internal constructor(override val format: BarcodeFormat) : BarcodeEncodingError {
        override val message: String
            get() = "Nothing to encode: the contents are empty, and $format needs at least one character or byte."
    }

    /**
     * The format cannot be generated. Today this is only [BarcodeFormat.UNKNOWN], which is
     * output-only. It is reported even when the contents are empty.
     *
     * @property format the format that was requested.
     */
    @ConsistentCopyVisibility
    data class UnsupportedFormat internal constructor(override val format: BarcodeFormat) : BarcodeEncodingError {
        override val message: String
            get() = "$format cannot be generated."
    }

    /**
     * A `ByteArray` was passed for a linear format. Only [BarcodeFormat.all2D] accept binary
     * content; pass a `String` for the linear formats.
     *
     * @property format the format that was requested.
     */
    @ConsistentCopyVisibility
    data class BinaryContentNotSupported internal constructor(override val format: BarcodeFormat) :
        BarcodeEncodingError {
        override val message: String
            get() = "$format is a linear format and cannot encode binary content; pass a String instead."
    }

    /**
     * The code point at UTF-16 [index] cannot be encoded.
     *
     * The character is outside the format's alphabet, outside the chosen
     * [BarcodeOptions.characterSet], structurally misplaced (a Codabar start/stop character inside
     * the data, a UPC-E number system other than 0 or 1, a character outside a forced Code 128
     * code set), or an unpaired surrogate.
     *
     * @property format the format that was requested.
     * @property index the UTF-16 index of the offending character in the contents.
     * @property codePoint the full Unicode code point at [index]; for an unpaired surrogate, the
     *   lone surrogate's code unit. It comes from the contents, so [message] leaves it out.
     */
    @ConsistentCopyVisibility
    data class InvalidCharacter internal constructor(
        override val format: BarcodeFormat,
        val index: Int,
        val codePoint: Int,
    ) : BarcodeEncodingError {
        override val message: String
            get() = "The character at index $index cannot be encoded in $format."
    }

    /**
     * The number of characters is not accepted: for example EAN-13 needs 12 or 13 digits, and ITF
     * and a forced Code 128 code set C need an even number of digits.
     *
     * @property format the format that was requested.
     * @property length the number of characters that was supplied.
     */
    @ConsistentCopyVisibility
    data class InvalidLength internal constructor(
        override val format: BarcodeFormat,
        val length: Int,
    ) : BarcodeEncodingError {
        override val message: String
            get() = "$format cannot encode $length characters${lengthHint(format)}."
    }

    /**
     * The supplied check digit is wrong (EAN-13, EAN-8, UPC-A, UPC-E). Leave the check digit out to
     * have it computed.
     *
     * @property format the format that was requested.
     * @property expected the check digit the data calls for.
     * @property actual the check digit that was supplied.
     */
    @ConsistentCopyVisibility
    data class InvalidCheckDigit internal constructor(
        override val format: BarcodeFormat,
        val expected: Char,
        val actual: Char,
    ) : BarcodeEncodingError {
        override val message: String
            get() = "Wrong $format check digit: expected '$expected', found '$actual'."
    }

    /**
     * An option for [format][BarcodeEncodingError.format] is out of range or contradictory. Only
     * the options of the requested format are validated.
     *
     * @property format the format that was requested.
     * @property option a dotted path to the option, such as `"qrCode.minVersion"`.
     * @property reason why the value is rejected, including the accepted range.
     */
    @ConsistentCopyVisibility
    data class InvalidOption internal constructor(
        override val format: BarcodeFormat,
        val option: String,
        val reason: String,
    ) : BarcodeEncodingError {
        override val message: String
            get() = "Invalid option $option for $format: $reason."
    }

    /**
     * The data does not fit the largest [format][BarcodeEncodingError.format] symbol that the
     * options allow (or exceeds the 80-character limit of the linear formats).
     *
     * @property format the format that was requested.
     */
    @ConsistentCopyVisibility
    data class ContentTooLong internal constructor(override val format: BarcodeFormat) : BarcodeEncodingError {
        override val message: String
            get() = "The data does not fit the largest $format symbol the options allow."
    }

    /**
     * An internal encoder defect, caught so the host app never crashes. Please report it.
     *
     * [message][BarcodeEncodingError.message] and [toString] name only the exception class, never
     * the exception's own message, which could quote the contents.
     *
     * @property format the format that was requested.
     * @property cause the exception the encoder threw.
     */
    @ConsistentCopyVisibility
    data class Unexpected internal constructor(
        override val format: BarcodeFormat,
        val cause: Throwable,
    ) : BarcodeEncodingError {
        override val message: String
            get() = "Internal error while encoding $format (${exceptionName(cause)}). " +
                "Please report it at https://github.com/mena97villalobos/ComposeScanner/issues."

        /** Names only the exception class, so logging this error cannot leak the contents. */
        override fun toString(): String = "Unexpected(format=$format, cause=${exceptionName(cause)})"
    }
}

/** The simple class name of [e], or a fixed word when the platform cannot name it. */
private fun exceptionName(e: Throwable): String = e::class.simpleName ?: "Exception"

/** The accepted character counts of the formats with fixed or parity-constrained lengths. */
private fun lengthHint(format: BarcodeFormat): String = when (format) {
    BarcodeFormat.EAN_13 -> " (EAN_13 takes 12 digits, or 13 with the check digit)"
    BarcodeFormat.EAN_8 -> " (EAN_8 takes 7 digits, or 8 with the check digit)"
    BarcodeFormat.UPC_A -> " (UPC_A takes 11 digits, or 12 with the check digit)"
    BarcodeFormat.UPC_E -> " (UPC_E takes 7 digits, or 8 with the check digit)"
    BarcodeFormat.ITF -> " (ITF needs an even number of digits)"
    BarcodeFormat.CODE_128 -> " (code set C needs an even number of digits)"
    else -> ""
}
