/*
 * Copyright 2008 ZXing authors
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
 * core/src/main/java/com/google/zxing/datamatrix/DataMatrixWriter.java (encodeLowLevel) at tag
 * zxing-3.5.4 (f651b0a0). Changes: writes a row-major BooleanArray of the symbol at one module
 * per cell; the scaling of convertByteMatrixToBitMatrix is left to the renderers.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

/**
 * Lays out the whole symbol of [symbolInfo] around the placed [placement]: every data region gets
 * its solid "L" finder (left column, bottom row) and its alternating timing pattern (top row,
 * right column).
 *
 * @return `symbolWidth × symbolHeight` modules, row-major, `true` = dark.
 */
internal fun dmLayoutSymbol(placement: DmPlacement, symbolInfo: DmSymbolInfo): BooleanArray {
    val symbolWidth = symbolInfo.symbolDataWidth
    val symbolHeight = symbolInfo.symbolDataHeight
    val width = symbolInfo.symbolWidth
    val matrix = BooleanArray(width * symbolInfo.symbolHeight)

    fun set(x: Int, y: Int, dark: Boolean) {
        matrix[y * width + x] = dark
    }

    var matrixY = 0

    for (y in 0 until symbolHeight) {
        // Fill the top edge with alternate 0 / 1
        var matrixX: Int
        if ((y % symbolInfo.matrixHeight) == 0) {
            matrixX = 0
            for (x in 0 until width) {
                set(matrixX, matrixY, (x % 2) == 0)
                matrixX++
            }
            matrixY++
        }
        matrixX = 0
        for (x in 0 until symbolWidth) {
            // Fill the left edge with full 1 (ZXing's comment says "right")
            if ((x % symbolInfo.matrixWidth) == 0) {
                set(matrixX, matrixY, true)
                matrixX++
            }
            set(matrixX, matrixY, placement.getBit(x, y))
            matrixX++
            // Fill the right edge with alternate 0 / 1
            if ((x % symbolInfo.matrixWidth) == symbolInfo.matrixWidth - 1) {
                set(matrixX, matrixY, (y % 2) == 0)
                matrixX++
            }
        }
        matrixY++
        // Fill the bottom edge with full 1
        if ((y % symbolInfo.matrixHeight) == symbolInfo.matrixHeight - 1) {
            matrixX = 0
            for (x in 0 until width) {
                set(matrixX, matrixY, true)
                matrixX++
            }
            matrixY++
        }
    }
    return matrix
}
