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
 * core/src/test/java/com/google/zxing/qrcode/encoder/QRCodeTestCase.java at tag zxing-3.5.4
 * (f651b0a0). Changes: QrSymbol is immutable, so the setter test checks the constructor and
 * testToString1 (an empty QRCode) does not apply; toBarcodeMatrix is checked.
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.testing.toAsciiArt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class QrSymbolTest {

    private fun checkerboard(size: Int): QrByteMatrix = QrByteMatrix(size, size).apply {
        for (y in 0 until size) {
            for (x in 0 until size) {
                this[x, y] = (y + x) % 2
            }
        }
    }

    @Test
    fun test() {
        // We use numbers of version 7-H.
        // Prepare the matrix: just set bogus zero/one values.
        val matrix = checkerboard(45)
        val qrCode = QrSymbol(QrMode.BYTE, QrErrorCorrection.H, QrVersion.forNumber(7), 3, matrix)

        assertSame(QrMode.BYTE, qrCode.mode)
        assertSame(QrErrorCorrection.H, qrCode.ecLevel)
        assertEquals(7, qrCode.version.versionNumber)
        assertEquals(3, qrCode.maskPattern)
        assertSame(matrix, qrCode.matrix)
    }

    @Test
    fun testToString2() {
        val qrCode = QrSymbol(QrMode.BYTE, QrErrorCorrection.H, QrVersion.forNumber(1), 3, checkerboard(21))
        val row0 = " 0 1 0 1 0 1 0 1 0 1 0 1 0 1 0 1 0 1 0 1 0\n"
        val row1 = " 1 0 1 0 1 0 1 0 1 0 1 0 1 0 1 0 1 0 1 0 1\n"
        val expected = "<<\n" +
            " mode: BYTE\n" +
            " ecLevel: H\n" +
            " version: 1\n" +
            " maskPattern: 3\n" +
            " matrix:\n" +
            (0 until 21).joinToString("") { if (it % 2 == 0) row0 else row1 } +
            ">>\n"
        assertEquals(expected, qrCode.toString())
    }

    @Test
    fun testIsValidMaskPattern() {
        assertFalse(QrSymbol.isValidMaskPattern(-1))
        assertTrue(QrSymbol.isValidMaskPattern(0))
        assertTrue(QrSymbol.isValidMaskPattern(7))
        assertFalse(QrSymbol.isValidMaskPattern(8))
    }

    @Test
    fun toBarcodeMatrixKeepsOrientationAndHasNoText() {
        // A single dark cell at column 2, row 0 of an otherwise light 3x3 grid.
        val grid = QrByteMatrix(3, 3).apply {
            clear(QrByteMatrix.LIGHT)
            this[2, 0] = 1
        }
        val matrix = QrSymbol(QrMode.BYTE, QrErrorCorrection.L, QrVersion.forNumber(1), 0, grid).toBarcodeMatrix()
        assertEquals(BarcodeFormat.QR_CODE, matrix.format)
        assertEquals("  X\n   \n   ", matrix.toAsciiArt())
        assertNull(matrix.encodedContents)
        assertEquals(QuietZone(4, 4, 4, 4), matrix.quietZone)
    }
}
