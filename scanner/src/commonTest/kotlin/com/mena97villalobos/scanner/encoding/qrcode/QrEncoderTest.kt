/*
 * Copyright 2008 ZXing authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modifications Copyright 2026 Bryan Mena: ported to Kotlin Multiplatform from zxing/zxing
 * core/src/test/java/com/google/zxing/qrcode/encoder/EncoderTestCase.java at tag zxing-3.5.4
 * (f651b0a0). Changes: byte-array inputs; the QR_VERSION hint becomes minVersion = maxVersion; the
 * CHARACTER_SET hints become SymbolInput ECIs (UTF-8 = 26, Shift_JIS = 20); the Kanji, GS1 and
 * MinimalEncoder cases (testEncodeKanjiMode, testEncodeGS1*, testDoesNotEncodeGS1*,
 * testGS1ModeHeaderWithECI, testAppendKanjiBytes, the Kanji lines of testAppendLengthInfo and
 * testAppendBytes, testMinimalEncoder1..44) are not ported because those features are out of
 * scope; testChooseMode's three Shift_JIS cases pass their bytes raw instead of decoding them to a
 * string first, and still expect byte mode.
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encoding.ECI_UTF_8
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.common.BitArray
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class QrEncoderTest {

    private fun ascii(s: String): ByteArray = s.encodeToByteArray()

    private fun bits(vararg bytes: Int): BitArray = BitArray().apply { for (b in bytes) appendBits(b, 8) }

    @Test
    fun testGetAlphanumericCode() {
        // The first ten code points are numbers.
        for (i in 0 until 10) {
            assertEquals(i, getAlphanumericCode('0'.code + i))
        }

        // The next 26 code points are capital alphabet letters.
        for (i in 10 until 36) {
            assertEquals(i, getAlphanumericCode('A'.code + i - 10))
        }

        // Others are symbol letters
        assertEquals(36, getAlphanumericCode(' '.code))
        assertEquals(37, getAlphanumericCode('$'.code))
        assertEquals(38, getAlphanumericCode('%'.code))
        assertEquals(39, getAlphanumericCode('*'.code))
        assertEquals(40, getAlphanumericCode('+'.code))
        assertEquals(41, getAlphanumericCode('-'.code))
        assertEquals(42, getAlphanumericCode('.'.code))
        assertEquals(43, getAlphanumericCode('/'.code))
        assertEquals(44, getAlphanumericCode(':'.code))

        // Should return -1 for other letters;
        assertEquals(-1, getAlphanumericCode('a'.code))
        assertEquals(-1, getAlphanumericCode('#'.code))
        assertEquals(-1, getAlphanumericCode(0))
    }

    @Test
    fun testChooseMode() {
        // Numeric mode.
        assertSame(QrMode.NUMERIC, chooseMode(ascii("0")))
        assertSame(QrMode.NUMERIC, chooseMode(ascii("0123456789")))
        // Alphanumeric mode.
        assertSame(QrMode.ALPHANUMERIC, chooseMode(ascii("A")))
        assertSame(QrMode.ALPHANUMERIC, chooseMode(ascii("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:")))
        // 8-bit byte mode.
        assertSame(QrMode.BYTE, chooseMode(ascii("a")))
        assertSame(QrMode.BYTE, chooseMode(ascii("#")))
        assertSame(QrMode.BYTE, chooseMode(ascii("")))
        // Kanji mode. ZXing stopped using it for these because Shift_JIS cannot be told from other
        // encodings by the bytes alone, and Kanji mode is not ported: byte mode.

        // AIUE in Hiragana in Shift_JIS
        assertSame(QrMode.BYTE, chooseMode(byteArrayOf(0x8, 0xa, 0x8, 0xa, 0x8, 0xa, 0x8, 0xa6.toByte())))

        // Nihon in Kanji in Shift_JIS.
        assertSame(QrMode.BYTE, chooseMode(byteArrayOf(0x9, 0xf, 0x9, 0x7b)))

        // Sou-Utsu-Byou in Kanji in Shift_JIS.
        assertSame(QrMode.BYTE, chooseMode(byteArrayOf(0xe, 0x4, 0x9, 0x5, 0x9, 0x61)))
    }

    @Test
    fun testEncode() {
        val qrCode = encodeQrSymbol(SymbolInput(ascii("ABCDEF"), null), QrErrorCorrection.H)
        val expected = "<<\n" +
            " mode: ALPHANUMERIC\n" +
            " ecLevel: H\n" +
            " version: 1\n" +
            " maskPattern: 0\n" +
            " matrix:\n" +
            " 1 1 1 1 1 1 1 0 1 1 1 1 0 0 1 1 1 1 1 1 1\n" +
            " 1 0 0 0 0 0 1 0 0 1 1 1 0 0 1 0 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 0 1 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 1 1 1 0 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 1 1 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 1 0 0 0 0 1 0 0 0 0 0 1\n" +
            " 1 1 1 1 1 1 1 0 1 0 1 0 1 0 1 1 1 1 1 1 1\n" +
            " 0 0 0 0 0 0 0 0 0 0 1 0 1 0 0 0 0 0 0 0 0\n" +
            " 0 0 1 0 1 1 1 0 1 1 0 0 1 1 0 0 0 1 0 0 1\n" +
            " 1 0 1 1 1 0 0 1 0 0 0 1 0 1 0 0 0 0 0 0 0\n" +
            " 0 0 1 1 0 0 1 0 1 0 0 0 1 0 1 0 1 0 1 1 0\n" +
            " 1 1 0 1 0 1 0 1 1 1 0 1 0 1 0 0 0 0 0 1 0\n" +
            " 0 0 1 1 0 1 1 1 1 0 0 0 1 0 1 0 1 1 1 1 0\n" +
            " 0 0 0 0 0 0 0 0 1 0 0 1 1 1 0 1 0 1 0 0 0\n" +
            " 1 1 1 1 1 1 1 0 0 0 1 0 1 0 1 1 0 0 0 0 1\n" +
            " 1 0 0 0 0 0 1 0 1 1 1 1 0 1 0 1 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 1 0 1 1 0 1 0 1 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 1 0 1 1 1 1 0 1 0 1 0\n" +
            " 1 0 1 1 1 0 1 0 1 0 0 0 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 1 1 0 1 1 0 1 0 0 0 1 1\n" +
            " 1 1 1 1 1 1 1 0 0 0 0 0 0 0 0 0 1 0 1 0 1\n" +
            ">>\n"
        assertEquals(expected, qrCode.toString())
    }

    @Test
    fun testEncodeWithVersion() {
        val qrCode = encodeQrSymbol(SymbolInput(ascii("ABCDEF"), null), QrErrorCorrection.H, minVersion = 7, maxVersion = 7)
        assertTrue(qrCode.toString().contains(" version: 7\n"))
    }

    @Test
    fun testEncodeWithVersionTooSmall() {
        val failure = assertFailsWith<EncodeFailure> {
            encodeQrSymbol(
                SymbolInput(ascii("THISMESSAGEISTOOLONGFORAQRCODEVERSION3"), null),
                QrErrorCorrection.H,
                minVersion = 3,
                maxVersion = 3,
            )
        }
        assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.QR_CODE), failure.error)
    }

    @Test
    fun testSimpleUTF8ECI() {
        val qrCode = encodeQrSymbol(SymbolInput(ascii("hello"), ECI_UTF_8), QrErrorCorrection.H)
        val expected = "<<\n" +
            " mode: BYTE\n" +
            " ecLevel: H\n" +
            " version: 1\n" +
            " maskPattern: 3\n" +
            " matrix:\n" +
            " 1 1 1 1 1 1 1 0 0 0 0 0 0 0 1 1 1 1 1 1 1\n" +
            " 1 0 0 0 0 0 1 0 0 0 1 0 1 0 1 0 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 0 1 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 1 0 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 1 0 1 0 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 0 0 0 1 0 1 0 0 0 0 0 1\n" +
            " 1 1 1 1 1 1 1 0 1 0 1 0 1 0 1 1 1 1 1 1 1\n" +
            " 0 0 0 0 0 0 0 0 1 1 1 0 0 0 0 0 0 0 0 0 0\n" +
            " 0 0 1 1 0 0 1 1 1 1 0 0 0 1 1 0 1 0 0 0 0\n" +
            " 0 0 1 1 1 0 0 0 0 0 1 1 0 0 0 1 0 1 1 1 0\n" +
            " 0 1 0 1 0 1 1 1 0 1 0 1 0 0 0 0 0 1 1 1 1\n" +
            " 1 1 0 0 1 0 0 1 1 0 0 1 1 1 1 0 1 0 1 1 0\n" +
            " 0 0 0 0 1 0 1 1 1 1 0 0 0 0 0 1 0 0 1 0 0\n" +
            " 0 0 0 0 0 0 0 0 1 1 1 1 0 0 1 1 1 0 0 0 1\n" +
            " 1 1 1 1 1 1 1 0 1 1 1 0 1 0 1 1 0 0 1 0 0\n" +
            " 1 0 0 0 0 0 1 0 0 0 1 0 0 1 1 1 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 0 0 0 0 1 1 0 0 0 0 0\n" +
            " 1 0 1 1 1 0 1 0 1 1 1 0 1 0 0 0 1 1 0 0 0\n" +
            " 1 0 1 1 1 0 1 0 1 1 0 0 0 1 0 0 1 0 0 0 0\n" +
            " 1 0 0 0 0 0 1 0 0 0 0 1 1 0 1 0 1 0 1 1 0\n" +
            " 1 1 1 1 1 1 1 0 0 1 0 1 1 1 0 1 1 0 0 0 0\n" +
            ">>\n"
        assertEquals(expected, qrCode.toString())
    }

    @Test
    fun testEncodeShiftjisNumeric() {
        // ZXing passes CHARACTER_SET=Shift_JIS; an ECI is only ever written before byte-mode data,
        // so the numeric symbol carries none. 20 is the Shift_JIS ECI designator.
        val qrCode = encodeQrSymbol(SymbolInput(ascii("0123"), 20), QrErrorCorrection.M)
        val expected = "<<\n" +
            " mode: NUMERIC\n" +
            " ecLevel: M\n" +
            " version: 1\n" +
            " maskPattern: 0\n" +
            " matrix:\n" +
            " 1 1 1 1 1 1 1 0 0 0 0 0 1 0 1 1 1 1 1 1 1\n" +
            " 1 0 0 0 0 0 1 0 1 1 0 1 0 0 1 0 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 1 0 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 0 1 0 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 1 0 1 1 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 1 0 1 0 0 1 0 0 0 0 0 1\n" +
            " 1 1 1 1 1 1 1 0 1 0 1 0 1 0 1 1 1 1 1 1 1\n" +
            " 0 0 0 0 0 0 0 0 0 1 1 0 0 0 0 0 0 0 0 0 0\n" +
            " 1 0 1 0 1 0 1 0 0 0 0 0 1 0 0 0 1 0 0 1 0\n" +
            " 0 0 0 0 0 0 0 1 1 0 1 1 0 1 0 1 0 1 0 1 0\n" +
            " 0 1 0 1 0 1 1 1 1 0 0 1 0 1 1 1 0 1 0 1 0\n" +
            " 0 1 1 1 0 0 0 0 0 0 1 1 1 1 0 1 1 1 0 1 0\n" +
            " 0 0 0 1 1 1 1 1 1 1 1 1 0 1 1 1 0 0 1 0 1\n" +
            " 0 0 0 0 0 0 0 0 1 1 0 0 0 0 1 0 0 0 1 1 0\n" +
            " 1 1 1 1 1 1 1 0 0 1 0 0 1 0 0 0 1 0 0 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 1 0 0 0 0 1 0 0 0 1 0 0\n" +
            " 1 0 1 1 1 0 1 0 1 1 0 0 1 0 1 0 1 0 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 1 1 0 1 0 1 0 1 0 1 0\n" +
            " 1 0 1 1 1 0 1 0 1 0 1 1 0 1 1 1 0 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 0 1 1 1 1 0 1 1 1 0 0 0\n" +
            " 1 1 1 1 1 1 1 0 1 0 1 1 0 1 1 1 0 1 1 0 1\n" +
            ">>\n"
        assertEquals(expected, qrCode.toString())
    }

    @Test
    fun testAppendModeInfo() {
        val bits = BitArray()
        appendModeInfo(QrMode.NUMERIC, bits)
        assertEquals(" ...X", bits.toString())
    }

    @Test
    fun testAppendLengthInfo() {
        var bits = BitArray()
        appendLengthInfo(
            1, // 1 letter (1/1).
            QrVersion.forNumber(1),
            QrMode.NUMERIC,
            bits,
        )
        assertEquals(" ........ .X", bits.toString()) // 10 bits.
        bits = BitArray()
        appendLengthInfo(
            2, // 2 letters (2/1).
            QrVersion.forNumber(10),
            QrMode.ALPHANUMERIC,
            bits,
        )
        assertEquals(" ........ .X.", bits.toString()) // 11 bits.
        bits = BitArray()
        appendLengthInfo(
            255, // 255 letter (255/1).
            QrVersion.forNumber(27),
            QrMode.BYTE,
            bits,
        )
        assertEquals(" ........ XXXXXXXX", bits.toString()) // 16 bits.
        // Too many letters for the count width.
        assertFailsWith<IllegalStateException> { appendLengthInfo(256, QrVersion.forNumber(9), QrMode.BYTE, BitArray()) }
    }

    @Test
    fun testAppendBytes() {
        // Should use appendNumericBytes.
        // 1 = 01 = 0001 in 4 bits.
        var bits = BitArray()
        appendBytes(ascii("1"), QrMode.NUMERIC, bits)
        assertEquals(" ...X", bits.toString())
        // Should use appendAlphanumericBytes.
        // A = 10 = 0xa = 001010 in 6 bits
        bits = BitArray()
        appendBytes(ascii("A"), QrMode.ALPHANUMERIC, bits)
        assertEquals(" ..X.X.", bits.toString())
        // Lower letters such as 'a' cannot be encoded in MODE_ALPHANUMERIC.
        assertFailsWith<IllegalArgumentException> { appendBytes(ascii("a"), QrMode.ALPHANUMERIC, bits) }
        // Should use append8BitBytes.
        // 0x61, 0x62, 0x63
        bits = BitArray()
        appendBytes(ascii("abc"), QrMode.BYTE, bits)
        assertEquals(" .XX....X .XX...X. .XX...XX", bits.toString())
        // Anything can be encoded in QRCode.MODE_8BIT_BYTE.
        appendBytes(byteArrayOf(0), QrMode.BYTE, bits)
        assertEquals(32, bits.size)
    }

    @Test
    fun testTerminateBits() {
        var v = BitArray()
        terminateBits(0, v)
        assertEquals("", v.toString())
        v = BitArray()
        terminateBits(1, v)
        assertEquals(" ........", v.toString())
        v = BitArray()
        v.appendBits(0, 3) // Append 000
        terminateBits(1, v)
        assertEquals(" ........", v.toString())
        v = BitArray()
        v.appendBits(0, 5) // Append 00000
        terminateBits(1, v)
        assertEquals(" ........", v.toString())
        v = BitArray()
        v.appendBits(0, 8) // Append 00000000
        terminateBits(1, v)
        assertEquals(" ........", v.toString())
        v = BitArray()
        terminateBits(2, v)
        assertEquals(" ........ XXX.XX..", v.toString())
        v = BitArray()
        v.appendBits(0, 1) // Append 0
        terminateBits(3, v)
        assertEquals(" ........ XXX.XX.. ...X...X", v.toString())
    }

    @Test
    fun testGetNumDataBytesAndNumECBytesForBlockID() {
        // Version 1-H.
        assertEquals(9 to 17, getNumDataBytesAndNumECBytesForBlockID(26, 9, 1, 0))

        // Version 3-H.  2 blocks.
        assertEquals(13 to 22, getNumDataBytesAndNumECBytesForBlockID(70, 26, 2, 0))
        assertEquals(13 to 22, getNumDataBytesAndNumECBytesForBlockID(70, 26, 2, 1))

        // Version 7-H. (4 + 1) blocks.
        assertEquals(13 to 26, getNumDataBytesAndNumECBytesForBlockID(196, 66, 5, 0))
        assertEquals(14 to 26, getNumDataBytesAndNumECBytesForBlockID(196, 66, 5, 4))

        // Version 40-H. (20 + 61) blocks.
        assertEquals(15 to 30, getNumDataBytesAndNumECBytesForBlockID(3706, 1276, 81, 0))
        assertEquals(16 to 30, getNumDataBytesAndNumECBytesForBlockID(3706, 1276, 81, 20))
        assertEquals(16 to 30, getNumDataBytesAndNumECBytesForBlockID(3706, 1276, 81, 80))
    }

    @Test
    fun testInterleaveWithECBytes() {
        var input = bits(32, 65, 205, 69, 41, 220, 46, 128, 236)
        var out = interleaveWithECBytes(input, 26, 9, 1)
        var expected = intArrayOf(
            // Data bytes.
            32, 65, 205, 69, 41, 220, 46, 128, 236,
            // Error correction bytes.
            42, 159, 74, 221, 244, 169, 239, 150, 138, 70,
            237, 85, 224, 96, 74, 219, 61,
        )
        assertEquals(expected.size, out.sizeInBytes)
        var outArray = IntArray(expected.size)
        out.toBytes(0, outArray, 0, expected.size)
        assertContentEquals(expected, outArray)
        // Numbers are from http://www.swetake.com/qr/qr8.html
        input = bits(
            67, 70, 22, 38, 54, 70, 86, 102, 118, 134, 150, 166, 182,
            198, 214, 230, 247, 7, 23, 39, 55, 71, 87, 103, 119, 135,
            151, 166, 22, 38, 54, 70, 86, 102, 118, 134, 150, 166,
            182, 198, 214, 230, 247, 7, 23, 39, 55, 71, 87, 103, 119,
            135, 151, 160, 236, 17, 236, 17, 236, 17, 236,
            17,
        )
        out = interleaveWithECBytes(input, 134, 62, 4)
        expected = intArrayOf(
            // Data bytes.
            67, 230, 54, 55, 70, 247, 70, 71, 22, 7, 86, 87, 38, 23, 102, 103, 54, 39,
            118, 119, 70, 55, 134, 135, 86, 71, 150, 151, 102, 87, 166,
            160, 118, 103, 182, 236, 134, 119, 198, 17, 150,
            135, 214, 236, 166, 151, 230, 17, 182,
            166, 247, 236, 198, 22, 7, 17, 214, 38, 23, 236, 39,
            17,
            // Error correction bytes.
            175, 155, 245, 236, 80, 146, 56, 74, 155, 165,
            133, 142, 64, 183, 132, 13, 178, 54, 132, 108, 45,
            113, 53, 50, 214, 98, 193, 152, 233, 147, 50, 71, 65,
            190, 82, 51, 209, 199, 171, 54, 12, 112, 57, 113, 155, 117,
            211, 164, 117, 30, 158, 225, 31, 190, 242, 38,
            140, 61, 179, 154, 214, 138, 147, 87, 27, 96, 77, 47,
            187, 49, 156, 214,
        )
        assertEquals(expected.size, out.sizeInBytes)
        outArray = IntArray(expected.size)
        out.toBytes(0, outArray, 0, expected.size)
        assertContentEquals(expected, outArray)
    }

    @Test
    fun testAppendNumericBytes() {
        // 1 = 01 = 0001 in 4 bits.
        var bits = BitArray()
        appendNumericBytes(ascii("1"), bits)
        assertEquals(" ...X", bits.toString())
        // 12 = 0xc = 0001100 in 7 bits.
        bits = BitArray()
        appendNumericBytes(ascii("12"), bits)
        assertEquals(" ...XX..", bits.toString())
        // 123 = 0x7b = 0001111011 in 10 bits.
        bits = BitArray()
        appendNumericBytes(ascii("123"), bits)
        assertEquals(" ...XXXX. XX", bits.toString())
        // 1234 = "123" + "4" = 0001111011 + 0100
        bits = BitArray()
        appendNumericBytes(ascii("1234"), bits)
        assertEquals(" ...XXXX. XX.X..", bits.toString())
        // Empty.
        bits = BitArray()
        appendNumericBytes(ascii(""), bits)
        assertEquals("", bits.toString())
    }

    @Test
    fun testAppendAlphanumericBytes() {
        // A = 10 = 0xa = 001010 in 6 bits
        var bits = BitArray()
        appendAlphanumericBytes(ascii("A"), bits)
        assertEquals(" ..X.X.", bits.toString())
        // AB = 10 * 45 + 11 = 461 = 0x1cd = 00111001101 in 11 bits
        bits = BitArray()
        appendAlphanumericBytes(ascii("AB"), bits)
        assertEquals(" ..XXX..X X.X", bits.toString())
        // ABC = "AB" + "C" = 00111001101 + 001100
        bits = BitArray()
        appendAlphanumericBytes(ascii("ABC"), bits)
        assertEquals(" ..XXX..X X.X..XX. .", bits.toString())
        // Empty.
        bits = BitArray()
        appendAlphanumericBytes(ascii(""), bits)
        assertEquals("", bits.toString())
        // Invalid data.
        assertFailsWith<IllegalArgumentException> { appendAlphanumericBytes(ascii("abc"), BitArray()) }
    }

    @Test
    fun testAppend8BitBytes() {
        // 0x61, 0x62, 0x63
        var bits = BitArray()
        append8BitBytes(ascii("abc"), bits)
        assertEquals(" .XX....X .XX...X. .XX...XX", bits.toString())
        // Empty.
        bits = BitArray()
        append8BitBytes(ascii(""), bits)
        assertEquals("", bits.toString())
    }

    // Numbers are from http://www.swetake.com/qr/qr3.html and
    // http://www.swetake.com/qr/qr9.html
    @Test
    fun testGenerateECBytes() {
        var dataBytes = intArrayOf(32, 65, 205, 69, 41, 220, 46, 128, 236)
        var ecBytes = generateECBytes(dataBytes, 17)
        var expected = intArrayOf(
            42, 159, 74, 221, 244, 169, 239, 150, 138, 70, 237, 85, 224, 96, 74, 219, 61,
        )
        assertContentEquals(expected, ecBytes)
        dataBytes = intArrayOf(67, 70, 22, 38, 54, 70, 86, 102, 118, 134, 150, 166, 182, 198, 214)
        ecBytes = generateECBytes(dataBytes, 18)
        expected = intArrayOf(
            175, 80, 155, 64, 178, 45, 214, 233, 65, 209, 12, 155, 117, 31, 140, 214, 27, 187,
        )
        assertContentEquals(expected, ecBytes)
        // High-order zero coefficient case.
        dataBytes = intArrayOf(32, 49, 205, 69, 42, 20, 0, 236, 17)
        ecBytes = generateECBytes(dataBytes, 17)
        expected = intArrayOf(
            0, 3, 130, 179, 194, 0, 55, 211, 110, 79, 98, 72, 170, 96, 211, 137, 213,
        )
        assertContentEquals(expected, ecBytes)
    }

    @Test
    fun testBugInBitVectorNumBytes() {
        // There was a bug in BitVector.sizeInBytes() that caused it to return a
        // smaller-by-one value (ex. 1465 instead of 1466) if the number of bits
        // in the vector is not 8-bit aligned.  In QRCodeEncoder::InitQRCode(),
        // BitVector::sizeInBytes() is used for finding the smallest QR Code
        // version that can fit the given data.  Hence there were corner cases
        // where we chose a wrong QR Code version that cannot fit the given
        // data.  Note that the issue did not occur with MODE_8BIT_BYTE, as the
        // bits in the bit vector are always 8-bit aligned.
        //
        // Before the bug was fixed, the following test didn't pass, because:
        //
        // - MODE_NUMERIC is chosen as all bytes in the data are '0'
        // - The 3518-byte numeric data needs 1466 bytes
        //   - 3518 / 3 * 10 + 7 = 11727 bits = 1465.875 bytes
        //   - 3 numeric bytes are encoded in 10 bits, hence the first
        //     3516 bytes are encoded in 3516 / 3 * 10 = 11720 bits.
        //   - 2 numeric bytes can be encoded in 7 bits, hence the last
        //     2 bytes are encoded in 7 bits.
        // - The version 27 QR Code with the EC level L has 1468 bytes for data.
        //   - 1828 - 360 = 1468
        // - In InitQRCode(), 3 bytes are reserved for a header.  Hence 1465 bytes
        //   (1468 -3) are left for data.
        // - Because of the bug in BitVector::sizeInBytes(), InitQRCode() determines
        //   the given data can fit in 1465 bytes, despite it needs 1466 bytes.
        // - Hence QRCodeEncoder.encode() failed and returned false.
        //   - To be precise, it needs 11727 + 4 (getMode info) + 14 (length info) =
        //     11745 bits = 1468.125 bytes are needed (i.e. cannot fit in 1468
        //     bytes).
        val symbol = encodeQrSymbol(SymbolInput(ByteArray(3518) { '0'.code.toByte() }, null), QrErrorCorrection.L)
        assertEquals(28, symbol.version.versionNumber)
    }
}
