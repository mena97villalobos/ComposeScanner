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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/EncoderContext.java at tag zxing-3.5.4
 * (f651b0a0), together with Encoder.java (Copyright 2006-2007 Jeremias Maerki.) from the same
 * directory. Changes: the message arrives as a Latin-1 view of bytes, so there is no charset
 * conversion; codewords are an int buffer; updateSymbolInfo returns the symbol and throws
 * EncodeFailure(ContentTooLong) when nothing fits; the symbol table is a constructor parameter;
 * no min/max size constraints.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encoding.EncodeFailure

/** One encodation mode (ASCII, C40, Text, X12, EDIFACT or Base 256) of the high-level encoder. */
internal interface DmEncoder {

    /** The mode's index, one of the `*_ENCODATION` constants of [DmHighLevelEncoder]. */
    val encodingMode: Int

    /**
     * Encodes characters from `context.pos` on, until the mode's look-ahead asks for another mode
     * (signalled through [DmEncoderContext.signalEncoderChange]) or the message ends.
     */
    fun encode(context: DmEncoderContext)
}

/**
 * The state of one high-level encoding run: the message, the read position, the codewords written
 * so far, a pending mode switch, and the smallest symbol known to hold the codewords.
 *
 * @property message the Latin-1 view of the payload: one char (U+0000..U+00FF) per byte.
 */
internal class DmEncoderContext(
    val message: String,
    private val shape: DmShapeHint,
    private val symbols: List<DmSymbolInfo>,
) {

    /** The codewords written so far (values 0..255). */
    val codewords: DmIntBuffer = DmIntBuffer(message.length + 8)

    /** Index of the next message char to encode. */
    var pos: Int = 0

    /** The mode requested by the last [signalEncoderChange], or -1 for none. */
    var newEncoding: Int = -1
        private set

    private var symbolInfo: DmSymbolInfo? = null

    /** Chars at the end of [message] that are not encoded (the Macro 05/06 trailer). */
    var skipAtEnd: Int = 0

    /** The char at [pos]. */
    val currentChar: Char
        get() = message[pos]

    /** The number of codewords written so far. */
    val codewordCount: Int
        get() = codewords.size

    /** Appends one codeword. */
    fun writeCodeword(codeword: Int) {
        codewords.add(codeword)
    }

    /** Asks the high-level loop to continue in [encoding] mode. */
    fun signalEncoderChange(encoding: Int) {
        newEncoding = encoding
    }

    /** Clears a pending mode switch. */
    fun resetEncoderSignal() {
        newEncoding = -1
    }

    /** `true` while chars before the skipped trailer remain. */
    fun hasMoreCharacters(): Boolean = pos < totalMessageCharCount

    private val totalMessageCharCount: Int
        get() = message.length - skipAtEnd

    /** Chars left to encode, the skipped trailer excluded. */
    val remainingCharacters: Int
        get() = totalMessageCharCount - pos

    /**
     * Returns the symbol for [len] codewords: the current one while it is big enough, otherwise
     * the smallest one of the table that holds [len]. The choice only grows until
     * [resetSymbolInfo], as in ZXing.
     *
     * @throws EncodeFailure with `ContentTooLong` when no symbol of the allowed shape holds [len].
     */
    fun updateSymbolInfo(len: Int = codewordCount): DmSymbolInfo {
        val current = symbolInfo
        if (current != null && len <= current.dataCapacity) return current
        val found = DmSymbolInfo.lookup(len, shape, symbols)
            ?: throw EncodeFailure(BarcodeEncodingError.ContentTooLong(BarcodeFormat.DATA_MATRIX))
        symbolInfo = found
        return found
    }

    /** Forgets the symbol choice, so the next [updateSymbolInfo] may pick a smaller one. */
    fun resetSymbolInfo() {
        symbolInfo = null
    }
}
