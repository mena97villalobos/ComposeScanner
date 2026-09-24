/*
 * Copyright 2011 ZXing authors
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
 * core/src/test/java/com/google/zxing/oned/CodaBarWriterTestCase.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: run at wideToNarrow = 2 (ZXing's ratio); the alias case also checks the normalised text.
 */
package com.mena97villalobos.scanner.encoding.linear

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests [encodeCodabar].
 *
 * Original authors: dsbnatut@gmail.com (Kazuki Nishiura), Sean Owen.
 */
class CodaBarWriterTestCase {

    @Test
    fun testEncode() {
        doTest(
            "B515-3/B",
            "00000" +
                "1001001011" + "0110101001" + "0101011001" + "0110101001" + "0101001101" +
                "0110010101" + "01101101011" + "01001001011" +
                "00000",
        )
    }

    @Test
    fun testEncode2() {
        doTest(
            "T123T",
            "00000" +
                "1011001001" + "0101011001" + "0101001011" + "0110010101" + "01011001001" +
                "00000",
        )
    }

    @Test
    fun testAltStartEnd() {
        assertEquals(encode("T123456789-\$T").rowBits(), encode("A123456789-\$A").rowBits())
        assertEquals("A123456789-\$A", encode("T123456789-\$T").encodedContents)
    }

    private fun doTest(input: String, expected: String) {
        val result = encode(input)
        assertZxingGolden(expected, result, input)
    }

    private fun encode(input: String) = encodeCodabar(input, wideToNarrow = 2)
}
