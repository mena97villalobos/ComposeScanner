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
 * core/src/main/java/com/google/zxing/aztec/encoder/State.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: Kotlin class; the mode tables are read through accessor functions; the ECI digits are
 * taken from Int.toString() instead of an ISO-8859-1 byte array.
 */
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.encoding.common.BitArray

/**
 * One candidate encoding of a payload prefix in [AztecHighLevelEncoder]'s dynamic programme: the
 * tokens emitted so far, the current mode and the bits spent. A state is immutable.
 *
 * @property token the last token emitted. In Binary Shift mode the pending bytes are *not* yet in
 *   the token list; [endBinaryShift] adds them.
 * @property mode the current mode (one of `MODE_UPPER`..`MODE_PUNCT`), or the mode to return to
 *   after the pending Binary Shift.
 * @property binaryShiftByteCount if non-zero, the number of most recent bytes that should be output
 *   in Binary Shift mode.
 * @property bitCount the total number of bits generated, including the pending Binary Shift.
 */
internal class AztecState private constructor(
    val token: AztecToken,
    val mode: Int,
    val binaryShiftByteCount: Int,
    val bitCount: Int,
) {

    private val binaryShiftCost: Int = calculateBinaryShiftCost(binaryShiftByteCount)

    /**
     * Returns this state followed by `P/S FLG(n)` announcing ECI [eci] (a negative [eci] writes
     * FNC1 instead, which the generator never does).
     *
     * As in ZXing, the returned [bitCount] adds only the 3 + 4·digits bits after `P/S FLG(n)`, not
     * the 10 bits of `P/S FLG(n)` itself. Every later state descends from this one, so the offset
     * is the same for all of them and never changes which encoding wins.
     *
     * @throws IllegalArgumentException if [eci] is above 999999.
     */
    fun appendFLGn(eci: Int): AztecState {
        val result = shiftAndAppend(MODE_PUNCT, 0) // 0: FLG(n)
        var token = result.token
        var bitsAdded = 3
        if (eci < 0) {
            token = token.add(0, 3) // 0: FNC1
        } else if (eci > 999999) {
            throw IllegalArgumentException("ECI code must be between 0 and 999999")
        } else {
            val eciDigits = eci.toString()
            token = token.add(eciDigits.length, 3) // 1-6: number of ECI digits
            for (eciDigit in eciDigits) {
                token = token.add(eciDigit - '0' + 2, 4)
            }
            bitsAdded += eciDigits.length * 4
        }
        return AztecState(token, mode, 0, bitCount + bitsAdded)
    }

    /**
     * Returns this state with a latch to [mode] (possibly the current one, which costs nothing) and
     * then the code [value] in that mode.
     */
    fun latchAndAppend(mode: Int, value: Int): AztecState {
        var bitCount = this.bitCount
        var token = this.token
        if (mode != this.mode) {
            val latch = latchTableEntry(this.mode, mode)
            token = token.add(latch and 0xFFFF, latch shr 16)
            bitCount += latch shr 16
        }
        val latchModeBitCount = if (mode == MODE_DIGIT) 4 else 5
        token = token.add(value, latchModeBitCount)
        return AztecState(token, mode, 0, bitCount + latchModeBitCount)
    }

    /**
     * Returns this state with a temporary shift to [mode] to output the single code [value]. Shifts
     * exist only to UPPER and PUNCT, both with 5-bit codes.
     */
    fun shiftAndAppend(mode: Int, value: Int): AztecState {
        var token = this.token
        val thisModeBitCount = if (this.mode == MODE_DIGIT) 4 else 5
        // Shifts exist only to UPPER and PUNCT, both with tokens size 5.
        token = token.add(shiftTableEntry(this.mode, mode), thisModeBitCount)
        token = token.add(value, 5)
        return AztecState(token, this.mode, 0, this.bitCount + thisModeBitCount + 5)
    }

    /**
     * Returns this state with one more payload byte (at [index]) in Binary Shift mode. From DIGIT or
     * PUNCT, which have no B/S code, it first latches to UPPER. A run that reaches the longest
     * length a B/S can carry (2047 + 31 bytes) is closed.
     */
    fun addBinaryShiftChar(index: Int): AztecState {
        var token = this.token
        var mode = this.mode
        var bitCount = this.bitCount
        if (this.mode == MODE_PUNCT || this.mode == MODE_DIGIT) {
            val latch = latchTableEntry(mode, MODE_UPPER)
            token = token.add(latch and 0xFFFF, latch shr 16)
            bitCount += latch shr 16
            mode = MODE_UPPER
        }
        val deltaBitCount = when (binaryShiftByteCount) {
            0, 31 -> 18
            62 -> 9
            else -> 8
        }
        var result = AztecState(token, mode, binaryShiftByteCount + 1, bitCount + deltaBitCount)
        if (result.binaryShiftByteCount == 2047 + 31) {
            // The string is as long as it's allowed to be.  We should end it.
            result = result.endBinaryShift(index + 1)
        }
        return result
    }

    /** Returns this state with its pending Binary Shift bytes (ending before [index]) emitted. */
    fun endBinaryShift(index: Int): AztecState {
        if (binaryShiftByteCount == 0) {
            return this
        }
        val token = this.token.addBinaryShift(index - binaryShiftByteCount, binaryShiftByteCount)
        return AztecState(token, mode, 0, this.bitCount)
    }

    /**
     * Returns `true` if this state is better than, or as good as, [other] under all possible
     * continuations: its bit count plus the cost of latching to [other]'s mode (and any extra B/S
     * header cost) does not exceed [other]'s.
     */
    fun isBetterThanOrEqualTo(other: AztecState): Boolean {
        var newModeBitCount = this.bitCount + (latchTableEntry(this.mode, other.mode) shr 16)
        if (this.binaryShiftByteCount < other.binaryShiftByteCount) {
            // add additional B/S encoding cost of other, if any
            newModeBitCount += other.binaryShiftCost - this.binaryShiftCost
        } else if (this.binaryShiftByteCount > other.binaryShiftByteCount && other.binaryShiftByteCount > 0) {
            // maximum possible additional cost (we end up exceeding the 31 byte boundary and other state can
            // stay beneath it)
            newModeBitCount += 10
        }
        return newModeBitCount <= other.bitCount
    }

    /** The complete bit stream of this state for the payload [text]. */
    fun toBitArray(text: ByteArray): BitArray {
        val symbols = ArrayList<AztecToken>()
        var token: AztecToken? = endBinaryShift(text.size).token
        while (token != null) {
            symbols.add(token)
            token = token.previous
        }
        val bitArray = BitArray()
        // Add each token to the result in forward order
        for (i in symbols.indices.reversed()) {
            symbols[i].appendTo(bitArray, text)
        }
        return bitArray
    }

    /** The mode and counters, for example `UPPER bits=10 bytes=0`; never the payload. */
    override fun toString(): String = "${modeName(mode)} bits=$bitCount bytes=$binaryShiftByteCount"

    /** Holds [INITIAL_STATE]. */
    companion object {
        /** The empty encoding in UPPER mode, where every Aztec symbol starts. */
        val INITIAL_STATE: AztecState = AztecState(AztecToken.EMPTY, MODE_UPPER, 0, 0)

        /** The bits the B/S headers of a run of [binaryShiftByteCount] bytes cost. */
        private fun calculateBinaryShiftCost(binaryShiftByteCount: Int): Int = when {
            binaryShiftByteCount > 62 -> 21 // B/S with extended length
            binaryShiftByteCount > 31 -> 20 // two B/S
            binaryShiftByteCount > 0 -> 10 // one B/S
            else -> 0
        }
    }
}
