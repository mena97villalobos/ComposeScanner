/*
 * Copyright 2010 ZXing authors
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
 * core/src/main/java/com/google/zxing/oned/Code128Writer.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: the encodeFast path only (no MinimalEncoder); no in-band FNC escapes, so every code
 * point above 127 is rejected (spec B.3 #3); typed errors and the 80-character cap.
 */
package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.Code128CodeSet
import com.mena97villalobos.scanner.Code128Options
import com.mena97villalobos.scanner.encoding.EncodeFailure

/**
 * Encodes ASCII 0..127 [contents] (at most 80 chars) as Code 128 with `options.codeSet`. No
 * in-band FNC escapes: U+00F1..U+00F4 and every code point above 127 give `InvalidCharacter`.
 *
 * [Code128CodeSet.AUTO] uses ZXing's `encodeFast` heuristic (not the optimal encoding): it starts
 * in set C for two or more leading digits and otherwise in B; from B it switches to C for a run of
 * at least four digits (one digit later when the run is odd), from A for any two digits; it moves
 * to A for a control character and stays there while characters below '`' follow. A forced set
 * encodes every character in that set: A takes ASCII 0..95, B takes 32..127, and C takes an even
 * number of digits.
 *
 * The matrix is one row of 11 modules per symbol character plus 13 for the stop character, and
 * `encodedContents` is [contents] unchanged.
 *
 * @throws EncodeFailure with `InvalidCharacter` (a character above 127 or outside the forced set),
 *   `ContentTooLong` (more than [MAX_LINEAR_CHARACTERS] chars) or `InvalidLength` (an odd count
 *   with set C), checked in that order.
 */
internal fun encodeCode128(contents: String, options: Code128Options): BarcodeMatrix {
    val codewords = code128Codewords(contents, options.codeSet)
    var width = 0
    for (value in codewords) width += code128PatternWidth(value)
    val row = BooleanArray(width)
    var pos = 0
    for (value in codewords) pos += appendCode128Pattern(row, pos, value)
    return linearMatrix(BarcodeFormat.CODE_128, row, contents)
}

/**
 * The symbol character values of [contents] in [codeSet]: the start character, the data with any
 * code-set switches, the mod-103 check character and the stop character.
 *
 * ```
 * code128Codewords("ABC", Code128CodeSet.AUTO)       // [104, 33, 34, 35, 1, 106]
 * code128Codewords("1234567", Code128CodeSet.AUTO)   // [105, 12, 34, 56, 100, 23, 44, 106]
 * ```
 *
 * @throws EncodeFailure as [encodeCode128] does.
 */
internal fun code128Codewords(contents: String, codeSet: Code128CodeSet): IntArray {
    val forcedCodeSet = checkCode128(contents, codeSet)
    return encodeFast(contents, forcedCodeSet)
}

/**
 * Validates [contents] (ZXing's `check`, without the FNC escapes) and returns the switch value of
 * the forced code set, or -1 for [Code128CodeSet.AUTO].
 */
private fun checkCode128(contents: String, codeSet: Code128CodeSet): Int {
    val forcedCodeSet = when (codeSet) {
        Code128CodeSet.AUTO -> -1
        Code128CodeSet.A -> CODE128_CODE_A
        Code128CodeSet.B -> CODE128_CODE_B
        Code128CodeSet.C -> CODE128_CODE_C
    }
    for (i in contents.indices) {
        val c = contents[i]
        val encodable = c.code <= 127 && when (forcedCodeSet) {
            // allows no ascii above 95 (no lower caps, no special symbols)
            CODE128_CODE_A -> c.code <= 95
            // allows no ascii below 32 (terminal symbols)
            CODE128_CODE_B -> c.code >= 32
            // allows only numbers
            CODE128_CODE_C -> isAsciiDigit(c)
            else -> true
        }
        if (!encodable) throw invalidCharacter(BarcodeFormat.CODE_128, contents, i)
    }
    if (contents.length > MAX_LINEAR_CHARACTERS) throw contentTooLong(BarcodeFormat.CODE_128)
    if (forcedCodeSet == CODE128_CODE_C && contents.length % 2 != 0) throw oddDigitCount(contents)
    return forcedCodeSet
}

/** Set C encodes digit pairs, so an odd digit count cannot be encoded in it. */
private fun oddDigitCount(contents: String): EncodeFailure =
    EncodeFailure(BarcodeEncodingError.InvalidLength(BarcodeFormat.CODE_128, contents.length))

private fun encodeFast(contents: String, forcedCodeSet: Int): IntArray {
    val length = contents.length

    // At most one code-set switch per data character, plus start, check and stop.
    val codewords = IntArray(2 * length + 3)
    var count = 0
    var checkSum = 0
    var checkWeight = 1
    var codeSet = 0 // selected code (CODE_CODE_B or CODE_CODE_C)
    var position = 0 // position in contents

    while (position < length) {
        // Select code to use
        val newCodeSet = if (forcedCodeSet == -1) chooseCode(contents, position, codeSet) else forcedCodeSet

        // Get the pattern index
        val patternIndex: Int
        if (newCodeSet == codeSet) {
            // Encode the current character
            when (codeSet) {
                CODE128_CODE_A -> {
                    val index = contents[position].code - ' '.code
                    // everything below a space character comes behind the underscore in the code patterns table
                    patternIndex = if (index < 0) index + '`'.code else index
                }
                CODE128_CODE_B -> patternIndex = contents[position].code - ' '.code
                else -> {
                    // CODE_CODE_C
                    if (position + 1 == length) {
                        // this is the last character, but the encoding is C, which always encodes two characters
                        throw oddDigitCount(contents)
                    }
                    patternIndex = (contents[position] - '0') * 10 + (contents[position + 1] - '0')
                    position++ // Also incremented below
                }
            }
            position++
        } else {
            // Should we change the current code?
            // Do we have a code set?
            patternIndex = if (codeSet == 0) {
                // No, we don't have a code set
                when (newCodeSet) {
                    CODE128_CODE_A -> CODE128_START_A
                    CODE128_CODE_B -> CODE128_START_B
                    else -> CODE128_START_C
                }
            } else {
                // Yes, we have a code set
                newCodeSet
            }
            codeSet = newCodeSet
        }

        codewords[count++] = patternIndex

        // Compute checksum
        checkSum += patternIndex * checkWeight
        if (position != 0) {
            checkWeight++
        }
    }
    codewords[count++] = checkSum % CODE128_CHECK_MODULUS
    codewords[count++] = CODE128_STOP
    return codewords.copyOf(count)
}

/** Results of minimal lookahead for code C (ZXing's `CType` without `FNC_1`, which cannot occur here). */
private enum class CType {
    UNCODABLE,
    ONE_DIGIT,
    TWO_DIGITS,
}

private fun findCType(value: String, start: Int): CType {
    val last = value.length
    if (start >= last) {
        return CType.UNCODABLE
    }
    if (!isAsciiDigit(value[start])) {
        return CType.UNCODABLE
    }
    if (start + 1 >= last) {
        return CType.ONE_DIGIT
    }
    if (!isAsciiDigit(value[start + 1])) {
        return CType.ONE_DIGIT
    }
    return CType.TWO_DIGITS
}

/**
 * ZXing's code-set heuristic. Its FNC_1 branches are gone, since no escape reaches the encoder; the
 * decisions for every other input are unchanged, including ZXing's quirk that set A (like the
 * start) switches to set C for as few as two digits.
 */
private fun chooseCode(value: String, start: Int, oldCode: Int): Int {
    var lookahead = findCType(value, start)
    if (lookahead == CType.ONE_DIGIT) {
        if (oldCode == CODE128_CODE_A) {
            return CODE128_CODE_A
        }
        return CODE128_CODE_B
    }
    if (lookahead == CType.UNCODABLE) {
        if (start < value.length) {
            val c = value[start]
            if (c < ' ' || (oldCode == CODE128_CODE_A && c < '`')) {
                // can continue in code A, encodes ASCII 0 to 95
                return CODE128_CODE_A
            }
        }
        return CODE128_CODE_B // no choice
    }
    if (oldCode == CODE128_CODE_C) { // can continue in code C
        return CODE128_CODE_C
    }
    if (oldCode == CODE128_CODE_B) {
        // Seen two consecutive digits, see what follows
        lookahead = findCType(value, start + 2)
        if (lookahead == CType.UNCODABLE || lookahead == CType.ONE_DIGIT) {
            return CODE128_CODE_B // not worth switching now
        }
        // At this point, there are at least 4 consecutive digits.
        // Look ahead to choose whether to switch now or on the next round.
        var index = start + 4
        lookahead = findCType(value, index)
        while (lookahead == CType.TWO_DIGITS) {
            index += 2
            lookahead = findCType(value, index)
        }
        if (lookahead == CType.ONE_DIGIT) { // odd number of digits, switch later
            return CODE128_CODE_B
        }
        return CODE128_CODE_C // even number of digits, switch now
    }
    // Here oldCode == 0 (choosing the initial code) or CODE_CODE_A, and at least two digits follow:
    // start in, or switch to, code C.
    return CODE128_CODE_C
}
