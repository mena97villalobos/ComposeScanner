/*
 * Copyright 2009 ZXing authors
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
 * core/src/test/java/com/google/zxing/oned/EAN8WriterTestCase.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: the expected strings are ZXing's verbatim, compared with the encoder's modules after
 * trimming ZXing's margins; the illegal-character case expects the typed InvalidCharacter error.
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

/** ZXing's `EAN8WriterTestCase`, run against [encodeEan8]. */
class Ean8WriterTest {

    private fun doTest(content: String, encoding: String) {
        val result = encodeEan8(content)
        val expected: BarcodeMatrix = parseZxingOneD(encoding, BarcodeFormat.EAN_8)
        assertContentEquals(expected.modules(), result.modules(), content)
    }

    @Test
    fun testEncode() {
        val testStr = "0000001010001011010111101111010110111010101001110111001010001001011100101000000"
        doTest("96385074", testStr)
    }

    @Test
    fun testAddChecksumAndEncode() {
        val testStr = "0000001010001011010111101111010110111010101001110111001010001001011100101000000"
        doTest("9638507", testStr)
        assertEquals("96385074", encodeEan8("9638507").encodedContents)
    }

    @Test
    fun testEncodeIllegalCharacters() {
        val failure = assertFailsWith<EncodeFailure> { encodeEan8("96385abc") }
        assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.EAN_8, 5, 'a'.code), failure.error)
    }
}
