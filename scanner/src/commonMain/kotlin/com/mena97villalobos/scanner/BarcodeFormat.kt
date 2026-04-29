package com.mena97villalobos.scanner

enum class BarcodeFormat {
    // 1-D linear formats
    EAN_13, EAN_8, UPC_A, UPC_E,
    CODE_128, CODE_39, CODE_93,
    CODABAR, ITF,

    // 2-D formats
    PDF_417, QR_CODE, DATA_MATRIX, AZTEC,

    UNKNOWN;

    companion object {
        val all1D: List<BarcodeFormat> = listOf(
            EAN_13, EAN_8, UPC_A, UPC_E,
            CODE_128, CODE_39, CODE_93,
            CODABAR, ITF
        )
        val all2D: List<BarcodeFormat> = listOf(PDF_417, QR_CODE, DATA_MATRIX, AZTEC)
        val allFormats: List<BarcodeFormat> = all1D + all2D
    }
}
