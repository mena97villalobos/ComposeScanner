package com.mena97villalobos.scanner

/**
 * Normalized position of a detected barcode centre within the camera preview.
 *
 * Both axes are in the range `[0, 1]` where `(0, 0)` is the top-left corner and `(1, 1)` is
 * the bottom-right corner of the camera preview area. This coordinate space is platform-
 * independent: the Android and iOS implementations both normalize to this range before
 * returning a [BarcodeResult].
 *
 * @property centerX Horizontal centre of the detected barcode, `0` = left edge, `1` = right edge.
 * @property centerY Vertical centre of the detected barcode, `0` = top edge, `1` = bottom edge.
 */
data class BarcodeRect(
    val centerX: Float,
    val centerY: Float
)