// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions

/**
 * Validates only the options [format] reads (spec C.2, "InvalidOption rules") and returns the first
 * problem, or `null`. Options of other formats are never looked at, so an invalid Aztec option
 * cannot fail a QR request. The option classes' constructors never throw, which is why validation
 * happens here.
 */
internal fun validateOptions(format: BarcodeFormat, options: BarcodeOptions): BarcodeEncodingError.InvalidOption? {
    fun invalid(option: String, reason: String) = BarcodeEncodingError.InvalidOption(format, option, reason)

    return when (format) {
        BarcodeFormat.QR_CODE -> {
            val qr = options.qrCode
            when {
                qr.minVersion !in QR_VERSIONS ->
                    invalid("qrCode.minVersion", "must be in 1..40, was ${qr.minVersion}")
                qr.maxVersion !in QR_VERSIONS ->
                    invalid("qrCode.maxVersion", "must be in 1..40, was ${qr.maxVersion}")
                qr.minVersion > qr.maxVersion ->
                    invalid(
                        "qrCode.minVersion",
                        "must not exceed qrCode.maxVersion (${qr.maxVersion}), was ${qr.minVersion}",
                    )
                else -> null
            }
        }
        BarcodeFormat.AZTEC -> {
            val aztec = options.aztec
            val layerRange = when (aztec.form) {
                AztecForm.AUTO -> 0..0
                AztecForm.COMPACT -> 0..4
                AztecForm.FULL_RANGE -> 0..32
            }
            when {
                aztec.errorCorrectionPercent !in 5..95 ->
                    invalid("aztec.errorCorrectionPercent", "must be in 5..95, was ${aztec.errorCorrectionPercent}")
                aztec.layers !in layerRange && aztec.form == AztecForm.AUTO ->
                    invalid("aztec.layers", "must be 0 with AztecForm.AUTO, was ${aztec.layers}")
                aztec.layers !in layerRange ->
                    invalid(
                        "aztec.layers",
                        "must be 0 or in 1..${layerRange.last} with AztecForm.${aztec.form}, was ${aztec.layers}",
                    )
                else -> null
            }
        }
        BarcodeFormat.PDF_417 -> {
            val pdf = options.pdf417
            val level = pdf.errorCorrectionLevel
            val columns = pdf.dataColumns
            when {
                level != null && level !in 0..8 ->
                    invalid("pdf417.errorCorrectionLevel", "must be null or in 0..8, was $level")
                columns != null && columns !in 1..30 ->
                    invalid("pdf417.dataColumns", "must be null or in 1..30, was $columns")
                pdf.rowHeight !in 3..10 ->
                    invalid("pdf417.rowHeight", "must be in 3..10, was ${pdf.rowHeight}")
                else -> null
            }
        }
        // The remaining formats have no numeric options (enums and booleans are always valid), or
        // no options at all.
        BarcodeFormat.DATA_MATRIX, BarcodeFormat.CODE_128, BarcodeFormat.CODE_39,
        BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
        BarcodeFormat.CODE_93, BarcodeFormat.CODABAR, BarcodeFormat.ITF, BarcodeFormat.UNKNOWN,
        -> null
    }
}

private val QR_VERSIONS = 1..40
