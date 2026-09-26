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
 * core/src/test/java/com/google/zxing/qrcode/encoder/MatrixUtilTestCase.java at tag zxing-3.5.4
 * (f651b0a0). Changes: Kotlin test names; the spec's format and version information vectors
 * (all four levels at mask 0, versions 7 and 40) added.
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encoding.common.BitArray
import kotlin.test.Test
import kotlin.test.assertEquals

class QrMatrixBuilderTest {

    /** [bits] as a plain 0/1 string, most significant first. */
    private fun plain(bits: BitArray): String = buildString { for (i in 0 until bits.size) append(if (bits[i]) '1' else '0') }

    @Test
    fun testToString() {
        val array = QrByteMatrix(3, 3)
        array[0, 0] = 0
        array[1, 0] = 1
        array[2, 0] = 0
        array[0, 1] = 1
        array[1, 1] = 0
        array[2, 1] = 1
        array[0, 2] = -1
        array[1, 2] = -1
        array[2, 2] = -1
        val expected = " 0 1 0\n" + " 1 0 1\n" + "      \n"
        assertEquals(expected, array.toString())
    }

    @Test
    fun testClearMatrix() {
        val matrix = QrByteMatrix(2, 2)
        QrMatrixBuilder.clearMatrix(matrix)
        assertEquals(-1, matrix[0, 0].toInt())
        assertEquals(-1, matrix[1, 0].toInt())
        assertEquals(-1, matrix[0, 1].toInt())
        assertEquals(-1, matrix[1, 1].toInt())
    }

    @Test
    fun testEmbedBasicPatterns1() {
        // Version 1.
        val matrix = QrByteMatrix(21, 21)
        QrMatrixBuilder.clearMatrix(matrix)
        QrMatrixBuilder.embedBasicPatterns(QrVersion.forNumber(1), matrix)
        val expected =
            " 1 1 1 1 1 1 1 0           0 1 1 1 1 1 1 1\n" +
            " 1 0 0 0 0 0 1 0           0 1 0 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0           0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0           0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0           0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0           0 1 0 0 0 0 0 1\n" +
            " 1 1 1 1 1 1 1 0 1 0 1 0 1 0 1 1 1 1 1 1 1\n" +
            " 0 0 0 0 0 0 0 0           0 0 0 0 0 0 0 0\n" +
            "             1                            \n" +
            "             0                            \n" +
            "             1                            \n" +
            "             0                            \n" +
            "             1                            \n" +
            " 0 0 0 0 0 0 0 0 1                        \n" +
            " 1 1 1 1 1 1 1 0                          \n" +
            " 1 0 0 0 0 0 1 0                          \n" +
            " 1 0 1 1 1 0 1 0                          \n" +
            " 1 0 1 1 1 0 1 0                          \n" +
            " 1 0 1 1 1 0 1 0                          \n" +
            " 1 0 0 0 0 0 1 0                          \n" +
            " 1 1 1 1 1 1 1 0                          \n"
        assertEquals(expected, matrix.toString())
    }

    @Test
    fun testEmbedBasicPatterns2() {
        // Version 2.  Position adjustment pattern should apppear at right
        // bottom corner.
        val matrix = QrByteMatrix(25, 25)
        QrMatrixBuilder.clearMatrix(matrix)
        QrMatrixBuilder.embedBasicPatterns(QrVersion.forNumber(2), matrix)
        val expected =
            " 1 1 1 1 1 1 1 0                   0 1 1 1 1 1 1 1\n" +
            " 1 0 0 0 0 0 1 0                   0 1 0 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0                   0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0                   0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0                   0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0                   0 1 0 0 0 0 0 1\n" +
            " 1 1 1 1 1 1 1 0 1 0 1 0 1 0 1 0 1 0 1 1 1 1 1 1 1\n" +
            " 0 0 0 0 0 0 0 0                   0 0 0 0 0 0 0 0\n" +
            "             1                                    \n" +
            "             0                                    \n" +
            "             1                                    \n" +
            "             0                                    \n" +
            "             1                                    \n" +
            "             0                                    \n" +
            "             1                                    \n" +
            "             0                                    \n" +
            "             1                   1 1 1 1 1        \n" +
            " 0 0 0 0 0 0 0 0 1               1 0 0 0 1        \n" +
            " 1 1 1 1 1 1 1 0                 1 0 1 0 1        \n" +
            " 1 0 0 0 0 0 1 0                 1 0 0 0 1        \n" +
            " 1 0 1 1 1 0 1 0                 1 1 1 1 1        \n" +
            " 1 0 1 1 1 0 1 0                                  \n" +
            " 1 0 1 1 1 0 1 0                                  \n" +
            " 1 0 0 0 0 0 1 0                                  \n" +
            " 1 1 1 1 1 1 1 0                                  \n"
        assertEquals(expected, matrix.toString())
    }

    @Test
    fun testEmbedTypeInfo() {
        // Type info bits = 100000011001110.
        val matrix = QrByteMatrix(21, 21)
        QrMatrixBuilder.clearMatrix(matrix)
        QrMatrixBuilder.embedTypeInfo(QrErrorCorrection.M, 5, matrix)
        val expected =
            "                 0                        \n" +
            "                 1                        \n" +
            "                 1                        \n" +
            "                 1                        \n" +
            "                 0                        \n" +
            "                 0                        \n" +
            "                                          \n" +
            "                 1                        \n" +
            " 1 0 0 0 0 0   0 1         1 1 0 0 1 1 1 0\n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            "                 0                        \n" +
            "                 0                        \n" +
            "                 0                        \n" +
            "                 0                        \n" +
            "                 0                        \n" +
            "                 0                        \n" +
            "                 1                        \n"
        assertEquals(expected, matrix.toString())
    }

    @Test
    fun testEmbedVersionInfo() {
        // Version info bits = 000111 110010 010100
        // Actually, version 7 QR Code has 45x45 matrix but we use 21x21 here
        // since 45x45 matrix is too big to depict.
        val matrix = QrByteMatrix(21, 21)
        QrMatrixBuilder.clearMatrix(matrix)
        QrMatrixBuilder.maybeEmbedVersionInfo(QrVersion.forNumber(7), matrix)
        val expected =
            "                     0 0 1                \n" +
            "                     0 1 0                \n" +
            "                     0 1 0                \n" +
            "                     0 1 1                \n" +
            "                     1 1 1                \n" +
            "                     0 0 0                \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            " 0 0 0 0 1 0                              \n" +
            " 0 1 1 1 1 0                              \n" +
            " 1 0 0 1 1 0                              \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n" +
            "                                          \n"
        assertEquals(expected, matrix.toString())
    }

    @Test
    fun testEmbedDataBits() {
        // Cells other than basic patterns should be filled with zero.
        val matrix = QrByteMatrix(21, 21)
        QrMatrixBuilder.clearMatrix(matrix)
        QrMatrixBuilder.embedBasicPatterns(QrVersion.forNumber(1), matrix)
        val bits = BitArray()
        QrMatrixBuilder.embedDataBits(bits, -1, matrix)
        val expected =
            " 1 1 1 1 1 1 1 0 0 0 0 0 0 0 1 1 1 1 1 1 1\n" +
            " 1 0 0 0 0 0 1 0 0 0 0 0 0 0 1 0 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 0 0 0 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 0 0 0 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 0 0 0 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 0 0 0 0 0 1 0 0 0 0 0 1\n" +
            " 1 1 1 1 1 1 1 0 1 0 1 0 1 0 1 1 1 1 1 1 1\n" +
            " 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 0 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 0 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 0 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 0 0 0 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 1 1 1 1 1 1 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 1 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 1 0 1 1 1 0 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 1 0 1 1 1 0 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 1 0 1 1 1 0 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 1 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n" +
            " 1 1 1 1 1 1 1 0 0 0 0 0 0 0 0 0 0 0 0 0 0\n"
        assertEquals(expected, matrix.toString())
    }

    @Test
    fun testBuildMatrix() {
        // From http://www.swetake.com/qr/qr7.html
        val bytes = intArrayOf(
            32, 65, 205, 69, 41, 220, 46, 128, 236,
            42, 159, 74, 221, 244, 169, 239, 150, 138,
            70, 237, 85, 224, 96, 74, 219, 61,
        )
        val bits = BitArray()
        for (c in bytes) {
            bits.appendBits(c, 8)
        }
        val matrix = QrByteMatrix(21, 21)
        QrMatrixBuilder.buildMatrix(
            bits,
            QrErrorCorrection.H,
            QrVersion.forNumber(1), // Version 1
            3, // Mask pattern 3
            matrix,
        )
        val expected =
            " 1 1 1 1 1 1 1 0 0 1 1 0 0 0 1 1 1 1 1 1 1\n" +
            " 1 0 0 0 0 0 1 0 0 0 0 0 0 0 1 0 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 0 0 1 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 1 0 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 1 1 0 0 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 0 1 1 1 0 1 0 0 0 0 0 1\n" +
            " 1 1 1 1 1 1 1 0 1 0 1 0 1 0 1 1 1 1 1 1 1\n" +
            " 0 0 0 0 0 0 0 0 1 1 0 1 1 0 0 0 0 0 0 0 0\n" +
            " 0 0 1 1 0 0 1 1 1 0 0 1 1 1 1 0 1 0 0 0 0\n" +
            " 1 0 1 0 1 0 0 0 0 0 1 1 1 0 0 1 0 1 1 1 0\n" +
            " 1 1 1 1 0 1 1 0 1 0 1 1 1 0 0 1 1 1 0 1 0\n" +
            " 1 0 1 0 1 1 0 1 1 1 0 0 1 1 1 0 0 1 0 1 0\n" +
            " 0 0 1 0 0 1 1 1 0 0 0 0 0 0 1 0 1 1 1 1 1\n" +
            " 0 0 0 0 0 0 0 0 1 1 0 1 0 0 0 0 0 1 0 1 1\n" +
            " 1 1 1 1 1 1 1 0 1 1 1 1 0 0 0 0 1 0 1 1 0\n" +
            " 1 0 0 0 0 0 1 0 0 0 0 1 0 1 1 1 0 0 0 0 0\n" +
            " 1 0 1 1 1 0 1 0 0 1 0 0 1 1 0 0 1 0 0 1 1\n" +
            " 1 0 1 1 1 0 1 0 1 1 0 1 0 0 0 0 0 1 1 1 0\n" +
            " 1 0 1 1 1 0 1 0 1 1 1 1 0 0 0 0 1 1 1 0 0\n" +
            " 1 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 1 0 1 0 0\n" +
            " 1 1 1 1 1 1 1 0 0 0 1 1 1 1 1 0 1 0 0 1 0\n"
        assertEquals(expected, matrix.toString())
    }

    @Test
    fun testFindMSBSet() {
        assertEquals(0, QrMatrixBuilder.findMSBSet(0))
        assertEquals(1, QrMatrixBuilder.findMSBSet(1))
        assertEquals(8, QrMatrixBuilder.findMSBSet(0x80))
        assertEquals(32, QrMatrixBuilder.findMSBSet(0x80000000.toInt()))
    }

    @Test
    fun testCalculateBCHCode() {
        // Encoding of type information.
        // From Appendix C in JISX0510:2004 (p 65)
        assertEquals(0xdc, QrMatrixBuilder.calculateBCHCode(5, 0x537))
        // From http://www.swetake.com/qr/qr6.html
        assertEquals(0x1c2, QrMatrixBuilder.calculateBCHCode(0x13, 0x537))
        // From http://www.swetake.com/qr/qr11.html
        assertEquals(0x214, QrMatrixBuilder.calculateBCHCode(0x1b, 0x537))

        // Encoding of version information.
        // From Appendix D in JISX0510:2004 (p 68)
        assertEquals(0xc94, QrMatrixBuilder.calculateBCHCode(7, 0x1f25))
        assertEquals(0x5bc, QrMatrixBuilder.calculateBCHCode(8, 0x1f25))
        assertEquals(0xa99, QrMatrixBuilder.calculateBCHCode(9, 0x1f25))
        assertEquals(0x4d3, QrMatrixBuilder.calculateBCHCode(10, 0x1f25))
        assertEquals(0x9a6, QrMatrixBuilder.calculateBCHCode(20, 0x1f25))
        assertEquals(0xd75, QrMatrixBuilder.calculateBCHCode(30, 0x1f25))
        assertEquals(0xc69, QrMatrixBuilder.calculateBCHCode(40, 0x1f25))
    }

    // We don't test a lot of cases in this function since we've already
    // tested them in TEST(calculateBCHCode).
    @Test
    fun testMakeVersionInfoBits() {
        // From Appendix D in JISX0510:2004 (p 68)
        val bits = BitArray()
        QrMatrixBuilder.makeVersionInfoBits(QrVersion.forNumber(7), bits)
        assertEquals(" ...XXXXX ..X..X.X ..", bits.toString())
    }

    // We don't test a lot of cases in this function since we've already
    // tested them in TEST(calculateBCHCode).
    @Test
    fun testMakeTypeInfoInfoBits() {
        // From Appendix C in JISX0510:2004 (p 65)
        val bits = BitArray()
        QrMatrixBuilder.makeTypeInfoBits(QrErrorCorrection.M, 5, bits)
        assertEquals(" X......X X..XXX.", bits.toString())
    }

    @Test
    fun formatInformationAtMask0() {
        // Spec F.3 vectors: the 15 format bits after the 0x5412 XOR, most significant first.
        val expected = mapOf(
            QrErrorCorrection.L to "111011111000100",
            QrErrorCorrection.M to "101010000010010",
            QrErrorCorrection.Q to "011010101011111",
            QrErrorCorrection.H to "001011010001001",
        )
        for ((level, bitsText) in expected) {
            val bits = BitArray()
            QrMatrixBuilder.makeTypeInfoBits(level, 0, bits)
            assertEquals(bitsText, plain(bits), "format information of $level at mask 0")
        }
    }

    @Test
    fun versionInformation() {
        // Spec F.3 vectors: 6 version bits then the 12-bit BCH code, most significant first.
        for ((version, bitsText) in listOf(7 to "000111110010010100", 40 to "101000110001101001")) {
            val bits = BitArray()
            QrMatrixBuilder.makeVersionInfoBits(QrVersion.forNumber(version), bits)
            assertEquals(bitsText, plain(bits), "version information of version $version")
        }
    }
}
