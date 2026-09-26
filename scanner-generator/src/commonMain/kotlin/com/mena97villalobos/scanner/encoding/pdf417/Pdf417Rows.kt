/*
 * Copyright 2011 ZXing authors
 * Copyright 2012 ZXing authors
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
 * core/src/main/java/com/google/zxing/pdf417/encoder/BarcodeMatrix.java and BarcodeRow.java, with
 * the row scaling of core/src/main/java/com/google/zxing/pdf417/PDF417Writer.java, at tag
 * zxing-3.5.4 (f651b0a0). Changes: BarcodeMatrix is renamed Pdf417Rows (it clashes with the public
 * BarcodeMatrix); rows are BooleanArrays; getScaledMatrix/bitMatrixFromBitArray become toModules,
 * which repeats each row vertically only and writes rows top-down directly (ZXing emits them
 * bottom-up and PDF417Writer flips them back); no horizontal scaling, rotation or margin.
 */
package com.mena97villalobos.scanner.encoding.pdf417

/**
 * Holds all of the information for a barcode in a format where it can be easily accessible: one
 * [Pdf417Row] per symbol row, filled left to right by the low-level encoder. Local to one encoding
 * call.
 *
 * @param height the height of the matrix (Rows)
 * @param width the width of the matrix (Cols): the number of data columns
 */
internal class Pdf417Rows(height: Int, width: Int) {

    /** Modules per row as ZXing allocates them: (data columns + 4) × 17 + 1, i.e. 17c + 69. */
    val rowWidth: Int = (width + 4) * 17 + 1

    private val matrix: Array<Pdf417Row> = Array(height) { Pdf417Row(rowWidth) }
    private var currentRow: Int = -1

    /** The number of rows. */
    val height: Int get() = matrix.size

    /** Moves to the next row. */
    fun startRow() {
        ++currentRow
    }

    /** The row being filled. */
    fun getCurrentRow(): Pdf417Row = matrix[currentRow]

    /** Whether the module at column [x] of row [y] is dark. */
    operator fun get(x: Int, y: Int): Boolean = matrix[y][x]

    /**
     * The symbol as row-major modules, top row first, [symbolWidth] modules wide, with every row
     * repeated [rowHeight] times. [symbolWidth] is 17c + 69, or 17c + 35 for compact PDF417,
     * whose rows leave the rest of [rowWidth] light.
     */
    fun toModules(symbolWidth: Int, rowHeight: Int): BooleanArray {
        require(symbolWidth in 1..rowWidth && rowHeight >= 1) { "bad size $symbolWidth x $rowHeight" }
        val out = BooleanArray(symbolWidth * height * rowHeight)
        for (y in 0 until height) {
            val row = matrix[y]
            for (repeat in 0 until rowHeight) {
                val base = (y * rowHeight + repeat) * symbolWidth
                for (x in 0 until symbolWidth) {
                    out[base + x] = row[x]
                }
            }
        }
        return out
    }
}

/**
 * One row of a PDF417 symbol, written as a sequence of bars and spaces.
 *
 * @param width the number of modules in the row
 */
internal class Pdf417Row(width: Int) {

    private val row = BooleanArray(width)

    // A tracker for position in the bar
    private var currentLocation = 0

    /** Whether the module at [x] is dark. */
    operator fun get(x: Int): Boolean = row[x]

    /**
     * Appends a bar or a space.
     *
     * @param black `true` for a bar (dark), `false` for a space
     * @param width how many modules wide the bar is
     */
    fun addBar(black: Boolean, width: Int) {
        for (ii in 0 until width) {
            row[currentLocation++] = black
        }
    }
}
