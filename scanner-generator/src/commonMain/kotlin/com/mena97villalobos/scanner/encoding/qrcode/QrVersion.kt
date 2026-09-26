/*
 * Copyright 2007 ZXing authors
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
 * core/src/main/java/com/google/zxing/qrcode/decoder/Version.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: only the encoder's part (EC blocks, alignment centres, totals, dimension); read-only
 * lists instead of arrays; the decoder-only version decoding and function pattern are not ported.
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.QrErrorCorrection

/**
 * One of the 40 QR code versions (ISO/IEC 18004:2015 §6.5.1, Table 9, and Annex E): its size,
 * alignment pattern centres and error-correction block structure per level. Instances are
 * immutable and shared; get them with [forNumber].
 *
 * The block table is ported from ZXing rather than derived: it is a free choice of the
 * standard, not a formula.
 *
 * @property versionNumber 1..40.
 * @property alignmentPatternCenters the row/column coordinates of the alignment pattern centres
 *   (Annex E, Table E.1); empty for version 1.
 */
internal class QrVersion private constructor(
    val versionNumber: Int,
    alignmentPatternCenters: IntArray,
    vararg ecBlocks: ECBlocks,
) {
    val alignmentPatternCenters: List<Int> = alignmentPatternCenters.toList()

    /** The blocks for L, M, Q and H, in that order. */
    private val ecBlocks: List<ECBlocks> = ecBlocks.toList()

    /** The total number of codewords (data and error correction) the symbol holds. */
    val totalCodewords: Int

    init {
        val ecCodewords = this.ecBlocks[0].ecCodewordsPerBlock
        var total = 0
        for (ecBlock in this.ecBlocks[0].ecBlocks) {
            total += ecBlock.count * (ecBlock.dataCodewords + ecCodewords)
        }
        totalCodewords = total
    }

    /** The side of the symbol in modules, 4 · [versionNumber] + 17. */
    val dimensionForVersion: Int
        get() = 17 + 4 * versionNumber

    /** The error-correction block structure of this version at [ecLevel]. */
    fun getECBlocksForLevel(ecLevel: QrErrorCorrection): ECBlocks = ecBlocks[
        when (ecLevel) {
            QrErrorCorrection.L -> 0
            QrErrorCorrection.M -> 1
            QrErrorCorrection.Q -> 2
            QrErrorCorrection.H -> 3
        },
    ]

    override fun toString(): String = versionNumber.toString()

    /**
     * The error-correction blocks of one version at one level. Most versions use blocks of two
     * sizes; every block has the same number of error-correction codewords.
     *
     * @property ecCodewordsPerBlock error-correction codewords in each block.
     * @property ecBlocks the groups of equally sized blocks.
     */
    class ECBlocks(val ecCodewordsPerBlock: Int, vararg ecBlocks: ECB) {
        val ecBlocks: List<ECB> = ecBlocks.toList()

        /** The number of blocks over all groups. */
        val numBlocks: Int = this.ecBlocks.sumOf { it.count }

        /** The number of error-correction codewords over all blocks. */
        val totalECCodewords: Int = ecCodewordsPerBlock * numBlocks
    }

    /**
     * [count] consecutive blocks of [dataCodewords] data codewords each.
     *
     * @property count the number of blocks in the group.
     * @property dataCodewords data codewords per block.
     */
    class ECB(val count: Int, val dataCodewords: Int)

    companion object {
        /**
         * Returns the version [versionNumber].
         *
         * @throws IllegalArgumentException unless [versionNumber] is in 1..40.
         */
        fun forNumber(versionNumber: Int): QrVersion {
            require(versionNumber in 1..40) { "version must be in 1..40, was $versionNumber" }
            return VERSIONS[versionNumber - 1]
        }

        /** ISO/IEC 18004:2015 Table 9 (block structure) and Table E.1 (alignment centres). */
        private val VERSIONS: List<QrVersion> = listOf(
            QrVersion(
                1, intArrayOf(),
                ECBlocks(7, ECB(1, 19)),
                ECBlocks(10, ECB(1, 16)),
                ECBlocks(13, ECB(1, 13)),
                ECBlocks(17, ECB(1, 9)),
            ),
            QrVersion(
                2, intArrayOf(6, 18),
                ECBlocks(10, ECB(1, 34)),
                ECBlocks(16, ECB(1, 28)),
                ECBlocks(22, ECB(1, 22)),
                ECBlocks(28, ECB(1, 16)),
            ),
            QrVersion(
                3, intArrayOf(6, 22),
                ECBlocks(15, ECB(1, 55)),
                ECBlocks(26, ECB(1, 44)),
                ECBlocks(18, ECB(2, 17)),
                ECBlocks(22, ECB(2, 13)),
            ),
            QrVersion(
                4, intArrayOf(6, 26),
                ECBlocks(20, ECB(1, 80)),
                ECBlocks(18, ECB(2, 32)),
                ECBlocks(26, ECB(2, 24)),
                ECBlocks(16, ECB(4, 9)),
            ),
            QrVersion(
                5, intArrayOf(6, 30),
                ECBlocks(26, ECB(1, 108)),
                ECBlocks(24, ECB(2, 43)),
                ECBlocks(18, ECB(2, 15), ECB(2, 16)),
                ECBlocks(22, ECB(2, 11), ECB(2, 12)),
            ),
            QrVersion(
                6, intArrayOf(6, 34),
                ECBlocks(18, ECB(2, 68)),
                ECBlocks(16, ECB(4, 27)),
                ECBlocks(24, ECB(4, 19)),
                ECBlocks(28, ECB(4, 15)),
            ),
            QrVersion(
                7, intArrayOf(6, 22, 38),
                ECBlocks(20, ECB(2, 78)),
                ECBlocks(18, ECB(4, 31)),
                ECBlocks(18, ECB(2, 14), ECB(4, 15)),
                ECBlocks(26, ECB(4, 13), ECB(1, 14)),
            ),
            QrVersion(
                8, intArrayOf(6, 24, 42),
                ECBlocks(24, ECB(2, 97)),
                ECBlocks(22, ECB(2, 38), ECB(2, 39)),
                ECBlocks(22, ECB(4, 18), ECB(2, 19)),
                ECBlocks(26, ECB(4, 14), ECB(2, 15)),
            ),
            QrVersion(
                9, intArrayOf(6, 26, 46),
                ECBlocks(30, ECB(2, 116)),
                ECBlocks(22, ECB(3, 36), ECB(2, 37)),
                ECBlocks(20, ECB(4, 16), ECB(4, 17)),
                ECBlocks(24, ECB(4, 12), ECB(4, 13)),
            ),
            QrVersion(
                10, intArrayOf(6, 28, 50),
                ECBlocks(18, ECB(2, 68), ECB(2, 69)),
                ECBlocks(26, ECB(4, 43), ECB(1, 44)),
                ECBlocks(24, ECB(6, 19), ECB(2, 20)),
                ECBlocks(28, ECB(6, 15), ECB(2, 16)),
            ),
            QrVersion(
                11, intArrayOf(6, 30, 54),
                ECBlocks(20, ECB(4, 81)),
                ECBlocks(30, ECB(1, 50), ECB(4, 51)),
                ECBlocks(28, ECB(4, 22), ECB(4, 23)),
                ECBlocks(24, ECB(3, 12), ECB(8, 13)),
            ),
            QrVersion(
                12, intArrayOf(6, 32, 58),
                ECBlocks(24, ECB(2, 92), ECB(2, 93)),
                ECBlocks(22, ECB(6, 36), ECB(2, 37)),
                ECBlocks(26, ECB(4, 20), ECB(6, 21)),
                ECBlocks(28, ECB(7, 14), ECB(4, 15)),
            ),
            QrVersion(
                13, intArrayOf(6, 34, 62),
                ECBlocks(26, ECB(4, 107)),
                ECBlocks(22, ECB(8, 37), ECB(1, 38)),
                ECBlocks(24, ECB(8, 20), ECB(4, 21)),
                ECBlocks(22, ECB(12, 11), ECB(4, 12)),
            ),
            QrVersion(
                14, intArrayOf(6, 26, 46, 66),
                ECBlocks(30, ECB(3, 115), ECB(1, 116)),
                ECBlocks(24, ECB(4, 40), ECB(5, 41)),
                ECBlocks(20, ECB(11, 16), ECB(5, 17)),
                ECBlocks(24, ECB(11, 12), ECB(5, 13)),
            ),
            QrVersion(
                15, intArrayOf(6, 26, 48, 70),
                ECBlocks(22, ECB(5, 87), ECB(1, 88)),
                ECBlocks(24, ECB(5, 41), ECB(5, 42)),
                ECBlocks(30, ECB(5, 24), ECB(7, 25)),
                ECBlocks(24, ECB(11, 12), ECB(7, 13)),
            ),
            QrVersion(
                16, intArrayOf(6, 26, 50, 74),
                ECBlocks(24, ECB(5, 98), ECB(1, 99)),
                ECBlocks(28, ECB(7, 45), ECB(3, 46)),
                ECBlocks(24, ECB(15, 19), ECB(2, 20)),
                ECBlocks(30, ECB(3, 15), ECB(13, 16)),
            ),
            QrVersion(
                17, intArrayOf(6, 30, 54, 78),
                ECBlocks(28, ECB(1, 107), ECB(5, 108)),
                ECBlocks(28, ECB(10, 46), ECB(1, 47)),
                ECBlocks(28, ECB(1, 22), ECB(15, 23)),
                ECBlocks(28, ECB(2, 14), ECB(17, 15)),
            ),
            QrVersion(
                18, intArrayOf(6, 30, 56, 82),
                ECBlocks(30, ECB(5, 120), ECB(1, 121)),
                ECBlocks(26, ECB(9, 43), ECB(4, 44)),
                ECBlocks(28, ECB(17, 22), ECB(1, 23)),
                ECBlocks(28, ECB(2, 14), ECB(19, 15)),
            ),
            QrVersion(
                19, intArrayOf(6, 30, 58, 86),
                ECBlocks(28, ECB(3, 113), ECB(4, 114)),
                ECBlocks(26, ECB(3, 44), ECB(11, 45)),
                ECBlocks(26, ECB(17, 21), ECB(4, 22)),
                ECBlocks(26, ECB(9, 13), ECB(16, 14)),
            ),
            QrVersion(
                20, intArrayOf(6, 34, 62, 90),
                ECBlocks(28, ECB(3, 107), ECB(5, 108)),
                ECBlocks(26, ECB(3, 41), ECB(13, 42)),
                ECBlocks(30, ECB(15, 24), ECB(5, 25)),
                ECBlocks(28, ECB(15, 15), ECB(10, 16)),
            ),
            QrVersion(
                21, intArrayOf(6, 28, 50, 72, 94),
                ECBlocks(28, ECB(4, 116), ECB(4, 117)),
                ECBlocks(26, ECB(17, 42)),
                ECBlocks(28, ECB(17, 22), ECB(6, 23)),
                ECBlocks(30, ECB(19, 16), ECB(6, 17)),
            ),
            QrVersion(
                22, intArrayOf(6, 26, 50, 74, 98),
                ECBlocks(28, ECB(2, 111), ECB(7, 112)),
                ECBlocks(28, ECB(17, 46)),
                ECBlocks(30, ECB(7, 24), ECB(16, 25)),
                ECBlocks(24, ECB(34, 13)),
            ),
            QrVersion(
                23, intArrayOf(6, 30, 54, 78, 102),
                ECBlocks(30, ECB(4, 121), ECB(5, 122)),
                ECBlocks(28, ECB(4, 47), ECB(14, 48)),
                ECBlocks(30, ECB(11, 24), ECB(14, 25)),
                ECBlocks(30, ECB(16, 15), ECB(14, 16)),
            ),
            QrVersion(
                24, intArrayOf(6, 28, 54, 80, 106),
                ECBlocks(30, ECB(6, 117), ECB(4, 118)),
                ECBlocks(28, ECB(6, 45), ECB(14, 46)),
                ECBlocks(30, ECB(11, 24), ECB(16, 25)),
                ECBlocks(30, ECB(30, 16), ECB(2, 17)),
            ),
            QrVersion(
                25, intArrayOf(6, 32, 58, 84, 110),
                ECBlocks(26, ECB(8, 106), ECB(4, 107)),
                ECBlocks(28, ECB(8, 47), ECB(13, 48)),
                ECBlocks(30, ECB(7, 24), ECB(22, 25)),
                ECBlocks(30, ECB(22, 15), ECB(13, 16)),
            ),
            QrVersion(
                26, intArrayOf(6, 30, 58, 86, 114),
                ECBlocks(28, ECB(10, 114), ECB(2, 115)),
                ECBlocks(28, ECB(19, 46), ECB(4, 47)),
                ECBlocks(28, ECB(28, 22), ECB(6, 23)),
                ECBlocks(30, ECB(33, 16), ECB(4, 17)),
            ),
            QrVersion(
                27, intArrayOf(6, 34, 62, 90, 118),
                ECBlocks(30, ECB(8, 122), ECB(4, 123)),
                ECBlocks(28, ECB(22, 45), ECB(3, 46)),
                ECBlocks(30, ECB(8, 23), ECB(26, 24)),
                ECBlocks(30, ECB(12, 15), ECB(28, 16)),
            ),
            QrVersion(
                28, intArrayOf(6, 26, 50, 74, 98, 122),
                ECBlocks(30, ECB(3, 117), ECB(10, 118)),
                ECBlocks(28, ECB(3, 45), ECB(23, 46)),
                ECBlocks(30, ECB(4, 24), ECB(31, 25)),
                ECBlocks(30, ECB(11, 15), ECB(31, 16)),
            ),
            QrVersion(
                29, intArrayOf(6, 30, 54, 78, 102, 126),
                ECBlocks(30, ECB(7, 116), ECB(7, 117)),
                ECBlocks(28, ECB(21, 45), ECB(7, 46)),
                ECBlocks(30, ECB(1, 23), ECB(37, 24)),
                ECBlocks(30, ECB(19, 15), ECB(26, 16)),
            ),
            QrVersion(
                30, intArrayOf(6, 26, 52, 78, 104, 130),
                ECBlocks(30, ECB(5, 115), ECB(10, 116)),
                ECBlocks(28, ECB(19, 47), ECB(10, 48)),
                ECBlocks(30, ECB(15, 24), ECB(25, 25)),
                ECBlocks(30, ECB(23, 15), ECB(25, 16)),
            ),
            QrVersion(
                31, intArrayOf(6, 30, 56, 82, 108, 134),
                ECBlocks(30, ECB(13, 115), ECB(3, 116)),
                ECBlocks(28, ECB(2, 46), ECB(29, 47)),
                ECBlocks(30, ECB(42, 24), ECB(1, 25)),
                ECBlocks(30, ECB(23, 15), ECB(28, 16)),
            ),
            QrVersion(
                32, intArrayOf(6, 34, 60, 86, 112, 138),
                ECBlocks(30, ECB(17, 115)),
                ECBlocks(28, ECB(10, 46), ECB(23, 47)),
                ECBlocks(30, ECB(10, 24), ECB(35, 25)),
                ECBlocks(30, ECB(19, 15), ECB(35, 16)),
            ),
            QrVersion(
                33, intArrayOf(6, 30, 58, 86, 114, 142),
                ECBlocks(30, ECB(17, 115), ECB(1, 116)),
                ECBlocks(28, ECB(14, 46), ECB(21, 47)),
                ECBlocks(30, ECB(29, 24), ECB(19, 25)),
                ECBlocks(30, ECB(11, 15), ECB(46, 16)),
            ),
            QrVersion(
                34, intArrayOf(6, 34, 62, 90, 118, 146),
                ECBlocks(30, ECB(13, 115), ECB(6, 116)),
                ECBlocks(28, ECB(14, 46), ECB(23, 47)),
                ECBlocks(30, ECB(44, 24), ECB(7, 25)),
                ECBlocks(30, ECB(59, 16), ECB(1, 17)),
            ),
            QrVersion(
                35, intArrayOf(6, 30, 54, 78, 102, 126, 150),
                ECBlocks(30, ECB(12, 121), ECB(7, 122)),
                ECBlocks(28, ECB(12, 47), ECB(26, 48)),
                ECBlocks(30, ECB(39, 24), ECB(14, 25)),
                ECBlocks(30, ECB(22, 15), ECB(41, 16)),
            ),
            QrVersion(
                36, intArrayOf(6, 24, 50, 76, 102, 128, 154),
                ECBlocks(30, ECB(6, 121), ECB(14, 122)),
                ECBlocks(28, ECB(6, 47), ECB(34, 48)),
                ECBlocks(30, ECB(46, 24), ECB(10, 25)),
                ECBlocks(30, ECB(2, 15), ECB(64, 16)),
            ),
            QrVersion(
                37, intArrayOf(6, 28, 54, 80, 106, 132, 158),
                ECBlocks(30, ECB(17, 122), ECB(4, 123)),
                ECBlocks(28, ECB(29, 46), ECB(14, 47)),
                ECBlocks(30, ECB(49, 24), ECB(10, 25)),
                ECBlocks(30, ECB(24, 15), ECB(46, 16)),
            ),
            QrVersion(
                38, intArrayOf(6, 32, 58, 84, 110, 136, 162),
                ECBlocks(30, ECB(4, 122), ECB(18, 123)),
                ECBlocks(28, ECB(13, 46), ECB(32, 47)),
                ECBlocks(30, ECB(48, 24), ECB(14, 25)),
                ECBlocks(30, ECB(42, 15), ECB(32, 16)),
            ),
            QrVersion(
                39, intArrayOf(6, 26, 54, 82, 110, 138, 166),
                ECBlocks(30, ECB(20, 117), ECB(4, 118)),
                ECBlocks(28, ECB(40, 47), ECB(7, 48)),
                ECBlocks(30, ECB(43, 24), ECB(22, 25)),
                ECBlocks(30, ECB(10, 15), ECB(67, 16)),
            ),
            QrVersion(
                40, intArrayOf(6, 30, 58, 86, 114, 142, 170),
                ECBlocks(30, ECB(19, 118), ECB(6, 119)),
                ECBlocks(28, ECB(18, 47), ECB(31, 48)),
                ECBlocks(30, ECB(34, 24), ECB(34, 25)),
                ECBlocks(30, ECB(20, 15), ECB(61, 16)),
            ),
        )
    }
}
