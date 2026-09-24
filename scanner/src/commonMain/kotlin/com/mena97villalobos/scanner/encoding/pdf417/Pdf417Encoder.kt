/*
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
 * core/src/main/java/com/google/zxing/pdf417/encoder/PDF417.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: the PDF417 class becomes the functions buildPdf417Symbol and encodePdf417, with the
 * settings as parameters; codewords are IntArrays; the symbol is capped at 928 codewords (ZXing
 * allows 929); the error correction level can be chosen automatically from the ISO table;
 * failures are EncodeFailure(ContentTooLong) instead of WriterException; the codeword table and
 * the dimension helpers live in Pdf417CodewordTable.kt and Pdf417Dimensions.kt.
 */

/*
 * This file has been modified from its original form in Barcode4J.
 */

package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.Pdf417Options
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf

/** The pad codeword (4.9.2 of ISO/IEC 15438:2001(E)); it is also the latch to text compaction. */
private const val PAD_CODEWORD: Int = 900

/**
 * Encodes [input] as a PDF417 symbol per `options` (EC level, data columns, compact, row height),
 * working on a Latin-1 view of `input.bytes`, with `927, eci` first when `input.eci` is non-null.
 * Rows are repeated `options.rowHeight` times in the returned matrix. Returns
 * `encodedContents = null` (the dispatcher fills it in) and throws [EncodeFailure] with
 * `ContentTooLong` when the data does not fit. The options have already been validated.
 *
 * The symbol is 17c + 69 modules wide (17c + 35 when compact) for c data columns, and
 * rows × rowHeight modules tall, with 3..90 rows and at most 928 codewords.
 */
internal fun encodePdf417(input: SymbolInput, options: Pdf417Options): BarcodeMatrix {
    val symbol = buildPdf417Symbol(
        input = input,
        errorCorrectionLevel = options.errorCorrectionLevel,
        dimensions = Pdf417Dimensions.forDataColumns(options.dataColumns),
        compact = options.compact,
    )
    return barcodeMatrixOf(
        format = BarcodeFormat.PDF_417,
        width = symbol.width,
        height = symbol.rows * options.rowHeight,
        modules = symbol.toModules(options.rowHeight),
        encodedContents = null,
    )
}

/**
 * A laid-out PDF417 symbol before vertical scaling: what [buildPdf417Symbol] chose and the rows it
 * drew. Tests use it to compare the codewords and the size with ZXing.
 *
 * @property errorCorrectionLevel the error correction level used, 0..8
 * @property columns the number of data columns c
 * @property rows the number of rows r
 * @property compact whether this is compact (truncated) PDF417
 * @property codewords every codeword in reading order (symbol length descriptor, data, pad, then
 *   error correction): exactly columns × rows values
 */
internal class Pdf417Symbol(
    val errorCorrectionLevel: Int,
    val columns: Int,
    val rows: Int,
    val compact: Boolean,
    val codewords: IntArray,
    private val logic: Pdf417Rows,
) {
    /** The symbol width in modules: 17c + 69, or 17c + 35 when [compact]. */
    val width: Int get() = if (compact) 17 * columns + 35 else 17 * columns + 69

    /** Whether the module at column [x] of row [y] (one module per row) is dark. */
    operator fun get(x: Int, y: Int): Boolean = logic[x, y]

    /** The row-major modules, top row first, each row repeated [rowHeight] times. */
    fun toModules(rowHeight: Int): BooleanArray = logic.toModules(width, rowHeight)
}

/**
 * Generates the barcode logic for [input]: high-level encoding, size choice, symbol length
 * descriptor and padding, error correction and low-level encoding (ZXing's
 * `PDF417.generateBarcodeLogic`).
 *
 * With [errorCorrectionLevel] `null` the level is [automaticErrorCorrectionLevel]. The level is
 * chosen before the size and never lowered to satisfy [dimensions]: a fixed column count that
 * cannot hold the symbol at that level is `ContentTooLong`, as for an explicit level.
 *
 * @param input the payload bytes and optional ECI
 * @param errorCorrectionLevel 0..8, or `null` for automatic
 * @param dimensions the column and row limits
 * @param compact whether to generate compact (truncated) PDF417
 * @param compaction compaction mode to use
 * @return the laid-out symbol
 * @throws EncodeFailure `ContentTooLong` when the symbol would exceed 928 codewords, or no size
 *   within [dimensions] holds it.
 */
internal fun buildPdf417Symbol(
    input: SymbolInput,
    errorCorrectionLevel: Int?,
    dimensions: Pdf417Dimensions,
    compact: Boolean,
    compaction: Pdf417Compaction = Pdf417Compaction.AUTO,
): Pdf417Symbol {
    // 1. step: High-level encoding
    val highLevel = pdf417EncodeHighLevel(input.bytes, compaction, input.eci)
    val sourceCodeWords = highLevel.size

    val level = errorCorrectionLevel ?: automaticErrorCorrectionLevel(sourceCodeWords) ?: throw contentTooLong()
    val errorCorrectionCodeWords = errorCorrectionCodewordCount(level)
    // +1 for symbol length CW. ZXing allows 929 in total, one more than a symbol can hold.
    if (sourceCodeWords + errorCorrectionCodeWords + 1 > PDF417_MAX_CODEWORDS) throw contentTooLong()
    val dimension = determineDimensions(dimensions, sourceCodeWords, errorCorrectionCodeWords)
        ?: throw contentTooLong()
    return layOut(highLevel, level, dimension, compact)
}

/**
 * The automatic error correction level (the `Pdf417Options.errorCorrectionLevel` contract): the
 * ISO/IEC 15438 recommended minimum for n = [sourceCodeWords] + 1 data codewords
 * ([recommendedMinimumErrorCorrectionLevel]), or, when that level would exceed 928 codewords, the
 * highest lower level that fits them. `null` when not even level 0 fits. The column limits play
 * no part, so a fixed data column count never lowers the level.
 */
internal fun automaticErrorCorrectionLevel(sourceCodeWords: Int): Int? =
    (recommendedMinimumErrorCorrectionLevel(sourceCodeWords + 1) downTo 0).firstOrNull { level ->
        sourceCodeWords + errorCorrectionCodewordCount(level) + 1 <= PDF417_MAX_CODEWORDS
    }

/** The failure for data that does not fit; it never names the payload. */
private fun contentTooLong(): EncodeFailure =
    EncodeFailure(BarcodeEncodingError.ContentTooLong(BarcodeFormat.PDF_417))

/** Steps 2 to 4 of `generateBarcodeLogic` for a chosen [level] and [dimension]. */
private fun layOut(highLevel: IntArray, level: Int, dimension: Pdf417Size, compact: Boolean): Pdf417Symbol {
    val sourceCodeWords = highLevel.size
    val errorCorrectionCodeWords = errorCorrectionCodewordCount(level)
    val cols = dimension.columns
    val rows = dimension.rows

    val pad = getNumberOfPadCodewords(sourceCodeWords, errorCorrectionCodeWords, cols, rows)

    // 2. step: construct data codewords
    val n = sourceCodeWords + pad + 1
    val dataCodewords = IntArray(n)
    dataCodewords[0] = n
    highLevel.copyInto(dataCodewords, destinationOffset = 1)
    for (i in sourceCodeWords + 1 until n) {
        dataCodewords[i] = PAD_CODEWORD // PAD characters
    }

    // 3. step: Error correction
    val ec = generateErrorCorrection(dataCodewords, level)
    val fullCodewords = dataCodewords + ec
    check(fullCodewords.size == cols * rows) { "PDF417 layout mismatch" }

    // 4. step: low-level encoding
    val logic = Pdf417Rows(rows, cols)
    encodeLowLevel(fullCodewords, cols, rows, level, compact, logic)
    return Pdf417Symbol(level, cols, rows, compact, fullCodewords, logic)
}

/** Appends the [len] low bits of [pattern], most significant first, as bars and spaces. */
private fun encodeChar(pattern: Int, len: Int, logic: Pdf417Row) {
    var map = 1 shl (len - 1)
    var last = (pattern and map) != 0 // Initialize to inverse of first bit
    var width = 0
    for (i in 0 until len) {
        val black = (pattern and map) != 0
        if (last == black) {
            width++
        } else {
            logic.addBar(last, width)

            last = black
            width = 1
        }
        map = map shr 1
    }
    logic.addBar(last, width)
}

/**
 * Draws every row: start pattern, left row indicator, the row's c codewords from [fullCodewords]
 * in the row's cluster (row y uses cluster 3·(y mod 3)), then the right row indicator and the stop
 * pattern, or a single dark module for compact PDF417. The row indicators carry the row number,
 * the row count, the column count and the error correction level (ISO/IEC 15438 5.7).
 */
private fun encodeLowLevel(
    fullCodewords: IntArray,
    c: Int,
    r: Int,
    errorCorrectionLevel: Int,
    compact: Boolean,
    logic: Pdf417Rows,
) {
    val table = PDF417_CODEWORD_TABLE
    var idx = 0
    for (y in 0 until r) {
        val cluster = y % 3
        logic.startRow()
        val row = logic.getCurrentRow()
        encodeChar(PDF417_START_PATTERN, 17, row)

        val left: Int
        val right: Int
        if (cluster == 0) {
            left = (30 * (y / 3)) + ((r - 1) / 3)
            right = (30 * (y / 3)) + (c - 1)
        } else if (cluster == 1) {
            left = (30 * (y / 3)) + (errorCorrectionLevel * 3) + ((r - 1) % 3)
            right = (30 * (y / 3)) + ((r - 1) / 3)
        } else {
            left = (30 * (y / 3)) + (c - 1)
            right = (30 * (y / 3)) + (errorCorrectionLevel * 3) + ((r - 1) % 3)
        }

        var pattern = table[cluster][left]
        encodeChar(pattern, 17, row)

        for (x in 0 until c) {
            pattern = table[cluster][fullCodewords[idx]]
            encodeChar(pattern, 17, row)
            idx++
        }

        if (compact) {
            encodeChar(PDF417_STOP_PATTERN, 1, row) // encodes stop line for compact pdf417
        } else {
            pattern = table[cluster][right]
            encodeChar(pattern, 17, row)

            encodeChar(PDF417_STOP_PATTERN, 18, row)
        }
    }
}
