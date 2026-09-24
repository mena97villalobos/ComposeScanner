package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.QrCodeOptions
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.ECI_ISO_8859_1
import com.mena97villalobos.scanner.encoding.ECI_UTF_8
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.common.BitArray
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertSuccess
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spec F.3 QR vectors and the behaviour of the QR entry points (not ported from ZXing). */
class QrCodeEncoderTest {

    private fun qr(
        errorCorrection: QrErrorCorrection = QrErrorCorrection.M,
        minVersion: Int = 1,
        maxVersion: Int = 40,
        characterSet: BarcodeCharacterSet = BarcodeCharacterSet.UTF_8,
        emitEci: Boolean = true,
    ) = BarcodeOptions(
        characterSet = characterSet,
        emitEci = emitEci,
        qrCode = QrCodeOptions(errorCorrection, minVersion, maxVersion),
    )

    private fun ascii(s: String) = SymbolInput(s.encodeToByteArray(), null)

    @Test
    fun helloWorld1QCodewords() {
        // ISO/IEC 18004 Annex I: "HELLO WORLD" at 1-Q.
        val expectedData = intArrayOf(32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236)
        val expectedEc = intArrayOf(168, 72, 22, 82, 217, 54, 156, 0, 46, 15, 180, 122, 16)

        // The building blocks: the segment bits and the Reed-Solomon codewords.
        val content = "HELLO WORLD".encodeToByteArray()
        val bits = BitArray()
        appendModeInfo(QrMode.ALPHANUMERIC, bits)
        appendLengthInfo(content.size, QrVersion.forNumber(1), QrMode.ALPHANUMERIC, bits)
        appendAlphanumericBytes(content, bits)
        terminateBits(13, bits)
        val data = IntArray(13)
        bits.toBytes(0, data, 0, 13)
        assertContentEquals(expectedData, data)
        assertContentEquals(expectedEc, generateECBytes(data, 13))

        // The whole encoder: the codewords read back from the finished symbol. 1-Q is a single
        // block of 13 data + 13 EC codewords, so the stream is the data followed by the EC.
        val symbol = encodeQrSymbol(ascii("HELLO WORLD"), QrErrorCorrection.Q)
        assertEquals(1, symbol.version.versionNumber)
        assertEquals(QrMode.ALPHANUMERIC, symbol.mode)
        assertContentEquals(expectedData + expectedEc, symbol.toBarcodeMatrix().qrCodewords())
    }

    @Test
    fun placedCodewordsFormValidBlocksInEveryVersion() {
        // Every version, one level each, read back from the symbol: each block's EC codewords
        // are the Reed-Solomon codewords of its data, and block 0 starts with the segment header.
        for (v in 1..40) {
            val level = QrErrorCorrection.entries[v % 4]
            val matrix = encodeQrCode(ascii("A"), QrCodeOptions(level, v, v), maskOverride = (v * 3) % 8)
            val codewords = matrix.qrCodewords()
            assertEquals(QrVersion.forNumber(v).totalCodewords, codewords.size, "codewords of $v-$level")
            val blocks = deinterleaveQrBlocks(codewords, v, level)
            for ((index, block) in blocks.withIndex()) {
                val (data, ec) = block
                assertContentEquals(generateECBytes(data, ec.size), ec, "EC of block $index in $v-$level")
            }
            // Alphanumeric "A": mode 0010, a count of 1 in 9, 11 or 13 bits (v1-9, v10-26,
            // v27-40), 10 in 6 bits, then the 0000 terminator and zero padding to a byte.
            val header = when (v) {
                in 1..9 -> intArrayOf(0x20, 0x09, 0x40)
                in 10..26 -> intArrayOf(0x20, 0x02, 0x50)
                else -> intArrayOf(0x20, 0x00, 0x94)
            }
            assertContentEquals(header, blocks[0].first.copyOfRange(0, 3), "header of $v-$level")
        }
    }

    @Test
    fun modeIsChosenFromTheBytes() {
        assertEquals(QrMode.NUMERIC, encodeQrSymbol(ascii("0123456789"), QrErrorCorrection.M).mode)
        assertEquals(QrMode.ALPHANUMERIC, encodeQrSymbol(ascii("HELLO WORLD"), QrErrorCorrection.M).mode)
        assertEquals(QrMode.BYTE, encodeQrSymbol(ascii("hello"), QrErrorCorrection.M).mode)
        assertEquals(QrMode.BYTE, encodeQrSymbol(SymbolInput("é".encodeToByteArray(), ECI_UTF_8), QrErrorCorrection.M).mode)
        // ByteArray input: digit bytes are still numeric (the mode never depends on the charset).
        assertEquals(QrMode.NUMERIC, encodeQrSymbol(SymbolInput(byteArrayOf(0x31, 0x32), null), QrErrorCorrection.M).mode)
    }

    @Test
    fun sizeAndDarkModuleForEveryVersion() {
        for (v in 1..40) {
            val matrix = encodeQrCode(ascii("A"), QrCodeOptions(QrErrorCorrection.L, v, v), maskOverride = v % 8)
            assertEquals(4 * v + 17, matrix.width, "width of version $v")
            assertEquals(4 * v + 17, matrix.height, "height of version $v")
            assertTrue(matrix[8, 4 * v + 9], "dark module of version $v")
            assertEquals(v, matrix.qrVersion)
            assertEquals(v % 8, matrix.qrMaskPattern)
        }
    }

    @Test
    fun versionBoundariesAtLevelL() {
        fun version(contents: String) =
            encodeBarcode(contents, BarcodeFormat.QR_CODE, qr(QrErrorCorrection.L)).assertSuccess(contents).qrVersion
        assertEquals(1, version("1".repeat(41)))
        assertEquals(2, version("1".repeat(42)))
        assertEquals(1, version("A".repeat(25)))
        assertEquals(2, version("A".repeat(26)))
        assertEquals(1, version("a".repeat(17)))
        assertEquals(2, version("a".repeat(18)))
    }

    @Test
    fun versionBounds() {
        val a5 = encodeBarcode("A", BarcodeFormat.QR_CODE, qr(minVersion = 5)).assertSuccess()
        assertEquals(5, a5.qrVersion)
        assertEquals(37, a5.width)
        val error = encodeBarcode("a".repeat(18), BarcodeFormat.QR_CODE, qr(QrErrorCorrection.L, maxVersion = 1))
            .assertFailure<BarcodeEncodingError.ContentTooLong>()
        assertEquals(BarcodeFormat.QR_CODE, error.format)
        // A fixed version is honoured exactly; a lower bound only when the data needs less.
        assertEquals(12, encodeBarcode("A", BarcodeFormat.QR_CODE, qr(minVersion = 12, maxVersion = 12)).assertSuccess().qrVersion)
        assertEquals(2, encodeBarcode("a".repeat(18), BarcodeFormat.QR_CODE, qr(QrErrorCorrection.L, minVersion = 2)).assertSuccess().qrVersion)
        assertEquals(3, encodeBarcode("a".repeat(18), BarcodeFormat.QR_CODE, qr(QrErrorCorrection.H, minVersion = 2)).assertSuccess().qrVersion)
    }

    @Test
    fun theCountWidthOfTheCandidateVersionIsUsed() {
        fun version(bytes: Int, minVersion: Int = 1) =
            encodeQrSymbol(ascii("a".repeat(bytes)), QrErrorCorrection.L, minVersion).version.versionNumber
        // Version 9-L holds 232 data codewords: 4 + 8 + 230·8 = 1,852 bits fit, 231 bytes do not.
        assertEquals(9, version(230))
        assertEquals(10, version(231))
        // Version 10-L holds 274 codewords, but from version 10 on the byte count takes 16 bits:
        // 4 + 16 + 271·8 = 2,188 bits fit, 272 bytes (2,196 bits) do not, although they would with
        // the 8-bit count of versions 1-9.
        assertEquals(10, version(271))
        assertEquals(11, version(272))
        assertEquals(10, version(271, minVersion = 10))
        assertEquals(11, version(272, minVersion = 10))
    }

    @Test
    fun contentTooLongCarriesTheQrFormat() {
        val failure = assertFailsWith<EncodeFailure> { encodeQrCode(ascii("a".repeat(18)), QrCodeOptions(QrErrorCorrection.L, 1, 1)) }
        assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.QR_CODE), failure.error)
    }

    @Test
    fun eciHeader() {
        val bits = BitArray()
        appendECI(ECI_UTF_8, bits)
        // 0111 00011010: the ECI mode indicator and the one-byte designator 26.
        assertEquals(" .XXX...X X.X.", bits.toString())
        assertFailsWith<IllegalArgumentException> { appendECI(128, BitArray()) }
    }

    @Test
    fun eciIsWrittenOnlyBeforeByteModeData() {
        val numeric = "0123".encodeToByteArray()
        assertEquals(
            encodeQrSymbol(SymbolInput(numeric, null), QrErrorCorrection.M).toString(),
            encodeQrSymbol(SymbolInput(numeric, ECI_UTF_8), QrErrorCorrection.M).toString(),
        )
        val bytes = "hello".encodeToByteArray()
        assertNotEquals(
            encodeQrSymbol(SymbolInput(bytes, null), QrErrorCorrection.M).toBarcodeMatrix(),
            encodeQrSymbol(SymbolInput(bytes, ECI_UTF_8), QrErrorCorrection.M).toBarcodeMatrix(),
        )
    }

    @Test
    fun publicApiRoutesThroughTheEncoder() {
        val options = qr(QrErrorCorrection.Q)
        val matrix = encodeBarcode("héllo 日本 😀", BarcodeFormat.QR_CODE, options).assertSuccess()
        assertEquals(BarcodeFormat.QR_CODE, matrix.format)
        assertEquals("héllo 日本 😀", matrix.encodedContents)
        assertEquals(QuietZone(4, 4, 4, 4), matrix.quietZone)
        assertEquals(
            encodeQrSymbol(SymbolInput("héllo 日本 😀".encodeToByteArray(), ECI_UTF_8), QrErrorCorrection.Q).toBarcodeMatrix(),
            matrix.withEncodedContents(null),
        )
        // emitEci = false: the same bytes with no ECI segment.
        assertEquals(
            encodeQrSymbol(SymbolInput("é".encodeToByteArray(), null), QrErrorCorrection.M).toBarcodeMatrix(),
            encodeBarcode("é", BarcodeFormat.QR_CODE, qr(emitEci = false)).assertSuccess().withEncodedContents(null),
        )
        // ISO-8859-1: one byte 0xE9 with ECI 3.
        assertEquals(
            encodeQrSymbol(SymbolInput(byteArrayOf(0xE9.toByte()), ECI_ISO_8859_1), QrErrorCorrection.M).toBarcodeMatrix(),
            encodeBarcode("é", BarcodeFormat.QR_CODE, qr(characterSet = BarcodeCharacterSet.ISO_8859_1))
                .assertSuccess().withEncodedContents(null),
        )
        // ByteArray input: no ECI, no text.
        val binary = encodeBarcode(byteArrayOf(0xE9.toByte(), 0x00, 0x7F), BarcodeFormat.QR_CODE).assertSuccess()
        assertNull(binary.encodedContents)
        assertEquals(
            encodeQrSymbol(SymbolInput(byteArrayOf(0xE9.toByte(), 0x00, 0x7F), null), QrErrorCorrection.M).toBarcodeMatrix(),
            binary,
        )
    }

    @Test
    fun maskOverrideForcesTheMask() {
        val input = ascii("MASK OVERRIDE")
        val chosen = encodeQrSymbol(input, QrErrorCorrection.M)
        assertEquals(chosen.toBarcodeMatrix(), encodeQrCode(input, QrCodeOptions.Default))
        val matrices = (0 until 8).map { mask ->
            val matrix = encodeQrCode(input, QrCodeOptions.Default, maskOverride = mask)
            assertEquals(mask, matrix.qrMaskPattern)
            matrix
        }
        assertEquals(8, matrices.toSet().size, "every mask gives a different symbol")
        assertEquals(matrices[chosen.maskPattern], chosen.toBarcodeMatrix())
        assertFailsWith<IllegalArgumentException> { encodeQrCode(input, QrCodeOptions.Default, maskOverride = 8) }
        assertFailsWith<IllegalArgumentException> { encodeQrCode(input, QrCodeOptions.Default, maskOverride = -1) }
    }

    @Test
    fun invalidVersionBoundsAreProgrammingErrors() {
        // encodeBarcode validates the options first; the internal entry point only guards itself.
        assertFailsWith<IllegalArgumentException> { encodeQrSymbol(ascii("A"), QrErrorCorrection.M, minVersion = 0) }
        assertFailsWith<IllegalArgumentException> { encodeQrSymbol(ascii("A"), QrErrorCorrection.M, minVersion = 5, maxVersion = 4) }
        assertFailsWith<IllegalArgumentException> { encodeQrSymbol(ascii("A"), QrErrorCorrection.M, maxVersion = 41) }
    }

    @Test
    fun encodingIsDeterministic() {
        val options = qr(QrErrorCorrection.H)
        val first = encodeBarcode("Deterministic 123", BarcodeFormat.QR_CODE, options).assertSuccess()
        val second = encodeBarcode("Deterministic 123", BarcodeFormat.QR_CODE, options).assertSuccess()
        assertEquals(first, second)
        assertEquals(first.moduleDigest(), second.moduleDigest())
    }
}
