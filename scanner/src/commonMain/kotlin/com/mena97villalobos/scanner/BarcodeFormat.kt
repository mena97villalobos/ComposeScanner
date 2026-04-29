package com.mena97villalobos.scanner

enum class BarcodeFormat {
    EAN_13, EAN_8, UPC_A, UPC_E,
    CODE_128, CODE_39, CODE_93,
    CODABAR, ITF, PDF_417,
    UNKNOWN;

    companion object {
        val all1D: List<BarcodeFormat> = listOf(
            EAN_13, EAN_8, UPC_A, UPC_E,
            CODE_128, CODE_39, CODE_93,
            CODABAR, ITF, PDF_417
        )
    }
}
