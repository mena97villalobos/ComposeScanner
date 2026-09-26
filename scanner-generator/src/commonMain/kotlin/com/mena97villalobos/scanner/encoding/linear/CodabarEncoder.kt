/*
 * Copyright 2011 ZXing authors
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
 * core/src/main/java/com/google/zxing/oned/CodaBarWriter.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: guards normalised to A-D and any pair allowed (spec B.3 #11); wide:narrow ratio parameter,
 * 3 by default (B.3 #5); ASCII digits only; typed errors; 80-char input cap.
 */
package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.common.appendPattern

/**
 * Encodes [contents] as Codabar, adding `A…A` guards when none are given and normalising the
 * T/N/`*`/E aliases to A–D. [wideToNarrow] is a test hook (3 ships; 2 matches ZXing).
 *
 * The data characters are `0-9 - $ : / . +`. Start/stop guards are optional but go on **both**
 * ends or neither; they are case-insensitive, `A`..`D` or their aliases `T`, `N`, `*`, `E`, and
 * any pair is allowed (ZXing requires both from the same family). `encodedContents` is the
 * normalised symbol, guards included: `40156` gives `A40156A`, `t123n` gives `A123B`.
 *
 * Each character is 4 bars and 3 spaces (2 or 3 of them wide), with a 1-module gap between
 * characters.
 *
 * Like ZXing's writer, this encodes a guard pair with no data between the guards (`AB`). That
 * symbol carries nothing: ZXing's reader, which wants at least 4 characters, ignores it, as it
 * ignores a single data character (`1` → `A1A`).
 *
 * @throws EncodeFailure with `InvalidCharacter` (a character outside the alphabet, or a guard
 *   character anywhere but at both ends: `A123` fails at index 0, `12A3` at index 2) or
 *   `ContentTooLong` ([contents] longer than [MAX_LINEAR_CHARACTERS], its guards counted when it
 *   has them: 80 data characters fit without guards, 78 between guards).
 */
internal fun encodeCodabar(contents: String, wideToNarrow: Int = 3): BarcodeMatrix {
    requireWideToNarrow(wideToNarrow)
    val symbol = codabarSymbolCharacters(contents)

    // The start and stop characters have 3 wide elements, the data characters 2 or 3.
    var resultLength = symbol.length - 1 // A blank is placed between each character.
    val widths = Array(symbol.length) { index ->
        wideNarrowWidths(codabarEncoding(CODABAR_ALPHABET.indexOf(symbol[index])), 7, wideToNarrow)
            .also { resultLength += it.sum() }
    }

    val result = BooleanArray(resultLength)
    var position = 0
    for (index in widths.indices) {
        position += appendPattern(result, position, widths[index], true)
        if (index < widths.size - 1) {
            result[position] = false
            position++
        }
    }
    return linearMatrix(BarcodeFormat.CODABAR, result, symbol)
}

/**
 * The normalised Codabar symbol for [contents]: upper-case `A`..`D` guards on both ends (`A` when
 * none are given) around the data characters.
 *
 * ```
 * codabarSymbolCharacters("40156")     // "A40156A"
 * codabarSymbolCharacters("t123n")     // "A123B"
 * codabarSymbolCharacters("A40156B")   // "A40156B"
 * ```
 *
 * @throws EncodeFailure as [encodeCodabar] does.
 */
internal fun codabarSymbolCharacters(contents: String): String {
    val length = contents.length
    val start = if (length >= 2) normalizedGuard(contents[0]) else null
    val stop = if (length >= 2) normalizedGuard(contents[length - 1]) else null
    val guarded = start != null && stop != null
    val dataStart = if (guarded) 1 else 0
    val dataEnd = if (guarded) length - 1 else length

    // A guard anywhere else, including one at a single end, is a misplaced character.
    for (i in dataStart until dataEnd) {
        if (CODABAR_ALPHABET.indexOf(contents[i]) !in 0 until CODABAR_DATA_CHARACTERS) {
            throw invalidCharacter(BarcodeFormat.CODABAR, contents, i)
        }
    }
    // Spec B.1 counts the input, guards included when given (so the default guards are free).
    if (length > MAX_LINEAR_CHARACTERS) throw contentTooLong(BarcodeFormat.CODABAR)

    return buildString(dataEnd - dataStart + 2) {
        append(start ?: DEFAULT_GUARD)
        appendRange(contents, dataStart, dataEnd)
        append(stop ?: DEFAULT_GUARD)
    }
}

/** The first 16 characters of [CODABAR_ALPHABET] are data; the last 4 are the guards A..D. */
private const val CODABAR_DATA_CHARACTERS: Int = 16

/** ZXing's default start/stop character, used when [codabarSymbolCharacters] gets no guards. */
private const val DEFAULT_GUARD: Char = 'A'

/**
 * [c] as a start/stop character `A`..`D` if it is one (case-insensitively), mapping the aliases
 * T→A, N→B, `*`→C and E→D; otherwise `null`.
 */
private fun normalizedGuard(c: Char): Char? = when (c) {
    'A', 'a', 'T', 't' -> 'A'
    'B', 'b', 'N', 'n' -> 'B'
    'C', 'c', '*' -> 'C'
    'D', 'd', 'E', 'e' -> 'D'
    else -> null
}
