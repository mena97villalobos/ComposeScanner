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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/X12Encoder.java at tag zxing-3.5.4
 * (f651b0a0). Changes: Kotlin syntax; an int buffer instead of a StringBuilder; the illegal
 * character error does not quote the char.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.ASCII_ENCODATION

/**
 * ANSI X12 encodation: the 40 chars CR, `*`, `>`, space, digits and upper case, three to two
 * codewords, with no shifts. Leftover chars at the end of a segment go back to ASCII.
 */
internal class DmX12Encoder : DmC40Encoder() {

    override val encodingMode: Int
        get() = DmHighLevelEncoder.X12_ENCODATION

    override fun encode(context: DmEncoderContext) {
        // step C
        val buffer = DmIntBuffer()
        while (context.hasMoreCharacters()) {
            val c = context.currentChar
            context.pos++

            encodeChar(c, buffer)

            val count = buffer.size
            if ((count % 3) == 0) {
                writeNextTriplet(context, buffer)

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

    override fun encodeChar(c: Char, sb: DmIntBuffer): Int {
        when (c) {
            '\r' -> sb.add(0)
            '*' -> sb.add(1)
            '>' -> sb.add(2)
            ' ' -> sb.add(3)
            else -> {
                if (c in '0'..'9') {
                    sb.add(c.code - 48 + 4)
                } else if (c in 'A'..'Z') {
                    sb.add(c.code - 65 + 14)
                } else {
                    DmHighLevelEncoder.illegalCharacter()
                }
            }
        }
        return 1
    }

    override fun handleEOD(context: DmEncoderContext, buffer: DmIntBuffer) {
        val available = context.updateSymbolInfo().dataCapacity - context.codewordCount
        val count = buffer.size
        context.pos -= count
        if (context.remainingCharacters > 1 || available > 1 ||
            context.remainingCharacters != available
        ) {
            context.writeCodeword(DmHighLevelEncoder.X12_UNLATCH)
        }
        if (context.newEncoding < 0) {
            context.signalEncoderChange(ASCII_ENCODATION)
        }
    }
}
