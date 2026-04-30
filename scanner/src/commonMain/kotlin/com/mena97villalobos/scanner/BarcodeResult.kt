package com.mena97villalobos.scanner

/**
 * A single barcode detected by [BarcodeScanner].
 *
 * @property rawValue The decoded string payload of the barcode (e.g. a URL, product code, etc.).
 * @property format The symbology that was detected.
 * @property bounds Normalized position of the barcode centre within the camera preview, or `null`
 *   if the platform did not provide bounding information. See [BarcodeRect].
 */
data class BarcodeResult(
    val rawValue: String,
    val format: BarcodeFormat,
    val bounds: BarcodeRect? = null
)