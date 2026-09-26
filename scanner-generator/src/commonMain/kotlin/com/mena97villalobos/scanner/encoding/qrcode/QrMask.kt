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
 * core/src/main/java/com/google/zxing/qrcode/encoder/MaskUtil.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: an object over the row-major QrByteMatrix array (row and column bounds checked
 * explicitly where ZXing used the row arrays' lengths).
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.encoding.qrcode.QrByteMatrix.Companion.DARK
import com.mena97villalobos.scanner.encoding.qrcode.QrByteMatrix.Companion.LIGHT
import kotlin.math.abs

/**
 * The QR code data masks and the four mask penalty rules (ISO/IEC 18004:2015 §7.8.3), with the
 * weights N1 = 3, N2 = 3, N3 = 40, N4 = 10. The encoder applies every mask and keeps the one
 * with the lowest total penalty.
 */
internal object QrMask {

    // Penalty weights from section 6.8.2.1
    private const val N1 = 3
    private const val N2 = 3
    private const val N3 = 40
    private const val N4 = 10

    /**
     * Apply mask penalty rule 1 and return the penalty. Find repetitive cells with the same color and
     * give penalty to them. Example: 00000 or 11111.
     */
    fun applyMaskPenaltyRule1(matrix: QrByteMatrix): Int =
        applyMaskPenaltyRule1Internal(matrix, true) + applyMaskPenaltyRule1Internal(matrix, false)

    /**
     * Apply mask penalty rule 2 and return the penalty. Find 2x2 blocks with the same color and give
     * penalty to them. This is actually equivalent to the spec's rule, which is to find MxN blocks and give a
     * penalty proportional to (M-1)x(N-1), because this is the number of 2x2 blocks inside such a block.
     */
    fun applyMaskPenaltyRule2(matrix: QrByteMatrix): Int {
        var penalty = 0
        val array = matrix.array
        val width = matrix.width
        val height = matrix.height
        for (y in 0 until height - 1) {
            val row = y * width
            val nextRow = row + width
            for (x in 0 until width - 1) {
                val value = array[row + x]
                if (value == array[row + x + 1] && value == array[nextRow + x] && value == array[nextRow + x + 1]) {
                    penalty++
                }
            }
        }
        return N2 * penalty
    }

    /**
     * Apply mask penalty rule 3 and return the penalty. Find consecutive runs of 1:1:3:1:1:4
     * starting with black, or 4:1:1:3:1:1 starting with white, and give penalty to them.  If we
     * find patterns like 000010111010000, we give penalty once.
     */
    fun applyMaskPenaltyRule3(matrix: QrByteMatrix): Int {
        var numPenalties = 0
        val array = matrix.array
        val width = matrix.width
        val height = matrix.height
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val i = row + x
                if (x + 6 < width &&
                    array[i] == DARK &&
                    array[i + 1] == LIGHT &&
                    array[i + 2] == DARK &&
                    array[i + 3] == DARK &&
                    array[i + 4] == DARK &&
                    array[i + 5] == LIGHT &&
                    array[i + 6] == DARK &&
                    (isWhiteHorizontal(array, row, width, x - 4, x) || isWhiteHorizontal(array, row, width, x + 7, x + 11))
                ) {
                    numPenalties++
                }
                if (y + 6 < height &&
                    array[i] == DARK &&
                    array[i + width] == LIGHT &&
                    array[i + 2 * width] == DARK &&
                    array[i + 3 * width] == DARK &&
                    array[i + 4 * width] == DARK &&
                    array[i + 5 * width] == LIGHT &&
                    array[i + 6 * width] == DARK &&
                    (isWhiteVertical(array, width, height, x, y - 4, y) || isWhiteVertical(array, width, height, x, y + 7, y + 11))
                ) {
                    numPenalties++
                }
            }
        }
        return numPenalties * N3
    }

    /** `true` if columns [from] until [to] of the row starting at [rowStart] hold no dark module. */
    private fun isWhiteHorizontal(array: ByteArray, rowStart: Int, width: Int, from: Int, to: Int): Boolean {
        if (from < 0 || width < to) {
            return false
        }
        for (i in from until to) {
            if (array[rowStart + i] == DARK) {
                return false
            }
        }
        return true
    }

    /** `true` if rows [from] until [to] of column [col] hold no dark module. */
    private fun isWhiteVertical(array: ByteArray, width: Int, height: Int, col: Int, from: Int, to: Int): Boolean {
        if (from < 0 || height < to) {
            return false
        }
        for (i in from until to) {
            if (array[i * width + col] == DARK) {
                return false
            }
        }
        return true
    }

    /**
     * Apply mask penalty rule 4 and return the penalty. Calculate the ratio of dark cells and give
     * penalty if the ratio is far from 50%. It gives 10 penalty for 5% distance.
     */
    fun applyMaskPenaltyRule4(matrix: QrByteMatrix): Int {
        var numDarkCells = 0
        for (cell in matrix.array) {
            if (cell == DARK) {
                numDarkCells++
            }
        }
        val numTotalCells = matrix.height * matrix.width
        val fivePercentVariances = abs(numDarkCells * 2 - numTotalCells) * 10 / numTotalCells
        return fivePercentVariances * N4
    }

    /**
     * Return the mask bit for "getMaskPattern" at "x" and "y". See 8.8 of JISX0510:2004 for mask
     * pattern conditions.
     *
     * @throws IllegalArgumentException unless [maskPattern] is in 0..7.
     */
    fun getDataMaskBit(maskPattern: Int, x: Int, y: Int): Boolean {
        val intermediate: Int
        val temp: Int
        when (maskPattern) {
            0 -> intermediate = (y + x) and 0x1
            1 -> intermediate = y and 0x1
            2 -> intermediate = x % 3
            3 -> intermediate = (y + x) % 3
            4 -> intermediate = ((y / 2) + (x / 3)) and 0x1
            5 -> {
                temp = y * x
                intermediate = (temp and 0x1) + (temp % 3)
            }
            6 -> {
                temp = y * x
                intermediate = ((temp and 0x1) + (temp % 3)) and 0x1
            }
            7 -> {
                temp = y * x
                intermediate = ((temp % 3) + ((y + x) and 0x1)) and 0x1
            }
            else -> throw IllegalArgumentException("Invalid mask pattern: $maskPattern")
        }
        return intermediate == 0
    }

    /**
     * Helper function for applyMaskPenaltyRule1. We need this for doing this calculation in both
     * vertical and horizontal orders respectively.
     */
    private fun applyMaskPenaltyRule1Internal(matrix: QrByteMatrix, isHorizontal: Boolean): Int {
        var penalty = 0
        val iLimit = if (isHorizontal) matrix.height else matrix.width
        val jLimit = if (isHorizontal) matrix.width else matrix.height
        val array = matrix.array
        val width = matrix.width
        for (i in 0 until iLimit) {
            var numSameBitCells = 0
            var prevBit = -1
            for (j in 0 until jLimit) {
                val bit = (if (isHorizontal) array[i * width + j] else array[j * width + i]).toInt()
                if (bit == prevBit) {
                    numSameBitCells++
                } else {
                    if (numSameBitCells >= 5) {
                        penalty += N1 + (numSameBitCells - 5)
                    }
                    numSameBitCells = 1 // Include the cell itself.
                    prevBit = bit
                }
            }
            if (numSameBitCells >= 5) {
                penalty += N1 + (numSameBitCells - 5)
            }
        }
        return penalty
    }
}
