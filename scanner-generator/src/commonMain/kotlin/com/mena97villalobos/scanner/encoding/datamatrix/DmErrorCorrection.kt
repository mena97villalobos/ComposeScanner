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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/ErrorCorrection.java at tag zxing-3.5.4
 * (f651b0a0). Changes: only the interleave is ported; the Reed-Solomon words come from the
 * shared reedSolomonEncode over GF(256)/0x12D with roots α¹..αᵏ instead of the FACTORS/LOG/ALOG
 * tables (same words); the 144×144 EC interleave is rotated by two blocks (spec B.3 #1).
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.encoding.common.Fields
import com.mena97villalobos.scanner.encoding.common.reedSolomonEncode
import com.mena97villalobos.scanner.encoding.common.reedSolomonGenerator

/** Error correction code of ECC 200: Reed-Solomon blocks over GF(256)/0x12D, interleaved. */
internal object DmErrorCorrection {

    /**
     * Rotation of the 144×144 EC interleave, in blocks: EC codeword i of block b is stored at
     * `dataCapacity + 10·i + (b + 2) mod 10` (spec B.3 #1).
     *
     * Why: the whole 2,178-codeword stream is one round-robin over the 10 blocks, codeword k
     * belonging to block k mod 10. The 1,558 data codewords end in block 7 (the first 8 blocks
     * carry 156, the last 2 carry 155), so the EC part starts at block 1558 mod 10 = 8. ZXing
     * 3.5.4 restarts the EC part at block 0 (`dataCapacity + 10·i + b`), as for the evenly split
     * sizes; its own decoder, Apple Vision, zxing-cpp (issue #259), BWIPP and Zint all read the
     * rotated arrangement, which ISO/IEC 16022 Edition 3 documents.
     */
    const val EC_ROTATION_144: Int = 2

    /**
     * Returns [codewords] (exactly `symbolInfo.dataCapacity` data codewords) followed by the
     * interleaved error-correction codewords of [symbolInfo]. Data codeword d belongs to block
     * `d mod blocks`, and EC codeword i of block b is stored at `dataCapacity + blocks·i + b`,
     * except for 144×144 with [rotate144] (the default), where the column is rotated by
     * [EC_ROTATION_144].
     *
     * @param rotate144 test hook: `false` reproduces ZXing 3.5.4's unreadable 144×144 interleave.
     */
    fun encodeEcc200(codewords: IntArray, symbolInfo: DmSymbolInfo, rotate144: Boolean = true): IntArray {
        require(codewords.size == symbolInfo.dataCapacity) {
            "The number of codewords does not match the selected symbol"
        }
        val result = IntArray(symbolInfo.dataCapacity + symbolInfo.errorCodewords)
        codewords.copyInto(result)
        val blockCount = symbolInfo.interleavedBlockCount
        if (blockCount == 1) {
            val ecc = createEccBlock(codewords, symbolInfo.errorCodewords)
            ecc.copyInto(result, destinationOffset = symbolInfo.dataCapacity)
        } else {
            val dataSizes = IntArray(blockCount)
            val errorSizes = IntArray(blockCount)
            for (i in 0 until blockCount) {
                dataSizes[i] = symbolInfo.dataLengthForInterleavedBlock(i + 1)
                errorSizes[i] = symbolInfo.errorLengthForInterleavedBlock(i + 1)
            }
            val rotation = if (rotate144 && symbolInfo is DmSymbolInfo144) EC_ROTATION_144 else 0
            for (block in 0 until blockCount) {
                val temp = DmIntBuffer(dataSizes[block])
                var d = block
                while (d < symbolInfo.dataCapacity) {
                    temp.add(codewords[d])
                    d += blockCount
                }
                val ecc = createEccBlock(temp.toIntArray(), errorSizes[block])
                var pos = 0
                var e = (block + rotation) % blockCount
                while (e < errorSizes[block] * blockCount) {
                    result[symbolInfo.dataCapacity + e] = ecc[pos++]
                    e += blockCount
                }
            }
        }
        return result
    }

    /** The [numECWords] Reed-Solomon EC codewords of [codewords], highest power first. */
    fun createEccBlock(codewords: IntArray, numECWords: Int): IntArray =
        reedSolomonEncode(Fields.DM_256, codewords, numECWords)

    /**
     * The generator of [ecCount] EC codewords in ZXing's `FACTORS` layout: the coefficients of
     * g(x) = ∏ (x − αⁱ), i = 1..[ecCount], lowest power first, without the leading 1. Derived
     * rather than tabulated (spec D.3 #4); a host test checks it against ZXing's table.
     */
    fun factors(ecCount: Int): IntArray =
        reedSolomonGenerator(Fields.DM_256, ecCount).getCoefficients().reversedArray().copyOf(ecCount)
}
