/*
 * Copyright 2006 Jeremias Maerki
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
 * core/src/test/java/com/google/zxing/datamatrix/encoder/SymbolInfoTestCase.java at tag
 * zxing-3.5.4 (f651b0a0). Changes: lookup returns null instead of throwing, and takes width and
 * height bounds instead of Dimension objects; the exact check of all 30 sizes
 * (allThirtySizesMatchIso16022) is new.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The ECC 200 size table and the smallest-symbol lookup. */
class DmSymbolInfoTest {

    @Test
    fun testSymbolInfo() {
        var info = assertNotNull(DmSymbolInfo.lookup(3))
        assertEquals(5, info.errorCodewords)
        assertEquals(8, info.matrixWidth)
        assertEquals(8, info.matrixHeight)
        assertEquals(10, info.symbolWidth)
        assertEquals(10, info.symbolHeight)

        info = assertNotNull(DmSymbolInfo.lookup(3, DmShapeHint.FORCE_RECTANGLE))
        assertEquals(7, info.errorCodewords)
        assertEquals(16, info.matrixWidth)
        assertEquals(6, info.matrixHeight)
        assertEquals(18, info.symbolWidth)
        assertEquals(8, info.symbolHeight)

        info = assertNotNull(DmSymbolInfo.lookup(9))
        assertEquals(11, info.errorCodewords)
        assertEquals(14, info.matrixWidth)
        assertEquals(6, info.matrixHeight)
        assertEquals(32, info.symbolWidth)
        assertEquals(8, info.symbolHeight)

        info = assertNotNull(DmSymbolInfo.lookup(9, DmShapeHint.FORCE_SQUARE))
        assertEquals(12, info.errorCodewords)
        assertEquals(14, info.matrixWidth)
        assertEquals(14, info.matrixHeight)
        assertEquals(16, info.symbolWidth)
        assertEquals(16, info.symbolHeight)

        // There's no symbol for more than 1558 data codewords
        assertNull(DmSymbolInfo.lookup(1559))
        // There's no rectangular symbol for 50 data codewords
        assertNull(DmSymbolInfo.lookup(50, DmShapeHint.FORCE_RECTANGLE))

        info = assertNotNull(DmSymbolInfo.lookup(35))
        assertEquals(24, info.symbolWidth)
        assertEquals(24, info.symbolHeight)

        info = assertNotNull(lookupWithin(35, min = 26, max = 26))
        assertEquals(26, info.symbolWidth)
        assertEquals(26, info.symbolHeight)

        assertNull(lookupWithin(45, min = 26, max = 26))

        info = assertNotNull(lookupWithin(35, min = 26, max = 32))
        assertEquals(26, info.symbolWidth)
        assertEquals(26, info.symbolHeight)

        info = assertNotNull(lookupWithin(40, min = 26, max = 32))
        assertEquals(26, info.symbolWidth)
        assertEquals(26, info.symbolHeight)

        info = assertNotNull(lookupWithin(45, min = 26, max = 32))
        assertEquals(32, info.symbolWidth)
        assertEquals(32, info.symbolHeight)

        assertNull(lookupWithin(63, min = 26, max = 32))
    }

    /**
     * ISO/IEC 16022 Table 7, all 30 ECC 200 sizes: symbol size, data region size, data and EC
     * codewords, interleaved blocks and data codewords per block.
     */
    @Test
    fun allThirtySizesMatchIso16022() {
        // width, height, region width, region height, data, EC, blocks, data per block
        val expected = listOf(
            intArrayOf(10, 10, 8, 8, 3, 5, 1, 3),
            intArrayOf(12, 12, 10, 10, 5, 7, 1, 5),
            intArrayOf(18, 8, 16, 6, 5, 7, 1, 5),
            intArrayOf(14, 14, 12, 12, 8, 10, 1, 8),
            intArrayOf(32, 8, 14, 6, 10, 11, 1, 10),
            intArrayOf(16, 16, 14, 14, 12, 12, 1, 12),
            intArrayOf(26, 12, 24, 10, 16, 14, 1, 16),
            intArrayOf(18, 18, 16, 16, 18, 14, 1, 18),
            intArrayOf(20, 20, 18, 18, 22, 18, 1, 22),
            intArrayOf(36, 12, 16, 10, 22, 18, 1, 22),
            intArrayOf(22, 22, 20, 20, 30, 20, 1, 30),
            intArrayOf(36, 16, 16, 14, 32, 24, 1, 32),
            intArrayOf(24, 24, 22, 22, 36, 24, 1, 36),
            intArrayOf(26, 26, 24, 24, 44, 28, 1, 44),
            intArrayOf(48, 16, 22, 14, 49, 28, 1, 49),
            intArrayOf(32, 32, 14, 14, 62, 36, 1, 62),
            intArrayOf(36, 36, 16, 16, 86, 42, 1, 86),
            intArrayOf(40, 40, 18, 18, 114, 48, 1, 114),
            intArrayOf(44, 44, 20, 20, 144, 56, 1, 144),
            intArrayOf(48, 48, 22, 22, 174, 68, 1, 174),
            intArrayOf(52, 52, 24, 24, 204, 84, 2, 102),
            intArrayOf(64, 64, 14, 14, 280, 112, 2, 140),
            intArrayOf(72, 72, 16, 16, 368, 144, 4, 92),
            intArrayOf(80, 80, 18, 18, 456, 192, 4, 114),
            intArrayOf(88, 88, 20, 20, 576, 224, 4, 144),
            intArrayOf(96, 96, 22, 22, 696, 272, 4, 174),
            intArrayOf(104, 104, 24, 24, 816, 336, 6, 136),
            intArrayOf(120, 120, 18, 18, 1050, 408, 6, 175),
            intArrayOf(132, 132, 20, 20, 1304, 496, 8, 163),
            intArrayOf(144, 144, 22, 22, 1558, 620, 10, 156),
        )
        assertEquals(expected.size, DM_PROD_SYMBOLS.size)
        assertEquals(24, DM_PROD_SYMBOLS.count { !it.rectangular })
        assertEquals(6, DM_PROD_SYMBOLS.count { it.rectangular })
        DM_PROD_SYMBOLS.zip(expected).forEach { (info, e) ->
            val actual = intArrayOf(
                info.symbolWidth, info.symbolHeight, info.matrixWidth, info.matrixHeight,
                info.dataCapacity, info.errorCodewords, info.interleavedBlockCount,
                info.dataLengthForInterleavedBlock(1),
            )
            assertEquals(e.toList(), actual.toList(), info.toString())
            assertEquals(info.symbolWidth != info.symbolHeight, info.rectangular, info.toString())
            val blocks = info.interleavedBlockCount
            val dataTotal = (1..blocks).sumOf { info.dataLengthForInterleavedBlock(it) }
            val ecTotal = (1..blocks).sumOf { info.errorLengthForInterleavedBlock(it) }
            assertEquals(info.dataCapacity, dataTotal, "data codewords over all blocks of $info")
            assertEquals(info.errorCodewords, ecTotal, "EC codewords over all blocks of $info")
            // Every module of the mapping matrix holds a bit of a codeword, except the 4 modules
            // of the fixed corner pattern where 8 does not divide the area.
            val area = info.symbolDataWidth * info.symbolDataHeight
            assertEquals(area / 8, info.codewordCount, "mapping matrix area of $info")
        }
    }

    @Test
    fun only144x144HasUnevenBlocks() {
        val info144 = DM_PROD_SYMBOLS.last()
        assertIs<DmSymbolInfo144>(info144)
        assertEquals((1..8).map { 156 } + listOf(155, 155), (1..10).map { info144.dataLengthForInterleavedBlock(it) })
        assertEquals(List(10) { 62 }, (1..10).map { info144.errorLengthForInterleavedBlock(it) })
        DM_PROD_SYMBOLS.dropLast(1).forEach { assertEquals(0, it.dataCapacity % it.interleavedBlockCount, it.toString()) }
    }

    @Test
    fun lookupPicksTheSmallestOfTheAllowedShape() {
        assertEquals(10, DmSymbolInfo.lookup(3, DmShapeHint.FORCE_SQUARE)?.symbolWidth)
        assertEquals(18, DmSymbolInfo.lookup(3, DmShapeHint.FORCE_RECTANGLE)?.symbolWidth)
        assertEquals(49, DmSymbolInfo.lookup(49, DmShapeHint.FORCE_RECTANGLE)?.dataCapacity)
        assertNull(DmSymbolInfo.lookup(50, DmShapeHint.FORCE_RECTANGLE))
        assertEquals(144, DmSymbolInfo.lookup(1558, DmShapeHint.FORCE_SQUARE)?.symbolWidth)
        assertEquals(144, DmSymbolInfo.lookup(1558, DmShapeHint.FORCE_NONE)?.symbolWidth)
        // FORCE_NONE takes the table order: the 36×12 rectangle and the 20×20 square both hold 22,
        // and the square comes first.
        assertEquals(20, DmSymbolInfo.lookup(19, DmShapeHint.FORCE_NONE)?.symbolWidth)
        assertEquals(32, DmSymbolInfo.lookup(9, DmShapeHint.FORCE_NONE)?.symbolWidth)
    }

    private fun lookupWithin(dataCodewords: Int, min: Int, max: Int): DmSymbolInfo? =
        DmSymbolInfo.lookup(dataCodewords, DmShapeHint.FORCE_NONE, minWidth = min, minHeight = min, maxWidth = max, maxHeight = max)
}
