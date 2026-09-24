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
 * core/src/test/java/com/google/zxing/qrcode/encoder/MaskUtilTestCase.java at tag zxing-3.5.4
 * (f651b0a0). Changes: matrices built from 0/1 strings; the vertical 10111010000 case of rule 3,
 * which ZXing builds but never asserts, is asserted; invalid mask numbers are checked.
 */
package com.mena97villalobos.scanner.encoding.qrcode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class QrMaskTest {

    /** A one-row matrix of the 0/1 cells in [cells]. */
    private fun row(cells: String): QrByteMatrix =
        QrByteMatrix(cells.length, 1).apply { cells.forEachIndexed { x, c -> this[x, 0] = c - '0' } }

    /** A one-column matrix of the 0/1 cells in [cells], top to bottom. */
    private fun column(cells: String): QrByteMatrix =
        QrByteMatrix(1, cells.length).apply { cells.forEachIndexed { y, c -> this[0, y] = c - '0' } }

    @Test
    fun testApplyMaskPenaltyRule1() {
        var matrix = row("0000")
        assertEquals(0, QrMask.applyMaskPenaltyRule1(matrix))
        // Horizontal.
        matrix = row("000001")
        assertEquals(3, QrMask.applyMaskPenaltyRule1(matrix))
        matrix[5, 0] = 0
        assertEquals(4, QrMask.applyMaskPenaltyRule1(matrix))
        // Vertical.
        matrix = column("000001")
        assertEquals(3, QrMask.applyMaskPenaltyRule1(matrix))
        matrix[0, 5] = 0
        assertEquals(4, QrMask.applyMaskPenaltyRule1(matrix))
    }

    @Test
    fun testApplyMaskPenaltyRule2() {
        var matrix = QrByteMatrix(1, 1)
        matrix[0, 0] = 0
        assertEquals(0, QrMask.applyMaskPenaltyRule2(matrix))
        matrix = QrByteMatrix(2, 2)
        matrix[0, 0] = 0
        matrix[1, 0] = 0
        matrix[0, 1] = 0
        matrix[1, 1] = 1
        assertEquals(0, QrMask.applyMaskPenaltyRule2(matrix))
        matrix = QrByteMatrix(2, 2)
        matrix[0, 0] = 0
        matrix[1, 0] = 0
        matrix[0, 1] = 0
        matrix[1, 1] = 0
        assertEquals(3, QrMask.applyMaskPenaltyRule2(matrix))
        matrix = QrByteMatrix(3, 3)
        for (y in 0 until 3) for (x in 0 until 3) matrix[x, y] = 0
        // Four instances of 2x2 blocks.
        assertEquals(3 * 4, QrMask.applyMaskPenaltyRule2(matrix))
    }

    @Test
    fun testApplyMaskPenaltyRule3() {
        // Horizontal 00001011101.
        assertEquals(40, QrMask.applyMaskPenaltyRule3(row("00001011101")))
        // Horizontal 10111010000.
        assertEquals(40, QrMask.applyMaskPenaltyRule3(row("10111010000")))
        // Horizontal 1011101.
        assertEquals(0, QrMask.applyMaskPenaltyRule3(row("1011101")))
        // Vertical 00001011101.
        assertEquals(40, QrMask.applyMaskPenaltyRule3(column("00001011101")))
        // Vertical 10111010000.
        assertEquals(40, QrMask.applyMaskPenaltyRule3(column("10111010000")))
        // Vertical 1011101.
        assertEquals(0, QrMask.applyMaskPenaltyRule3(column("1011101")))
    }

    @Test
    fun testApplyMaskPenaltyRule4() {
        // Dark cell ratio = 0%
        var matrix = row("0")
        assertEquals(100, QrMask.applyMaskPenaltyRule4(matrix))
        // Dark cell ratio = 5%
        matrix = QrByteMatrix(2, 1)
        matrix[0, 0] = 0
        matrix[0, 0] = 1
        assertEquals(0, QrMask.applyMaskPenaltyRule4(matrix))
        // Dark cell ratio = 66.67%
        matrix = row("011110")
        assertEquals(30, QrMask.applyMaskPenaltyRule4(matrix))
    }

    private fun testGetDataMaskBitInternal(maskPattern: Int, expected: List<String>): Boolean {
        for (x in 0 until 6) {
            for (y in 0 until 6) {
                if ((expected[y][x] == '1') != QrMask.getDataMaskBit(maskPattern, x, y)) {
                    return false
                }
            }
        }
        return true
    }

    // See mask patterns on the page 43 of JISX0510:2004.
    @Test
    fun testGetDataMaskBit() {
        val mask0 = listOf("101010", "010101", "101010", "010101", "101010", "010101")
        assertTrue(testGetDataMaskBitInternal(0, mask0))
        val mask1 = listOf("111111", "000000", "111111", "000000", "111111", "000000")
        assertTrue(testGetDataMaskBitInternal(1, mask1))
        val mask2 = listOf("100100", "100100", "100100", "100100", "100100", "100100")
        assertTrue(testGetDataMaskBitInternal(2, mask2))
        val mask3 = listOf("100100", "001001", "010010", "100100", "001001", "010010")
        assertTrue(testGetDataMaskBitInternal(3, mask3))
        val mask4 = listOf("111000", "111000", "000111", "000111", "111000", "111000")
        assertTrue(testGetDataMaskBitInternal(4, mask4))
        val mask5 = listOf("111111", "100000", "100100", "101010", "100100", "100000")
        assertTrue(testGetDataMaskBitInternal(5, mask5))
        val mask6 = listOf("111111", "111000", "110110", "101010", "101101", "100011")
        assertTrue(testGetDataMaskBitInternal(6, mask6))
        val mask7 = listOf("101010", "000111", "100011", "010101", "111000", "011100")
        assertTrue(testGetDataMaskBitInternal(7, mask7))
    }

    @Test
    fun invalidMaskPatternsAreRejected() {
        assertFailsWith<IllegalArgumentException> { QrMask.getDataMaskBit(-1, 0, 0) }
        assertFailsWith<IllegalArgumentException> { QrMask.getDataMaskBit(8, 0, 0) }
    }
}
