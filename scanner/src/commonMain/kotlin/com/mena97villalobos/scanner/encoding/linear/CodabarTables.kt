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
 * core/src/main/java/com/google/zxing/oned/CodaBarReader.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: only ALPHABET_STRING and CHARACTER_ENCODINGS, behind read-only accessors.
 */
package com.mena97villalobos.scanner.encoding.linear

/** The 20 Codabar characters: 16 data characters, then the start/stop characters `A`..`D`. */
internal const val CODABAR_ALPHABET: String = "0123456789-\$:/.+ABCD"

/**
 * The encodings of [CODABAR_ALPHABET], as patterns of wide and narrow bars. The 7 least-significant
 * bits of each int correspond to the pattern of wide and narrow, with 1s representing "wide" and 0s
 * representing narrow (most significant bit = first bar). Never mutated.
 */
private val CHARACTER_ENCODINGS: IntArray = intArrayOf(
    0x003, 0x006, 0x009, 0x060, 0x012, 0x042, 0x021, 0x024, 0x030, 0x048, // 0-9
    0x00c, 0x018, 0x045, 0x051, 0x054, 0x015, 0x01A, 0x029, 0x00B, 0x00E, // -$:/.+ABCD
)

/** The 7-bit wide/narrow pattern of the character at [index] of [CODABAR_ALPHABET]. */
internal fun codabarEncoding(index: Int): Int = CHARACTER_ENCODINGS[index]
