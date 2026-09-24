/*
 * Copyright 2015 ZXing authors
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
 * core/src/main/java/com/google/zxing/oned/Code93Writer.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: typed errors instead of IllegalArgumentException; the symbol characters (start, data,
 * checks, stop) are built as one string and exposed for tests.
 */
package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.EncodeFailure

/**
 * Encodes ASCII 0..127 [contents] as Code 93 with the mandatory C and K check characters.
 *
 * Full ASCII is always on: every character outside the 43-character base set (`0-9 A-Z - . space
 * $ / + %`) is written as a pair of one of the four dedicated shift symbols and a base character.
 * The shift symbols never occur in plain data, so the encoding is unambiguous, and readers turn the
 * pairs back into the original characters (ZXing's reader always does, and so do both of Apple
 * Vision's `Code93` and `Code93i` symbologies).
 *
 * Each symbol character is 9 modules; the symbol is `*`, the n characters after expansion, the C
 * check (weights 1..20), the K check (weights 1..15), `*` and a 1-module termination bar:
 * 9·(n + 4) + 1 modules. `encodedContents` is [contents] unchanged.
 *
 * @throws EncodeFailure with `InvalidCharacter` (a character above 127) or `ContentTooLong` (more
 *   than [MAX_LINEAR_CHARACTERS] characters after expansion, not counting the check characters).
 */
internal fun encodeCode93(contents: String): BarcodeMatrix {
    val symbol = code93SymbolCharacters(contents)
    // length of code + 2 start/stop characters + 2 checksums, each of 9 bits, plus a termination bar
    val result = BooleanArray(symbol.length * 9 + 1)
    var pos = 0
    for (c in symbol) {
        pos += appendCode93Pattern(result, pos, code93Encoding(CODE93_ALPHABET.indexOf(c)))
    }
    // termination bar (single black bar)
    result[pos] = true
    return linearMatrix(BarcodeFormat.CODE_93, result, contents)
}

/**
 * Every symbol character of [contents], start and stop included, as characters of
 * [CODE93_ALPHABET] (`a`..`d` are the shift symbols ($), (%), (/) and (+)).
 *
 * ```
 * code93SymbolCharacters("TEST93")   // "*TEST93+6*"
 * code93SymbolCharacters("abc")      // "*dAdBdC" + the two check characters + "*"
 * ```
 *
 * @throws EncodeFailure as [encodeCode93] does.
 */
internal fun code93SymbolCharacters(contents: String): String {
    for (i in contents.indices) {
        if (contents[i].code > 127) throw invalidCharacter(BarcodeFormat.CODE_93, contents, i)
    }
    val extended = convertToExtended(contents)
    if (extended.length > MAX_LINEAR_CHARACTERS) throw contentTooLong(BarcodeFormat.CODE_93)

    // add two checksums
    val check1 = CODE93_ALPHABET[computeChecksumIndex(extended, 20)]
    // append the contents to reflect the first checksum added
    val check2 = CODE93_ALPHABET[computeChecksumIndex(extended + check1, 15)]
    return "*$extended$check1$check2*"
}

/** Writes the 9 modules of [pattern] (1 bits = bars, most significant first) and returns 9. */
private fun appendCode93Pattern(target: BooleanArray, pos: Int, pattern: Int): Int {
    for (i in 0 until 9) {
        val temp = pattern and (1 shl (8 - i))
        target[pos + i] = temp != 0
    }
    return 9
}

/**
 * The mod-47 check value of [contents]: the sum of each character's value times a weight counting
 * 1, 2, … from the right and wrapping after [maxWeight] (20 for C, 15 for K).
 */
private fun computeChecksumIndex(contents: String, maxWeight: Int): Int {
    var weight = 1
    var total = 0

    for (i in contents.length - 1 downTo 0) {
        val indexInString = CODE93_ALPHABET.indexOf(contents[i])
        total += indexInString * weight
        if (++weight > maxWeight) {
            weight = 1
        }
    }
    return total % 47
}

/**
 * The Full ASCII expansion of ASCII [contents] into [CODE93_ALPHABET] characters (ZXing's
 * `convertToExtended`). The caller has rejected every character above 127.
 */
internal fun convertToExtended(contents: String): String {
    val extendedContent = StringBuilder(contents.length * 2)
    for (character in contents) {
        // ($)=a, (%)=b, (/)=c, (+)=d. see Code93Reader.ALPHABET_STRING
        when {
            character.code == 0 -> {
                // NUL: (%)U
                extendedContent.append("bU")
            }
            character.code <= 26 -> {
                // SOH - SUB: ($)A - ($)Z
                extendedContent.append('a')
                extendedContent.append('A' + (character.code - 1))
            }
            character.code <= 31 -> {
                // ESC - US: (%)A - (%)E
                extendedContent.append('b')
                extendedContent.append('A' + (character.code - 27))
            }
            character == ' ' || character == '$' || character == '%' || character == '+' -> {
                // space $ % +
                extendedContent.append(character)
            }
            character <= ',' -> {
                // ! " # & ' ( ) * ,: (/)A - (/)L
                extendedContent.append('c')
                extendedContent.append('A' + (character - '!'))
            }
            character <= '9' -> extendedContent.append(character)
            character == ':' -> {
                // :: (/)Z
                extendedContent.append("cZ")
            }
            character <= '?' -> {
                // ; - ?: (%)F - (%)J
                extendedContent.append('b')
                extendedContent.append('F' + (character - ';'))
            }
            character == '@' -> {
                // @: (%)V
                extendedContent.append("bV")
            }
            character <= 'Z' -> {
                // A - Z
                extendedContent.append(character)
            }
            character <= '_' -> {
                // [ - _: (%)K - (%)O
                extendedContent.append('b')
                extendedContent.append('K' + (character - '['))
            }
            character == '`' -> {
                // `: (%)W
                extendedContent.append("bW")
            }
            character <= 'z' -> {
                // a - z: (+)A - (+)Z
                extendedContent.append('d')
                extendedContent.append('A' + (character - 'a'))
            }
            else -> {
                // { - DEL: (%)P - (%)T
                extendedContent.append('b')
                extendedContent.append('P' + (character - '{'))
            }
        }
    }
    return extendedContent.toString()
}
