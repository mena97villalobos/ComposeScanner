/*
 * Copyright 2011 ZXing authors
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
 * core/src/main/java/com/google/zxing/oned/OneDimensionalCodeWriter.java at tag zxing-3.5.4
 * (f651b0a0). Changes: only appendPattern, as a top-level function.
 */
package com.mena97villalobos.scanner.encoding.common

/**
 * Writes the run lengths in [widths] into [target] starting at [pos], alternating colours and
 * starting with [startColor] (`true` = dark bar), and returns the number of modules written.
 *
 * ```
 * appendPattern(row, 0, intArrayOf(1, 1, 2), startColor = true)   // row = X.XX, returns 4
 * ```
 */
internal fun appendPattern(target: BooleanArray, pos: Int, widths: IntArray, startColor: Boolean): Int {
    var color = startColor
    var numAdded = 0
    var p = pos
    for (len in widths) {
        for (j in 0 until len) {
            target[p++] = color
        }
        numAdded += len
        color = !color // flip color after each segment
    }
    return numAdded
}
