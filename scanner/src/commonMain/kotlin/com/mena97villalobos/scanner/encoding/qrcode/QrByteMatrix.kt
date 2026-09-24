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
 * core/src/main/java/com/google/zxing/qrcode/encoder/ByteMatrix.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: one row-major ByteArray instead of byte[][]; named cell constants; Int and Boolean
 * setters as indexed set operators.
 */
package com.mena97villalobos.scanner.encoding.qrcode

/**
 * The QR code module grid while it is being built. Each cell is [EMPTY] (not set yet), [LIGHT]
 * or [DARK]. Not thread-safe; every encoder call uses its own instance.
 *
 * @property width the number of columns.
 * @property height the number of rows.
 */
internal class QrByteMatrix(val width: Int, val height: Int) {

    /** The cells, row-major: cell (x, y) is at index `y * width + x`. */
    val array: ByteArray = ByteArray(width * height)

    /** The cell at column [x], row [y]. */
    operator fun get(x: Int, y: Int): Byte = array[y * width + x]

    /** Sets the cell at column [x], row [y] to [value] ([EMPTY], [LIGHT] or [DARK]). */
    operator fun set(x: Int, y: Int, value: Int) {
        array[y * width + x] = value.toByte()
    }

    /** Sets the cell at column [x], row [y] to [DARK] if [value], else [LIGHT]. */
    operator fun set(x: Int, y: Int, value: Boolean) {
        array[y * width + x] = if (value) DARK else LIGHT
    }

    /** Sets every cell to [value]. */
    fun clear(value: Byte) {
        array.fill(value)
    }

    /** ZXing's format: `" 0"`, `" 1"` or two spaces (empty) per cell, a newline after each row. */
    override fun toString(): String {
        val result = StringBuilder(2 * width * height + 2)
        for (y in 0 until height) {
            for (x in 0 until width) {
                when (array[y * width + x]) {
                    LIGHT -> result.append(" 0")
                    DARK -> result.append(" 1")
                    else -> result.append("  ")
                }
            }
            result.append('\n')
        }
        return result.toString()
    }

    companion object {
        /** A cell that has not been set yet. */
        const val EMPTY: Byte = -1

        /** A light module. */
        const val LIGHT: Byte = 0

        /** A dark module. */
        const val DARK: Byte = 1
    }
}
