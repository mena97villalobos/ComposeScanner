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
 * core/src/main/java/com/google/zxing/aztec/encoder/AztecCode.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: an immutable class instead of a bean with setters; the symbol is a BarcodeMatrix.
 */
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.BarcodeMatrix

/**
 * An encoded Aztec symbol with the metadata [encodeAztecCode] chose; tests use the metadata to
 * compare against ZXing and to drive ZXing's decoder directly.
 *
 * @property isCompact `true` for a compact symbol (1..4 layers), `false` for full range (1..32).
 * @property size the width and height of [matrix], in modules.
 * @property layers the number of data layers around the core.
 * @property codeWords the number of data code words (the rest of the layers is error correction).
 * @property matrix the symbol, with `encodedContents = null`.
 */
internal class AztecCode(
    val isCompact: Boolean,
    val size: Int,
    val layers: Int,
    val codeWords: Int,
    val matrix: BarcodeMatrix,
) {
    /** The form and size, for example `AztecCode(compact, layers=2, 19x19, words=5)`. */
    override fun toString(): String =
        "AztecCode(${if (isCompact) "compact" else "full"}, layers=$layers, ${size}x$size, words=$codeWords)"
}
