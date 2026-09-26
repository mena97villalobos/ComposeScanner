package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.QrCodeOptions
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encodeBarcode

/**
 * One QR golden: how to encode it through the public API, and the text a reader must return
 * ([expectedText]; for `ByteArray` input, one ISO-8859-1 char per byte).
 */
class QrGoldenCase(val name: String, val expectedText: String, val encode: () -> BarcodeEncodingResult)

private fun qr(
    level: QrErrorCorrection,
    minVersion: Int = 1,
    characterSet: BarcodeCharacterSet = BarcodeCharacterSet.UTF_8,
) = BarcodeOptions(characterSet = characterSet, qrCode = QrCodeOptions(level, minVersion, 40))

private fun text(name: String, contents: String, options: BarcodeOptions) =
    QrGoldenCase(name, contents) { encodeBarcode(contents, BarcodeFormat.QR_CODE, options) }

private fun bytes(name: String, bytes: ByteArray, options: BarcodeOptions) =
    QrGoldenCase(name, bytes.joinToString("") { (it.toInt() and 0xFF).toChar().toString() }) {
        encodeBarcode(bytes, BarcodeFormat.QR_CODE, options)
    }

/** Small symbols stored module for module in [QrGoldens.symbols]. */
val qrGoldenCases: List<QrGoldenCase> = listOf(
    text("helloWorld1Q", "HELLO WORLD", qr(QrErrorCorrection.Q)),
    text("numeric1M", "01234567", qr(QrErrorCorrection.M)),
    text("byte1L", "hello", qr(QrErrorCorrection.L)),
    text("utf8EciM", "héllo 日本 😀", qr(QrErrorCorrection.M)),
    text("latin1EciH", "é", qr(QrErrorCorrection.H, characterSet = BarcodeCharacterSet.ISO_8859_1)),
    text("repositoryUrlM", "https://github.com/mena97villalobos/ComposeScanner", qr(QrErrorCorrection.M)),
    bytes("binaryQ", byteArrayOf(0x00, 0xFF.toByte(), 0x80.toByte(), 0x7F, 0x0A), qr(QrErrorCorrection.Q)),
    text("version7H", "Version 7 carries version information", qr(QrErrorCorrection.H, minVersion = 7)),
)

/** Large symbols pinned by [moduleDigest] in [QrGoldens.digests]. */
val qrDigestCases: List<QrGoldenCase> = listOf(
    bytes("bytes2953L", ByteArray(2953) { it.toByte() }, qr(QrErrorCorrection.L)),
    text("digits7089L", "0123456789".repeat(709).take(7089), qr(QrErrorCorrection.L)),
    text("alphanumeric28M", "QR CODE GOLDEN $%*+-./: ".repeat(71), qr(QrErrorCorrection.M)),
    text("unicode22Q", "Ünïcødé ✓ 日本語テキスト 😀 ".repeat(12), qr(QrErrorCorrection.Q)),
    text("minVersion33H", "tiny", qr(QrErrorCorrection.H, minVersion = 33)),
)
