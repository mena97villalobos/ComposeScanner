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
 * core/src/main/java/com/google/zxing/oned/UPCEANReader.java (START_END_PATTERN, MIDDLE_PATTERN,
 * END_PATTERN, L_PATTERNS, L_AND_G_PATTERNS), oned/EAN13Reader.java (FIRST_DIGIT_ENCODINGS) and
 * oned/UPCEReader.java (NUMSYS_AND_CHECK_DIGIT_PATTERNS) at tag zxing-3.5.4 (f651b0a0). Changes:
 * only the encoding tables, kept private behind small append and lookup functions; a port note
 * corrects the parity example in UPCEReader's comment.
 */
package com.mena97villalobos.scanner.encoding.upcean

import com.mena97villalobos.scanner.encoding.common.appendPattern

/*
 * Every table below is private and never written after initialisation; the encoders reach them
 * only through the functions at the end of this file, so no code can alter them.
 */

/** Start/end guard pattern (bar, space, bar). */
private val START_END_PATTERN = intArrayOf(1, 1, 1)

/** Pattern marking the middle of an EAN/UPC-A symbol, separating the two halves (space first). */
private val MIDDLE_PATTERN = intArrayOf(1, 1, 1, 1, 1)

/** UPC-E end guard pattern (space first); UPC-E has no second half. */
private val END_PATTERN = intArrayOf(1, 1, 1, 1, 1, 1)

/**
 * "Odd", or "L" patterns used to encode UPC/EAN digits: the widths of space, bar, space, bar.
 * Written bar-first they are the right-half "R" patterns.
 */
private val L_PATTERNS: Array<IntArray> = arrayOf(
    intArrayOf(3, 2, 1, 1), // 0
    intArrayOf(2, 2, 2, 1), // 1
    intArrayOf(2, 1, 2, 2), // 2
    intArrayOf(1, 4, 1, 1), // 3
    intArrayOf(1, 1, 3, 2), // 4
    intArrayOf(1, 2, 3, 1), // 5
    intArrayOf(1, 1, 1, 4), // 6
    intArrayOf(1, 3, 1, 2), // 7
    intArrayOf(1, 2, 1, 3), // 8
    intArrayOf(3, 1, 1, 2), // 9
)

/**
 * As [L_PATTERNS] (indices 0–9), followed by the "even", or "G" patterns (indices 10–19), each of
 * which is the L pattern of the same digit with its widths reversed, derived here exactly as in
 * `UPCEANReader`'s static initialiser.
 */
private val L_AND_G_PATTERNS: Array<IntArray> = Array(20) { i ->
    if (i < 10) L_PATTERNS[i] else L_PATTERNS[i - 10].reversedArray()
}

/*
 * For an EAN-13 barcode, the first digit is represented by the parities used to encode the next
 * six digits, according to the table below. For example, if the barcode is 5 123456 789012 then
 * the value of the first digit is signified by using odd for '1', even for '2', even for '3', odd
 * for '4', odd for '5', and even for '6'. See http://en.wikipedia.org/wiki/EAN-13
 *
 *                Parity of next 6 digits
 *    Digit   0     1     2     3     4     5
 *       0    Odd   Odd   Odd   Odd   Odd   Odd
 *       1    Odd   Odd   Even  Odd   Even  Even
 *       2    Odd   Odd   Even  Even  Odd   Even
 *       3    Odd   Odd   Even  Even  Even  Odd
 *       4    Odd   Even  Odd   Odd   Even  Even
 *       5    Odd   Even  Even  Odd   Odd   Even
 *       6    Odd   Even  Even  Even  Odd   Odd
 *       7    Odd   Even  Odd   Even  Odd   Even
 *       8    Odd   Even  Odd   Even  Even  Odd
 *       9    Odd   Even  Even  Odd   Even  Odd
 *
 * Note that the encoding for '0' uses the same parity as a UPC barcode. Hence a UPC barcode can be
 * converted to an EAN-13 barcode by prepending a 0.
 *
 * The encoding is represented by the following array, which is a bit pattern using Odd = 0 and
 * Even = 1. For example, 5 is represented by:
 *
 *              Odd Even Even Odd Odd Even
 * in binary:
 *                0    1    1   0   0    1   == 0x19
 */

/** The EAN-13 left-half parities (6 bits, most significant first, 1 = even/G) of each first digit. */
private val FIRST_DIGIT_ENCODINGS = intArrayOf(
    0x00, 0x0B, 0x0D, 0xE, 0x13, 0x19, 0x1C, 0x15, 0x16, 0x1A,
)

/*
 * For an UPC-E barcode, the final digit is represented by the parities used to encode the middle
 * six digits, according to the table below.
 *
 *                Parity of next 6 digits
 *    Digit   0     1     2     3     4     5
 *       0    Even   Even  Even Odd  Odd   Odd
 *       1    Even   Even  Odd  Even Odd   Odd
 *       2    Even   Even  Odd  Odd  Even  Odd
 *       3    Even   Even  Odd  Odd  Odd   Even
 *       4    Even   Odd   Even Even Odd   Odd
 *       5    Even   Odd   Odd  Even Even  Odd
 *       6    Even   Odd   Odd  Odd  Even  Even
 *       7    Even   Odd   Even Odd  Even  Odd
 *       8    Even   Odd   Even Odd  Odd   Even
 *       9    Even   Odd   Odd  Even Odd   Even
 *
 * The encoding is represented by the following array, which is a bit pattern using Odd = 0 and
 * Even = 1. For example, 5 is represented by:
 *
 *              Odd Even Even Odd Odd Even
 * in binary:
 *                0    1    1   0   0    1   == 0x19
 *
 * (Port note: upstream copied that example from EAN13Reader. 0x19 is the number-system-1 entry;
 * for number system 0, check digit 5 is 0x26 = Even Odd Odd Even Even Odd.)
 */

/**
 * The UPC-E parities (6 bits, most significant first, 1 = even/G) that imply both the number system
 * (row 0 or 1; the table above is row 0, row 1 is its complement) and the check digit (column).
 */
private val NUMSYS_AND_CHECK_DIGIT_PATTERNS: Array<IntArray> = arrayOf(
    intArrayOf(0x38, 0x34, 0x32, 0x31, 0x2C, 0x26, 0x23, 0x2A, 0x29, 0x25),
    intArrayOf(0x07, 0x0B, 0x0D, 0x0E, 0x13, 0x19, 0x1C, 0x15, 0x16, 0x1A),
)

/** Writes the start or end guard (`101`) into [target] at [pos]; returns 3. */
internal fun appendStartEndGuard(target: BooleanArray, pos: Int): Int =
    appendPattern(target, pos, START_END_PATTERN, true)

/** Writes the EAN/UPC-A centre guard (`01010`) into [target] at [pos]; returns 5. */
internal fun appendMiddleGuard(target: BooleanArray, pos: Int): Int =
    appendPattern(target, pos, MIDDLE_PATTERN, false)

/** Writes the UPC-E end guard (`010101`) into [target] at [pos]; returns 6. */
internal fun appendUpcEEndGuard(target: BooleanArray, pos: Int): Int =
    appendPattern(target, pos, END_PATTERN, false)

/**
 * Writes [digit] (0–9) as a left-half character into [target] at [pos], space first: its L (odd
 * parity) pattern, or its G (even parity) pattern when [even]. Returns 7.
 */
internal fun appendLeftDigit(target: BooleanArray, pos: Int, digit: Int, even: Boolean): Int =
    appendPattern(target, pos, L_AND_G_PATTERNS[if (even) digit + 10 else digit], false)

/** Writes [digit] (0–9) as a right-half R character (the L widths, bar first) into [target] at [pos]; returns 7. */
internal fun appendRightDigit(target: BooleanArray, pos: Int, digit: Int): Int =
    appendPattern(target, pos, L_PATTERNS[digit], true)

/** `EAN13Reader.FIRST_DIGIT_ENCODINGS[firstDigit]`: the left-half parities that encode [firstDigit]. */
internal fun ean13FirstDigitParities(firstDigit: Int): Int = FIRST_DIGIT_ENCODINGS[firstDigit]

/** `UPCEReader.NUMSYS_AND_CHECK_DIGIT_PATTERNS[numberSystem][checkDigit]`: the UPC-E parities. */
internal fun upcEParities(numberSystem: Int, checkDigit: Int): Int =
    NUMSYS_AND_CHECK_DIGIT_PATTERNS[numberSystem][checkDigit]

/** A copy of `L_AND_G_PATTERNS[index]` (0–9 L, 10–19 G), for the table tests. */
internal fun lAndGPatternWidths(index: Int): IntArray = L_AND_G_PATTERNS[index].copyOf()
