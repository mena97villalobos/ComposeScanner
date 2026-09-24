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
 * core/src/main/java/com/google/zxing/aztec/encoder/HighLevelEncoder.java at tag zxing-3.5.4
 * (f651b0a0). Changes: takes the ECI designator as a number instead of a java.nio Charset; the
 * tables are private and read through accessor functions; the state lists are ArrayLists that keep
 * ZXing's LinkedList order (so ties resolve identically).
 */
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.encoding.common.BitArray

/** UPPER mode: 5-bit codes. */
internal const val MODE_UPPER: Int = 0

/** LOWER mode: 5-bit codes. */
internal const val MODE_LOWER: Int = 1

/** DIGIT mode: 4-bit codes. */
internal const val MODE_DIGIT: Int = 2

/** MIXED mode: 5-bit codes. */
internal const val MODE_MIXED: Int = 3

/** PUNCT mode: 5-bit codes. */
internal const val MODE_PUNCT: Int = 4

/** The name of [mode], for diagnostics. */
internal fun modeName(mode: Int): String = MODE_NAMES[mode]

private val MODE_NAMES: List<String> = listOf("UPPER", "LOWER", "DIGIT", "MIXED", "PUNCT")

/**
 * The cheapest way to latch from mode [from] to mode [to]: the high half-word is the number of
 * bits, the low half-word the bits themselves (up to 14 bits, e.g. DIGIT → UPPER → MIXED → PUNCT);
 * 0 when [from] == [to].
 */
internal fun latchTableEntry(from: Int, to: Int): Int = LATCH_TABLE[from][to]

/** The shift code from mode [from] to mode [to], or −1 if there is none (shifts to BINARY are not listed). */
internal fun shiftTableEntry(from: Int, to: Int): Int = SHIFT_TABLE[from][to]

/** The code of the byte [ch] (0..255) in [mode], or 0 if [mode] cannot encode it. */
internal fun charCode(mode: Int, ch: Int): Int = CHAR_MAP[mode][ch]

// The Latch Table shows, for each pair of Modes, the optimal method for
// getting from one mode to another.  In the worst possible case, this can
// be up to 14 bits.  In the best possible case, we are already there!
// The high half-word of each entry gives the number of bits.
// The low half-word of each entry are the actual bits necessary to change
private val LATCH_TABLE: Array<IntArray> = arrayOf(
    intArrayOf(
        0,
        (5 shl 16) + 28, // UPPER -> LOWER
        (5 shl 16) + 30, // UPPER -> DIGIT
        (5 shl 16) + 29, // UPPER -> MIXED
        (10 shl 16) + (29 shl 5) + 30, // UPPER -> MIXED -> PUNCT
    ),
    intArrayOf(
        (9 shl 16) + (30 shl 4) + 14, // LOWER -> DIGIT -> UPPER
        0,
        (5 shl 16) + 30, // LOWER -> DIGIT
        (5 shl 16) + 29, // LOWER -> MIXED
        (10 shl 16) + (29 shl 5) + 30, // LOWER -> MIXED -> PUNCT
    ),
    intArrayOf(
        (4 shl 16) + 14, // DIGIT -> UPPER
        (9 shl 16) + (14 shl 5) + 28, // DIGIT -> UPPER -> LOWER
        0,
        (9 shl 16) + (14 shl 5) + 29, // DIGIT -> UPPER -> MIXED
        (14 shl 16) + (14 shl 10) + (29 shl 5) + 30, // DIGIT -> UPPER -> MIXED -> PUNCT
    ),
    intArrayOf(
        (5 shl 16) + 29, // MIXED -> UPPER
        (5 shl 16) + 28, // MIXED -> LOWER
        (10 shl 16) + (29 shl 5) + 30, // MIXED -> UPPER -> DIGIT
        0,
        (5 shl 16) + 30, // MIXED -> PUNCT
    ),
    intArrayOf(
        (5 shl 16) + 31, // PUNCT -> UPPER
        (10 shl 16) + (31 shl 5) + 28, // PUNCT -> UPPER -> LOWER
        (10 shl 16) + (31 shl 5) + 30, // PUNCT -> UPPER -> DIGIT
        (10 shl 16) + (31 shl 5) + 29, // PUNCT -> UPPER -> MIXED
        0,
    ),
)

// A reverse mapping from [mode][char] to the encoding for that character
// in that mode.  An entry of 0 indicates no mapping exists.
private val CHAR_MAP: Array<IntArray> = buildCharMap()

/**
 * Builds [CHAR_MAP] exactly as ZXing's static initialiser does. Code 0 of MIXED and PUNCT is P/S
 * and FLG(n), so their `'\0'` placeholders map nothing and NUL is always sent in Binary Shift, as
 * ISO/IEC 24778 requires. One ZXing quirk is kept for bit-exact parity: PUNCT code 7 is listed as
 * `'` instead of `"` (the later code 12 wins for `'`), so `"` is also sent in Binary Shift. That
 * gives a valid symbol that is a few bits longer than necessary.
 */
private fun buildCharMap(): Array<IntArray> {
    val map = Array(5) { IntArray(256) }
    map[MODE_UPPER][' '.code] = 1
    for (c in 'A'..'Z') {
        map[MODE_UPPER][c.code] = c - 'A' + 2
    }
    map[MODE_LOWER][' '.code] = 1
    for (c in 'a'..'z') {
        map[MODE_LOWER][c.code] = c - 'a' + 2
    }
    map[MODE_DIGIT][' '.code] = 1
    for (c in '0'..'9') {
        map[MODE_DIGIT][c.code] = c - '0' + 2
    }
    map[MODE_DIGIT][','.code] = 12
    map[MODE_DIGIT]['.'.code] = 13
    // '\0', ' ', ^A..^G, '\b', '\t', '\n', ^K, '\f', '\r', ESC, FS, GS, RS, US, '@', '\\', '^',
    // '_', '`', '|', '~', DEL
    val mixedTable = intArrayOf(
        0, ' '.code, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10,
        11, 12, 13, 27, 28, 29, 30, 31, '@'.code, '\\'.code, '^'.code,
        '_'.code, '`'.code, '|'.code, '~'.code, 127,
    )
    for (i in mixedTable.indices) {
        map[MODE_MIXED][mixedTable[i]] = i
    }
    val punctTable = intArrayOf(
        0, '\r'.code, 0, 0, 0, 0, '!'.code, '\''.code, '#'.code, '$'.code, '%'.code, '&'.code, '\''.code,
        '('.code, ')'.code, '*'.code, '+'.code, ','.code, '-'.code, '.'.code, '/'.code, ':'.code, ';'.code,
        '<'.code, '='.code, '>'.code, '?'.code, '['.code, ']'.code, '{'.code, '}'.code,
    )
    for (i in punctTable.indices) {
        if (punctTable[i] > 0) {
            map[MODE_PUNCT][punctTable[i]] = i
        }
    }
    return map
}

// A map showing the available shift codes.  (The shifts to BINARY are not
// shown
private val SHIFT_TABLE: Array<IntArray> = Array(6) { IntArray(6) { -1 } }.also { table ->
    table[MODE_UPPER][MODE_PUNCT] = 0

    table[MODE_LOWER][MODE_PUNCT] = 0
    table[MODE_LOWER][MODE_UPPER] = 28

    table[MODE_MIXED][MODE_PUNCT] = 0

    table[MODE_DIGIT][MODE_PUNCT] = 0
    table[MODE_DIGIT][MODE_UPPER] = 15
}

/**
 * Produces a nearly optimal first-level encoding of [text] (bytes, read as unsigned) into Aztec's
 * character modes, Binary Shift runs and PUNCT pairs (`CR LF`, `. `, `, `, `: `).
 *
 * It uses a dynamic algorithm: for each prefix of the payload it keeps the set of encodings that
 * could still lead to an optimal result, adding one character (or one pair) at a time and
 * discarding every state that another state beats under all continuations.
 *
 * @param text the payload bytes; not modified.
 * @param eci the ECI designator to announce first with `FLG(n)`, or `null` for none.
 */
internal class AztecHighLevelEncoder(private val text: ByteArray, private val eci: Int? = null) {

    /** Returns the payload encoded as a bit stream (not yet stuffed or padded). */
    fun encode(): BitArray {
        var initialState = AztecState.INITIAL_STATE
        if (eci != null) {
            initialState = initialState.appendFLGn(eci)
        }
        var states: List<AztecState> = listOf(initialState)
        var index = 0
        while (index < text.size) {
            val nextChar = if (index + 1 < text.size) text[index + 1].toInt() else 0
            val pairCode = when (text[index].toInt()) {
                '\r'.code -> if (nextChar == '\n'.code) 2 else 0
                '.'.code -> if (nextChar == ' '.code) 3 else 0
                ','.code -> if (nextChar == ' '.code) 4 else 0
                ':'.code -> if (nextChar == ' '.code) 5 else 0
                else -> 0
            }
            if (pairCode > 0) {
                // We have one of the four special PUNCT pairs.  Treat them specially.
                // Get a new set of states for the two new characters.
                states = updateStateListForPair(states, index, pairCode)
                index++
            } else {
                // Get a new set of states for the new character.
                states = updateStateListForChar(states, index)
            }
            index++
        }
        // We are left with a set of states.  Find the shortest one (the first of equals, as
        // Collections.min does).
        var minState = states.first()
        for (state in states) {
            if (state.bitCount < minState.bitCount) {
                minState = state
            }
        }
        // Convert it to a bit array, and return.
        return minState.toBitArray(text)
    }

    // We update a set of states for a new character by updating each state
    // for the new character, merging the results, and then removing the
    // non-optimal states.
    private fun updateStateListForChar(states: List<AztecState>, index: Int): List<AztecState> {
        val result = ArrayList<AztecState>()
        for (state in states) {
            updateStateForChar(state, index, result)
        }
        return simplifyStates(result)
    }

    // Return a set of states that represent the possible ways of updating this
    // state for the next character.  The resulting set of states are added to
    // the "result" list.
    private fun updateStateForChar(state: AztecState, index: Int, result: MutableList<AztecState>) {
        val ch = text[index].toInt() and 0xFF
        val charInCurrentTable = charCode(state.mode, ch) > 0
        var stateNoBinary: AztecState? = null
        for (mode in 0..MODE_PUNCT) {
            val charInMode = charCode(mode, ch)
            if (charInMode > 0) {
                // Only create stateNoBinary the first time it's required.
                val noBinary = stateNoBinary ?: state.endBinaryShift(index).also { stateNoBinary = it }
                // Try generating the character by latching to its mode
                if (!charInCurrentTable || mode == state.mode || mode == MODE_DIGIT) {
                    // If the character is in the current table, we don't want to latch to
                    // any other mode except possibly digit (which uses only 4 bits).  Any
                    // other latch would be equally successful *after* this character, and
                    // so wouldn't save any bits.
                    result.add(noBinary.latchAndAppend(mode, charInMode))
                }
                // Try generating the character by switching to its mode.
                if (!charInCurrentTable && shiftTableEntry(state.mode, mode) >= 0) {
                    // It never makes sense to temporarily shift to another mode if the
                    // character exists in the current mode.  That can never save bits.
                    result.add(noBinary.shiftAndAppend(mode, charInMode))
                }
            }
        }
        if (state.binaryShiftByteCount > 0 || charCode(state.mode, ch) == 0) {
            // It's never worthwhile to go into binary shift mode if you're not already
            // in binary shift mode, and the character exists in your current mode.
            // That can never save bits over just outputting the char in the current mode.
            result.add(state.addBinaryShiftChar(index))
        }
    }

    private companion object {

        fun updateStateListForPair(states: List<AztecState>, index: Int, pairCode: Int): List<AztecState> {
            val result = ArrayList<AztecState>()
            for (state in states) {
                updateStateForPair(state, index, pairCode, result)
            }
            return simplifyStates(result)
        }

        fun updateStateForPair(state: AztecState, index: Int, pairCode: Int, result: MutableList<AztecState>) {
            val stateNoBinary = state.endBinaryShift(index)
            // Possibility 1.  Latch to MODE_PUNCT, and then append this code
            result.add(stateNoBinary.latchAndAppend(MODE_PUNCT, pairCode))
            if (state.mode != MODE_PUNCT) {
                // Possibility 2.  Shift to MODE_PUNCT, and then append this code.
                // Every state except MODE_PUNCT (handled above) can shift
                result.add(stateNoBinary.shiftAndAppend(MODE_PUNCT, pairCode))
            }
            if (pairCode == 3 || pairCode == 4) {
                // both characters are in DIGITS.  Sometimes better to just add two digits
                val digitState = stateNoBinary
                    .latchAndAppend(MODE_DIGIT, 16 - pairCode) // period or comma in DIGIT
                    .latchAndAppend(MODE_DIGIT, 1) // space in DIGIT
                result.add(digitState)
            }
            if (state.binaryShiftByteCount > 0) {
                // It only makes sense to do the characters as binary if we're already
                // in binary mode.
                result.add(state.addBinaryShiftChar(index).addBinaryShiftChar(index + 1))
            }
        }

        /**
         * Drops every state that another state is at least as good as. The survivors are kept in
         * the order of ZXing's `LinkedList` with `addFirst` (newest first), because that order
         * decides which of two equally short encodings [encode] returns.
         */
        fun simplifyStates(states: List<AztecState>): List<AztecState> {
            val result = ArrayList<AztecState>()
            for (newState in states) {
                var add = true
                var i = 0
                while (i < result.size) {
                    val oldState = result[i]
                    if (oldState.isBetterThanOrEqualTo(newState)) {
                        add = false
                        break
                    }
                    if (newState.isBetterThanOrEqualTo(oldState)) {
                        result.removeAt(i)
                    } else {
                        i++
                    }
                }
                if (add) {
                    result.add(0, newState)
                }
            }
            return result
        }
    }
}
