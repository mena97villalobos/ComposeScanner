/*
 * Copyright 2013 ZXing authors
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
 * core/src/main/java/com/google/zxing/aztec/encoder/Encoder.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: the reference-grid loop bound fix of master commit 0cf4f20da5 (zxing/zxing#2116); forms
 * AUTO/COMPACT/FULL_RANGE with automatic layers instead of a signed layer count; typed failures
 * instead of IllegalArgumentException; an ECI number instead of a Charset; check words from the
 * shared reedSolomonEncode; the symbol is a BooleanArray wrapped in a BarcodeMatrix.
 */
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.encoding.common.BitArray
import com.mena97villalobos.scanner.encoding.common.Fields
import com.mena97villalobos.scanner.encoding.common.GenericGF
import com.mena97villalobos.scanner.encoding.common.reedSolomonEncode

/** ZXing's default minimal error-correction percentage (also the [AztecOptions] default). */
internal const val DEFAULT_EC_PERCENT: Int = 33

/** The most layers a full-range symbol has. */
internal const val MAX_LAYERS_FULL: Int = 32

/** The most layers a compact symbol has. */
internal const val MAX_LAYERS_COMPACT: Int = 4

/** The most data words a compact symbol's mode message can announce (6 bits), though C4 holds more. */
internal const val MAX_COMPACT_DATA_WORDS: Int = 64

/** Code-word size in bits by layer count (index 0 is the 4-bit mode message); ported table. */
private val WORD_SIZE = intArrayOf(
    4, 6, 6, 8, 8, 8, 8, 8, 8, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10,
    12, 12, 12, 12, 12, 12, 12, 12, 12, 12,
)

/**
 * Encodes [input] as an Aztec symbol with `options.errorCorrectionPercent`, restricted to
 * `options.form` and, when non-zero, exactly `options.layers` layers. An ECI is written as `FLG(n)`
 * when `input.eci` is non-null. Returns `encodedContents = null` (the dispatcher fills it in).
 *
 * @throws EncodeFailure with `ContentTooLong` when the data does not fit the allowed symbols, or
 *   `InvalidOption` for a layer count the form does not have (the dispatcher validates options
 *   first, so that only happens on internal calls).
 */
internal fun encodeAztec(input: SymbolInput, options: AztecOptions): BarcodeMatrix =
    encodeAztecCode(input.bytes, input.eci, options).matrix

/**
 * The work of [encodeAztec], returning the chosen form, layer count and data word count too.
 *
 * Symbol choice (spec deviation 10; ZXing takes a signed layer count instead of a form):
 * - `layers != 0`: exactly that many layers of `form` (ZXing `userSpecifiedLayers` = −layers for
 *   COMPACT, +layers for FULL_RANGE).
 * - AUTO: ZXing's search order compact 1..4, then full range 4..32. Full range 1..3 is skipped
 *   because compact n+1 has the same size and holds more data.
 * - COMPACT: compact 1..4 only.
 * - FULL_RANGE: full range 1..32, the smallest that fits, never a compact symbol.
 *
 * [errorCorrectionPercent][AztecOptions.errorCorrectionPercent] is used as given (ZXing semantics:
 * EC bits = data bits × percent / 100 + 11); the public range 5..95 is enforced by the dispatcher,
 * so ported ZXing tests can still use 0 and 10.
 *
 * @param data the payload bytes; not modified.
 * @param eci the ECI designator to announce with `FLG(n)`, or `null`.
 * @throws EncodeFailure as [encodeAztec] does.
 */
internal fun encodeAztecCode(data: ByteArray, eci: Int?, options: AztecOptions): AztecCode {
    checkLayers(options)
    // High-level encode
    val bits = AztecHighLevelEncoder(data, eci).encode()

    // stuff bits and choose symbol size
    val eccBits = bits.size * options.errorCorrectionPercent / 100 + 11
    val sizing = if (options.layers != 0) {
        forcedSizing(bits, eccBits, options.form == AztecForm.COMPACT, options.layers)
    } else {
        automaticSizing(bits, eccBits, options.form)
    }
    val compact = sizing.compact
    val layers = sizing.layers
    val wordSize = sizing.wordSize
    val stuffedBits = sizing.stuffedBits
    val messageBits = generateCheckWords(stuffedBits, sizing.totalBitsInLayer, wordSize)

    // generate mode message
    val messageSizeInWords = stuffedBits.size / wordSize
    val modeMessage = generateModeMessage(compact, layers, messageSizeInWords)

    // allocate symbol
    val baseMatrixSize = (if (compact) 11 else 14) + layers * 4 // not including alignment lines
    val alignmentMap = IntArray(baseMatrixSize)
    val matrixSize: Int
    if (compact) {
        // no alignment marks in compact mode, alignmentMap is a no-op
        matrixSize = baseMatrixSize
        for (i in alignmentMap.indices) {
            alignmentMap[i] = i
        }
    } else {
        matrixSize = baseMatrixSize + 1 + 2 * ((baseMatrixSize / 2 - 1) / 15)
        val origCenter = baseMatrixSize / 2
        val center = matrixSize / 2
        for (i in 0 until origCenter) {
            val newOffset = i + i / 15
            alignmentMap[origCenter - i - 1] = center - newOffset - 1
            alignmentMap[origCenter + i] = center + newOffset + 1
        }
    }
    val matrix = ModuleGrid(matrixSize)

    // draw data bits
    var rowOffset = 0
    for (i in 0 until layers) {
        val rowSize = (layers - i) * 4 + (if (compact) 9 else 12)
        for (j in 0 until rowSize) {
            val columnOffset = j * 2
            for (k in 0 until 2) {
                if (messageBits[rowOffset + columnOffset + k]) {
                    matrix.set(alignmentMap[i * 2 + k], alignmentMap[i * 2 + j])
                }
                if (messageBits[rowOffset + rowSize * 2 + columnOffset + k]) {
                    matrix.set(alignmentMap[i * 2 + j], alignmentMap[baseMatrixSize - 1 - i * 2 - k])
                }
                if (messageBits[rowOffset + rowSize * 4 + columnOffset + k]) {
                    matrix.set(
                        alignmentMap[baseMatrixSize - 1 - i * 2 - k],
                        alignmentMap[baseMatrixSize - 1 - i * 2 - j],
                    )
                }
                if (messageBits[rowOffset + rowSize * 6 + columnOffset + k]) {
                    matrix.set(alignmentMap[baseMatrixSize - 1 - i * 2 - j], alignmentMap[i * 2 + k])
                }
            }
        }
        rowOffset += rowSize * 8
    }

    // draw mode message
    drawModeMessage(matrix, compact, matrixSize, modeMessage)

    // draw alignment marks
    if (compact) {
        drawBullsEye(matrix, matrixSize / 2, 5)
    } else {
        drawBullsEye(matrix, matrixSize / 2, 7)
        drawReferenceGrid(matrix, baseMatrixSize, matrixSize)
    }

    return AztecCode(
        isCompact = compact,
        size = matrixSize,
        layers = layers,
        codeWords = messageSizeInWords,
        matrix = barcodeMatrixOf(BarcodeFormat.AZTEC, matrixSize, matrixSize, matrix.modules, encodedContents = null),
    )
}

/**
 * Draws the reference grid of a full-range symbol: alternating lines through the centre and every
 * 16 modules from it, edge to edge. The loop bound is `i < baseMatrixSize / 2` (ZXing master
 * 0cf4f20da5, spec deviation 2); ZXing 3.5.4's `/ 2 - 1` left out the outermost lines, one module
 * in from the edge, at 12 layers (67×67) and 27 layers (131×131).
 */
private fun drawReferenceGrid(matrix: ModuleGrid, baseMatrixSize: Int, matrixSize: Int) {
    var i = 0
    var j = 0
    while (i < baseMatrixSize / 2) {
        var k = (matrixSize / 2) and 1
        while (k < matrixSize) {
            matrix.set(matrixSize / 2 - j, k)
            matrix.set(matrixSize / 2 + j, k)
            matrix.set(k, matrixSize / 2 - j)
            matrix.set(k, matrixSize / 2 + j)
            k += 2
        }
        i += 15
        j += 16
    }
}

/** A square module grid being drawn; mirrors the `BitMatrix.set(x, y)` calls of the original. */
private class ModuleGrid(private val size: Int) {
    /** Row-major, `true` = dark. */
    val modules = BooleanArray(size * size)

    /** Makes the module at column [x], row [y] dark. */
    fun set(x: Int, y: Int) {
        modules[y * size + x] = true
    }
}

/** The symbol size chosen for a bit stream, with the bits stuffed for its word size. */
private class Sizing(
    val compact: Boolean,
    val layers: Int,
    val totalBitsInLayer: Int,
    val wordSize: Int,
    val stuffedBits: BitArray,
)

/** Rejects a layer count [AztecOptions.form] does not have (unreachable through `encodeBarcode`). */
private fun checkLayers(options: AztecOptions) {
    val maxLayers = when (options.form) {
        AztecForm.AUTO -> 0
        AztecForm.COMPACT -> MAX_LAYERS_COMPACT
        AztecForm.FULL_RANGE -> MAX_LAYERS_FULL
    }
    if (options.layers !in 0..maxLayers) {
        val reason = if (options.form == AztecForm.AUTO) {
            "must be 0 with AztecForm.AUTO, was ${options.layers}"
        } else {
            "must be 0 or in 1..$maxLayers with AztecForm.${options.form}, was ${options.layers}"
        }
        throw EncodeFailure(BarcodeEncodingError.InvalidOption(BarcodeFormat.AZTEC, "aztec.layers", reason))
    }
}

/** ZXing's user-specified-layers branch: exactly [layers] layers, or `ContentTooLong`. */
private fun forcedSizing(bits: BitArray, eccBits: Int, compact: Boolean, layers: Int): Sizing {
    val totalBitsInLayer = totalBitsInLayer(layers, compact)
    val wordSize = WORD_SIZE[layers]
    val usableBitsInLayers = totalBitsInLayer - (totalBitsInLayer % wordSize)
    val stuffedBits = stuffBits(bits, wordSize)
    if (stuffedBits.size + eccBits > usableBitsInLayers) {
        throw contentTooLong()
    }
    if (compact && stuffedBits.size > wordSize * MAX_COMPACT_DATA_WORDS) {
        // Compact format only allows 64 data words, though C4 can hold more words than that
        throw contentTooLong()
    }
    return Sizing(compact, layers, totalBitsInLayer, wordSize, stuffedBits)
}

/**
 * ZXing's automatic branch, over the candidates of [form] in order of size (see [encodeAztecCode]):
 * the first symbol whose layers hold the stuffed bits plus [eccBits] wins.
 */
private fun automaticSizing(bits: BitArray, eccBits: Int, form: AztecForm): Sizing {
    val totalSizeBits = bits.size + eccBits
    var wordSize = 0
    var stuffedBits: BitArray? = null
    for (candidate in candidates(form)) {
        val compact = candidate < 0
        val layers = if (compact) -candidate else candidate
        val totalBitsInLayer = totalBitsInLayer(layers, compact)
        if (totalSizeBits > totalBitsInLayer) {
            continue
        }
        // [Re]stuff the bits if this is the first opportunity, or if the
        // wordSize has changed
        var stuffed = stuffedBits
        if (stuffed == null || wordSize != WORD_SIZE[layers]) {
            wordSize = WORD_SIZE[layers]
            stuffed = stuffBits(bits, wordSize)
            stuffedBits = stuffed
        }
        val usableBitsInLayers = totalBitsInLayer - (totalBitsInLayer % wordSize)
        if (compact && stuffed.size > wordSize * MAX_COMPACT_DATA_WORDS) {
            // Compact format only allows 64 data words, though C4 can hold more words than that
            continue
        }
        if (stuffed.size + eccBits <= usableBitsInLayers) {
            return Sizing(compact, layers, totalBitsInLayer, wordSize, stuffed)
        }
    }
    throw contentTooLong()
}

/** The symbols [form] may use, smallest first, as ZXing's signed layer counts (negative = compact). */
private fun candidates(form: AztecForm): List<Int> = when (form) {
    AztecForm.AUTO -> AUTO_CANDIDATES
    AztecForm.COMPACT -> COMPACT_CANDIDATES
    AztecForm.FULL_RANGE -> FULL_RANGE_CANDIDATES
}

/** Compact 1..4 as signed layer counts. */
private val COMPACT_CANDIDATES: List<Int> = (1..MAX_LAYERS_COMPACT).map { -it }

/** ZXing's automatic order: compact 1..4, then full range 4..32 (full 1..3 is never smaller). */
private val AUTO_CANDIDATES: List<Int> = COMPACT_CANDIDATES + (MAX_LAYERS_COMPACT..MAX_LAYERS_FULL)

/** Full range 1..32. */
private val FULL_RANGE_CANDIDATES: List<Int> = (1..MAX_LAYERS_FULL).toList()

/** The failure for data that does not fit any allowed symbol. */
private fun contentTooLong(): EncodeFailure = EncodeFailure(BarcodeEncodingError.ContentTooLong(BarcodeFormat.AZTEC))

/**
 * Draws the finder: dark rings at even distances 0..[size] − 1 from [center] ([size] 5 compact, 7 full
 * range), then the six orientation-mark modules at the corners of ring [size].
 */
private fun drawBullsEye(matrix: ModuleGrid, center: Int, size: Int) {
    var i = 0
    while (i < size) {
        for (j in center - i..center + i) {
            matrix.set(j, center - i)
            matrix.set(j, center + i)
            matrix.set(center - i, j)
            matrix.set(center + i, j)
        }
        i += 2
    }
    matrix.set(center - size, center - size)
    matrix.set(center - size + 1, center - size)
    matrix.set(center - size, center - size + 1)
    matrix.set(center + size, center - size)
    matrix.set(center + size, center - size + 1)
    matrix.set(center + size, center + size - 1)
}

/**
 * The mode message with its check words: compact = 2 bits of layers − 1 and 6 bits of data words
 * − 1 in 28 bits; full range = 5 bits and 11 bits in 40 bits (4-bit words over GF(16)).
 */
internal fun generateModeMessage(compact: Boolean, layers: Int, messageSizeInWords: Int): BitArray {
    var modeMessage = BitArray()
    if (compact) {
        modeMessage.appendBits(layers - 1, 2)
        modeMessage.appendBits(messageSizeInWords - 1, 6)
        modeMessage = generateCheckWords(modeMessage, 28, 4)
    } else {
        modeMessage.appendBits(layers - 1, 5)
        modeMessage.appendBits(messageSizeInWords - 1, 11)
        modeMessage = generateCheckWords(modeMessage, 40, 4)
    }
    return modeMessage
}

/**
 * Draws the mode message clockwise on the ring around the bullseye (distance 5 compact, 7 full
 * range), 7 bits per side for compact and 10 per side for full range (skipping the centre line).
 */
private fun drawModeMessage(matrix: ModuleGrid, compact: Boolean, matrixSize: Int, modeMessage: BitArray) {
    val center = matrixSize / 2
    if (compact) {
        for (i in 0 until 7) {
            val offset = center - 3 + i
            if (modeMessage[i]) {
                matrix.set(offset, center - 5)
            }
            if (modeMessage[i + 7]) {
                matrix.set(center + 5, offset)
            }
            if (modeMessage[20 - i]) {
                matrix.set(offset, center + 5)
            }
            if (modeMessage[27 - i]) {
                matrix.set(center - 5, offset)
            }
        }
    } else {
        for (i in 0 until 10) {
            val offset = center - 5 + i + i / 5
            if (modeMessage[i]) {
                matrix.set(offset, center - 7)
            }
            if (modeMessage[i + 10]) {
                matrix.set(center + 7, offset)
            }
            if (modeMessage[29 - i]) {
                matrix.set(offset, center + 7)
            }
            if (modeMessage[39 - i]) {
                matrix.set(center - 7, offset)
            }
        }
    }
}

/**
 * Appends Reed-Solomon check words to [bitArray] (a whole number of [wordSize]-bit words) so the
 * result fills [totalBits], with `totalBits % wordSize` zero bits of padding in front.
 */
internal fun generateCheckWords(bitArray: BitArray, totalBits: Int, wordSize: Int): BitArray {
    // bitArray is guaranteed to be a multiple of the wordSize, so no padding needed
    val messageSizeInWords = bitArray.size / wordSize
    val totalWords = totalBits / wordSize
    val messageWords = bitsToWords(bitArray, wordSize, messageSizeInWords)
    val checkWords = reedSolomonEncode(getGF(wordSize), messageWords, totalWords - messageSizeInWords)
    val startPad = totalBits % wordSize
    val messageBits = BitArray()
    messageBits.appendBits(0, startPad)
    for (messageWord in messageWords) {
        messageBits.appendBits(messageWord, wordSize)
    }
    for (checkWord in checkWords) {
        messageBits.appendBits(checkWord, wordSize)
    }
    return messageBits
}

/** The first [words] [wordSize]-bit words of [stuffedBits], most significant bit first. */
private fun bitsToWords(stuffedBits: BitArray, wordSize: Int, words: Int): IntArray {
    val message = IntArray(words)
    for (i in 0 until words) {
        var value = 0
        for (j in 0 until wordSize) {
            if (stuffedBits[i * wordSize + j]) {
                value = value or (1 shl (wordSize - j - 1))
            }
        }
        message[i] = value
    }
    return message
}

/** The Galois field of [wordSize]-bit Aztec words. */
private fun getGF(wordSize: Int): GenericGF = when (wordSize) {
    4 -> Fields.AZTEC_PARAM
    6 -> Fields.AZTEC_6
    8 -> Fields.DM_256
    10 -> Fields.AZTEC_10
    12 -> Fields.AZTEC_12
    else -> throw IllegalArgumentException("Unsupported word size $wordSize")
}

/**
 * Splits [bits] into [wordSize]-bit words, padding the last one with 1s, and stuffs a complement
 * bit into any word whose top `wordSize − 1` bits are all 0 or all 1 (such words are reserved), so
 * that bit is carried over to the next word.
 */
internal fun stuffBits(bits: BitArray, wordSize: Int): BitArray {
    val out = BitArray()

    val n = bits.size
    val mask = (1 shl wordSize) - 2
    var i = 0
    while (i < n) {
        var word = 0
        for (j in 0 until wordSize) {
            if (i + j >= n || bits[i + j]) {
                word = word or (1 shl (wordSize - 1 - j))
            }
        }
        if ((word and mask) == mask) {
            out.appendBits(word and mask, wordSize)
            i--
        } else if ((word and mask) == 0) {
            out.appendBits(word or 1, wordSize)
            i--
        } else {
            out.appendBits(word, wordSize)
        }
        i += wordSize
    }
    return out
}

/** The code-word size in bits of a symbol with [layers] layers: 6, 8, 10 or 12. */
internal fun wordSizeForLayers(layers: Int): Int = WORD_SIZE[layers]

/** The bits in [layers] layers: ((compact ? 88 : 112) + 16·layers)·layers. */
internal fun totalBitsInLayer(layers: Int, compact: Boolean): Int = ((if (compact) 88 else 112) + 16 * layers) * layers
