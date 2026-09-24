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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/EdifactEncoder.java at tag zxing-3.5.4
 * (f651b0a0). Changes: Kotlin syntax; int buffers instead of StringBuilders; the illegal
 * character error does not quote the char.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.ASCII_ENCODATION

/**
 * EDIFACT encodation: U+0020..U+005E as 6-bit values, four chars to three codewords; the segment
 * ends with the 6-bit unlatch value 31 unless the symbol ends first.
 */
internal class DmEdifactEncoder : DmEncoder {

    override val encodingMode: Int
        get() = DmHighLevelEncoder.EDIFACT_ENCODATION

    override fun encode(context: DmEncoderContext) {
        // step F
        val buffer = DmIntBuffer()
        while (context.hasMoreCharacters()) {
            val c = context.currentChar
            encodeChar(c, buffer)
            context.pos++

            val count = buffer.size
            if (count >= 4) {
                writeCodewords(context, encodeToCodewords(buffer))
                buffer.removeFirst(4)

                val newMode = DmHighLevelEncoder.lookAheadTest(context.message, context.pos, encodingMode)
                if (newMode != encodingMode) {
                    // Return to ASCII encodation, which will actually handle latch to new mode
                    context.signalEncoderChange(ASCII_ENCODATION)
                    break
                }
            }
        }
        buffer.add(31) // Unlatch
        handleEOD(context, buffer)
    }

    /**
     * Handles the end of an EDIFACT segment ("end of data"): writes the last group with the
     * unlatch, or leaves up to two trailing chars to ASCII when the symbol ends right after them.
     */
    private fun handleEOD(context: DmEncoderContext, buffer: DmIntBuffer) {
        try {
            val count = buffer.size
            if (count == 0) {
                return // Already finished
            }
            if (count == 1) {
                // Only an unlatch at the end
                var available = context.updateSymbolInfo().dataCapacity - context.codewordCount
                val remaining = context.remainingCharacters
                // The following two lines are a hack inspired by the 'fix' from https://sourceforge.net/p/barcode4j/svn/221/
                if (remaining > available) {
                    available = context.updateSymbolInfo(context.codewordCount + 1).dataCapacity - context.codewordCount
                }
                if (remaining <= available && available <= 2) {
                    return // No unlatch
                }
            }

            if (count > 4) {
                throw IllegalStateException("Count must not exceed 4")
            }
            val restChars = count - 1
            val encoded = encodeToCodewords(buffer)
            val endOfSymbolReached = !context.hasMoreCharacters()
            var restInAscii = endOfSymbolReached && restChars <= 2

            if (restChars <= 2) {
                val available = context.updateSymbolInfo(context.codewordCount + restChars).dataCapacity -
                    context.codewordCount
                if (available >= 3) {
                    restInAscii = false
                    context.updateSymbolInfo(context.codewordCount + encoded.size)
                }
            }

            if (restInAscii) {
                context.resetSymbolInfo()
                context.pos -= restChars
            } else {
                writeCodewords(context, encoded)
            }
        } finally {
            context.signalEncoderChange(ASCII_ENCODATION)
        }
    }

    private fun writeCodewords(context: DmEncoderContext, codewords: IntArray) {
        for (codeword in codewords) context.writeCodeword(codeword)
    }

    /** Appends the 6-bit EDIFACT value of [c]: the low 6 bits of U+0020..U+005E. */
    private fun encodeChar(c: Char, sb: DmIntBuffer) {
        if (c in ' '..'?') {
            sb.add(c.code)
        } else if (c in '@'..'^') {
            sb.add(c.code - 64)
        } else {
            DmHighLevelEncoder.illegalCharacter()
        }
    }

    /** Packs up to four 6-bit values of [sb] (missing ones are 0) into as many codewords as there are values, at most 3. */
    private fun encodeToCodewords(sb: DmIntBuffer): IntArray {
        val len = sb.size
        if (len == 0) {
            throw IllegalStateException("StringBuilder must not be empty")
        }
        val c1 = sb[0]
        val c2 = if (len >= 2) sb[1] else 0
        val c3 = if (len >= 3) sb[2] else 0
        val c4 = if (len >= 4) sb[3] else 0

        val v = (c1 shl 18) + (c2 shl 12) + (c3 shl 6) + c4
        val cw1 = (v shr 16) and 255
        val cw2 = (v shr 8) and 255
        val cw3 = v and 255
        return when {
            len >= 3 -> intArrayOf(cw1, cw2, cw3)
            len >= 2 -> intArrayOf(cw1, cw2)
            else -> intArrayOf(cw1)
        }
    }
}
