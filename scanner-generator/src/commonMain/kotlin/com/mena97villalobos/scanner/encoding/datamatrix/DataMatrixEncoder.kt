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
 * core/src/main/java/com/google/zxing/datamatrix/DataMatrixWriter.java (encode) at tag zxing-3.5.4
 * (f651b0a0). Changes: takes a SymbolInput (bytes plus optional ECI) and the public shape option
 * instead of a String and hints; no MinimalEncoder, FORCE_C40, GS1 or min/max size; failures are
 * EncodeFailure(ContentTooLong), with a fast fail above 3,123 bytes; returns a BarcodeMatrix.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.DataMatrixOptions
import com.mena97villalobos.scanner.DataMatrixShape
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf

/**
 * The most bytes any Data Matrix symbol can carry, 3,123: the 144×144 symbol holds 1,558 data
 * codewords, no encodation packs more than two chars per codeword (ASCII digit pairs), and only a
 * Macro 05/06 header does better, turning its 9 chars (7-char header plus 2-char trailer) into one
 * codeword: 9 + 2 × 1,557 = 3,123. Longer input cannot fit, so it fails before the high-level
 * encoder's look-ahead, which is quadratic in the worst case, ever runs.
 */
internal const val DM_MAX_INPUT_BYTES: Int = 3123

/**
 * Encodes [input] as a Data Matrix ECC 200 symbol of the smallest size allowed by `options.shape`,
 * working on a Latin-1 view of `input.bytes`, with ECI codeword 241 first when `input.eci` is
 * non-null. Returns `encodedContents = null` (the dispatcher fills it in) and throws
 * [EncodeFailure] with `ContentTooLong` when the data does not fit 144×144.
 */
internal fun encodeDataMatrix(input: SymbolInput, options: DataMatrixOptions): BarcodeMatrix {
    val symbol = encodeDmSymbol(input, options.shape)
    return barcodeMatrixOf(
        BarcodeFormat.DATA_MATRIX,
        symbol.symbolInfo.symbolWidth,
        symbol.symbolInfo.symbolHeight,
        symbol.modules,
        encodedContents = null,
    )
}

/**
 * A finished Data Matrix symbol with the intermediate results the tests inspect.
 *
 * @property symbolInfo the chosen size.
 * @property dataCodewords the high-level encoder's output: data codewords including the ECI and
 *   the padding, `symbolInfo.dataCapacity` of them.
 * @property codewords [dataCodewords] followed by the interleaved EC codewords, as placed.
 * @property modules the symbol, `symbolWidth × symbolHeight`, row-major, `true` = dark.
 */
internal class DmSymbol(
    val symbolInfo: DmSymbolInfo,
    val dataCodewords: IntArray,
    val codewords: IntArray,
    val modules: BooleanArray,
)

/**
 * Runs the four steps of ZXing's `DataMatrixWriter.encode` on [input]: high-level encodation
 * (with the ECI of [input], if any), symbol lookup for [shape], error correction with the
 * 144×144 rotation (B.3 #1), placement and layout.
 *
 * @param rotate144 test hook for the negative control: `false` reproduces ZXing 3.5.4's
 *   unreadable 144×144 EC interleave.
 * @throws EncodeFailure with `ContentTooLong` when no symbol of [shape] holds the data.
 */
internal fun encodeDmSymbol(input: SymbolInput, shape: DataMatrixShape, rotate144: Boolean = true): DmSymbol {
    if (input.bytes.size > DM_MAX_INPUT_BYTES) throw contentTooLong()
    val hint = shape.toShapeHint()

    // 1. step: Data encodation
    val encoded = DmHighLevelEncoder.encodeHighLevel(latin1View(input.bytes), hint, input.eci)

    val symbolInfo = DmSymbolInfo.lookup(encoded.size, hint) ?: throw contentTooLong()

    // 2. step: ECC generation
    val codewords = DmErrorCorrection.encodeEcc200(encoded, symbolInfo, rotate144)

    // 3. step: Module placement in Matrix
    val placement = DmPlacement(codewords, symbolInfo.symbolDataWidth, symbolInfo.symbolDataHeight)
    placement.place()

    // 4. step: low-level encoding
    return DmSymbol(symbolInfo, encoded, codewords, dmLayoutSymbol(placement, symbolInfo))
}

/** [bytes] as a string of one char per byte, U+0000..U+00FF: the high-level encoder's input. */
internal fun latin1View(bytes: ByteArray): String =
    CharArray(bytes.size) { (bytes[it].toInt() and 0xFF).toChar() }.concatToString()

private fun contentTooLong(): EncodeFailure =
    EncodeFailure(BarcodeEncodingError.ContentTooLong(BarcodeFormat.DATA_MATRIX))
