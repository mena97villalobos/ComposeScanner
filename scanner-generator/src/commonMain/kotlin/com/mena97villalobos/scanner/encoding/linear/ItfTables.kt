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
 * core/src/main/java/com/google/zxing/oned/ITFReader.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: only the ten digit PATTERNS, as N/W letters (the writer scales W to its wide:narrow ratio).
 */
package com.mena97villalobos.scanner.encoding.linear

/**
 * Patterns of Wide / Narrow lines to indicate each digit: five letters per digit 0..9, `N` for a
 * narrow and `W` for a wide element. The same table as ZXing's `ITFReader.PATTERNS` (and
 * `ITFWriter.PATTERNS`), whose two halves differ only in the width they give W.
 */
private const val PATTERNS: String =
    "NNWWN" + // 0
        "WNNNW" + // 1
        "NWNNW" + // 2
        "WWNNN" + // 3
        "NNWNW" + // 4
        "WNWNN" + // 5
        "NWWNN" + // 6
        "NNNWW" + // 7
        "WNNWN" + // 8
        "NWNWN" // 9

/** `true` if element [element] (0..4) of digit [digit] (0..9) is wide. */
internal fun itfIsWide(digit: Int, element: Int): Boolean = PATTERNS[digit * 5 + element] == 'W'
