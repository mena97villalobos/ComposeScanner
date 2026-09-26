/*
 * Copyright 2011 ZXing authors
 * Copyright 2006 Jeremias Maerki in part, and ZXing Authors in part
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modifications Copyright 2026 Bryan Mena: ported to Kotlin Multiplatform from zxing/zxing
 * core/src/main/java/com/google/zxing/pdf417/encoder/PDF417HighLevelEncoder.java and
 * Compaction.java at tag zxing-3.5.4 (f651b0a0). Changes: works on a Latin-1 view of the payload
 * bytes with the ECI passed separately (no Charset, no autoECI/MinimalECIInput paths); codewords
 * are IntArrays; numeric compaction converts to base 900 without BigInteger; the user-defined ECI
 * (925) codeword is written as eci - 810900; forced TEXT/NUMERIC compaction reject characters
 * they cannot encode with InvalidCharacter instead of emitting a corrupt codeword or throwing
 * NumberFormatException.
 */

/*
 * This file has been modified from its original form in Barcode4J.
 */

package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encoding.EncodeFailure

/**
 * Represents possible PDF417 barcode compaction types. The public API always uses [AUTO]; the
 * forced modes exist for the ported ZXing tests only.
 *
 * A forced [TEXT] or [NUMERIC] compaction reports a byte it cannot encode as `InvalidCharacter`
 * with the byte's offset in the payload and the byte value (0..255), not the UTF-16 index and code
 * point that the public `InvalidCharacter` contract describes; map them back before ever exposing
 * these modes.
 */
internal enum class Pdf417Compaction {
    /** ZXing's heuristic mix of text, numeric and byte compaction (ISO/IEC 15438 Annex P). */
    AUTO,

    /** Text compaction only; every byte must be a text character (tab, LF, CR or 32..126). */
    TEXT,

    /** Byte compaction only. */
    BYTE,

    /** Numeric compaction only; every byte must be an ASCII digit. */
    NUMERIC,
}

/** code for Text compaction */
private const val TEXT_COMPACTION = 0

/** code for Byte compaction */
private const val BYTE_COMPACTION = 1

/** code for Numeric compaction */
private const val NUMERIC_COMPACTION = 2

/** Text compaction submode Alpha */
private const val SUBMODE_ALPHA = 0

/** Text compaction submode Lower */
private const val SUBMODE_LOWER = 1

/** Text compaction submode Mixed */
private const val SUBMODE_MIXED = 2

/** Text compaction submode Punctuation */
private const val SUBMODE_PUNCTUATION = 3

/** mode latch to Text Compaction mode */
internal const val LATCH_TO_TEXT: Int = 900

/** mode latch to Byte Compaction mode (number of characters NOT a multiple of 6) */
internal const val LATCH_TO_BYTE_PADDED: Int = 901

/** mode latch to Numeric Compaction mode */
internal const val LATCH_TO_NUMERIC: Int = 902

/** mode shift to Byte Compaction mode */
internal const val SHIFT_TO_BYTE: Int = 913

/** mode latch to Byte Compaction mode (number of characters a multiple of 6) */
internal const val LATCH_TO_BYTE: Int = 924

/** identifier for a user defined Extended Channel Interpretation (ECI) */
internal const val ECI_USER_DEFINED: Int = 925

/** identifier for a general purpose ECO format */
internal const val ECI_GENERAL_PURPOSE: Int = 926

/** identifier for an ECI of a character set of code page */
internal const val ECI_CHARSET: Int = 927

/** Raw code table for text compaction Mixed sub-mode (0 marks an unused slot). */
private val TEXT_MIXED_RAW = intArrayOf(
    48, 49, 50, 51, 52, 53, 54, 55, 56, 57, 38, 13, 9, 44, 58,
    35, 45, 46, 36, 47, 43, 37, 42, 61, 94, 0, 32, 0, 0, 0,
)

/** Raw code table for text compaction: Punctuation sub-mode (0 marks an unused slot). */
private val TEXT_PUNCTUATION_RAW = intArrayOf(
    59, 60, 62, 64, 91, 92, 93, 95, 96, 126, 33, 13, 9, 44, 58,
    10, 45, 46, 36, 47, 34, 124, 42, 40, 41, 63, 123, 125, 39, 0,
)

/** Inverse of [TEXT_MIXED_RAW] over ASCII: the Mixed sub-mode value of each char, or -1. */
private val MIXED: IntArray = inverse(TEXT_MIXED_RAW)

/** Inverse of [TEXT_PUNCTUATION_RAW] over ASCII: the Punctuation sub-mode value of each char, or -1. */
private val PUNCTUATION: IntArray = inverse(TEXT_PUNCTUATION_RAW)

/** Builds a 128-entry inverse lookup of [raw] (ZXing's static initialiser). */
private fun inverse(raw: IntArray): IntArray {
    val lookup = IntArray(128) { -1 }
    for (i in raw.indices) {
        val b = raw[i]
        if (b > 0) lookup[b] = i
    }
    return lookup
}

/**
 * Performs high-level encoding of a PDF417 message using the algorithm described in annex P
 * of ISO/IEC 15438:2001(E). If byte compaction has been selected, then only byte compaction
 * is used.
 *
 * The message is a Latin-1 view of the payload: each byte of [bytes] is one character 0..255, as
 * ZXing's encoder sees an ISO-8859-1 string. When [eci] is not `null` its designator is written
 * first (`927, eci` for the character-set ECIs 3 and 26), as ZXing does for a non-default
 * charset.
 *
 * @param bytes the message bytes; must not be empty
 * @param compaction compaction mode to use
 * @param eci the ECI designator to announce first, or `null`
 * @return the encoded message codewords (each 0..928)
 * @throws EncodeFailure `EmptyContents` for an empty message, or `InvalidCharacter` (byte offset
 *   and byte value) for a byte a forced [Pdf417Compaction.TEXT] or [Pdf417Compaction.NUMERIC]
 *   compaction cannot encode.
 */
internal fun pdf417EncodeHighLevel(bytes: ByteArray, compaction: Pdf417Compaction, eci: Int?): IntArray {
    if (bytes.isEmpty()) {
        throw EncodeFailure(BarcodeEncodingError.EmptyContents(BarcodeFormat.PDF_417))
    }
    val input = IntArray(bytes.size) { bytes[it].toInt() and 0xFF }

    if (Pdf417Compaction.TEXT == compaction) {
        checkCharset(input, 127)
    }
    // ZXing's checkCharset(msg, 255) for the default charset always passes on a Latin-1 view.

    // the codewords 0..928 are encoded as ints
    val sb = CodewordBuffer(input.size)
    if (eci != null) {
        encodingEci(eci, sb)
    }

    val len = input.size
    var p = 0
    var textSubMode = SUBMODE_ALPHA

    // User selected encoding mode
    when (compaction) {
        Pdf417Compaction.TEXT -> encodeText(input, p, len, sb, textSubMode)
        Pdf417Compaction.BYTE -> encodeBinary(input, p, len, BYTE_COMPACTION, sb)
        Pdf417Compaction.NUMERIC -> {
            sb.add(LATCH_TO_NUMERIC)
            encodeNumeric(input, p, len, sb)
        }
        Pdf417Compaction.AUTO -> {
            var encodingMode = TEXT_COMPACTION // Default mode, see 4.4.2.1
            while (p < len) {
                val n = determineConsecutiveDigitCount(input, p)
                if (n >= 13) {
                    sb.add(LATCH_TO_NUMERIC)
                    encodingMode = NUMERIC_COMPACTION
                    textSubMode = SUBMODE_ALPHA // Reset after latch
                    encodeNumeric(input, p, n, sb)
                    p += n
                } else {
                    val t = determineConsecutiveTextCount(input, p)
                    if (t >= 5 || n == len) {
                        if (encodingMode != TEXT_COMPACTION) {
                            sb.add(LATCH_TO_TEXT)
                            encodingMode = TEXT_COMPACTION
                            textSubMode = SUBMODE_ALPHA // start with submode alpha after latch
                        }
                        textSubMode = encodeText(input, p, t, sb, textSubMode)
                        p += t
                    } else {
                        var b = determineConsecutiveBinaryCount(input, p)
                        if (b == 0) {
                            b = 1
                        }
                        // Latin-1: the b characters are exactly b bytes.
                        if (b == 1 && encodingMode == TEXT_COMPACTION) {
                            // Switch for one byte (instead of latch)
                            encodeBinary(input, p, 1, TEXT_COMPACTION, sb)
                        } else {
                            // Mode latch performed by encodeBinary()
                            encodeBinary(input, p, b, encodingMode, sb)
                            encodingMode = BYTE_COMPACTION
                            textSubMode = SUBMODE_ALPHA // Reset after latch
                        }
                        p += b
                    }
                }
            }
        }
    }

    return sb.toIntArray()
}

/**
 * Check if input is only made of characters between 0 and the upper limit.
 *
 * @param input the input
 * @param max the upper limit for charset
 * @throws EncodeFailure `InvalidCharacter` with the first offending byte's offset and value, not a
 *   UTF-16 index and code point (ZXing throws a WriterException whose message quotes the char).
 */
internal fun checkCharset(input: IntArray, max: Int) {
    for (i in input.indices) {
        if (input[i] > max) {
            throw EncodeFailure(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.PDF_417, i, input[i]))
        }
    }
}

/**
 * Encode parts of the message using Text Compaction as described in ISO/IEC 15438:2001(E),
 * chapter 4.4.2.
 *
 * The Mixed → Punctuation latch look-ahead tests `startpos + idx + 1 < count`, comparing an
 * absolute position with a run length, exactly as ZXing does; it only ever makes the encoder
 * choose a shift where a latch would be shorter, never an invalid symbol, and keeping it keeps
 * the output bit-identical to ZXing on a Latin-1 string. For a UTF-8 payload the position is a
 * byte offset where ZXing's `CHARACTER_SET=UTF-8` path counts UTF-16 units, so after a multi-byte
 * character the two can differ (both valid; see `utf8LookAheadPositionIsCountedInBytes`).
 *
 * @param input the input
 * @param startpos the start position within the message
 * @param count the number of characters to encode
 * @param sb receives the encoded codewords
 * @param initialSubmode should normally be SUBMODE_ALPHA
 * @return the text submode in which this method ends
 */
private fun encodeText(input: IntArray, startpos: Int, count: Int, sb: CodewordBuffer, initialSubmode: Int): Int {
    val tmp = CodewordBuffer(count)
    var submode = initialSubmode
    var idx = 0
    while (true) {
        val ch = input[startpos + idx]
        when (submode) {
            SUBMODE_ALPHA ->
                if (isAlphaUpper(ch)) {
                    if (ch == SPACE) {
                        tmp.add(26) // space
                    } else {
                        tmp.add(ch - 65)
                    }
                } else {
                    if (isAlphaLower(ch)) {
                        submode = SUBMODE_LOWER
                        tmp.add(27) // ll
                        continue
                    } else if (isMixed(ch)) {
                        submode = SUBMODE_MIXED
                        tmp.add(28) // ml
                        continue
                    } else {
                        tmp.add(29) // ps
                        tmp.add(punctuationValue(ch, startpos + idx))
                    }
                }
            SUBMODE_LOWER ->
                if (isAlphaLower(ch)) {
                    if (ch == SPACE) {
                        tmp.add(26) // space
                    } else {
                        tmp.add(ch - 97)
                    }
                } else {
                    if (isAlphaUpper(ch)) {
                        tmp.add(27) // as
                        tmp.add(ch - 65)
                        // space cannot happen here, it is also in "Lower"
                    } else if (isMixed(ch)) {
                        submode = SUBMODE_MIXED
                        tmp.add(28) // ml
                        continue
                    } else {
                        tmp.add(29) // ps
                        tmp.add(punctuationValue(ch, startpos + idx))
                    }
                }
            SUBMODE_MIXED ->
                if (isMixed(ch)) {
                    tmp.add(MIXED[ch])
                } else {
                    if (isAlphaUpper(ch)) {
                        submode = SUBMODE_ALPHA
                        tmp.add(28) // al
                        continue
                    } else if (isAlphaLower(ch)) {
                        submode = SUBMODE_LOWER
                        tmp.add(27) // ll
                        continue
                    } else {
                        if (startpos + idx + 1 < count && isPunctuation(input[startpos + idx + 1])) {
                            submode = SUBMODE_PUNCTUATION
                            tmp.add(25) // pl
                            continue
                        }
                        tmp.add(29) // ps
                        tmp.add(punctuationValue(ch, startpos + idx))
                    }
                }
            else -> // SUBMODE_PUNCTUATION
                if (isPunctuation(ch)) {
                    tmp.add(PUNCTUATION[ch])
                } else {
                    submode = SUBMODE_ALPHA
                    tmp.add(29) // al
                    continue
                }
        }
        idx++
        if (idx >= count) {
            break
        }
    }
    var h = 0
    val len = tmp.size
    for (i in 0 until len) {
        val odd = (i % 2) != 0
        if (odd) {
            h = (h * 30) + tmp[i]
            sb.add(h)
        } else {
            h = tmp[i]
        }
    }
    if ((len % 2) != 0) {
        sb.add((h * 30) + 29) // ps
    }
    return submode
}

/**
 * The Punctuation sub-mode value of [ch], which the text encoder writes after a `ps` shift. ZXing
 * appends `(char) -1` for a character that has none (reachable only with forced TEXT compaction
 * and a control character); the port reports it as `InvalidCharacter` at [position] instead.
 */
private fun punctuationValue(ch: Int, position: Int): Int {
    val value = if (ch < PUNCTUATION.size) PUNCTUATION[ch] else -1
    if (value < 0) {
        throw EncodeFailure(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.PDF_417, position, ch))
    }
    return value
}

/**
 * Encode parts of the message using Byte Compaction as described in ISO/IEC 15438:2001(E),
 * chapter 4.4.3.
 *
 * @param bytes the message, one byte (0..255) per entry
 * @param startpos the start position within the message
 * @param count the number of bytes to encode
 * @param startmode the mode from which this method starts
 * @param sb receives the encoded codewords
 */
private fun encodeBinary(bytes: IntArray, startpos: Int, count: Int, startmode: Int, sb: CodewordBuffer) {
    if (count == 1 && startmode == TEXT_COMPACTION) {
        sb.add(SHIFT_TO_BYTE)
    } else {
        if ((count % 6) == 0) {
            sb.add(LATCH_TO_BYTE)
        } else {
            sb.add(LATCH_TO_BYTE_PADDED)
        }
    }

    var idx = startpos
    // Encode sixpacks
    if (count >= 6) {
        val chars = IntArray(5)
        while ((startpos + count - idx) >= 6) {
            var t = 0L
            for (i in 0 until 6) {
                t = t shl 8
                t += bytes[idx + i]
            }
            for (i in 0 until 5) {
                chars[i] = (t % 900).toInt()
                t /= 900
            }
            for (i in chars.size - 1 downTo 0) {
                sb.add(chars[i])
            }
            idx += 6
        }
    }
    // Encode rest (remaining n<5 bytes if any)
    for (i in idx until startpos + count) {
        sb.add(bytes[i])
    }
}

/**
 * Encode parts of the message using Numeric Compaction (ISO/IEC 15438:2001(E), 4.4.4): groups of
 * up to 44 digits, each prefixed with "1" and written in base 900, most significant first. ZXing
 * uses BigInteger; the port divides the decimal digit string by 900 repeatedly (schoolbook long
 * division), which gives the same codewords.
 */
private fun encodeNumeric(input: IntArray, startpos: Int, count: Int, sb: CodewordBuffer) {
    var idx = 0
    // A group is < 2·10^44 < 900^15, so it never needs more than 15 base-900 digits.
    val tmp = IntArray(15)
    while (idx < count) {
        val len = minOf(44, count - idx)
        val digits = IntArray(len + 1)
        digits[0] = 1
        for (i in 0 until len) {
            val position = startpos + idx + i
            val ch = input[position]
            if (!isDigit(ch)) {
                throw EncodeFailure(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.PDF_417, position, ch))
            }
            digits[i + 1] = ch - '0'.code
        }
        var tmpLength = 0
        var first = 0 // index of the most significant non-zero decimal digit
        do {
            var remainder = 0
            for (i in first until digits.size) {
                val current = remainder * 10 + digits[i]
                digits[i] = current / 900
                remainder = current % 900
            }
            tmp[tmpLength++] = remainder
            while (first < digits.size && digits[first] == 0) first++
        } while (first < digits.size)

        // Reverse temporary string
        for (i in tmpLength - 1 downTo 0) {
            sb.add(tmp[i])
        }
        idx += len
    }
}

private const val SPACE = ' '.code

private fun isDigit(ch: Int): Boolean = ch >= '0'.code && ch <= '9'.code

private fun isAlphaUpper(ch: Int): Boolean = ch == SPACE || (ch >= 'A'.code && ch <= 'Z'.code)

private fun isAlphaLower(ch: Int): Boolean = ch == SPACE || (ch >= 'a'.code && ch <= 'z'.code)

private fun isMixed(ch: Int): Boolean = ch < MIXED.size && MIXED[ch] != -1

private fun isPunctuation(ch: Int): Boolean = ch < PUNCTUATION.size && PUNCTUATION[ch] != -1

private fun isText(ch: Int): Boolean =
    ch == '\t'.code || ch == '\n'.code || ch == '\r'.code || (ch >= 32 && ch <= 126)

/**
 * Determines the number of consecutive characters that are encodable using numeric compaction.
 *
 * @param input the input
 * @param startpos the start position within the input
 * @return the requested character count
 */
private fun determineConsecutiveDigitCount(input: IntArray, startpos: Int): Int {
    var count = 0
    val len = input.size
    var idx = startpos
    if (idx < len) {
        while (idx < len && isDigit(input[idx])) {
            count++
            idx++
        }
    }
    return count
}

/**
 * Determines the number of consecutive characters that are encodable using text compaction.
 *
 * @param input the input
 * @param startpos the start position within the input
 * @return the requested character count
 */
private fun determineConsecutiveTextCount(input: IntArray, startpos: Int): Int {
    val len = input.size
    var idx = startpos
    while (idx < len) {
        var numericCount = 0
        while (numericCount < 13 && idx < len && isDigit(input[idx])) {
            numericCount++
            idx++
        }
        if (numericCount >= 13) {
            return idx - startpos - numericCount
        }
        if (numericCount > 0) {
            // Heuristic: All text-encodable chars or digits are binary encodable
            continue
        }

        // Check if character is encodable
        if (!isText(input[idx])) {
            break
        }
        idx++
    }
    return idx - startpos
}

/**
 * Determines the number of consecutive characters that are encodable using binary compaction.
 * On a Latin-1 view every character is encodable, so ZXing's CharsetEncoder check is dropped.
 *
 * @param input the input
 * @param startpos the start position within the message
 * @return the requested character count
 */
private fun determineConsecutiveBinaryCount(input: IntArray, startpos: Int): Int {
    val len = input.size
    var idx = startpos
    while (idx < len) {
        var numericCount = 0

        var i = idx
        while (numericCount < 13 && isDigit(input[i])) {
            numericCount++
            i = idx + numericCount
            if (i >= len) {
                break
            }
        }
        if (numericCount >= 13) {
            return idx - startpos
        }
        idx++
    }
    return idx - startpos
}

/**
 * Writes the ECI designator [eci]: `927, eci` below 900; `926, eci / 900 − 1, eci % 900` below
 * 810,900; `925, eci − 810,900` below 811,800 (ZXing writes `810900 − eci` there, a negative
 * value, which the port corrects per ISO/IEC 15438 5.5.3).
 *
 * @throws IllegalArgumentException if [eci] is outside 0..811799 (the dispatcher only ever passes
 *   3 or 26).
 */
private fun encodingEci(eci: Int, sb: CodewordBuffer) {
    if (eci >= 0 && eci < 900) {
        sb.add(ECI_CHARSET)
        sb.add(eci)
    } else if (eci >= 0 && eci < 810900) {
        sb.add(ECI_GENERAL_PURPOSE)
        sb.add(eci / 900 - 1)
        sb.add(eci % 900)
    } else if (eci >= 0 && eci < 811800) {
        sb.add(ECI_USER_DEFINED)
        sb.add(eci - 810900)
    } else {
        throw IllegalArgumentException("ECI number not in valid range from 0..811799, but was $eci")
    }
}
