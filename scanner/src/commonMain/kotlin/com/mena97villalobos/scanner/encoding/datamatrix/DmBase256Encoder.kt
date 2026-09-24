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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/Base256Encoder.java at tag zxing-3.5.4
 * (f651b0a0). Changes: Kotlin syntax; an int buffer instead of a StringBuilder; a run of more than
 * 1,555 bytes that needs a length field is EncodeFailure(ContentTooLong) instead of ZXing's
 * IllegalStateException.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.datamatrix.DmHighLevelEncoder.ASCII_ENCODATION

/**
 * Base 256 encodation: one codeword per byte after a length field (none when the segment runs to
 * the end of the symbol, 1 codeword up to 249 bytes, 2 up to 1555), every codeword randomised by
 * the 255-state algorithm.
 */
internal class DmBase256Encoder : DmEncoder {

    override val encodingMode: Int
        get() = DmHighLevelEncoder.BASE256_ENCODATION

    override fun encode(context: DmEncoderContext) {
        val buffer = DmIntBuffer()
        buffer.add(0) // Initialize length field
        while (context.hasMoreCharacters()) {
            val c = context.currentChar
            buffer.add(c.code)

            context.pos++

            val newMode = DmHighLevelEncoder.lookAheadTest(context.message, context.pos, encodingMode)
            if (newMode != encodingMode) {
                // Return to ASCII encodation, which will actually handle latch to new mode
                context.signalEncoderChange(ASCII_ENCODATION)
                break
            }
        }
        val dataCount = buffer.size - 1
        val lengthFieldSize = 1
        val currentSize = context.codewordCount + dataCount + lengthFieldSize
        val mustPad = (context.updateSymbolInfo(currentSize).dataCapacity - currentSize) > 0
        if (context.hasMoreCharacters() || mustPad) {
            if (dataCount <= 249) {
                buffer[0] = dataCount
            } else if (dataCount <= 1555) {
                buffer[0] = (dataCount / 250) + 249
                buffer.insert(1, dataCount % 250)
            } else {
                // ZXing throws IllegalStateException here. The only way in is a run of 1,556 bytes
                // right after the latch, with more data to follow: latch + 2-byte length + 1,556
                // bytes is 1,559 codewords, more than the 1,558 of 144×144, so it never fits.
                throw EncodeFailure(BarcodeEncodingError.ContentTooLong(BarcodeFormat.DATA_MATRIX))
            }
        }
        for (i in 0 until buffer.size) {
            context.writeCodeword(randomize255State(buffer[i], context.codewordCount + 1))
        }
    }

    /** Randomises Base 256 value [ch] at 1-based [codewordPosition] (the 255-state algorithm). */
    private fun randomize255State(ch: Int, codewordPosition: Int): Int {
        val pseudoRandom = ((149 * codewordPosition) % 255) + 1
        val tempVariable = ch + pseudoRandom
        return if (tempVariable <= 255) {
            tempVariable
        } else {
            tempVariable - 256
        }
    }
}
