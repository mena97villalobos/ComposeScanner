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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/DefaultPlacement.java at tag zxing-3.5.4
 * (f651b0a0). Changes: Kotlin syntax; the codewords are an IntArray.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

/**
 * Symbol character placement (ISO/IEC 16022 Annex F, the "utah" program): places the bits of
 * [codewords] into the [numcols] × [numrows] mapping matrix, which is the symbol without its
 * finder and timing borders. Call [place] once, then read [getBit].
 */
internal class DmPlacement(
    private val codewords: IntArray,
    val numcols: Int,
    val numrows: Int,
) {

    /** One cell per module, row-major: 1 = dark, 0 = light, -1 = not placed yet. */
    private val bits = ByteArray(numcols * numrows).also { it.fill(-1) }

    /** `true` if the module at [col], [row] of the mapping matrix is dark. */
    fun getBit(col: Int, row: Int): Boolean = bits[row * numcols + col].toInt() == 1

    private fun setBit(col: Int, row: Int, bit: Boolean) {
        bits[row * numcols + col] = if (bit) 1 else 0
    }

    private fun noBit(col: Int, row: Int): Boolean = bits[row * numcols + col] < 0

    /** Runs the placement program. */
    fun place() {
        var pos = 0
        var row = 4
        var col = 0

        do {
            // repeatedly first check for one of the special corner cases, then...
            if ((row == numrows) && (col == 0)) {
                corner1(pos++)
            }
            if ((row == numrows - 2) && (col == 0) && ((numcols % 4) != 0)) {
                corner2(pos++)
            }
            if ((row == numrows - 2) && (col == 0) && (numcols % 8 == 4)) {
                corner3(pos++)
            }
            if ((row == numrows + 4) && (col == 2) && ((numcols % 8) == 0)) {
                corner4(pos++)
            }
            // sweep upward diagonally, inserting successive characters...
            do {
                if ((row < numrows) && (col >= 0) && noBit(col, row)) {
                    utah(row, col, pos++)
                }
                row -= 2
                col += 2
            } while (row >= 0 && (col < numcols))
            row++
            col += 3

            // and then sweep downward diagonally, inserting successive characters, ...
            do {
                if ((row >= 0) && (col < numcols) && noBit(col, row)) {
                    utah(row, col, pos++)
                }
                row += 2
                col -= 2
            } while ((row < numrows) && (col >= 0))
            row += 3
            col++

            // ...until the entire array is scanned
        } while ((row < numrows) || (col < numcols))

        // Lastly, if the lower right-hand corner is untouched, fill in fixed pattern
        if (noBit(numcols - 1, numrows - 1)) {
            setBit(numcols - 1, numrows - 1, true)
            setBit(numcols - 2, numrows - 2, true)
        }
    }

    /** Places bit [bit] (1 = most significant) of codeword [pos] at [row], [col], wrapping negative coordinates. */
    private fun module(row: Int, col: Int, pos: Int, bit: Int) {
        var r = row
        var c = col
        if (r < 0) {
            r += numrows
            c += 4 - ((numrows + 4) % 8)
        }
        if (c < 0) {
            c += numcols
            r += 4 - ((numcols + 4) % 8)
        }
        // Note the conversion:
        var v = codewords[pos]
        v = v and (1 shl (8 - bit))
        setBit(c, r, v != 0)
    }

    /**
     * Places the 8 bits of a utah-shaped symbol character in ECC200.
     *
     * @param row the row
     * @param col the column
     * @param pos character position
     */
    private fun utah(row: Int, col: Int, pos: Int) {
        module(row - 2, col - 2, pos, 1)
        module(row - 2, col - 1, pos, 2)
        module(row - 1, col - 2, pos, 3)
        module(row - 1, col - 1, pos, 4)
        module(row - 1, col, pos, 5)
        module(row, col - 2, pos, 6)
        module(row, col - 1, pos, 7)
        module(row, col, pos, 8)
    }

    private fun corner1(pos: Int) {
        module(numrows - 1, 0, pos, 1)
        module(numrows - 1, 1, pos, 2)
        module(numrows - 1, 2, pos, 3)
        module(0, numcols - 2, pos, 4)
        module(0, numcols - 1, pos, 5)
        module(1, numcols - 1, pos, 6)
        module(2, numcols - 1, pos, 7)
        module(3, numcols - 1, pos, 8)
    }

    private fun corner2(pos: Int) {
        module(numrows - 3, 0, pos, 1)
        module(numrows - 2, 0, pos, 2)
        module(numrows - 1, 0, pos, 3)
        module(0, numcols - 4, pos, 4)
        module(0, numcols - 3, pos, 5)
        module(0, numcols - 2, pos, 6)
        module(0, numcols - 1, pos, 7)
        module(1, numcols - 1, pos, 8)
    }

    private fun corner3(pos: Int) {
        module(numrows - 3, 0, pos, 1)
        module(numrows - 2, 0, pos, 2)
        module(numrows - 1, 0, pos, 3)
        module(0, numcols - 2, pos, 4)
        module(0, numcols - 1, pos, 5)
        module(1, numcols - 1, pos, 6)
        module(2, numcols - 1, pos, 7)
        module(3, numcols - 1, pos, 8)
    }

    private fun corner4(pos: Int) {
        module(numrows - 1, 0, pos, 1)
        module(numrows - 1, numcols - 1, pos, 2)
        module(0, numcols - 3, pos, 3)
        module(0, numcols - 2, pos, 4)
        module(0, numcols - 1, pos, 5)
        module(1, numcols - 3, pos, 6)
        module(1, numcols - 2, pos, 7)
        module(1, numcols - 1, pos, 8)
    }
}
