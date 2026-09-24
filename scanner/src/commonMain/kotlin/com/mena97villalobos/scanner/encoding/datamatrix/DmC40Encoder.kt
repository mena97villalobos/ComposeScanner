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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/C40Encoder.java at tag zxing-3.5.4
 * (f651b0a0). Changes: int buffers instead of StringBuilders; encodeMaximal (only used by the
 * FORCE_C40 hint, which this library does not offer) is not ported.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.ASCII_ENCODATION
import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.C40_ENCODATION
import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.C40_UNLATCH

/**
 * C40 encodation: every char becomes one C40 value (space, digits, upper case) or a shift plus a
 * value; each triplet of values packs into two codewords. [DmTextEncoder] and [DmX12Encoder]
 * reuse the packing with their own character sets.
 */
internal open class DmC40Encoder : DmEncoder {

    override val encodingMode: Int
        get() = C40_ENCODATION

    override fun encode(context: DmEncoderContext) {
        // step C
        val buffer = DmIntBuffer()
        while (context.hasMoreCharacters()) {
            val c = context.currentChar
            context.pos++

            var lastCharSize = encodeChar(c, buffer)

            val unwritten = (buffer.size / 3) * 2

            val curCodewordCount = context.codewordCount + unwritten
            val available = context.updateSymbolInfo(curCodewordCount).dataCapacity - curCodewordCount

            if (!context.hasMoreCharacters()) {
                // Avoid having a single C40 value in the last triplet
                val removed = DmIntBuffer()
                if ((buffer.size % 3) == 2 && available != 2) {
                    lastCharSize = backtrackOneCharacter(context, buffer, removed, lastCharSize)
                }
                while ((buffer.size % 3) == 1 && (lastCharSize > 3 || available != 1)) {
                    lastCharSize = backtrackOneCharacter(context, buffer, removed, lastCharSize)
                }
                break
            }

            val count = buffer.size
            if ((count % 3) == 0) {
                val newMode = DmHighLevelEncoder.lookAheadTest(context.message, context.pos, encodingMode)
                if (newMode != encodingMode) {
                    // Return to ASCII encodation, which will actually handle latch to new mode
                    context.signalEncoderChange(ASCII_ENCODATION)
                    break
                }
            }
        }
        handleEOD(context, buffer)
    }

    /**
     * Drops the last char's [lastCharSize] values from [buffer] and steps back one char; returns
     * the size of the char now at `context.pos` (re-encoded into the scratch [removed]), exactly
     * as ZXing does.
     */
    private fun backtrackOneCharacter(
        context: DmEncoderContext,
        buffer: DmIntBuffer,
        removed: DmIntBuffer,
        lastCharSize: Int,
    ): Int {
        val count = buffer.size
        buffer.truncate(count - lastCharSize)
        context.pos--
        val c = context.currentChar
        val size = encodeChar(c, removed)
        context.resetSymbolInfo() // Deal with possible reduction in symbol size
        return size
    }

    /**
     * Handles the end of a C40/Text segment ("end of data"): writes the buffered triplets, pads a
     * two-value remainder with Shift 1, and decides whether an unlatch (254) is needed.
     */
    open fun handleEOD(context: DmEncoderContext, buffer: DmIntBuffer) {
        val unwritten = (buffer.size / 3) * 2
        val rest = buffer.size % 3

        val curCodewordCount = context.codewordCount + unwritten
        val available = context.updateSymbolInfo(curCodewordCount).dataCapacity - curCodewordCount

        if (rest == 2) {
            buffer.add(0) // Shift 1
            while (buffer.size >= 3) {
                writeNextTriplet(context, buffer)
            }
            if (context.hasMoreCharacters()) {
                context.writeCodeword(C40_UNLATCH)
            }
        } else if (available == 1 && rest == 1) {
            while (buffer.size >= 3) {
                writeNextTriplet(context, buffer)
            }
            if (context.hasMoreCharacters()) {
                context.writeCodeword(C40_UNLATCH)
            }
            // else no unlatch
            context.pos--
        } else if (rest == 0) {
            while (buffer.size >= 3) {
                writeNextTriplet(context, buffer)
            }
            if (available > 0 || context.hasMoreCharacters()) {
                context.writeCodeword(C40_UNLATCH)
            }
        } else {
            throw IllegalStateException("Unexpected case. Please report!")
        }
        context.signalEncoderChange(ASCII_ENCODATION)
    }

    /**
     * Appends the C40 values of [c] to [sb] and returns how many were appended: 1 for the basic
     * set, 2 for a shifted char, 4 for U+0080..U+00FF (Shift 2, Upper Shift, then the low char).
     */
    open fun encodeChar(c: Char, sb: DmIntBuffer): Int {
        if (c == ' ') {
            sb.add(3)
            return 1
        }
        if (c in '0'..'9') {
            sb.add(c.code - 48 + 4)
            return 1
        }
        if (c in 'A'..'Z') {
            sb.add(c.code - 65 + 14)
            return 1
        }
        if (c < ' ') {
            sb.add(0) // Shift 1 Set
            sb.add(c.code)
            return 2
        }
        if (c <= '/') {
            sb.add(1) // Shift 2 Set
            sb.add(c.code - 33)
            return 2
        }
        if (c <= '@') {
            sb.add(1) // Shift 2 Set
            sb.add(c.code - 58 + 15)
            return 2
        }
        if (c <= '_') {
            sb.add(1) // Shift 2 Set
            sb.add(c.code - 91 + 22)
            return 2
        }
        if (c.code <= 127) {
            sb.add(2) // Shift 3 Set
            sb.add(c.code - 96)
            return 2
        }
        sb.add(1) // Shift 2
        sb.add(0x1e) // Upper Shift
        var len = 2
        len += encodeChar((c.code - 128).toChar(), sb)
        return len
    }

    companion object {

        /** Packs the first three values of [buffer] into two codewords and removes them. */
        fun writeNextTriplet(context: DmEncoderContext, buffer: DmIntBuffer) {
            val v = (1600 * buffer[0]) + (40 * buffer[1]) + buffer[2] + 1
            context.writeCodeword(v / 256)
            context.writeCodeword(v % 256)
            buffer.removeFirst(3)
        }
    }
}
