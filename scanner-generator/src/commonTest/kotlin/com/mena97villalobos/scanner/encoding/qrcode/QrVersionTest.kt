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
 * core/src/test/java/com/google/zxing/qrcode/decoder/VersionTestCase.java (testBadVersion,
 * testVersionForNumber), core/src/test/java/com/google/zxing/qrcode/decoder/ModeTestCase.java
 * (testCharacterCount without Kanji; testForBits as modeIndicators) and
 * core/src/test/java/com/google/zxing/qrcode/decoder/ErrorCorrectionLevelTestCase.java
 * (testForBits as errorCorrectionFormatBits) at tag zxing-3.5.4 (f651b0a0). Changes: the two
 * testForBits cases are inverted (the encoder maps a mode or level to its bits, not bits back);
 * the decoder-only cases are not ported; ISO/IEC 18004 structure checks (data module count,
 * remainder bits, block grouping) added.
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.QrErrorCorrection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class QrVersionTest {

    @Test
    fun testBadVersion() {
        assertFailsWith<IllegalArgumentException> { QrVersion.forNumber(0) }
        assertFailsWith<IllegalArgumentException> { QrVersion.forNumber(41) }
    }

    @Test
    fun testVersionForNumber() {
        for (i in 1..40) {
            val version = QrVersion.forNumber(i)
            assertEquals(i, version.versionNumber)
            if (i > 1) {
                assertTrue(version.alignmentPatternCenters.isNotEmpty())
                // The outer alignment centres sit on the timing pattern and 7 modules from the far edge.
                assertEquals(6, version.alignmentPatternCenters.first())
                assertEquals(4 * i + 17 - 7, version.alignmentPatternCenters.last())
            } else {
                assertTrue(version.alignmentPatternCenters.isEmpty())
            }
            assertEquals(4 * i + 17, version.dimensionForVersion)
            assertEquals(i.toString(), version.toString())
        }
    }

    @Test
    fun testCharacterCount() {
        // Spot check a few values
        assertEquals(10, QrMode.NUMERIC.getCharacterCountBits(QrVersion.forNumber(5)))
        assertEquals(12, QrMode.NUMERIC.getCharacterCountBits(QrVersion.forNumber(26)))
        assertEquals(14, QrMode.NUMERIC.getCharacterCountBits(QrVersion.forNumber(40)))
        assertEquals(9, QrMode.ALPHANUMERIC.getCharacterCountBits(QrVersion.forNumber(6)))
        assertEquals(8, QrMode.BYTE.getCharacterCountBits(QrVersion.forNumber(7)))
        // The width boundaries: versions 9/10 and 26/27.
        assertEquals(listOf(10, 12, 12, 14), listOf(9, 10, 26, 27).map { QrMode.NUMERIC.getCharacterCountBits(QrVersion.forNumber(it)) })
        assertEquals(listOf(9, 11, 11, 13), listOf(9, 10, 26, 27).map { QrMode.ALPHANUMERIC.getCharacterCountBits(QrVersion.forNumber(it)) })
        assertEquals(listOf(8, 16, 16, 16), listOf(9, 10, 26, 27).map { QrMode.BYTE.getCharacterCountBits(QrVersion.forNumber(it)) })
    }

    @Test
    fun modeIndicators() {
        assertEquals(0x1, QrMode.NUMERIC.bits)
        assertEquals(0x2, QrMode.ALPHANUMERIC.bits)
        assertEquals(0x4, QrMode.BYTE.bits)
        assertEquals(0x7, QrMode.ECI.bits)
    }

    @Test
    fun errorCorrectionFormatBits() {
        // ISO/IEC 18004 Table 12 (ZXing's ErrorCorrectionLevelTestCase.testForBits, inverted).
        assertEquals(0, QrErrorCorrection.M.formatBits)
        assertEquals(1, QrErrorCorrection.L.formatBits)
        assertEquals(2, QrErrorCorrection.H.formatBits)
        assertEquals(3, QrErrorCorrection.Q.formatBits)
    }

    @Test
    fun codewordsFillTheDataAreaExactly() {
        // ISO/IEC 18004 Table 1: the modules left after the function patterns are the codewords
        // plus 0, 3, 4 or 7 remainder bits.
        fun remainderBits(version: Int): Int = when (version) {
            1 -> 0
            in 2..6 -> 7
            in 7..13 -> 0
            in 14..20 -> 3
            in 21..27 -> 4
            in 28..34 -> 3
            else -> 0
        }
        for (v in 1..40) {
            val dataModules = qrFunctionModules(v).count { !it }
            assertEquals(QrVersion.forNumber(v).totalCodewords * 8 + remainderBits(v), dataModules, "version $v")
        }
        // Spot checks against ISO/IEC 18004 Table 1.
        assertEquals(26, QrVersion.forNumber(1).totalCodewords)
        assertEquals(196, QrVersion.forNumber(7).totalCodewords)
        assertEquals(3706, QrVersion.forNumber(40).totalCodewords)
    }

    @Test
    fun blockGroupsMatchTheDerivedSplit() {
        // Every level's block table must be exactly what getNumDataBytesAndNumECBytesForBlockID
        // derives from the totals: the shorter blocks first, then blocks one data codeword longer.
        for (v in 1..40) {
            val version = QrVersion.forNumber(v)
            for (level in QrErrorCorrection.entries) {
                val ecBlocks = version.getECBlocksForLevel(level)
                val expected = ecBlocks.ecBlocks.flatMap { group -> List(group.count) { group.dataCodewords to ecBlocks.ecCodewordsPerBlock } }
                val numDataBytes = version.totalCodewords - ecBlocks.totalECCodewords
                val derived = (0 until ecBlocks.numBlocks).map { block ->
                    getNumDataBytesAndNumECBytesForBlockID(version.totalCodewords, numDataBytes, ecBlocks.numBlocks, block)
                }
                assertEquals(expected, derived, "version $v-$level")
                assertTrue(ecBlocks.ecBlocks.size <= 2, "version $v-$level has more than two block sizes")
            }
        }
    }
}
