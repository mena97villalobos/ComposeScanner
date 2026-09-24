/*
 * Copyright 2010 ZXing authors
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
 * core/src/test/java/com/google/zxing/oned/UPCAWriterTestCase.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: the expected strings are ZXing's verbatim, compared with the encoder's modules after
 * trimming ZXing's margins; an illegal-character case expecting the typed InvalidCharacter error is added.
 */
package com.mena97villalobos.scanner.encoding.upcean

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.testing.modules
import com.mena97villalobos.scanner.testing.parseZxingOneD
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** ZXing's `UPCAWriterTestCase`, run against [encodeUpcA]. */
class UpcAWriterTest {

    private fun doTest(content: String, encoding: String) {
        val result = encodeUpcA(content)
        val expected: BarcodeMatrix = parseZxingOneD(encoding, BarcodeFormat.UPC_A)
        assertContentEquals(expected.modules(), result.modules(), content)
    }

    @Test
    fun testEncode() {
        val testStr =
            "00001010100011011011101100010001011010111101111010101011100101110100100111011001101101100101110010100000"
        doTest("485963095124", testStr)
    }

    @Test
    fun testAddChecksumAndEncode() {
        val testStr =
            "00001010011001001001101111010100011011000101011110101010001001001000111010011100101100110110110010100000"
        doTest("12345678901", testStr)
        assertEquals("123456789012", encodeUpcA("12345678901").encodedContents)
    }

    @Test
    fun illegalCharactersAreReportedForUpcA() {
        // Not in ZXing's test case (UPCAWriter delegates to EAN13Writer): the index is relative to
        // the UPC-A contents, not to the EAN-13 form with the implicit leading 0.
        val failure = assertFailsWith<EncodeFailure> { encodeUpcA("4859630951ab") }
        assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.UPC_A, 10, 'a'.code), failure.error)
    }
}
