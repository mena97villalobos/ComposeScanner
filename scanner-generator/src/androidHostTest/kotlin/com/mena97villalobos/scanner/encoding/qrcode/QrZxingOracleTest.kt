package com.mena97villalobos.scanner.encoding.qrcode

import com.google.zxing.ResultMetadataType
import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.QrCodeOptions
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.ZxingOracle.DecodeOptions
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.modules
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

/**
 * QR symbols decoded by ZXing 3.5.4's reader: ECI signalling, capacities, forced masks, damage
 * and seeded round trips (spec F.3 QR).
 */
class QrZxingOracleTest {

    private fun options(
        level: QrErrorCorrection = QrErrorCorrection.M,
        characterSet: BarcodeCharacterSet = BarcodeCharacterSet.UTF_8,
        emitEci: Boolean = true,
        minVersion: Int = 1,
        maxVersion: Int = 40,
    ) = BarcodeOptions(characterSet = characterSet, emitEci = emitEci, qrCode = QrCodeOptions(level, minVersion, maxVersion))

    private fun encode(contents: String, options: BarcodeOptions = options()): BarcodeMatrix =
        encodeBarcode(contents, BarcodeFormat.QR_CODE, options).assertSuccess()

    private fun symbologyIdentifier(matrix: BarcodeMatrix, decodeOptions: DecodeOptions = DecodeOptions()): String =
        ZxingOracle.decode(matrix, decodeOptions).resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER] as String

    @Test
    fun eciIsSignalledOnlyForNonAsciiText() {
        // ]Q2 = an ECI is present, ]Q1 = none (ISO/IEC 18004 Annex F).
        val unicode = encode("héllo 日本 😀")
        assertEquals("]Q2", symbologyIdentifier(unicode))
        assertEquals("héllo 日本 😀", ZxingOracle.decode(unicode).text)

        val ascii = encode("hello, world")
        assertEquals("]Q1", symbologyIdentifier(ascii))
        assertEquals("hello, world", ZxingOracle.decode(ascii, DecodeOptions(detectorPath = true)).text)

        val latin1 = encode("é", options(characterSet = BarcodeCharacterSet.ISO_8859_1))
        assertEquals("]Q2", symbologyIdentifier(latin1))
        assertEquals("é", ZxingOracle.decode(latin1, DecodeOptions(detectorPath = true)).text)

        val noEci = encode("héllo 日本 😀", options(emitEci = false))
        assertEquals("]Q1", symbologyIdentifier(noEci))
        assertEquals("héllo 日本 😀", ZxingOracle.decode(noEci, DecodeOptions(characterSet = "UTF-8")).text)
    }

    @Test
    fun binaryInputRoundTripsByteForByte() {
        withSeed(0x0051_0B1EL) { inputs ->
            repeat(40) {
                val bytes = inputs.bytes(inputs.int(1..600))
                val matrix = encodeBarcode(bytes, BarcodeFormat.QR_CODE).assertSuccess()
                assertEquals("]Q1", symbologyIdentifier(matrix))
                // The oracle decodes binary matrices as ISO-8859-1: one char per byte.
                assertEquals(String(bytes, Charsets.ISO_8859_1), ZxingOracle.decode(matrix).text)
            }
        }
    }

    @Test
    fun seededRoundTrips() {
        val alphabets = listOf("digits", "alphanumeric", "ascii", "unicode")
        for ((index, alphabet) in alphabets.withIndex()) {
            withSeed(0x0051_DEC0L + index) { inputs ->
                repeat(75) { i ->
                    val level = inputs.pick(QrErrorCorrection.entries)
                    val length = if (inputs.int(0..9) == 0) inputs.int(1..900) else inputs.int(1..120)
                    val contents = when (alphabet) {
                        "digits" -> inputs.digits(length)
                        "alphanumeric" -> inputs.qrAlphanumeric(length)
                        // Control characters included: byte mode carries every ASCII code.
                        "ascii" -> inputs.ascii(length)
                        else -> inputs.unicode(minOf(length, 300))
                    }
                    // Every input fits version 40 at H (at most 900 digits, 900 alphanumeric or
                    // ASCII characters, or 1,200 UTF-8 bytes), so any failure is a regression.
                    val matrix = encodeBarcode(contents, BarcodeFormat.QR_CODE, options(level))
                        .assertSuccess("$alphabet/$level #$i")
                    // PURE_BARCODE only: ZXing's detector (MultiFormatReader) misses some valid
                    // symbols at 3 px per module, including ZXing's own encoder output for them.
                    assertEquals(contents, ZxingOracle.decode(matrix).text, "$alphabet/$level #$i")
                }
            }
        }
    }

    @Test
    fun capacities() {
        fun assertCapacity(level: QrErrorCorrection, fits: String, tooLong: String) {
            val matrix = encode(fits, options(level))
            assertEquals(40, matrix.qrVersion, "${fits.length} chars at $level")
            assertEquals(fits, ZxingOracle.decode(matrix).text, "${fits.length} chars at $level")
            // Past the capacity: through the encoder itself, whatever the dispatcher's length cap.
            val failure = assertFailsWith<EncodeFailure> {
                encodeQrCode(SymbolInput(tooLong.encodeToByteArray(), null), QrCodeOptions(level))
            }
            assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.QR_CODE), failure.error)
            encodeBarcode(tooLong, BarcodeFormat.QR_CODE, options(level)).assertFailure<BarcodeEncodingError.ContentTooLong>()
        }
        assertCapacity(QrErrorCorrection.L, "7".repeat(7089), "7".repeat(7090))
        assertCapacity(QrErrorCorrection.L, "Z".repeat(4296), "Z".repeat(4297))
        assertCapacity(QrErrorCorrection.L, "z".repeat(2953), "z".repeat(2954))
        assertCapacity(QrErrorCorrection.H, "z".repeat(1273), "z".repeat(1274))

        // The same limits through the ByteArray overload.
        val bytes = encodeBarcode(ByteArray(2953) { 0xE9.toByte() }, BarcodeFormat.QR_CODE, options(QrErrorCorrection.L)).assertSuccess()
        assertEquals(40, bytes.qrVersion)
        assertEquals("é".repeat(2953), ZxingOracle.decode(bytes).text)
        encodeBarcode(ByteArray(1274), BarcodeFormat.QR_CODE, options(QrErrorCorrection.H)).assertFailure<BarcodeEncodingError.ContentTooLong>()
        // Non-ASCII UTF-8 text pays 12 ECI bits, so version 40-L holds 2,952 bytes instead of 2,953.
        encodeBarcode("é".repeat(1476) + "a", BarcodeFormat.QR_CODE, options(QrErrorCorrection.L))
            .assertFailure<BarcodeEncodingError.ContentTooLong>()
        val eciFull = encode("é".repeat(1475) + "a", options(QrErrorCorrection.L))
        assertEquals("é".repeat(1475) + "a", ZxingOracle.decode(eciFull).text)
    }

    @Test
    fun boundaryVersionsDecode() {
        for ((contents, version) in listOf(
            "1".repeat(41) to 1, "1".repeat(42) to 2,
            "A".repeat(25) to 1, "A".repeat(26) to 2,
            "a".repeat(17) to 1, "a".repeat(18) to 2,
        )) {
            val matrix = encode(contents, options(QrErrorCorrection.L))
            assertEquals(version, matrix.qrVersion, "${contents.length} x '${contents[0]}'")
            assertEquals(contents, ZxingOracle.decode(matrix, DecodeOptions(detectorPath = true)).text)
        }
        val a5 = encode("A", options(minVersion = 5))
        assertEquals(5, a5.qrVersion)
        assertEquals("A", ZxingOracle.decode(a5, DecodeOptions(detectorPath = true)).text)
    }

    @Test
    fun everyForcedMaskDecodes() {
        val samples = listOf(
            "HELLO WORLD" to QrErrorCorrection.Q, // version 1
            "https://github.com/mena97villalobos/ComposeScanner" to QrErrorCorrection.M, // version 4
            "0123456789".repeat(30) to QrErrorCorrection.H, // version 11: 12-bit count width
            "héllo 日本 😀 ".repeat(40) to QrErrorCorrection.L, // 760 bytes with ECI: version 18
        )
        for ((contents, level) in samples) {
            val input = SymbolInput(contents.encodeToByteArray(), if (contents.any { it.code > 0x7F }) 26 else null)
            val symbols = (0 until 8).map { mask ->
                val matrix = encodeQrCode(input, QrCodeOptions(level), maskOverride = mask)
                assertEquals(mask, matrix.qrMaskPattern)
                assertEquals(contents, ZxingOracle.decode(matrix, DecodeOptions(characterSet = "UTF-8")).text, "mask $mask of ${contents.length} chars")
                matrix
            }
            assertEquals(8, symbols.toSet().size)
        }
    }

    @Test
    fun survivesHalfTheErrorCorrectionCapacityOfOneBlock() {
        // Flipping k data-area modules corrupts at most k codewords. With k = ⌊EC codewords per
        // block / 2⌋, even if every flip lands in the same block, Reed-Solomon still corrects it.
        withSeed(0x0051_DA3AL) { inputs ->
            repeat(60) { i ->
                val level = inputs.pick(QrErrorCorrection.entries)
                val contents = inputs.printableAscii(inputs.int(1..400))
                val matrix = encode(contents, options(level))
                val version = matrix.qrVersion
                val flips = QrVersion.forNumber(version).getECBlocksForLevel(level).ecCodewordsPerBlock / 2
                val function = qrFunctionModules(version)
                val dataCells = function.indices.filter { !function[it] }
                val modules = matrix.modules()
                for (cell in dataCells.shuffled(inputs.random).take(flips)) {
                    modules[cell] = !modules[cell]
                }
                val damaged = barcodeMatrixOf(BarcodeFormat.QR_CODE, matrix.width, matrix.height, modules, contents)
                assertNotEquals(matrix, damaged)
                assertEquals(contents, ZxingOracle.decode(damaged).text, "#$i $level v$version with $flips flips")
            }
        }
    }
}
