/*
 * Copyright 2013 ZXing authors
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
 * core/src/main/java/com/google/zxing/aztec/encoder/{Token,SimpleToken,BinaryShiftToken}.java at tag
 * zxing-3.5.4 (f651b0a0). Changes: the three classes are one sealed hierarchy in one file; a simple
 * token keeps its value as an Int instead of a short (every value fits in 15 bits); binary-shift
 * payload bytes are read as unsigned.
 */
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.encoding.common.BitArray

/**
 * One piece of the bit stream chosen by [AztecHighLevelEncoder]. Tokens form an immutable singly
 * linked list from the newest token back to [EMPTY], so the candidate encodings of the dynamic
 * programme share their common prefixes instead of copying them.
 *
 * @property previous the token before this one, or `null` for [EMPTY].
 */
internal sealed class AztecToken(val previous: AztecToken?) {

    /** Returns a token that appends the [bitCount] low bits of [value] after this one. */
    fun add(value: Int, bitCount: Int): AztecToken = SimpleToken(this, value, bitCount)

    /**
     * Returns a token that appends a Binary Shift of [byteCount] payload bytes starting at payload
     * index [start] after this one.
     */
    fun addBinaryShift(start: Int, byteCount: Int): AztecToken = BinaryShiftToken(this, start, byteCount)

    /** Appends this token's bits to [bitArray]; [text] is the payload a binary shift copies from. */
    abstract fun appendTo(bitArray: BitArray, text: ByteArray)

    /** Holds [EMPTY]. */
    companion object {
        /** The empty encoding: zero bits, the head of every token list. */
        val EMPTY: AztecToken = SimpleToken(null, 0, 0)
    }
}

/** A fixed code word: the [bitCount] low bits of [value], most significant first. */
internal class SimpleToken(
    previous: AztecToken?,
    private val value: Int,
    private val bitCount: Int,
) : AztecToken(previous) {

    override fun appendTo(bitArray: BitArray, text: ByteArray) {
        bitArray.appendBits(value, bitCount)
    }

    /** The bits in angle brackets, for example `<11100>`. */
    override fun toString(): String {
        var value = this.value and ((1 shl bitCount) - 1)
        value = value or (1 shl bitCount)
        return "<" + (value or (1 shl bitCount)).toString(2).substring(1) + ">"
    }
}

/**
 * A run of payload bytes written in Binary Shift mode: `B/S`, a length, then each byte in 8 bits.
 * Runs of 1..31 bytes use a 5-bit length; 32..62 bytes are split into two short B/S headers (the
 * second before byte 31); longer runs use a zero 5-bit length followed by an 11-bit length − 31.
 */
internal class BinaryShiftToken(
    previous: AztecToken?,
    private val binaryShiftStart: Int,
    private val binaryShiftByteCount: Int,
) : AztecToken(previous) {

    override fun appendTo(bitArray: BitArray, text: ByteArray) {
        val bsbc = binaryShiftByteCount
        for (i in 0 until bsbc) {
            if (i == 0 || (i == 31 && bsbc <= 62)) {
                // We need a header before the first character, and before
                // character 31 when the total byte code is <= 62
                bitArray.appendBits(31, 5) // BINARY_SHIFT
                if (bsbc > 62) {
                    bitArray.appendBits(bsbc - 31, 16)
                } else if (i == 0) {
                    // 1 <= binaryShiftByteCode <= 62
                    bitArray.appendBits(minOf(bsbc, 31), 5)
                } else {
                    // 32 <= binaryShiftCount <= 62 and i == 31
                    bitArray.appendBits(bsbc - 31, 5)
                }
            }
            bitArray.appendBits(text[binaryShiftStart + i].toInt() and 0xFF, 8)
        }
    }

    /** The payload index range, for example `<3::7>`; never the payload itself. */
    override fun toString(): String = "<$binaryShiftStart::${binaryShiftStart + binaryShiftByteCount - 1}>"
}
