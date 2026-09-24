/*
 * Copyright 2006-2007 Jeremias Maerki.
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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/HighLevelEncoder.java at tag zxing-3.5.4
 * (f651b0a0). Changes: returns an IntArray of codewords; optional ECI codeword 241 first, which
 * disables Macro 05/06 compression; the look-ahead's X12/EDIFACT native-character check applies
 * whatever the current mode (ZXing threw "Illegal character" on some inputs); no FORCE_C40 or
 * min/max size; the symbol table is a parameter; the always-false isSpecialB256 is inlined.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import kotlin.math.ceil

/**
 * Data Matrix ECC 200 high-level (data) encoder, following the algorithm of ISO/IEC 16022 Annex P
 * with ZXing's look-ahead: it turns a message into data codewords, switching between the ASCII,
 * C40, Text, ANSI X12, EDIFACT and Base 256 encodations, then pads to the chosen symbol's capacity.
 */
internal object DmHighLevelEncoder {

    /** Padding codeword. */
    const val PAD: Int = 129

    /** Mode latch to C40 encodation. */
    const val LATCH_TO_C40: Int = 230

    /** Mode latch to Base 256 encodation. */
    const val LATCH_TO_BASE256: Int = 231

    /** Upper Shift: the next ASCII codeword stands for its value + 128. */
    const val UPPER_SHIFT: Int = 235

    /** 05 Macro: stands for the [MACRO_05_HEADER] and [MACRO_TRAILER]. */
    const val MACRO_05: Int = 236

    /** 06 Macro: stands for the [MACRO_06_HEADER] and [MACRO_TRAILER]. */
    const val MACRO_06: Int = 237

    /** Mode latch to ANSI X12 encodation. */
    const val LATCH_TO_ANSIX12: Int = 238

    /** Mode latch to Text encodation. */
    const val LATCH_TO_TEXT: Int = 239

    /** Mode latch to EDIFACT encodation. */
    const val LATCH_TO_EDIFACT: Int = 240

    /** ECI character: the next 1 to 3 codewords give an ECI assignment number (spec B.3 #7). */
    const val ECI: Int = 241

    /** Unlatch from C40 or Text encodation back to ASCII. */
    const val C40_UNLATCH: Int = 254

    /** Unlatch from X12 encodation back to ASCII. */
    const val X12_UNLATCH: Int = 254

    /** 05 Macro header, `[)>` RS `05` GS. */
    const val MACRO_05_HEADER: String = "[)>\u001E05\u001D"

    /** 06 Macro header, `[)>` RS `06` GS. */
    const val MACRO_06_HEADER: String = "[)>\u001E06\u001D"

    /** Macro trailer, RS EOT. */
    const val MACRO_TRAILER: String = "\u001E\u0004"

    /** ASCII encodation mode index. */
    const val ASCII_ENCODATION: Int = 0

    /** C40 encodation mode index. */
    const val C40_ENCODATION: Int = 1

    /** Text encodation mode index. */
    const val TEXT_ENCODATION: Int = 2

    /** ANSI X12 encodation mode index. */
    const val X12_ENCODATION: Int = 3

    /** EDIFACT encodation mode index. */
    const val EDIFACT_ENCODATION: Int = 4

    /** Base 256 encodation mode index. */
    const val BASE256_ENCODATION: Int = 5

    /** The pad codeword for 1-based codeword [codewordPosition] (the 253-state randomiser). */
    private fun randomize253State(codewordPosition: Int): Int {
        val pseudoRandom = ((149 * codewordPosition) % 253) + 1
        val tempVariable = PAD + pseudoRandom
        return if (tempVariable <= 254) tempVariable else tempVariable - 254
    }

    /**
     * Encodes [msg], a Latin-1 view of the payload (every char in U+0000..U+00FF), into the data
     * codewords of the smallest symbol of [shape], padding included. With an [eci] designator
     * the codewords start with [ECI] and the designator (B.3 #7), and Macro 05/06 compression is
     * not applied, because a macro codeword is only recognised in first position (B.3 #13).
     *
     * ```kotlin
     * DmHighLevelEncoder.encodeHighLevel("123456").toList()   // [142, 164, 186]
     * ```
     *
     * @param symbols the symbol table; tests pass ZXing's reduced test table.
     * @return the codewords (0..255), exactly as many as the chosen symbol's data capacity.
     * @throws com.mena97villalobos.scanner.encoding.EncodeFailure with `ContentTooLong` when no
     *   symbol of [shape] holds the data.
     */
    fun encodeHighLevel(
        msg: String,
        shape: DmShapeHint = DmShapeHint.FORCE_NONE,
        eci: Int? = null,
        symbols: List<DmSymbolInfo> = DM_PROD_SYMBOLS,
    ): IntArray {
        val encoders = arrayOf(
            DmAsciiEncoder(), DmC40Encoder(), DmTextEncoder(),
            DmX12Encoder(), DmEdifactEncoder(), DmBase256Encoder(),
        )

        val context = DmEncoderContext(msg, shape, symbols)

        if (eci != null) {
            writeEci(context, eci)
        } else if (msg.startsWith(MACRO_05_HEADER) && msg.endsWith(MACRO_TRAILER)) {
            context.writeCodeword(MACRO_05)
            context.skipAtEnd = 2
            context.pos += MACRO_05_HEADER.length
        } else if (msg.startsWith(MACRO_06_HEADER) && msg.endsWith(MACRO_TRAILER)) {
            context.writeCodeword(MACRO_06)
            context.skipAtEnd = 2
            context.pos += MACRO_06_HEADER.length
        }

        var encodingMode = ASCII_ENCODATION // Default mode

        while (context.hasMoreCharacters()) {
            encoders[encodingMode].encode(context)
            if (context.newEncoding >= 0) {
                encodingMode = context.newEncoding
                context.resetEncoderSignal()
            }
        }
        val len = context.codewordCount
        val capacity = context.updateSymbolInfo().dataCapacity
        if (len < capacity &&
            encodingMode != ASCII_ENCODATION &&
            encodingMode != BASE256_ENCODATION &&
            encodingMode != EDIFACT_ENCODATION
        ) {
            context.writeCodeword(C40_UNLATCH) // Unlatch (254)
        }
        // Padding
        val codewords = context.codewords
        if (codewords.size < capacity) {
            codewords.add(PAD)
        }
        while (codewords.size < capacity) {
            codewords.add(randomize253State(codewords.size + 1))
        }
        return codewords.toIntArray()
    }

    /**
     * Writes [ECI] and the ECI assignment number [eci] (0..999999) in the ISO/IEC 16022 5.4.1
     * form: one codeword `eci + 1` up to 126, two codewords up to 16382, three above. ZXing's
     * non-minimal encoder has no ECI; its decoder reads the one-codeword form.
     */
    private fun writeEci(context: DmEncoderContext, eci: Int) {
        require(eci in 0..999_999) { "ECI designator out of range" }
        context.writeCodeword(ECI)
        when {
            eci <= 126 -> context.writeCodeword(eci + 1)
            eci <= 16_382 -> {
                context.writeCodeword((eci - 127) / 254 + 128)
                context.writeCodeword((eci - 127) % 254 + 1)
            }
            else -> {
                context.writeCodeword((eci - 16_383) / 64_516 + 192)
                context.writeCodeword(((eci - 16_383) / 254) % 254 + 1)
                context.writeCodeword((eci - 16_383) % 254 + 1)
            }
        }
    }

    /**
     * The encodation to use from [startpos] on, when currently in [currentMode]: the Annex P
     * look-ahead of [lookAheadTestIntern], vetoed back to ASCII when it picks X12 (EDIFACT) but
     * one of the next 3 (4) chars cannot be encoded in X12 (EDIFACT).
     *
     * Deviation from ZXing 3.5.4, which applies the veto only when [currentMode] already is X12
     * (EDIFACT). Latching into X12 or EDIFACT from another mode encodes the next 3 (4) chars
     * before looking ahead again, so ZXing threw "Illegal character" for inputs such as
     * `"a" + 30 spaces + 12 "+"`. The veto changes the result only for those inputs: from any other
     * mode, the caller treats ASCII and X12/EDIFACT alike (both mean "leave this mode"), and in
     * ASCII mode ZXing would have thrown.
     */
    fun lookAheadTest(msg: CharSequence, startpos: Int, currentMode: Int): Int {
        val newMode = lookAheadTestIntern(msg, startpos, currentMode)
        if (newMode == X12_ENCODATION) {
            val endpos = minOf(startpos + 3, msg.length)
            for (i in startpos until endpos) {
                if (!isNativeX12(msg[i])) {
                    return ASCII_ENCODATION
                }
            }
        } else if (newMode == EDIFACT_ENCODATION) {
            val endpos = minOf(startpos + 4, msg.length)
            for (i in startpos until endpos) {
                if (!isNativeEDIFACT(msg[i])) {
                    return ASCII_ENCODATION
                }
            }
        }
        return newMode
    }

    /**
     * Annex P steps J to R: estimates, per encodation, the codewords needed for the chars from
     * [startpos] on, and returns the first mode that wins by the Annex P margins (or the cheapest
     * at the end of the message).
     *
     * The counts are `Float`, exactly as in ZXing, and must stay so: the thirds (2/3, 4/3, 8/3,
     * 10/3, 13/3) are inexact in binary, and rounding them differently would move ties and so
     * change the codewords. IEEE 754 single-precision addition and `ceil` give the same results
     * on the JVM and on Kotlin/Native, so the symbol is still identical on every platform.
     */
    fun lookAheadTestIntern(msg: CharSequence, startpos: Int, currentMode: Int): Int {
        if (startpos >= msg.length) {
            return currentMode
        }
        val charCounts: FloatArray
        // step J
        if (currentMode == ASCII_ENCODATION) {
            charCounts = floatArrayOf(0f, 1f, 1f, 1f, 1f, 1.25f)
        } else {
            charCounts = floatArrayOf(1f, 2f, 2f, 2f, 2f, 2.25f)
            charCounts[currentMode] = 0f
        }

        var charsProcessed = 0
        val mins = IntArray(6)
        val intCharCounts = IntArray(6)
        while (true) {
            // step K
            if ((startpos + charsProcessed) == msg.length) {
                mins.fill(0)
                intCharCounts.fill(0)
                val min = findMinimums(charCounts, intCharCounts, Int.MAX_VALUE, mins)
                val minCount = getMinimumCount(mins)

                if (intCharCounts[ASCII_ENCODATION] == min) {
                    return ASCII_ENCODATION
                }
                if (minCount == 1) {
                    if (mins[BASE256_ENCODATION] > 0) {
                        return BASE256_ENCODATION
                    }
                    if (mins[EDIFACT_ENCODATION] > 0) {
                        return EDIFACT_ENCODATION
                    }
                    if (mins[TEXT_ENCODATION] > 0) {
                        return TEXT_ENCODATION
                    }
                    if (mins[X12_ENCODATION] > 0) {
                        return X12_ENCODATION
                    }
                }
                return C40_ENCODATION
            }

            val c = msg[startpos + charsProcessed]
            charsProcessed++

            // step L
            if (isDigit(c)) {
                charCounts[ASCII_ENCODATION] += 0.5f
            } else if (isExtendedASCII(c)) {
                charCounts[ASCII_ENCODATION] = ceil(charCounts[ASCII_ENCODATION])
                charCounts[ASCII_ENCODATION] += 2.0f
            } else {
                charCounts[ASCII_ENCODATION] = ceil(charCounts[ASCII_ENCODATION])
                charCounts[ASCII_ENCODATION]++
            }

            // step M
            if (isNativeC40(c)) {
                charCounts[C40_ENCODATION] += 2.0f / 3.0f
            } else if (isExtendedASCII(c)) {
                charCounts[C40_ENCODATION] += 8.0f / 3.0f
            } else {
                charCounts[C40_ENCODATION] += 4.0f / 3.0f
            }

            // step N
            if (isNativeText(c)) {
                charCounts[TEXT_ENCODATION] += 2.0f / 3.0f
            } else if (isExtendedASCII(c)) {
                charCounts[TEXT_ENCODATION] += 8.0f / 3.0f
            } else {
                charCounts[TEXT_ENCODATION] += 4.0f / 3.0f
            }

            // step O
            if (isNativeX12(c)) {
                charCounts[X12_ENCODATION] += 2.0f / 3.0f
            } else if (isExtendedASCII(c)) {
                charCounts[X12_ENCODATION] += 13.0f / 3.0f
            } else {
                charCounts[X12_ENCODATION] += 10.0f / 3.0f
            }

            // step P
            if (isNativeEDIFACT(c)) {
                charCounts[EDIFACT_ENCODATION] += 3.0f / 4.0f
            } else if (isExtendedASCII(c)) {
                charCounts[EDIFACT_ENCODATION] += 17.0f / 4.0f
            } else {
                charCounts[EDIFACT_ENCODATION] += 13.0f / 4.0f
            }

            // step Q: ZXing's isSpecialB256 is always false, so every char costs 1
            charCounts[BASE256_ENCODATION]++

            // step R
            if (charsProcessed >= 4) {
                mins.fill(0)
                intCharCounts.fill(0)
                findMinimums(charCounts, intCharCounts, Int.MAX_VALUE, mins)

                if (intCharCounts[ASCII_ENCODATION] < min(
                        intCharCounts[BASE256_ENCODATION],
                        intCharCounts[C40_ENCODATION], intCharCounts[TEXT_ENCODATION], intCharCounts[X12_ENCODATION],
                        intCharCounts[EDIFACT_ENCODATION],
                    )
                ) {
                    return ASCII_ENCODATION
                }
                if (intCharCounts[BASE256_ENCODATION] < intCharCounts[ASCII_ENCODATION] ||
                    intCharCounts[BASE256_ENCODATION] + 1 < min(
                        intCharCounts[C40_ENCODATION],
                        intCharCounts[TEXT_ENCODATION], intCharCounts[X12_ENCODATION], intCharCounts[EDIFACT_ENCODATION],
                    )
                ) {
                    return BASE256_ENCODATION
                }
                if (intCharCounts[EDIFACT_ENCODATION] + 1 < min(
                        intCharCounts[BASE256_ENCODATION],
                        intCharCounts[C40_ENCODATION], intCharCounts[TEXT_ENCODATION], intCharCounts[X12_ENCODATION],
                        intCharCounts[ASCII_ENCODATION],
                    )
                ) {
                    return EDIFACT_ENCODATION
                }
                if (intCharCounts[TEXT_ENCODATION] + 1 < min(
                        intCharCounts[BASE256_ENCODATION],
                        intCharCounts[C40_ENCODATION], intCharCounts[EDIFACT_ENCODATION], intCharCounts[X12_ENCODATION],
                        intCharCounts[ASCII_ENCODATION],
                    )
                ) {
                    return TEXT_ENCODATION
                }
                if (intCharCounts[X12_ENCODATION] + 1 < min(
                        intCharCounts[BASE256_ENCODATION],
                        intCharCounts[C40_ENCODATION], intCharCounts[EDIFACT_ENCODATION], intCharCounts[TEXT_ENCODATION],
                        intCharCounts[ASCII_ENCODATION],
                    )
                ) {
                    return X12_ENCODATION
                }
                if (intCharCounts[C40_ENCODATION] + 1 < min(
                        intCharCounts[ASCII_ENCODATION],
                        intCharCounts[BASE256_ENCODATION], intCharCounts[EDIFACT_ENCODATION], intCharCounts[TEXT_ENCODATION],
                    )
                ) {
                    if (intCharCounts[C40_ENCODATION] < intCharCounts[X12_ENCODATION]) {
                        return C40_ENCODATION
                    }
                    if (intCharCounts[C40_ENCODATION] == intCharCounts[X12_ENCODATION]) {
                        var p = startpos + charsProcessed + 1
                        while (p < msg.length) {
                            val tc = msg[p]
                            if (isX12TermSep(tc)) {
                                return X12_ENCODATION
                            }
                            if (!isNativeX12(tc)) {
                                break
                            }
                            p++
                        }
                        return C40_ENCODATION
                    }
                }
            }
        }
    }

    private fun min(f1: Int, f2: Int, f3: Int, f4: Int, f5: Int): Int = minOf(min(f1, f2, f3, f4), f5)

    private fun min(f1: Int, f2: Int, f3: Int, f4: Int): Int = minOf(f1, minOf(f2, minOf(f3, f4)))

    /**
     * Rounds each of the six [charCounts] up into [intCharCounts] and marks in [mins] the modes
     * whose rounded count is the smallest; returns that smallest count.
     */
    private fun findMinimums(charCounts: FloatArray, intCharCounts: IntArray, min: Int, mins: IntArray): Int {
        var smallest = min
        for (i in 0 until 6) {
            val current = ceil(charCounts[i]).toInt()
            intCharCounts[i] = current
            if (smallest > current) {
                smallest = current
                mins.fill(0)
            }
            if (smallest == current) {
                mins[i]++
            }
        }
        return smallest
    }

    private fun getMinimumCount(mins: IntArray): Int {
        var minCount = 0
        for (i in 0 until 6) {
            minCount += mins[i]
        }
        return minCount
    }

    /** `true` for ASCII `'0'..'9'` only. */
    fun isDigit(ch: Char): Boolean = ch in '0'..'9'

    /** `true` for U+0080..U+00FF, which every mode but Base 256 encodes with an Upper Shift. */
    fun isExtendedASCII(ch: Char): Boolean = ch.code in 128..255

    /** `true` for the C40 basic set: space, digits and upper-case letters. */
    fun isNativeC40(ch: Char): Boolean = ch == ' ' || ch in '0'..'9' || ch in 'A'..'Z'

    /** `true` for the Text basic set: space, digits and lower-case letters. */
    fun isNativeText(ch: Char): Boolean = ch == ' ' || ch in '0'..'9' || ch in 'a'..'z'

    /** `true` for the 40 X12 characters: CR, `*`, `>`, space, digits and upper-case letters. */
    fun isNativeX12(ch: Char): Boolean = isX12TermSep(ch) || ch == ' ' || ch in '0'..'9' || ch in 'A'..'Z'

    private fun isX12TermSep(ch: Char): Boolean = ch == '\r' || ch == '*' || ch == '>'

    /** `true` for the EDIFACT set, U+0020..U+005E. */
    fun isNativeEDIFACT(ch: Char): Boolean = ch in ' '..'^'

    /** The number of consecutive ASCII digits in [msg] from [startpos] on. */
    fun determineConsecutiveDigitCount(msg: CharSequence, startpos: Int): Int {
        val len = msg.length
        var idx = startpos
        while (idx < len && isDigit(msg[idx])) {
            idx++
        }
        return idx - startpos
    }

    /**
     * Rejects a char an encodation cannot represent. Unreachable since the [lookAheadTest] veto;
     * the message deliberately does not name the char, which comes from the payload.
     */
    fun illegalCharacter(): Nothing = throw IllegalArgumentException("Illegal character for this encodation")
}
