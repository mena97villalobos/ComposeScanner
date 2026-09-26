/*
 * Copyright 2006 Jeremias Maerki.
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
 * core/src/test/java/com/google/zxing/datamatrix/encoder/ErrorCorrectionTestCase.java at tag
 * zxing-3.5.4 (f651b0a0). Changes: testRS is kept as is; the generator, interleave and 144×144
 * rotation tests are new.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.encoding.common.Fields
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** ECC 200 Reed-Solomon words and their interleave, including the 144×144 rotation (B.3 #1). */
class DmErrorCorrectionTest {

    @Test
    fun testRS() {
        // Sample from Annexe R in ISO/IEC 16022:2000(E)
        var cw = intArrayOf(142, 164, 186)
        val symbolInfo = assertNotNull(DmSymbolInfo.lookup(3))
        var s = DmErrorCorrection.encodeEcc200(cw, symbolInfo)
        assertEquals("142 164 186 114 25 5 88 102", s.joinToString(" "))

        // "A" encoded (ASCII encoding + 2 padding characters)
        cw = intArrayOf(66, 129, 70)
        s = DmErrorCorrection.encodeEcc200(cw, symbolInfo)
        assertEquals("66 129 70 138 234 82 82 95", s.joinToString(" "))
    }

    /** The first and last rows of ZXing's `ErrorCorrection.FACTORS`, derived here from GF(256)/0x12D. */
    @Test
    fun derivedGeneratorMatchesKnownFactors() {
        assertContentEquals(intArrayOf(228, 48, 15, 111, 62), DmErrorCorrection.factors(5))
        assertContentEquals(intArrayOf(23, 68, 144, 134, 240, 92, 254), DmErrorCorrection.factors(7))
        val last = DmErrorCorrection.factors(68)
        assertEquals(68, last.size)
        assertContentEquals(intArrayOf(220, 228, 173, 89), last.copyOf(4))
        assertContentEquals(intArrayOf(96, 103, 82, 186), last.copyOfRange(64, 68))
        // g(0) is the product of the roots α¹..α⁵, α¹⁵.
        assertEquals(Fields.DM_256.exp(15), DmErrorCorrection.factors(5)[0])
    }

    /** Every EC block of every size is a Reed-Solomon code word: its syndromes at α¹..αᵏ vanish. */
    @Test
    fun everyBlockOfEverySizeIsACodeword() {
        for (info in DM_PROD_SYMBOLS) {
            val data = IntArray(info.dataCapacity) { (it * 37 + info.dataCapacity) % 256 }
            val all = DmErrorCorrection.encodeEcc200(data, info)
            val blocks = info.interleavedBlockCount
            val rotation = if (info is DmSymbolInfo144) DmErrorCorrection.EC_ROTATION_144 else 0
            for (b in 0 until blocks) {
                val blockData = (b until info.dataCapacity step blocks).map { all[it] }
                val column = (b + rotation) % blocks
                val blockEc = (0 until info.errorLengthForInterleavedBlock(b + 1)).map { all[info.dataCapacity + it * blocks + column] }
                val word = blockData + blockEc
                for (i in 1..blockEc.size) {
                    val root = Fields.DM_256.exp(i)
                    var syndrome = 0
                    for (c in word) syndrome = Fields.DM_256.multiply(syndrome, root) xor c
                    assertEquals(0, syndrome, "syndrome $i of block $b of $info")
                }
            }
        }
    }

    /** B.3 #1: EC codeword i of block b of 144×144 sits at 1558 + 10·i + (b + 2) mod 10. */
    @Test
    fun ecInterleaveOf144IsRotatedByTwoBlocks() {
        val info = DM_PROD_SYMBOLS.last()
        val data = IntArray(info.dataCapacity) { (it * 101 + 7) % 256 }
        val rotated = DmErrorCorrection.encodeEcc200(data, info)
        val plain = DmErrorCorrection.encodeEcc200(data, info, rotate144 = false)
        assertContentEquals(data, rotated.copyOf(1558))
        assertContentEquals(data, plain.copyOf(1558))
        for (b in 0 until 10) {
            val blockData = (b until 1558 step 10).map { data[it] }.toIntArray()
            assertEquals(if (b < 8) 156 else 155, blockData.size)
            val ecc = DmErrorCorrection.createEccBlock(blockData, 62)
            for (i in 0 until 62) {
                assertEquals(ecc[i], rotated[1558 + 10 * i + (b + 2) % 10], "rotated EC $i of block $b")
                assertEquals(ecc[i], plain[1558 + 10 * i + b], "ZXing 3.5.4 EC $i of block $b")
            }
        }
        // The rotation only permutes the EC part; the other sizes ignore the flag.
        assertEquals(rotated.sorted(), plain.sorted())
        for (info2 in DM_PROD_SYMBOLS.dropLast(1)) {
            val d = IntArray(info2.dataCapacity) { it % 256 }
            assertContentEquals(DmErrorCorrection.encodeEcc200(d, info2), DmErrorCorrection.encodeEcc200(d, info2, rotate144 = false))
        }
    }
}
