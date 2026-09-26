/*
 * Copyright 2006 Jeremias Maerki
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
 * core/src/main/java/com/google/zxing/datamatrix/encoder/SymbolInfo.java at tag zxing-3.5.4
 * (f651b0a0), together with DataMatrixSymbolInfo144.java (Copyright 2006 Jeremias Maerki) and
 * SymbolShapeHint.java (Copyright 2007 Jeremias Maerki.) from the same directory. Changes: the
 * production table is an immutable list and lookup takes the table as a parameter instead of the
 * global overrideSymbolSet; lookup returns null instead of throwing; the Dimension size
 * constraints are plain width/height bounds; getters became properties.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.DataMatrixShape

/** Which symbol shapes a lookup may return (ZXing's `SymbolShapeHint`). */
internal enum class DmShapeHint {
    /** Squares and rectangles: the first symbol in table order that fits. */
    FORCE_NONE,

    /** Squares only. */
    FORCE_SQUARE,

    /** Rectangles only. */
    FORCE_RECTANGLE,
}

/** The public shape option as a lookup hint: SQUARE → FORCE_SQUARE, RECTANGLE → FORCE_RECTANGLE, ANY → FORCE_NONE. */
internal fun DataMatrixShape.toShapeHint(): DmShapeHint = when (this) {
    DataMatrixShape.SQUARE -> DmShapeHint.FORCE_SQUARE
    DataMatrixShape.RECTANGLE -> DmShapeHint.FORCE_RECTANGLE
    DataMatrixShape.ANY -> DmShapeHint.FORCE_NONE
}

/**
 * One ECC 200 symbol size (ISO/IEC 16022 Table 7). The symbol is made of [dataRegions] data
 * regions of [matrixWidth] × [matrixHeight] modules, each framed by a one-module finder/timing
 * border, so the symbol is [symbolWidth] × [symbolHeight] modules.
 *
 * @property rectangular `true` for the six rectangular sizes.
 * @property dataCapacity data codewords the symbol holds.
 * @property errorCodewords error-correction codewords, over all interleaved blocks.
 * @property matrixWidth width of one data region, in modules.
 * @property matrixHeight height of one data region, in modules.
 * @property dataRegions number of data regions: 1, 2, 4, 16 or 36.
 */
internal open class DmSymbolInfo(
    val rectangular: Boolean,
    val dataCapacity: Int,
    val errorCodewords: Int,
    val matrixWidth: Int,
    val matrixHeight: Int,
    val dataRegions: Int,
    private val rsBlockData: Int = dataCapacity,
    private val rsBlockError: Int = errorCodewords,
) {

    /** Data regions per row of regions. */
    val horizontalDataRegions: Int
        get() = when (dataRegions) {
            1 -> 1
            2, 4 -> 2
            16 -> 4
            36 -> 6
            else -> throw IllegalStateException("Cannot handle this number of data regions")
        }

    /** Data regions per column of regions. */
    val verticalDataRegions: Int
        get() = when (dataRegions) {
            1, 2 -> 1
            4 -> 2
            16 -> 4
            36 -> 6
            else -> throw IllegalStateException("Cannot handle this number of data regions")
        }

    /** Width of the mapping matrix (all data regions, without their borders). */
    val symbolDataWidth: Int
        get() = horizontalDataRegions * matrixWidth

    /** Height of the mapping matrix (all data regions, without their borders). */
    val symbolDataHeight: Int
        get() = verticalDataRegions * matrixHeight

    /** Width of the whole symbol in modules, finder and timing patterns included. */
    val symbolWidth: Int
        get() = symbolDataWidth + horizontalDataRegions * 2

    /** Height of the whole symbol in modules, finder and timing patterns included. */
    val symbolHeight: Int
        get() = symbolDataHeight + verticalDataRegions * 2

    /** Data plus error-correction codewords. */
    val codewordCount: Int
        get() = dataCapacity + errorCodewords

    /** Number of interleaved Reed-Solomon blocks. */
    open val interleavedBlockCount: Int
        get() = dataCapacity / rsBlockData

    /** Data codewords of interleaved block [index] (1-based, as in ZXing). */
    open fun dataLengthForInterleavedBlock(index: Int): Int = rsBlockData

    /** Error-correction codewords of interleaved block [index] (1-based, as in ZXing). */
    fun errorLengthForInterleavedBlock(index: Int): Int = rsBlockError

    override fun toString(): String =
        (if (rectangular) "Rectangular Symbol:" else "Square Symbol:") +
            " data region " + matrixWidth + 'x' + matrixHeight +
            ", symbol size " + symbolWidth + 'x' + symbolHeight +
            ", symbol data size " + symbolDataWidth + 'x' + symbolDataHeight +
            ", codewords " + dataCapacity + '+' + errorCodewords

    companion object {

        /**
         * Returns the first symbol of [symbols], in table order, that holds [dataCodewords] and
         * satisfies [shape] and the size bounds (inclusive, in modules), or `null` if none does.
         * The production table is ordered by capacity, so this is the smallest symbol that fits.
         */
        fun lookup(
            dataCodewords: Int,
            shape: DmShapeHint = DmShapeHint.FORCE_NONE,
            symbols: List<DmSymbolInfo> = DM_PROD_SYMBOLS,
            minWidth: Int = 0,
            minHeight: Int = 0,
            maxWidth: Int = Int.MAX_VALUE,
            maxHeight: Int = Int.MAX_VALUE,
        ): DmSymbolInfo? {
            for (symbol in symbols) {
                if (shape == DmShapeHint.FORCE_SQUARE && symbol.rectangular) continue
                if (shape == DmShapeHint.FORCE_RECTANGLE && !symbol.rectangular) continue
                if (symbol.symbolWidth < minWidth || symbol.symbolHeight < minHeight) continue
                if (symbol.symbolWidth > maxWidth || symbol.symbolHeight > maxHeight) continue
                if (dataCodewords <= symbol.dataCapacity) return symbol
            }
            return null
        }
    }
}

/**
 * The 144×144 symbol, whose 1,558 data codewords do not split evenly: of its 10 interleaved
 * blocks, the first 8 hold 156 data codewords and the last 2 hold 155 (each with 62 EC codewords).
 * Its EC interleave also differs from the other sizes; see [DmErrorCorrection.encodeEcc200].
 */
internal class DmSymbolInfo144 : DmSymbolInfo(false, 1558, 620, 22, 22, 36, -1, 62) {

    override val interleavedBlockCount: Int
        get() = 10

    override fun dataLengthForInterleavedBlock(index: Int): Int = if (index <= 8) 156 else 155
}

/**
 * The 30 ECC 200 sizes, in ZXing's `PROD_SYMBOLS` order (by data capacity; a square before a
 * rectangle of the same capacity): 24 squares from 10×10 to 144×144 and the 6 rectangles from
 * 18×8 to 48×16. Arguments: rectangular, data codewords, EC codewords, region width, region
 * height, regions, and for multi-block sizes the data and EC codewords per block. Ported
 * verbatim, not derived: ISO/IEC 16022 Table 7 is not a formula.
 */
internal val DM_PROD_SYMBOLS: List<DmSymbolInfo> = listOf(
    DmSymbolInfo(false, 3, 5, 8, 8, 1),
    DmSymbolInfo(false, 5, 7, 10, 10, 1),
    /*rect*/ DmSymbolInfo(true, 5, 7, 16, 6, 1),
    DmSymbolInfo(false, 8, 10, 12, 12, 1),
    /*rect*/ DmSymbolInfo(true, 10, 11, 14, 6, 2),
    DmSymbolInfo(false, 12, 12, 14, 14, 1),
    /*rect*/ DmSymbolInfo(true, 16, 14, 24, 10, 1),

    DmSymbolInfo(false, 18, 14, 16, 16, 1),
    DmSymbolInfo(false, 22, 18, 18, 18, 1),
    /*rect*/ DmSymbolInfo(true, 22, 18, 16, 10, 2),
    DmSymbolInfo(false, 30, 20, 20, 20, 1),
    /*rect*/ DmSymbolInfo(true, 32, 24, 16, 14, 2),
    DmSymbolInfo(false, 36, 24, 22, 22, 1),
    DmSymbolInfo(false, 44, 28, 24, 24, 1),
    /*rect*/ DmSymbolInfo(true, 49, 28, 22, 14, 2),

    DmSymbolInfo(false, 62, 36, 14, 14, 4),
    DmSymbolInfo(false, 86, 42, 16, 16, 4),
    DmSymbolInfo(false, 114, 48, 18, 18, 4),
    DmSymbolInfo(false, 144, 56, 20, 20, 4),
    DmSymbolInfo(false, 174, 68, 22, 22, 4),

    DmSymbolInfo(false, 204, 84, 24, 24, 4, 102, 42),
    DmSymbolInfo(false, 280, 112, 14, 14, 16, 140, 56),
    DmSymbolInfo(false, 368, 144, 16, 16, 16, 92, 36),
    DmSymbolInfo(false, 456, 192, 18, 18, 16, 114, 48),
    DmSymbolInfo(false, 576, 224, 20, 20, 16, 144, 56),
    DmSymbolInfo(false, 696, 272, 22, 22, 16, 174, 68),
    DmSymbolInfo(false, 816, 336, 24, 24, 16, 136, 56),
    DmSymbolInfo(false, 1050, 408, 18, 18, 36, 175, 68),
    DmSymbolInfo(false, 1304, 496, 20, 20, 36, 163, 62),
    DmSymbolInfo144(),
)
