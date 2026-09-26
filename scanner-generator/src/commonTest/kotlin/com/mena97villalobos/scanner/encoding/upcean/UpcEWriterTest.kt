/*
 * Copyright 2016 ZXing authors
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
 * core/src/test/java/com/google/zxing/oned/UPCEWriterTestCase.java at tag zxing-3.5.4 (f651b0a0).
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

/** ZXing's `UPCEWriterTestCase`, run against [encodeUpcE]. */
class UpcEWriterTest {

    @Test
    fun testEncode() {
        doTest(
            "05096893",
            "0000000000010101110010100111000101101011110110111001011101010100000000000",
        )
    }

    @Test
    fun testEncodeSystem1() {
        doTest(
            "12345670",
            "0000000000010100100110111101010001101110010000101001000101010100000000000",
        )
    }

    @Test
    fun testAddChecksumAndEncode() {
        doTest(
            "0509689",
            "0000000000010101110010100111000101101011110110111001011101010100000000000",
        )
        assertEquals("05096893", encodeUpcE("0509689").encodedContents)
    }

    private fun doTest(content: String, encoding: String) {
        val result = encodeUpcE(content)
        val expected: BarcodeMatrix = parseZxingOneD(encoding, BarcodeFormat.UPC_E)
        assertContentEquals(expected.modules(), result.modules(), content)
    }

    @Test
    fun testEncodeIllegalCharacters() {
        val failure = assertFailsWith<EncodeFailure> { encodeUpcE("05096abc") }
        assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.UPC_E, 5, 'a'.code), failure.error)
    }
}
