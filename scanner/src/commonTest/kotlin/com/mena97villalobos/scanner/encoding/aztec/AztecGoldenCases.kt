// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.encodeBarcode

/**
 * One golden symbol: an input and its options. The expected modules live in [AZTEC_GOLDEN_ROWS]
 * under [name]; the host test `AztecGoldenDump` regenerates them after checking the case against
 * ZXing 3.5.4.
 *
 * @property name the key in [AZTEC_GOLDEN_ROWS].
 * @property text the text payload, or a description when [bytes] is set.
 * @property bytes a binary payload (the `ByteArray` overload), or `null` for [text].
 * @property options the options for [encodeBarcode].
 * @property visionText what Apple Vision must return, or `null` to skip the case on Vision (its
 *   handling of binary payloads without an ECI is not specified).
 */
internal class AztecGoldenCase(
    val name: String,
    val text: String,
    val bytes: ByteArray?,
    val options: BarcodeOptions,
    val visionText: String?,
) {
    /** Encodes this case through the public API. */
    fun encode(): BarcodeEncodingResult = if (bytes != null) {
        encodeBarcode(bytes, BarcodeFormat.AZTEC, options)
    } else {
        encodeBarcode(text, BarcodeFormat.AZTEC, options)
    }

    /** The Aztec options of this case. */
    val aztec: AztecOptions get() = options.aztec

    override fun toString(): String = name
}

/** The golden cases: every form, forced and automatic layers, ECI, binary and PUNCT pairs. */
internal val AZTEC_GOLDEN_CASES: List<AztecGoldenCase> = listOf(
    text("hello-aztec", "Hello, Aztec!"),
    text("single-char", "A"),
    text("digits-40", "0123456789".repeat(4)),
    text("eci-utf8", "héllo"),
    text("full-range-auto", "Hello", AztecOptions(form = AztecForm.FULL_RANGE)),
    text("compact-4-forced", "Aztec", AztecOptions(form = AztecForm.COMPACT, layers = 4)),
    text("full-12-complete-grid", "Hello world", AztecOptions(form = AztecForm.FULL_RANGE, layers = 12)),
    AztecGoldenCase(
        "binary-bytes",
        "bytes 00 01 7F 80 FF 41 42 43",
        byteArrayOf(0x00, 0x01, 0x7F, 0x80.toByte(), 0xFF.toByte(), 0x41, 0x42, 0x43),
        BarcodeOptions.Default,
        visionText = null,
    ),
    text("ec-95", "EC95", AztecOptions(errorCorrectionPercent = 95)),
    text("punct-pairs", "a. b, c: d\r\nE"),
)

private fun text(name: String, text: String, aztec: AztecOptions = AztecOptions.Default) =
    AztecGoldenCase(name, text, null, BarcodeOptions(aztec = aztec), visionText = text)
