// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.encoding.codePointAt

/*
 * Helpers shared by the five linear encoders of this package (Code 128, Code 39, Code 93, Codabar
 * and ITF). Every encoder validates in the same order, so a caller always sees the same error for
 * the same input:
 *   1. InvalidCharacter for the first offending character, in index order;
 *   2. ContentTooLong when the count that MAX_LINEAR_CHARACTERS describes is over 80;
 *   3. InvalidLength for a character count the structure forbids (ITF and Code 128 set C need an
 *      even count).
 */

/**
 * The most characters a linear symbol of this package carries (spec B.2): Code 39 and Code 93
 * count symbol characters after Full ASCII expansion (check characters excluded), ITF counts
 * digits, and Code 128 and Codabar count input characters. For Codabar that includes the guards
 * when the input has them (spec B.1), but not the default `A…A` pair the encoder adds.
 */
internal const val MAX_LINEAR_CHARACTERS: Int = 80

/** `true` for the ASCII digits `0`..`9` only; `Char.isDigit()` would also accept digits such as `٣`. */
internal fun isAsciiDigit(c: Char): Boolean = c in '0'..'9'

/**
 * The failure for the character at UTF-16 [index] of [contents], carrying its full code point (a
 * surrogate pair is reported as one code point at the index of its high surrogate).
 */
internal fun invalidCharacter(format: BarcodeFormat, contents: String, index: Int): EncodeFailure =
    EncodeFailure(BarcodeEncodingError.InvalidCharacter(format, index, codePointAt(contents, index)))

/** The failure for data that exceeds [MAX_LINEAR_CHARACTERS]. */
internal fun contentTooLong(format: BarcodeFormat): EncodeFailure =
    EncodeFailure(BarcodeEncodingError.ContentTooLong(format))

/**
 * Checks the `wideToNarrow` test hook. 3 ships (spec B.3 #5: ISO 16388 and 16390 ask for at least
 * 2.2 when the module is under 0.5 mm, which is always true on a screen); 2 reproduces ZXing's
 * Code 39 and Codabar writers for parity tests. The public API cannot reach any other value.
 */
internal fun requireWideToNarrow(wideToNarrow: Int) {
    require(wideToNarrow in 2..3) { "wideToNarrow must be 2 or 3, was $wideToNarrow" }
}

/**
 * Expands a wide/narrow bit pattern into run widths: element `i` of [elements] is wide ([wide]
 * modules) when bit `elements - 1 - i` of [pattern] is set, else 1 module. This is how ZXing's
 * Code 39 and Codabar tables encode a character, most significant bit first.
 */
internal fun wideNarrowWidths(pattern: Int, elements: Int, wide: Int): IntArray =
    IntArray(elements) { i -> if ((pattern shr (elements - 1 - i)) and 1 != 0) wide else 1 }

/** Wraps the single row of a linear symbol as a matrix of height 1. */
internal fun linearMatrix(format: BarcodeFormat, row: BooleanArray, encodedContents: String): BarcodeMatrix =
    barcodeMatrixOf(format, row.size, 1, row, encodedContents)
