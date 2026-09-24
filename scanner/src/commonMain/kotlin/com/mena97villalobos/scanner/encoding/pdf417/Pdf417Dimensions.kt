/*
 * Copyright 2012 ZXing authors
 * Copyright 2006 Jeremias Maerki in part, and ZXing Authors in part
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
 * core/src/main/java/com/google/zxing/pdf417/encoder/Dimensions.java and the dimension helpers of
 * core/src/main/java/com/google/zxing/pdf417/encoder/PDF417.java (determineDimensions,
 * calculateNumberOfRows, getNumberOfPadCodewords) at tag zxing-3.5.4 (f651b0a0). Changes: the
 * aspect-ratio comparison is exact integer arithmetic instead of float; candidates above 928
 * codewords are skipped; the too-few-rows fallback takes the narrowest column count that holds the
 * data instead of a symbol too small for it; returns null instead of throwing WriterException.
 */

/*
 * This file has been modified from its original form in Barcode4J.
 */

package com.mena97villalobos.scanner.encoding.pdf417

import kotlin.math.abs

/** ISO/IEC 15438 minimum number of rows. */
internal const val PDF417_MIN_ROWS: Int = 3

/** ISO/IEC 15438 maximum number of rows. */
internal const val PDF417_MAX_ROWS: Int = 90

/** ISO/IEC 15438 minimum number of data columns. */
internal const val PDF417_MIN_COLUMNS: Int = 1

/** ISO/IEC 15438 maximum number of data columns. */
internal const val PDF417_MAX_COLUMNS: Int = 30

/**
 * The most codewords a symbol can hold (length descriptor, data, pad and error correction, i.e.
 * columns × rows): the Reed-Solomon code over GF(929) with generator root 3 has length at most
 * 928, and ISO/IEC 15438 caps a symbol there.
 */
internal const val PDF417_MAX_CODEWORDS: Int = 928

/**
 * Data object to specify the minimum and maximum number of rows and columns for a PDF417 barcode.
 *
 * @property minCols the minimum number of data columns
 * @property maxCols the maximum number of data columns
 * @property minRows the minimum number of rows
 * @property maxRows the maximum number of rows
 */
internal data class Pdf417Dimensions(val minCols: Int, val maxCols: Int, val minRows: Int, val maxRows: Int) {
    internal companion object {
        /**
         * The limits for `Pdf417Options.dataColumns`: exactly that many columns, or 1..30 when
         * `null`; always 3..90 rows (ZXing defaults to 2..30 columns and 2..30 rows).
         */
        fun forDataColumns(dataColumns: Int?): Pdf417Dimensions =
            if (dataColumns == null) {
                Pdf417Dimensions(PDF417_MIN_COLUMNS, PDF417_MAX_COLUMNS, PDF417_MIN_ROWS, PDF417_MAX_ROWS)
            } else {
                Pdf417Dimensions(dataColumns, dataColumns, PDF417_MIN_ROWS, PDF417_MAX_ROWS)
            }
    }
}

/**
 * A chosen symbol size.
 *
 * @property columns the number of data columns
 * @property rows the number of rows
 */
internal data class Pdf417Size(val columns: Int, val rows: Int)

/**
 * Calculates the necessary number of rows as described in annex Q of ISO/IEC 15438:2001(E):
 * ⌈(m + 1 + k) / c⌉.
 *
 * @param m the number of source codewords prior to the additional of the Symbol Length
 *          Descriptor and any pad codewords
 * @param k the number of error correction codewords
 * @param c the number of columns in the symbol in the data region (excluding start, stop and
 *          row indicator codewords)
 * @return the number of rows in the symbol (r)
 */
internal fun calculateNumberOfRows(m: Int, k: Int, c: Int): Int {
    var r = ((m + 1 + k) / c) + 1
    if (c * r >= (m + 1 + k + c)) {
        r--
    }
    return r
}

/**
 * Calculates the number of pad codewords as described in 4.9.2 of ISO/IEC 15438:2001(E).
 *
 * @param m the number of source codewords prior to the additional of the Symbol Length
 *          Descriptor and any pad codewords
 * @param k the number of error correction codewords
 * @param c the number of columns in the symbol in the data region (excluding start, stop and
 *          row indicator codewords)
 * @param r the number of rows in the symbol
 * @return the number of pad codewords
 */
internal fun getNumberOfPadCodewords(m: Int, k: Int, c: Int, r: Int): Int {
    val n = c * r - k
    return if (n > m + 1) n - m - 1 else 0
}

/**
 * The distance of a c × r symbol's aspect ratio from ZXing's preferred 3:1, scaled to an integer.
 *
 * ZXing computes ratio = (17c + 69) · 0.357 / (2r) in `float` (0.357 mm per module, 2 mm per row)
 * and compares |ratio − 3|. Since |ratio − 3| = |(17c + 69) · 357 − 6000r| / (2000r), comparing
 * |N₁| · r₀ with |N₀| · r₁ for N = (17c + 69) · 357 − 6000r gives the same order exactly, with no
 * float rounding and identical results on every platform.
 */
internal fun aspectRatioNumerator(columns: Int, rows: Int): Long = (17L * columns + 69) * 357 - 6000L * rows

/**
 * Determine optimal nr of columns and rows for the specified number of codewords: the
 * column count whose symbol is closest to a 3:1 aspect ratio (ties go to the later column, as in
 * ZXing), among those whose row count is within [dimensions] and whose total codewords do not
 * exceed [PDF417_MAX_CODEWORDS].
 *
 * @param dimensions the column and row limits
 * @param sourceCodeWords number of code words
 * @param errorCorrectionCodeWords number of error correction code words
 * @return the chosen size, or `null` when no size within the limits holds the codewords
 */
internal fun determineDimensions(
    dimensions: Pdf417Dimensions,
    sourceCodeWords: Int,
    errorCorrectionCodeWords: Int,
): Pdf417Size? {
    val (minCols, maxCols, minRows, maxRows) = dimensions
    var bestNumerator = 0L
    var bestRows = 0
    var dimension: Pdf417Size? = null
    var currentCol = minCols

    for (cols in minCols..maxCols) {
        currentCol = cols

        val rows = calculateNumberOfRows(sourceCodeWords, errorCorrectionCodeWords, cols)

        if (rows < minRows) {
            break
        }

        if (rows > maxRows) {
            continue
        }

        // Deviation: ZXing lets a symbol exceed 928 codewords (and then fails or writes an
        // undecodable length descriptor); such a size is never a candidate here.
        if (cols * rows > PDF417_MAX_CODEWORDS) {
            continue
        }

        val numerator = aspectRatioNumerator(cols, rows)

        // ignore if previous ratio is closer to preferred ratio
        if (dimension != null && abs(numerator) * bestRows > abs(bestNumerator) * rows) {
            continue
        }

        bestNumerator = numerator
        bestRows = rows
        dimension = Pdf417Size(cols, rows)
    }

    // Handle case when min values were larger than necessary
    if (dimension == null) {
        val rows = calculateNumberOfRows(sourceCodeWords, errorCorrectionCodeWords, currentCol)
        if (rows < minRows) {
            // ZXing returns minCols × minRows even when that holds fewer than m + 1 + k codewords
            // (an undecodable symbol); take the narrowest column count that holds them, which is
            // minCols whenever ZXing's choice is valid.
            val needed = sourceCodeWords + 1 + errorCorrectionCodeWords
            val cols = (minCols..maxCols).firstOrNull { it * minRows >= needed }
            if (cols != null && cols * minRows <= PDF417_MAX_CODEWORDS) {
                dimension = Pdf417Size(cols, minRows)
            }
        }
    }

    return dimension
}
