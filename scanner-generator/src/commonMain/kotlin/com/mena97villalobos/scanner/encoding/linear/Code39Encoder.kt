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
 * core/src/main/java/com/google/zxing/oned/Code39Writer.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: Full ASCII is opt-in and applied to every character (spec B.3 #4); optional mod-43 check
 * character (B.3 #12); wide:narrow ratio parameter, 3 by default (B.3 #5); typed errors.
 */
package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.Code39Options
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.common.appendPattern

/**
 * Encodes [contents] as Code 39 with `*` start/stop, per `options` (Full ASCII, mod-43 check).
 * [wideToNarrow] is a test hook (3 ships; 2 matches ZXing for parity tests), not public API.
 *
 * - Without `fullAscii`, only the 43 characters `0-9 A-Z - . space $ / + %` are accepted.
 * - With `fullAscii`, ASCII 0..127 is accepted and **every** character is written as its Full
 *   ASCII form, including `$`→`/D`, `%`→`/E`, `/`→`/O` and `+`→`/K`, so the symbol reads back the
 *   same in any reader set to Full ASCII mode. (ZXing converts only when some character is outside
 *   the base set, which makes `A$B` ambiguous.)
 * - With `checkDigit`, the mod-43 check character of the symbol characters is appended; it is also
 *   appended to `encodedContents`.
 *
 * Each character is 5 bars and 4 spaces, 3 of them wide, followed by a 1-module gap, so the symbol
 * is `(6 + 3·wideToNarrow)·(n + 2) + n + 1` modules for n symbol characters: 31 + 16n at 3:1.
 *
 * @throws EncodeFailure with `InvalidCharacter` (a character outside the accepted set) or
 *   `ContentTooLong` (more than [MAX_LINEAR_CHARACTERS] symbol characters after expansion, not
 *   counting the check character).
 */
internal fun encodeCode39(contents: String, options: Code39Options, wideToNarrow: Int = 3): BarcodeMatrix {
    requireWideToNarrow(wideToNarrow)
    val symbolCharacters = code39SymbolCharacters(contents, options)
    val length = symbolCharacters.length

    val characterWidth = 6 + 3 * wideToNarrow
    val codeWidth = characterWidth * (length + 2) + length + 1
    val result = BooleanArray(codeWidth)
    val narrowWhite = intArrayOf(1)
    var pos = appendPattern(result, 0, code39Widths(CODE39_ASTERISK_ENCODING, wideToNarrow), true)
    pos += appendPattern(result, pos, narrowWhite, false)
    // append next character to byte matrix
    for (i in 0 until length) {
        val indexInString = CODE39_ALPHABET.indexOf(symbolCharacters[i])
        pos += appendPattern(result, pos, code39Widths(code39Encoding(indexInString), wideToNarrow), true)
        pos += appendPattern(result, pos, narrowWhite, false)
    }
    appendPattern(result, pos, code39Widths(CODE39_ASTERISK_ENCODING, wideToNarrow), true)

    val encodedContents = if (options.checkDigit) contents + symbolCharacters.last() else contents
    return linearMatrix(BarcodeFormat.CODE_39, result, encodedContents)
}

/**
 * The characters written between the `*` guards: [contents] itself, or its Full ASCII expansion
 * when `options.fullAscii` is set, followed by the mod-43 check character when
 * `options.checkDigit` is set.
 *
 * ```
 * code39SymbolCharacters("CODE39", Code39Options(checkDigit = true))   // "CODE39W"
 * code39SymbolCharacters("abc", Code39Options(fullAscii = true))       // "+A+B+C"
 * code39SymbolCharacters("A$B", Code39Options(fullAscii = true))       // "A/DB"
 * ```
 *
 * @throws EncodeFailure as [encodeCode39] does.
 */
internal fun code39SymbolCharacters(contents: String, options: Code39Options): String {
    val data = if (options.fullAscii) {
        for (i in contents.indices) {
            if (contents[i].code > 127) throw invalidCharacter(BarcodeFormat.CODE_39, contents, i)
        }
        toCode39FullAscii(contents)
    } else {
        for (i in contents.indices) {
            if (CODE39_ALPHABET.indexOf(contents[i]) < 0) throw invalidCharacter(BarcodeFormat.CODE_39, contents, i)
        }
        contents
    }
    if (data.length > MAX_LINEAR_CHARACTERS) throw contentTooLong(BarcodeFormat.CODE_39)
    return if (options.checkDigit) data + code39CheckCharacter(data) else data
}

/**
 * The mod-43 check character of [symbolCharacters] (characters of [CODE39_ALPHABET]): the sum of
 * their alphabet indices modulo 43, as a character. `"CODE39"` gives `'W'`.
 */
internal fun code39CheckCharacter(symbolCharacters: String): Char {
    var total = 0
    for (c in symbolCharacters) total += CODE39_ALPHABET.indexOf(c)
    return CODE39_ALPHABET[total % 43]
}

/** The run widths of a 9-element pattern, wide elements [wideToNarrow] modules (ZXing's `toIntArray`). */
private fun code39Widths(pattern: Int, wideToNarrow: Int): IntArray = wideNarrowWidths(pattern, 9, wideToNarrow)

/**
 * The Full ASCII expansion of ASCII [contents] (ZXing's `tryToConvertToExtendedMode`), applied to
 * every character: `$`, `%`, `/` and `+` become two-character pairs too.
 */
private fun toCode39FullAscii(contents: String): String {
    val extendedContent = StringBuilder(contents.length * 2)
    for (character in contents) {
        when (character) {
            '\u0000' -> extendedContent.append("%U")
            ' ', '-', '.' -> extendedContent.append(character)
            '@' -> extendedContent.append("%V")
            '`' -> extendedContent.append("%W")
            else -> when {
                character.code <= 26 -> {
                    extendedContent.append('$')
                    extendedContent.append('A' + (character.code - 1))
                }
                character < ' ' -> {
                    extendedContent.append('%')
                    extendedContent.append('A' + (character.code - 27))
                }
                character <= ',' || character == '/' || character == ':' -> {
                    extendedContent.append('/')
                    extendedContent.append('A' + (character.code - 33))
                }
                character <= '9' -> extendedContent.append('0' + (character.code - 48))
                character <= '?' -> {
                    extendedContent.append('%')
                    extendedContent.append('F' + (character.code - 59))
                }
                character <= 'Z' -> extendedContent.append('A' + (character.code - 65))
                character <= '_' -> {
                    extendedContent.append('%')
                    extendedContent.append('K' + (character.code - 91))
                }
                character <= 'z' -> {
                    extendedContent.append('+')
                    extendedContent.append('A' + (character.code - 97))
                }
                else -> {
                    // { | } ~ DEL; the caller has rejected everything above 127
                    extendedContent.append('%')
                    extendedContent.append('P' + (character.code - 123))
                }
            }
        }
    }
    return extendedContent.toString()
}
