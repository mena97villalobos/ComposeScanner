package com.mena97villalobos.composescanner

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Code128CodeSet

// Per-format data for the Generate tab: display names, valid samples and input hints. All demo
// strings are unlocalized English.

/**
 * Text with non-ASCII Latin and CJK characters plus an emoji (a supplementary-plane code point);
 * 2-D formats encode it as UTF-8 with an ECI.
 */
internal const val UNICODE_SAMPLE = "héllo 日本 😀"

/** The name the demo shows for this format, such as "QR Code" or "EAN-13". */
internal val BarcodeFormat.displayName: String
    get() = when (this) {
        BarcodeFormat.QR_CODE -> "QR Code"
        BarcodeFormat.DATA_MATRIX -> "Data Matrix"
        BarcodeFormat.AZTEC -> "Aztec"
        BarcodeFormat.PDF_417 -> "PDF417"
        BarcodeFormat.EAN_13 -> "EAN-13"
        BarcodeFormat.EAN_8 -> "EAN-8"
        BarcodeFormat.UPC_A -> "UPC-A"
        BarcodeFormat.UPC_E -> "UPC-E"
        BarcodeFormat.CODE_128 -> "Code 128"
        BarcodeFormat.CODE_39 -> "Code 39"
        BarcodeFormat.CODE_93 -> "Code 93"
        BarcodeFormat.CODABAR -> "Codabar"
        BarcodeFormat.ITF -> "ITF"
        BarcodeFormat.UNKNOWN -> "Unknown"
    }

/** `true` for the four 2-D formats, which take any text; the other formats are linear. */
internal val BarcodeFormat.is2D: Boolean
    get() = this in BarcodeFormat.all2D

/** `true` for the formats that accept only digits, which get a numeric keyboard. */
internal val BarcodeFormat.takesDigitsOnly: Boolean
    get() = when (this) {
        BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
        BarcodeFormat.ITF -> true
        else -> false
    }

/**
 * A valid sample for [format] with the default options. The EAN and UPC samples leave out the
 * check digit so the encoder computes it (EAN-13 `590123412345` becomes `5901234123457`).
 * [BarcodeFormat.UNKNOWN] cannot be generated and has no sample.
 */
internal fun demoSample(format: BarcodeFormat): String = when (format) {
    BarcodeFormat.QR_CODE -> "https://github.com/mena97villalobos/ComposeScanner"
    BarcodeFormat.DATA_MATRIX -> "ComposeScanner 2026"
    BarcodeFormat.AZTEC -> "Hello, Aztec!"
    BarcodeFormat.PDF_417 -> "PDF417 boarding pass sample 1234567890"
    BarcodeFormat.EAN_13 -> "590123412345"
    BarcodeFormat.EAN_8 -> "9638507"
    BarcodeFormat.UPC_A -> "03600029145"
    BarcodeFormat.UPC_E -> "0123456"
    BarcodeFormat.CODE_128 -> "ComposeScanner-128"
    BarcodeFormat.CODE_39 -> "CODE39"
    BarcodeFormat.CODE_93 -> "TEST93"
    BarcodeFormat.CODABAR -> "A40156B"
    BarcodeFormat.ITF -> "00012345678905"
    BarcodeFormat.UNKNOWN -> ""
}

/** `true` if [text] is one of the demo's own samples, including [UNICODE_SAMPLE]. */
internal fun isDemoSample(text: String): Boolean =
    text == UNICODE_SAMPLE || BarcodeFormat.allFormats.any { demoSample(it) == text }

/** What [format] accepts with [options], shown under the contents field while the input is valid. */
internal fun inputHint(format: BarcodeFormat, options: BarcodeOptions): String = when (format) {
    BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417 ->
        "Any text. Non-ASCII text is encoded as UTF-8 with an ECI."
    BarcodeFormat.EAN_13 -> "12 digits (the check digit is added), or 13"
    BarcodeFormat.EAN_8 -> "7 digits (the check digit is added), or 8"
    BarcodeFormat.UPC_A -> "11 digits (the check digit is added), or 12"
    BarcodeFormat.UPC_E -> "0 or 1, then 6 digits; the check digit is optional"
    BarcodeFormat.CODE_128 -> when (options.code128.codeSet) {
        Code128CodeSet.AUTO -> "ASCII, up to 80 characters"
        Code128CodeSet.A -> "Uppercase letters, digits, symbols and control characters"
        Code128CodeSet.B -> "Printable ASCII"
        Code128CodeSet.C -> "An even number of digits"
    }
    BarcodeFormat.CODE_39 ->
        if (options.code39.fullAscii) {
            "Any ASCII. Lowercase letters and most symbols take two symbol characters."
        } else {
            "0–9, A–Z, space and - . \$ / + %"
        }
    BarcodeFormat.CODE_93 -> "ASCII, up to 80 characters"
    BarcodeFormat.CODABAR -> "0–9 and - \$ : / . +, with optional A–D at both ends"
    BarcodeFormat.ITF -> "An even number of digits"
    BarcodeFormat.UNKNOWN -> ""
}
