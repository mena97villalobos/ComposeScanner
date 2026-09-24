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
 * Changes: only the fast-encoder half of the cases that compare the fast and compact encoders
 * (the compact MinimalEncoder is not ported): the reader loopback, plus equality with ZXing's
 * fast writer; the goldens are in commonTest (Code128WriterTestCase).
 */
package com.mena97villalobos.scanner.encoding.linear

import com.google.zxing.BarcodeFormat
import com.google.zxing.common.BitArray
import com.google.zxing.oned.Code128Reader
import com.google.zxing.oned.Code128Writer
import com.mena97villalobos.scanner.Code128Options
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests [encodeCode128] against ZXing's [Code128Reader] and [Code128Writer].
 */
class Code128WriterLoopbackTestCase {

    @Test
    fun testLongCompact() {
        // test longest possible input
        val toEncode = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
        encode(toEncode, toEncode)
    }

    @Test
    fun testShift() {
        // the fast algorithm doesn't make use of SHIFT
        val toEncode = "a\na\na\na\na\na\na\na\na\na\na\na\na\na\na\na\na\na\na\na\na\na\na\na\n"
        encode(toEncode, toEncode)
    }

    @Test
    fun testDigitMixCompaction() {
        val toEncode = "A1A12A123A1234A12345AA1AA12AA123AA1234AA1235"
        encode(toEncode, toEncode)
    }

    @Test
    fun testCompaction1() {
        val toEncode = "AAAAAAAAAAA12AAAAAAAAA"
        encode(toEncode, toEncode)
    }

    @Test
    fun testCompaction2() {
        val toEncode = "AAAAAAAAAAA1212aaaaaaaaa"
        encode(toEncode, toEncode)
    }

    @Test
    fun testEncodeSwitchBetweenCodesetsAAndB() {
        encode("\u0000ABab\u0010", "\u0000ABab\u0010")
        encode("ab\u0000ab", "ab\u0000ab")
    }

    private fun encode(toEncode: String, expectedLoopback: String) {
        val encResult = encodeCode128(toEncode, Code128Options.Default)
        // the same modules as ZXing's fast writer, margins trimmed
        val zxing = Code128Writer().encode(toEncode, BarcodeFormat.CODE_128, 0, 0)
        val zxingBits = buildString { for (x in 0 until zxing.width) append(if (zxing.get(x, 0)) '1' else '0') }
        assertZxingGolden(zxingBits, encResult, toEncode)

        // loopback through the reader, on a row with ZXing's 5-module margins
        val row = BitArray(encResult.width + 10)
        for (x in 0 until encResult.width) if (encResult[x, 0]) row.set(x + 5)
        val rtResult = Code128Reader().decodeRow(0, row, null)
        assertEquals(expectedLoopback, rtResult.text)
    }
}
