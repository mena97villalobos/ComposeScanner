/*
 * Copyright 2017 ZXing authors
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
 * core/src/test/java/com/google/zxing/oned/ITFWriterTestCase.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: the illegal-character case expects a typed InvalidCharacter error.
 */
package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeFormat
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests [encodeItf].
 */
class ITFWriterTestCase {

    @Test
    fun testEncode() {
        doTest(
            "00123456789012",
            "0000010101010111000111000101110100010101110001110111010001010001110100011" +
                "100010101000101011100011101011101000111000101110100010101110001110100000",
        )
    }

    private fun doTest(input: String, expected: String) {
        val result = encodeItf(input)
        assertZxingGolden(expected, result, input)
    }

    @Test
    fun testEncodeIllegalCharacters() {
        assertEquals(
            invalidCharacterError(BarcodeFormat.ITF, 11, 'a'.code),
            encodeFailure { encodeItf("00123456789abc") },
        )
    }
}
