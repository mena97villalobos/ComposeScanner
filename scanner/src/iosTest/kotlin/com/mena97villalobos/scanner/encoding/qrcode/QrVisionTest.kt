package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.QrCodeOptions
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.testing.VisionOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * QR symbols decoded by Apple Vision, the oracle independent of ZXing (spec F.3 QR "Vision").
 * No-ops unless Vision works in this process (a booted simulator, `-Pscanner.iosSimulator`).
 */
class QrVisionTest {

    private fun qr(
        level: QrErrorCorrection,
        minVersion: Int = 1,
        characterSet: BarcodeCharacterSet = BarcodeCharacterSet.UTF_8,
    ) = BarcodeOptions(characterSet = characterSet, qrCode = QrCodeOptions(level, minVersion, 40))

    private fun encode(contents: String, options: BarcodeOptions): BarcodeMatrix =
        encodeBarcode(contents, BarcodeFormat.QR_CODE, options).assertSuccess(contents.take(20))

    @Test
    fun visionDecodesTwentyVectors() {
        if (!VisionOracle.availableOrSkip()) return
        val vectors = listOf(
            "HELLO WORLD" to qr(QrErrorCorrection.Q),
            "01234567" to qr(QrErrorCorrection.M),
            "hello" to qr(QrErrorCorrection.L),
            "héllo 日本 😀" to qr(QrErrorCorrection.M), // ECI 26
            "Ünïcødé ✓ 日本語テキスト 😀 ".repeat(12) to qr(QrErrorCorrection.Q), // ECI 26, version 22
            "https://github.com/mena97villalobos/ComposeScanner" to qr(QrErrorCorrection.M),
            "WIFI:S:home;T:WPA;P:hunter2-s3cret;;" to qr(QrErrorCorrection.H),
            "Version 7 carries version information" to qr(QrErrorCorrection.H, minVersion = 7),
            "0123456789".repeat(30) to qr(QrErrorCorrection.H), // version 11, 12-bit count
            "QR CODE GOLDEN $%*+-./: ".repeat(71) to qr(QrErrorCorrection.M), // version 28, 13-bit count
            "The quick brown fox jumps over the lazy dog. ".repeat(22) to qr(QrErrorCorrection.L), // version 20
            "7".repeat(3000) to qr(QrErrorCorrection.M), // version 31
        )
        val versions = mutableListOf<Int>()
        for ((contents, options) in vectors) {
            val matrix = encode(contents, options)
            versions += matrix.qrVersion
            VisionOracle.assertDecodes(matrix, contents)
        }
        assertTrue(versions.count { it >= 10 } >= 4, "versions: $versions")

        // The same short text under every forced mask: 8 more vectors.
        val input = SymbolInput("MASK TEST 0-7".encodeToByteArray(), null)
        for (mask in 0 until 8) {
            val matrix = encodeQrCode(input, QrCodeOptions(QrErrorCorrection.Q), maskOverride = mask)
            assertEquals(mask, matrix.qrMaskPattern)
            VisionOracle.assertDecodes(matrix, "MASK TEST 0-7")
        }
    }

    @Test
    fun visionDecodesLatin1WithEci3() {
        if (!VisionOracle.availableOrSkip()) return
        VisionOracle.assertDecodes(encode("Café crème", qr(QrErrorCorrection.M, characterSet = BarcodeCharacterSet.ISO_8859_1)), "Café crème")
    }

    @Test
    fun visionDecodesFiftySeededInputs() {
        if (!VisionOracle.availableOrSkip()) return
        withSeed(0x0051_7151L) { inputs ->
            repeat(50) { i ->
                val level = inputs.pick(QrErrorCorrection.entries)
                val length = inputs.int(1..160)
                val contents = when (i % 4) {
                    0 -> inputs.digits(length)
                    1 -> inputs.qrAlphanumeric(length)
                    2 -> inputs.printableAscii(length)
                    else -> inputs.unicode(minOf(length, 60))
                }
                val matrix = encode(contents, qr(level))
                VisionOracle.assertDecodes(matrix, contents)
            }
        }
    }
}
