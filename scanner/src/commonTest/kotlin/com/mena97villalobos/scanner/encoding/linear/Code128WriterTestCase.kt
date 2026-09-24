/*
 * Copyright 2014 ZXing authors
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
 * core/src/test/java/com/google/zxing/oned/Code128WriterTestCase.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: the fast-encoder goldens only; the FNC-escape cases now expect InvalidCharacter (spec
 * B.3 #3) and the forced-set failures expect typed errors; the compact-encoder comparisons and the
 * reader loopbacks moved to androidHostTest (Code128WriterLoopbackTestCase).
 */
package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.Code128CodeSet
import com.mena97villalobos.scanner.Code128Options
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests [encodeCode128].
 */
class Code128WriterTestCase {

    @Test
    fun testEncodeWithFunc3() {
        // ZXing encodes "\u00f3" as FNC3; the port rejects every character above 127.
        assertRejected("\u00f3" + "123", 0)
    }

    @Test
    fun testEncodeWithFunc2() {
        assertRejected("\u00f2" + "123", 0)
    }

    @Test
    fun testEncodeWithFunc1() {
        assertRejected("\u00f1" + "123", 0)
    }

    @Test
    fun testRoundtrip() {
        assertRejected("\u00f1" + "10958" + "\u00f1" + "17160526", 0)
    }

    @Test
    fun testEncodeWithFunc4() {
        assertRejected("\u00f4" + "123", 0)
    }

    @Test
    fun testEncodeWithFncsAndNumberInCodesetA() {
        assertRejected("\n" + "\u00f1" + "\u00f4" + "1" + "\n", 1)
    }

    @Test
    fun testEncodeSwitchBetweenCodesetsAAndB() {
        // start with A switch to B and back to A
        testEncode(
            "\u0000ABab\u0010",
            QUIET_SPACE + START_CODE_A +
                // "\0"            "A"             "B"             Switch to B     "a"             "b"
                "10100001100" + "10100011000" + "10001011000" + SWITCH_CODE_B + "10010110000" + "10010000110" +
                // Switch to A    "\u0010"        check digit
                SWITCH_CODE_A + "10100111100" + "11001110100" + STOP + QUIET_SPACE,
        )

        // start with B switch to A and back to B
        // the compact encoder encodes this shorter as STARTB,a,b,SHIFT,NUL,a,b
        testEncode(
            "ab\u0000ab",
            QUIET_SPACE + START_CODE_B +
                //  "a"             "b"            Switch to A     "\0"           Switch to B
                "10010110000" + "10010000110" + SWITCH_CODE_A + "10100001100" + SWITCH_CODE_B +
                //  "a"             "b"            check digit
                "10010110000" + "10010000110" + "11010001110" + STOP + QUIET_SPACE,
        )
    }

    private fun testEncode(toEncode: String, expected: String) {
        val result = encodeCode128(toEncode, Code128Options.Default)
        assertZxingGolden(expected, result, toEncode)
    }

    @Test
    fun testEncodeWithForcedCodeSetFailureCodeSetABadCharacter() {
        // Lower case characters should not be accepted when the code set is forced to A.
        val toEncode = "ASDFx0123"
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 4, 'x'.code),
            encodeFailure { encodeCode128(toEncode, Code128Options(Code128CodeSet.A)) },
        )
    }

    @Test
    fun testEncodeWithForcedCodeSetFailureCodeSetBBadCharacter() {
        // Java's "\00123" is the octal escape \001 followed by "23".
        val toEncode = "ASdf\u000123"
        // Characters with ASCII value below 32 should not be accepted when the code set is forced to B.
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 4, 1),
            encodeFailure { encodeCode128(toEncode, Code128Options(Code128CodeSet.B)) },
        )
    }

    @Test
    fun testEncodeWithForcedCodeSetFailureCodeSetCBadCharactersNonNum() {
        val toEncode = "123a5678"
        // Non-digit characters should not be accepted when the code set is forced to C.
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 3, 'a'.code),
            encodeFailure { encodeCode128(toEncode, Code128Options(Code128CodeSet.C)) },
        )
    }

    @Test
    fun testEncodeWithForcedCodeSetFailureCodeSetCBadCharactersFncCode() {
        val toEncode = "123\u00f2a678"
        // Function codes other than 1 should not be accepted when the code set is forced to C.
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 3, 0xF2),
            encodeFailure { encodeCode128(toEncode, Code128Options(Code128CodeSet.C)) },
        )
    }

    @Test
    fun testEncodeWithForcedCodeSetFailureCodeSetCWrongAmountOfDigits() {
        val toEncode = "123456789"
        // An uneven amount of digits should not be accepted when the code set is forced to C.
        assertEquals(
            BarcodeEncodingError.InvalidLength(BarcodeFormat.CODE_128, 9),
            encodeFailure { encodeCode128(toEncode, Code128Options(Code128CodeSet.C)) },
        )
    }

    @Test
    fun testEncodeWithForcedCodeSetFailureCodeSetA() {
        val toEncode = "AB123"
        //                          would default to B   "A"             "B"             "1"
        val expected = QUIET_SPACE + START_CODE_A + "10100011000" + "10001011000" + "10011100110" +
            // "2"             "3"           check digit 10
            "11001110010" + "11001011100" + "11001000100" + STOP + QUIET_SPACE

        val result = encodeCode128(toEncode, Code128Options(Code128CodeSet.A))
        assertZxingGolden(expected, result)
    }

    @Test
    fun testEncodeWithForcedCodeSetFailureCodeSetB() {
        val toEncode = "1234"
        //                          would default to C   "1"             "2"             "3"
        val expected = QUIET_SPACE + START_CODE_B + "10011100110" + "11001110010" + "11001011100" +
            // "4"           check digit 88
            "11001001110" + "11110010010" + STOP + QUIET_SPACE

        val result = encodeCode128(toEncode, Code128Options(Code128CodeSet.B))
        assertZxingGolden(expected, result)
    }

    /** The escape at [index] of [toEncode] is reported instead of being encoded as a function code. */
    private fun assertRejected(toEncode: String, index: Int) {
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, index, toEncode[index].code),
            encodeFailure { encodeCode128(toEncode, Code128Options.Default) },
        )
    }

    private companion object {
        const val START_CODE_A = "11010000100"
        const val START_CODE_B = "11010010000"
        const val SWITCH_CODE_A = "11101011110"
        const val SWITCH_CODE_B = "10111101110"
        const val QUIET_SPACE = "00000"
        const val STOP = "1100011101011"
    }
}
