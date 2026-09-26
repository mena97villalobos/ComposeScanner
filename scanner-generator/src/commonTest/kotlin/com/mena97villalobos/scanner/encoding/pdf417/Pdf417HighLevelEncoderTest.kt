/*
 * Copyright (C) 2014 ZXing authors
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
 * core/src/test/java/com/google/zxing/pdf417/encoder/PDF417EncoderTestCase.java at tag zxing-3.5.4
 * (f651b0a0). Changes: a Charset becomes the payload bytes plus an ECI (UTF-8 → ECI 26, CP437 →
 * ECI 0, ISO-8859-1 → none); expected codeword strings become IntArrays; WriterException checks
 * become InvalidCharacter/EmptyContents checks (and actually fail when nothing is thrown); the
 * autoECI calls are dropped (not ported); testDimensions' last case now yields a symbol that holds
 * the data; compaction, ECI and sub-mode vectors are added.
 */
package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encoding.ECI_UTF_8
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Pdf417HighLevelEncoderTest {

    /** ZXing's `PDF417PFX`: ECI 26 (UTF-8), then a latch to byte compaction. */
    private val pdf417Pfx = intArrayOf(927, 26, 901)

    private fun utf8(text: String, compaction: Pdf417Compaction): IntArray =
        pdf417EncodeHighLevel(text.encodeToByteArray(), compaction, ECI_UTF_8)

    private fun latin1Bytes(text: String): ByteArray = ByteArray(text.length) { text[it].code.toByte() }

    private fun codes(text: String): IntArray = IntArray(text.length) { text[it].code }

    private fun assertInvalidCharacter(index: Int, codePoint: Int, block: () -> Unit) {
        val failure = assertFailsWith<EncodeFailure> { block() }
        assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.PDF_417, index, codePoint), failure.error)
    }

    @Test
    fun testEncodeAuto() {
        val input = "ABCD"
        assertContentEquals(pdf417Pfx + codes(input), utf8(input, Pdf417Compaction.AUTO))
    }

    @Test
    fun testEncodeAutoWithSpecialChars() {
        // Just check if this does not throw an exception
        utf8("1%§s ?aG$", Pdf417Compaction.AUTO)
        utf8("日本語", Pdf417Compaction.AUTO)
        utf8("₸ 5555", Pdf417Compaction.AUTO)
        utf8("€ 123,45", Pdf417Compaction.AUTO)
        utf8("€ 123,45", Pdf417Compaction.BYTE)
        utf8("123,45", Pdf417Compaction.TEXT)

        // Greek alphabet: αßΓπΣ in CP437, whose ECI is 0
        val cp437Array = byteArrayOf(224.toByte(), 225.toByte(), 226.toByte(), 227.toByte(), 228.toByte())
        pdf417EncodeHighLevel(cp437Array, Pdf417Compaction.AUTO, 0)
        pdf417EncodeHighLevel(cp437Array, Pdf417Compaction.BYTE, 0)

        // detect when a TEXT Compaction is applied to a non text input: € is E2 82 AC in UTF-8
        assertInvalidCharacter(0, 0xE2) { utf8("€ 123,45", Pdf417Compaction.TEXT) }

        // detect when a TEXT Compaction is applied to a non text input
        assertInvalidCharacter(7, 128) {
            pdf417EncodeHighLevel(latin1Bytes("Hello! " + 128.toChar()), Pdf417Compaction.TEXT, null)
        }

        // https://github.com/zxing/zxing/issues/1761: € is A4 in ISO-8859-15
        assertInvalidCharacter(0, 0xA4) {
            buildPdf417Symbol(
                input = SymbolInput(byteArrayOf(0xA4.toByte()) + " 123,45".encodeToByteArray(), null),
                errorCorrectionLevel = 4,
                dimensions = Pdf417Dimensions(7, 7, 1, 300),
                compact = false,
                compaction = Pdf417Compaction.TEXT,
            )
        }
    }

    @Test
    fun testCheckCharset() {
        val input = codes("Hello!")

        // no exception
        checkCharset(input, 255)
        checkCharset(input, 1255)
        checkCharset(input, 111)

        // should throw an exception for character 'o' because it exceeds upper limit 110
        assertInvalidCharacter(4, 111) { checkCharset(input, 110) }
    }

    @Test
    fun testEncodeIso88591WithSpecialChars() {
        // Just check if this does not throw an exception; ISO-8859-1 is the default, so no ECI
        val encoded = pdf417EncodeHighLevel(latin1Bytes("asdfg§asd"), Pdf417Compaction.AUTO, null)
        assertTrue(ECI_CHARSET !in encoded)
    }

    @Test
    fun testEncodeText() {
        val encoded = utf8("ABCD", Pdf417Compaction.TEXT)
        assertContentEquals(intArrayOf(0x39F, 0x1A, 1, '?'.code), encoded)
    }

    @Test
    fun testEncodeNumeric() {
        val encoded = utf8("1234", Pdf417Compaction.NUMERIC)
        assertContentEquals(intArrayOf(0x39F, 0x1A, 0x386, '\u000C'.code, 0x1B2), encoded)
    }

    @Test
    fun testEncodeByte() {
        val encoded = utf8("abcd", Pdf417Compaction.BYTE)
        assertContentEquals(intArrayOf(0x39F, 0x1A, 0x385) + codes("abcd"), encoded)
    }

    @Test
    fun testEncodeEmptyString() {
        val failure = assertFailsWith<EncodeFailure> {
            pdf417EncodeHighLevel(ByteArray(0), Pdf417Compaction.AUTO, null)
        }
        assertEquals(BarcodeEncodingError.EmptyContents(BarcodeFormat.PDF_417), failure.error)
    }

    @Test
    fun testDimensions() {
        // test https://github.com/zxing/zxing/issues/1831
        val input = "0000000001000000022200000003330444400888888881010101010"
        testDimensions(input, Pdf417Dimensions(1, 30, 7, 10))
        testDimensions(input, Pdf417Dimensions(1, 40, 1, 7))
        testDimensions(input, Pdf417Dimensions(10, 30, 1, 5))
        testDimensions(input, Pdf417Dimensions(1, 3, 1, 15))
        testDimensions(input, Pdf417Dimensions(5, 30, 7, 7))
        testDimensions(input, Pdf417Dimensions(12, 12, 1, 17))
        // ZXing picks 1 × 7 here, too small for the 29 codewords (its symbol does not decode).
        testDimensions(input, Pdf417Dimensions(1, 30, 7, 7))
    }

    private fun testDimensions(input: String, dimensions: Pdf417Dimensions) {
        val sourceCodeWords = 20
        val errorCorrectionCodeWords = 8

        val calculated = determineDimensions(dimensions, sourceCodeWords, errorCorrectionCodeWords)

        assertNotNull(calculated)
        assertTrue(dimensions.minCols <= calculated.columns)
        assertTrue(dimensions.maxCols >= calculated.columns)
        assertTrue(dimensions.minRows <= calculated.rows)
        assertTrue(dimensions.maxRows >= calculated.rows)
        assertTrue(calculated.columns * calculated.rows >= sourceCodeWords + 1 + errorCorrectionCodeWords)

        // PDF417Writer's default error correction level is 2 (8 codewords)
        val symbol = buildPdf417Symbol(SymbolInput(input.encodeToByteArray(), null), 2, dimensions, compact = false)
        assertEquals(calculated, Pdf417Size(symbol.columns, symbol.rows))
        assertEquals(symbol.columns * symbol.rows, symbol.codewords.size)
    }

    // ---- Additions: compaction, sub-mode and ECI vectors ----

    @Test
    fun fortyFourDigitsBecomeNumericLatchPlusFifteenCodewords() {
        val digits = "12345678901234567890123456789012345678901234"
        val encoded = pdf417EncodeHighLevel(digits.encodeToByteArray(), Pdf417Compaction.AUTO, null)
        assertEquals(16, encoded.size)
        assertEquals(LATCH_TO_NUMERIC, encoded[0])
        assertTrue(encoded.drop(1).all { it in 0..899 })
    }

    @Test
    fun numericGroupIsBase900OfOnePrefixedDigits() {
        // "1" + "000213298174000" = 1000213298174000 = 1·900^5 + 624·900^4 + 434·900^3 + 632·900^2 + 282·900 + 200
        // (ISO/IEC 15438 Annex D worked example), preceded here by the latch because it is ≥ 13 digits.
        val encoded = pdf417EncodeHighLevel("000213298174000".encodeToByteArray(), Pdf417Compaction.AUTO, null)
        assertContentEquals(intArrayOf(LATCH_TO_NUMERIC, 1, 624, 434, 632, 282, 200), encoded)
    }

    @Test
    fun thirteenDigitsLatchToNumericButTwelveStayText() {
        val thirteen = pdf417EncodeHighLevel("ab1234567890123".encodeToByteArray(), Pdf417Compaction.AUTO, null)
        assertTrue(LATCH_TO_NUMERIC in thirteen)
        val twelve = pdf417EncodeHighLevel("ab123456789012".encodeToByteArray(), Pdf417Compaction.AUTO, null)
        assertTrue(LATCH_TO_NUMERIC !in twelve)
    }

    @Test
    fun textSubModesPackTwoValuesPerCodeword() {
        // "Ab1!" in Alpha: A=0; ll=27, b=1; ml=28, 1=1; ps=29, !=10 → 0·30+27, 1·30+28, 1·30+29, 10·30+29(ps pad)
        val encoded = pdf417EncodeHighLevel("Ab1!".encodeToByteArray(), Pdf417Compaction.TEXT, null)
        assertContentEquals(intArrayOf(27, 58, 59, 329), encoded)
    }

    @Test
    fun singleNonTextByteBetweenTextRunsIsAByteShift() {
        val encoded = pdf417EncodeHighLevel(latin1Bytes("ABCDEéFGHIJ"), Pdf417Compaction.AUTO, null)
        // ZXing binary runs extend to the end unless 13 digits follow, so é starts a 6-byte latch
        assertEquals(LATCH_TO_BYTE, encoded[3])
        val shifted = pdf417EncodeHighLevel(latin1Bytes("ABCDEé"), Pdf417Compaction.AUTO, null)
        assertContentEquals(intArrayOf(1, 63, 149, SHIFT_TO_BYTE, 0xE9), shifted)
    }

    @Test
    fun byteCompactionPacksSixBytesIntoFiveCodewords() {
        val bytes = ByteArray(6) { 0xFF.toByte() }
        val encoded = pdf417EncodeHighLevel(bytes, Pdf417Compaction.BYTE, null)
        // 2^48 − 1 = 281474976710655 in base 900
        assertContentEquals(intArrayOf(LATCH_TO_BYTE, 429, 11, 71, 222, 855), encoded)
        val seven = pdf417EncodeHighLevel(bytes + 0x41, Pdf417Compaction.BYTE, null)
        assertContentEquals(intArrayOf(LATCH_TO_BYTE_PADDED, 429, 11, 71, 222, 855, 0x41), seven)
    }

    @Test
    fun eciDesignatorsUseTheirIsoForms() {
        val a = byteArrayOf('A'.code.toByte())
        assertContentEquals(intArrayOf(ECI_CHARSET, 26), pdf417EncodeHighLevel(a, Pdf417Compaction.AUTO, 26).copyOf(2))
        assertContentEquals(intArrayOf(ECI_CHARSET, 3), pdf417EncodeHighLevel(a, Pdf417Compaction.AUTO, 3).copyOf(2))
        assertContentEquals(
            intArrayOf(ECI_GENERAL_PURPOSE, 0, 0),
            pdf417EncodeHighLevel(a, Pdf417Compaction.AUTO, 900).copyOf(3),
        )
        assertContentEquals(
            intArrayOf(ECI_GENERAL_PURPOSE, 899, 899),
            pdf417EncodeHighLevel(a, Pdf417Compaction.AUTO, 810899).copyOf(3),
        )
        assertContentEquals(
            intArrayOf(ECI_USER_DEFINED, 5),
            pdf417EncodeHighLevel(a, Pdf417Compaction.AUTO, 810905).copyOf(2),
        )
        assertFailsWith<IllegalArgumentException> { pdf417EncodeHighLevel(a, Pdf417Compaction.AUTO, 811800) }
    }

    @Test
    fun forcedModesRejectWhatTheyCannotEncode() {
        assertInvalidCharacter(1, 1) { pdf417EncodeHighLevel(byteArrayOf(65, 1), Pdf417Compaction.TEXT, null) }
        assertInvalidCharacter(2, 'x'.code) {
            pdf417EncodeHighLevel("12x".encodeToByteArray(), Pdf417Compaction.NUMERIC, null)
        }
    }
}
