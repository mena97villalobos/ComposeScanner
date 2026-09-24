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
 * core/src/main/java/com/google/zxing/qrcode/encoder/MatrixUtil.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: renamed QrMatrixBuilder; alignment centres come from QrVersion instead of a duplicate
 * table; finder/alignment patterns stored as strings; internal-invariant WriterExceptions become
 * IllegalStateException.
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encoding.common.BitArray
import com.mena97villalobos.scanner.encoding.qrcode.QrByteMatrix.Companion.EMPTY

/**
 * Places the function patterns, format and version information and the masked data bits of a
 * QR code into a [QrByteMatrix] (ISO/IEC 18004:2015 §6.3, §7.7 to §7.10).
 */
internal object QrMatrixBuilder {

    /** The 7×7 finder (position detection) pattern, one string per row, '1' = dark. */
    private val POSITION_DETECTION_PATTERN = listOf(
        "1111111",
        "1000001",
        "1011101",
        "1011101",
        "1011101",
        "1000001",
        "1111111",
    )

    /** The 5×5 alignment (position adjustment) pattern, one string per row, '1' = dark. */
    private val POSITION_ADJUSTMENT_PATTERN = listOf(
        "11111",
        "10001",
        "10101",
        "10001",
        "11111",
    )

    /**
     * Type info cells at the left top corner, as (x, y) pairs: the 15 format bits from the least
     * significant, skipping the timing pattern at row and column 6.
     */
    private val TYPE_INFO_COORDINATES = listOf(
        8 to 0,
        8 to 1,
        8 to 2,
        8 to 3,
        8 to 4,
        8 to 5,
        8 to 7,
        8 to 8,
        7 to 8,
        5 to 8,
        4 to 8,
        3 to 8,
        2 to 8,
        1 to 8,
        0 to 8,
    )

    // From Appendix D in JISX0510:2004 (p. 67)
    /** The version information BCH generator, x^12 + x^11 + x^10 + x^9 + x^8 + x^5 + x^2 + 1. */
    private const val VERSION_INFO_POLY = 0x1f25 // 1 1111 0010 0101

    // From Appendix C in JISX0510:2004 (p.65).
    /** The format information BCH generator, x^10 + x^8 + x^5 + x^4 + x^2 + x + 1. */
    private const val TYPE_INFO_POLY = 0x537

    /** XORed into the 15 format bits so that they are never all zero. */
    private const val TYPE_INFO_MASK_PATTERN = 0x5412

    /**
     * Set all cells to -1.  -1 means that the cell is empty (not set yet).
     *
     * JAVAPORT: We shouldn't need to do this at all. The code should be rewritten to begin encoding
     * with the ByteMatrix initialized all to zero.
     */
    fun clearMatrix(matrix: QrByteMatrix) {
        matrix.clear(EMPTY)
    }

    /**
     * Build 2D matrix of QR Code from "dataBits" with "ecLevel", "version" and "getMaskPattern". On
     * success, store the result in "matrix".
     */
    fun buildMatrix(
        dataBits: BitArray,
        ecLevel: QrErrorCorrection,
        version: QrVersion,
        maskPattern: Int,
        matrix: QrByteMatrix,
    ) {
        clearMatrix(matrix)
        embedBasicPatterns(version, matrix)
        // Type information appear with any version.
        embedTypeInfo(ecLevel, maskPattern, matrix)
        // Version info appear if version >= 7.
        maybeEmbedVersionInfo(version, matrix)
        // Data should be embedded at end.
        embedDataBits(dataBits, maskPattern, matrix)
    }

    /**
     * Embed basic patterns. The basic patterns are:
     * - Position detection patterns
     * - Timing patterns
     * - Dark dot at the left bottom corner
     * - Position adjustment patterns, if need be
     */
    fun embedBasicPatterns(version: QrVersion, matrix: QrByteMatrix) {
        // Let's get started with embedding big squares at corners.
        embedPositionDetectionPatternsAndSeparators(matrix)
        // Then, embed the dark dot at the left bottom corner.
        embedDarkDotAtLeftBottomCorner(matrix)

        // Position adjustment patterns appear if version >= 2.
        maybeEmbedPositionAdjustmentPatterns(version, matrix)
        // Timing patterns should be embedded after position adj. patterns.
        embedTimingPatterns(matrix)
    }

    /** Embed type information. On success, modify the matrix. */
    fun embedTypeInfo(ecLevel: QrErrorCorrection, maskPattern: Int, matrix: QrByteMatrix) {
        val typeInfoBits = BitArray()
        makeTypeInfoBits(ecLevel, maskPattern, typeInfoBits)

        for (i in 0 until typeInfoBits.size) {
            // Place bits in LSB to MSB order.  LSB (least significant bit) is the last value in
            // "typeInfoBits".
            val bit = typeInfoBits[typeInfoBits.size - 1 - i]

            // Type info bits at the left top corner. See 8.9 of JISX0510:2004 (p.46).
            val (x1, y1) = TYPE_INFO_COORDINATES[i]
            matrix[x1, y1] = bit

            val x2: Int
            val y2: Int
            if (i < 8) {
                // Right top corner.
                x2 = matrix.width - i - 1
                y2 = 8
            } else {
                // Left bottom corner.
                x2 = 8
                y2 = matrix.height - 7 + (i - 8)
            }
            matrix[x2, y2] = bit
        }
    }

    /**
     * Embed version information if need be. On success, modify the matrix.
     * See 8.10 of JISX0510:2004 (p.47) for how to embed version information.
     */
    fun maybeEmbedVersionInfo(version: QrVersion, matrix: QrByteMatrix) {
        if (version.versionNumber < 7) { // Version info is necessary if version >= 7.
            return // Don't need version info.
        }
        val versionInfoBits = BitArray()
        makeVersionInfoBits(version, versionInfoBits)

        var bitIndex = 6 * 3 - 1 // It will decrease from 17 to 0.
        for (i in 0 until 6) {
            for (j in 0 until 3) {
                // Place bits in LSB (least significant bit) to MSB order.
                val bit = versionInfoBits[bitIndex]
                bitIndex--
                // Left bottom corner.
                matrix[i, matrix.height - 11 + j] = bit
                // Right bottom corner.
                matrix[matrix.height - 11 + j, i] = bit
            }
        }
    }

    /**
     * Embed "dataBits" using "getMaskPattern". For debugging purposes, it skips masking process if
     * "getMaskPattern" is -1. See 8.7 of JISX0510:2004 (p.38) for how to embed data bits.
     *
     * @throws IllegalStateException if [dataBits] does not fill the free cells exactly.
     */
    fun embedDataBits(dataBits: BitArray, maskPattern: Int, matrix: QrByteMatrix) {
        var bitIndex = 0
        var direction = -1
        // Start from the right bottom cell.
        var x = matrix.width - 1
        var y = matrix.height - 1
        while (x > 0) {
            // Skip the vertical timing pattern.
            if (x == 6) {
                x -= 1
            }
            while (y >= 0 && y < matrix.height) {
                for (i in 0 until 2) {
                    val xx = x - i
                    // Skip the cell if it's not empty.
                    if (!isEmpty(matrix[xx, y])) {
                        continue
                    }
                    var bit: Boolean
                    if (bitIndex < dataBits.size) {
                        bit = dataBits[bitIndex]
                        ++bitIndex
                    } else {
                        // Padding bit. If there is no bit left, we'll fill the left cells with 0, as described
                        // in 8.4.9 of JISX0510:2004 (p. 24).
                        bit = false
                    }

                    // Skip masking if mask_pattern is -1.
                    if (maskPattern != -1 && QrMask.getDataMaskBit(maskPattern, xx, y)) {
                        bit = !bit
                    }
                    matrix[xx, y] = bit
                }
                y += direction
            }
            direction = -direction // Reverse the direction.
            y += direction
            x -= 2 // Move to the left.
        }
        // All bits should be consumed.
        check(bitIndex == dataBits.size) { "Not all bits consumed: $bitIndex/${dataBits.size}" }
    }

    /**
     * Return the position of the most significant bit set (to one) in the "value". The most
     * significant bit is position 32. If there is no bit set, return 0. Examples:
     * - findMSBSet(0) => 0
     * - findMSBSet(1) => 1
     * - findMSBSet(255) => 8
     */
    fun findMSBSet(value: Int): Int = 32 - value.countLeadingZeroBits()

    /**
     * Calculate BCH (Bose-Chaudhuri-Hocquenghem) code for "value" using polynomial "poly". The BCH
     * code is used for encoding type information and version information.
     * Example: Calculation of version information of 7.
     * f(x) is created from 7.
     *   - 7 = 000111 in 6 bits
     *   - f(x) = x^2 + x^1 + x^0
     * g(x) is given by the standard (p. 67)
     *   - g(x) = x^12 + x^11 + x^10 + x^9 + x^8 + x^5 + x^2 + 1
     * Multiply f(x) by x^(18 - 6)
     *   - f'(x) = f(x) * x^(18 - 6)
     *   - f'(x) = x^14 + x^13 + x^12
     * Calculate the remainder of f'(x) / g(x)
     * ```
     *         x^2
     *         __________________________________________________
     *   g(x) )x^14 + x^13 + x^12
     *         x^14 + x^13 + x^12 + x^11 + x^10 + x^7 + x^4 + x^2
     *         --------------------------------------------------
     *                              x^11 + x^10 + x^7 + x^4 + x^2
     * ```
     * The remainder is x^11 + x^10 + x^7 + x^4 + x^2
     * Encode it in binary: 110010010100
     * The return value is 0xc94 (1100 1001 0100)
     *
     * Since all coefficients in the polynomials are 1 or 0, we can do the calculation by bit
     * operations. We don't care if coefficients are positive or negative.
     */
    fun calculateBCHCode(value: Int, poly: Int): Int {
        require(poly != 0) { "0 polynomial" }
        // If poly is "1 1111 0010 0101" (version info poly), msbSetInPoly is 13. We'll subtract 1
        // from 13 to make it 12.
        val msbSetInPoly = findMSBSet(poly)
        var remainder = value shl (msbSetInPoly - 1)
        // Do the division business using exclusive-or operations.
        while (findMSBSet(remainder) >= msbSetInPoly) {
            remainder = remainder xor (poly shl (findMSBSet(remainder) - msbSetInPoly))
        }
        // Now the "value" is the remainder (i.e. the BCH code)
        return remainder
    }

    /**
     * Make bit vector of type information. On success, store the result in "bits".
     * Encode error correction level and mask pattern. See 8.9 of JISX0510:2004 (p.45) for details.
     *
     * @throws IllegalArgumentException unless [maskPattern] is in 0..7.
     */
    fun makeTypeInfoBits(ecLevel: QrErrorCorrection, maskPattern: Int, bits: BitArray) {
        require(QrSymbol.isValidMaskPattern(maskPattern)) { "Invalid mask pattern" }
        val typeInfo = (ecLevel.formatBits shl 3) or maskPattern
        bits.appendBits(typeInfo, 5)

        val bchCode = calculateBCHCode(typeInfo, TYPE_INFO_POLY)
        bits.appendBits(bchCode, 10)

        val maskBits = BitArray()
        maskBits.appendBits(TYPE_INFO_MASK_PATTERN, 15)
        bits.xor(maskBits)

        check(bits.size == 15) { "should not happen but we got: ${bits.size}" } // Just in case.
    }

    /**
     * Make bit vector of version information. On success, store the result in "bits".
     * See 8.10 of JISX0510:2004 (p.45) for details.
     */
    fun makeVersionInfoBits(version: QrVersion, bits: BitArray) {
        bits.appendBits(version.versionNumber, 6)
        val bchCode = calculateBCHCode(version.versionNumber, VERSION_INFO_POLY)
        bits.appendBits(bchCode, 12)

        check(bits.size == 18) { "should not happen but we got: ${bits.size}" } // Just in case.
    }

    /** Check if "value" is empty. */
    private fun isEmpty(value: Byte): Boolean = value == EMPTY

    private fun embedTimingPatterns(matrix: QrByteMatrix) {
        // -8 is for skipping position detection patterns (size 7), and two horizontal/vertical
        // separation patterns (size 1). Thus, 8 = 7 + 1.
        for (i in 8 until matrix.width - 8) {
            val bit = (i + 1) % 2
            // Horizontal line.
            if (isEmpty(matrix[i, 6])) {
                matrix[i, 6] = bit
            }
            // Vertical line.
            if (isEmpty(matrix[6, i])) {
                matrix[6, i] = bit
            }
        }
    }

    /** Embed the lonely dark dot at left bottom corner. JISX0510:2004 (p.46) */
    private fun embedDarkDotAtLeftBottomCorner(matrix: QrByteMatrix) {
        check(matrix[8, matrix.height - 8] != QrByteMatrix.LIGHT) { "the dark module's cell is already light" }
        matrix[8, matrix.height - 8] = 1
    }

    private fun embedHorizontalSeparationPattern(xStart: Int, yStart: Int, matrix: QrByteMatrix) {
        for (x in 0 until 8) {
            check(isEmpty(matrix[xStart + x, yStart])) { "separator cell already set" }
            matrix[xStart + x, yStart] = 0
        }
    }

    private fun embedVerticalSeparationPattern(xStart: Int, yStart: Int, matrix: QrByteMatrix) {
        for (y in 0 until 7) {
            check(isEmpty(matrix[xStart, yStart + y])) { "separator cell already set" }
            matrix[xStart, yStart + y] = 0
        }
    }

    private fun embedPositionAdjustmentPattern(xStart: Int, yStart: Int, matrix: QrByteMatrix) {
        for (y in 0 until 5) {
            val patternY = POSITION_ADJUSTMENT_PATTERN[y]
            for (x in 0 until 5) {
                matrix[xStart + x, yStart + y] = patternY[x] - '0'
            }
        }
    }

    private fun embedPositionDetectionPattern(xStart: Int, yStart: Int, matrix: QrByteMatrix) {
        for (y in 0 until 7) {
            val patternY = POSITION_DETECTION_PATTERN[y]
            for (x in 0 until 7) {
                matrix[xStart + x, yStart + y] = patternY[x] - '0'
            }
        }
    }

    /** Embed position detection patterns and surrounding vertical/horizontal separators. */
    private fun embedPositionDetectionPatternsAndSeparators(matrix: QrByteMatrix) {
        // Embed three big squares at corners.
        val pdpWidth = POSITION_DETECTION_PATTERN[0].length
        // Left top corner.
        embedPositionDetectionPattern(0, 0, matrix)
        // Right top corner.
        embedPositionDetectionPattern(matrix.width - pdpWidth, 0, matrix)
        // Left bottom corner.
        embedPositionDetectionPattern(0, matrix.width - pdpWidth, matrix)

        // Embed horizontal separation patterns around the squares.
        val hspWidth = 8
        // Left top corner.
        embedHorizontalSeparationPattern(0, hspWidth - 1, matrix)
        // Right top corner.
        embedHorizontalSeparationPattern(matrix.width - hspWidth, hspWidth - 1, matrix)
        // Left bottom corner.
        embedHorizontalSeparationPattern(0, matrix.width - hspWidth, matrix)

        // Embed vertical separation patterns around the squares.
        val vspSize = 7
        // Left top corner.
        embedVerticalSeparationPattern(vspSize, 0, matrix)
        // Right top corner.
        embedVerticalSeparationPattern(matrix.height - vspSize - 1, 0, matrix)
        // Left bottom corner.
        embedVerticalSeparationPattern(vspSize, matrix.height - vspSize, matrix)
    }

    /**
     * Embed position adjustment patterns if need be: one centred on every pair of
     * [QrVersion.alignmentPatternCenters] whose cell is still empty (the three pairs under the
     * finder patterns are already set).
     */
    private fun maybeEmbedPositionAdjustmentPatterns(version: QrVersion, matrix: QrByteMatrix) {
        if (version.versionNumber < 2) { // The patterns appear if version >= 2
            return
        }
        val coordinates = version.alignmentPatternCenters
        for (y in coordinates) {
            for (x in coordinates) {
                if (isEmpty(matrix[x, y])) {
                    // If the cell is unset, we embed the position adjustment pattern here.
                    // -2 is necessary since the x/y coordinates point to the center of the pattern, not the
                    // left top corner.
                    embedPositionAdjustmentPattern(x - 2, y - 2, matrix)
                }
            }
        }
    }
}
