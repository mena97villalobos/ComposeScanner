/*
 * Copyright 2010 ZXing authors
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
 * core/src/main/java/com/google/zxing/oned/ITFWriter.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: wide:narrow ratio parameter (3, as in ZXing, by default); typed errors, checked as
 * characters, then the 80-digit cap, then the even length.
 */
package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.common.appendPattern

/**
 * Encodes an even number (2..80) of ASCII digits as ITF (Interleaved 2 of 5). [wideToNarrow] is a
 * test hook; ITF ships and matches ZXing at 3.
 *
 * Digits are paired: the first of each pair is written in the bars and the second in the spaces,
 * five elements each, two of them wide. The start pattern is 4 narrow elements and the stop is a
 * wide bar, a narrow space and a narrow bar, so the symbol is `(3 + 2·wideToNarrow)·n + 6 +
 * wideToNarrow` modules for n digits: 9n + 9 at 3:1. No check digit is added or validated (ITF is
 * not always ITF-14), and `encodedContents` is [contents] unchanged.
 *
 * @throws EncodeFailure with `InvalidCharacter` (anything but `0`..`9`), `ContentTooLong` (more
 *   than [MAX_LINEAR_CHARACTERS] digits) or `InvalidLength` (an odd number of digits), checked in
 *   that order.
 */
internal fun encodeItf(contents: String, wideToNarrow: Int = 3): BarcodeMatrix {
    requireWideToNarrow(wideToNarrow)
    for (i in contents.indices) {
        if (!isAsciiDigit(contents[i])) throw invalidCharacter(BarcodeFormat.ITF, contents, i)
    }
    val length = contents.length
    if (length > MAX_LINEAR_CHARACTERS) throw contentTooLong(BarcodeFormat.ITF)
    if (length % 2 != 0) {
        throw EncodeFailure(BarcodeEncodingError.InvalidLength(BarcodeFormat.ITF, length))
    }

    // Start: narrow bar, narrow space, narrow bar, narrow space. Stop: wide bar, narrow space, narrow bar.
    val startPattern = intArrayOf(1, 1, 1, 1)
    val endPattern = intArrayOf(wideToNarrow, 1, 1)
    val result = BooleanArray(startPattern.size + (3 + 2 * wideToNarrow) * length + endPattern.sum())
    var pos = appendPattern(result, 0, startPattern, true)
    val encoding = IntArray(10)
    for (i in 0 until length step 2) {
        val one = contents[i] - '0'
        val two = contents[i + 1] - '0'
        for (j in 0 until 5) {
            encoding[2 * j] = if (itfIsWide(one, j)) wideToNarrow else 1
            encoding[2 * j + 1] = if (itfIsWide(two, j)) wideToNarrow else 1
        }
        pos += appendPattern(result, pos, encoding, true)
    }
    appendPattern(result, pos, endPattern, true)

    return linearMatrix(BarcodeFormat.ITF, result, contents)
}
