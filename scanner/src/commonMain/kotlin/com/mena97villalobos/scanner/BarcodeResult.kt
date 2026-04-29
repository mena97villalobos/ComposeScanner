package com.mena97villalobos.scanner

data class BarcodeResult(
    val rawValue: String,
    val format: BarcodeFormat,
    val bounds: BarcodeRect? = null
)