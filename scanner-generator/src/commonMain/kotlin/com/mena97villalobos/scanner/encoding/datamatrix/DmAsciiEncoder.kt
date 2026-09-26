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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/ASCIIEncoder.java at tag zxing-3.5.4
 * (f651b0a0). Changes: Kotlin syntax; int codewords; error messages never quote payload chars.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.ASCII_ENCODATION
import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.BASE256_ENCODATION
import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.C40_ENCODATION
import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.EDIFACT_ENCODATION
import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.TEXT_ENCODATION
import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.X12_ENCODATION

/**
 * ASCII encodation: a digit pair is one codeword (130 + value), any other char is its value + 1,
 * and U+0080..U+00FF take an Upper Shift first. Before a single char it runs the look-ahead and
 * writes the latch to a better mode.
 */
internal class DmAsciiEncoder : DmEncoder {

    override val encodingMode: Int
        get() = ASCII_ENCODATION

    override fun encode(context: DmEncoderContext) {
        // step B
        val n = DmHighLevelEncoder.determineConsecutiveDigitCount(context.message, context.pos)
        if (n >= 2) {
            context.writeCodeword(
                encodeASCIIDigits(context.message[context.pos], context.message[context.pos + 1]),
            )
            context.pos += 2
        } else {
            val c = context.currentChar
            val newMode = DmHighLevelEncoder.lookAheadTest(context.message, context.pos, encodingMode)
            if (newMode != encodingMode) {
                when (newMode) {
                    BASE256_ENCODATION -> {
                        context.writeCodeword(DmHighLevelEncoder.LATCH_TO_BASE256)
                        context.signalEncoderChange(BASE256_ENCODATION)
                        return
                    }
                    C40_ENCODATION -> {
                        context.writeCodeword(DmHighLevelEncoder.LATCH_TO_C40)
                        context.signalEncoderChange(C40_ENCODATION)
                        return
                    }
                    X12_ENCODATION -> {
                        context.writeCodeword(DmHighLevelEncoder.LATCH_TO_ANSIX12)
                        context.signalEncoderChange(X12_ENCODATION)
                    }
                    TEXT_ENCODATION -> {
                        context.writeCodeword(DmHighLevelEncoder.LATCH_TO_TEXT)
                        context.signalEncoderChange(TEXT_ENCODATION)
                    }
                    EDIFACT_ENCODATION -> {
                        context.writeCodeword(DmHighLevelEncoder.LATCH_TO_EDIFACT)
                        context.signalEncoderChange(EDIFACT_ENCODATION)
                    }
                    else -> throw IllegalStateException("Illegal mode: $newMode")
                }
            } else if (DmHighLevelEncoder.isExtendedASCII(c)) {
                context.writeCodeword(DmHighLevelEncoder.UPPER_SHIFT)
                context.writeCodeword(c.code - 128 + 1)
                context.pos++
            } else {
                context.writeCodeword(c.code + 1)
                context.pos++
            }
        }
    }

    /** The codeword of the digit pair [digit1][digit2]: 130 + its value (0..99). */
    private fun encodeASCIIDigits(digit1: Char, digit2: Char): Int {
        if (DmHighLevelEncoder.isDigit(digit1) && DmHighLevelEncoder.isDigit(digit2)) {
            val num = (digit1.code - 48) * 10 + (digit2.code - 48)
            return num + 130
        }
        throw IllegalArgumentException("not digits")
    }
}
