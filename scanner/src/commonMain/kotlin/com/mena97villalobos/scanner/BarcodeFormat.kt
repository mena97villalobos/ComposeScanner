package com.mena97villalobos.scanner

/**
 * Barcode symbologies supported by the scanner.
 *
 * Use the [companion object][BarcodeFormat.Companion] helpers to obtain commonly needed subsets
 * instead of listing formats individually:
 * ```kotlin
 * BarcodeScanner(formats = BarcodeFormat.all2D) { result -> … }
 * ```
 *
 * [UNKNOWN] is returned when the underlying platform reports a format not mapped by the library.
 * It should not be passed to [BarcodeScanner] as a filter.
 */
enum class BarcodeFormat {
    // 1-D linear formats
    EAN_13, EAN_8, UPC_A, UPC_E,
    CODE_128, CODE_39, CODE_93,
    CODABAR, ITF,

    // 2-D formats
    PDF_417, QR_CODE, DATA_MATRIX, AZTEC,

    /** Returned for platform-reported formats not yet mapped to a named entry. */
    UNKNOWN;

    companion object {
        /** All supported 1-D (linear) barcode formats. */
        val all1D: List<BarcodeFormat> = listOf(
            EAN_13, EAN_8, UPC_A, UPC_E,
            CODE_128, CODE_39, CODE_93,
            CODABAR, ITF
        )

        /** All supported 2-D barcode formats (QR, Data Matrix, Aztec, PDF-417). */
        val all2D: List<BarcodeFormat> = listOf(PDF_417, QR_CODE, DATA_MATRIX, AZTEC)

        /** Every format recognized by the library — the default used by [BarcodeScanner]. */
        val allFormats: List<BarcodeFormat> = all1D + all2D
    }
}
