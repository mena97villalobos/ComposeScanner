package com.mena97villalobos.scanner

/**
 * Normalized position of a detected barcode within the camera preview.
 * Both values are in the range [0, 1] where (0, 0) is the top-left corner
 * and (1, 1) is the bottom-right corner of the camera preview area.
 */
data class BarcodeRect(
    val centerX: Float,
    val centerY: Float
)