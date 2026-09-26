package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Pdf417Options
import com.mena97villalobos.scanner.encodeBarcode

/**
 * The inputs of the PDF417 goldens ([Pdf417Goldens]). `Pdf417GoldenDump` (JVM host test) encodes
 * each one, checks it bit for bit against ZXing, and writes the expected rows to
 * `scanner-generator/build/goldens/Pdf417Goldens.kt`.
 *
 * @property name the golden's key in [Pdf417Goldens.expected]
 * @property text the contents for the `String` overload, or `null` to use [bytes]
 * @property bytes the contents for the `ByteArray` overload when [text] is `null`
 * @property options the encoding options
 */
internal class Pdf417GoldenInput(
    val name: String,
    val text: String?,
    val bytes: ByteArray?,
    val options: BarcodeOptions,
) {
    /** Encodes this input through the public API. */
    fun encode(): BarcodeEncodingResult =
        if (text != null) {
            encodeBarcode(text, BarcodeFormat.PDF_417, options)
        } else {
            encodeBarcode(bytes ?: ByteArray(0), BarcodeFormat.PDF_417, options)
        }

    /** The payload bytes the encoder sees (UTF-8 or ISO-8859-1 for text) and their ECI. */
    fun payload(): Pair<ByteArray, Int?> {
        if (text == null) return (bytes ?: ByteArray(0)) to null
        return when (options.characterSet) {
            BarcodeCharacterSet.UTF_8 -> {
                val utf8 = text.encodeToByteArray()
                utf8 to (if (options.emitEci && utf8.any { it < 0 }) 26 else null)
            }
            BarcodeCharacterSet.ISO_8859_1 -> {
                val latin1 = ByteArray(text.length) { text[it].code.toByte() }
                latin1 to (if (options.emitEci && latin1.any { it < 0 }) 3 else null)
            }
        }
    }
}

/** The golden inputs: small symbols covering each compaction mode, ECI, compact, levels and sizes. */
internal val PDF417_GOLDEN_INPUTS: List<Pdf417GoldenInput> = listOf(
    Pdf417GoldenInput("pdf417Default", "PDF417", null, BarcodeOptions.Default),
    Pdf417GoldenInput(
        "mixedTextCompact",
        "Hello, World!",
        null,
        BarcodeOptions(pdf417 = Pdf417Options(compact = true)),
    ),
    Pdf417GoldenInput("numericLevel0", "1234567890123456789012345", null, BarcodeOptions(pdf417 = Pdf417Options(0))),
    Pdf417GoldenInput(
        "binaryBytes",
        null,
        byteArrayOf(0x00, 0xFF.toByte(), 0x80.toByte(), 0x7F, 0x41, 0x0D, 0x0A),
        BarcodeOptions.Default,
    ),
    Pdf417GoldenInput("utf8Eci", "héllo", null, BarcodeOptions.Default),
    Pdf417GoldenInput(
        "latin1Eci3",
        "Ünïcödé",
        null,
        BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1),
    ),
    Pdf417GoldenInput(
        "oneColumnRowHeight4",
        "ABC",
        null,
        BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 1, dataColumns = 1, rowHeight = 4)),
    ),
    Pdf417GoldenInput(
        "fourColumnsLevel4",
        "Mixed: a1!B2@c3#",
        null,
        BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 4, dataColumns = 4)),
    ),
)
