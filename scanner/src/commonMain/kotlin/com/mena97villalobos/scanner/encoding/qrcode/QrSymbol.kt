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
 * core/src/main/java/com/google/zxing/qrcode/encoder/QRCode.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: renamed QrSymbol; immutable (constructor instead of setters); adds toBarcodeMatrix.
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf

/**
 * An encoded QR code with the parameters that produced it, for tests and diagnostics. The
 * public result is [toBarcodeMatrix].
 *
 * @property mode the data mode of the single segment.
 * @property ecLevel the error-correction level.
 * @property version the symbol version.
 * @property maskPattern the data mask, 0..7.
 * @property matrix the finished module grid (every cell light or dark). Owned by this symbol.
 */
internal class QrSymbol(
    val mode: QrMode,
    val ecLevel: QrErrorCorrection,
    val version: QrVersion,
    val maskPattern: Int,
    val matrix: QrByteMatrix,
) {

    /**
     * The symbol as a [BarcodeMatrix] (`true` = dark, x = column, y = row) with
     * `encodedContents = null`; the dispatcher fills in the text.
     */
    fun toBarcodeMatrix(): BarcodeMatrix {
        val cells = matrix.array
        val modules = BooleanArray(cells.size) { cells[it] == QrByteMatrix.DARK }
        return barcodeMatrixOf(BarcodeFormat.QR_CODE, matrix.width, matrix.height, modules, encodedContents = null)
    }

    /** ZXing's `QRCode.toString()` format, so ZXing's encoder goldens can be compared verbatim. */
    override fun toString(): String {
        val result = StringBuilder(200)
        result.append("<<\n")
        result.append(" mode: ")
        result.append(mode)
        result.append("\n ecLevel: ")
        result.append(ecLevel)
        result.append("\n version: ")
        result.append(version)
        result.append("\n maskPattern: ")
        result.append(maskPattern)
        result.append("\n matrix:\n")
        result.append(matrix)
        result.append(">>\n")
        return result.toString()
    }

    companion object {
        /** The number of data mask patterns. */
        const val NUM_MASK_PATTERNS: Int = 8

        /** `true` if [maskPattern] is a valid data mask, 0..7. */
        fun isValidMaskPattern(maskPattern: Int): Boolean = maskPattern in 0 until NUM_MASK_PATTERNS
    }
}
