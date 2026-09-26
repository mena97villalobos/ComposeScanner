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
 * core/src/main/java/com/google/zxing/oned/Code39Reader.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: only ALPHABET_STRING, CHARACTER_ENCODINGS and ASTERISK_ENCODING, behind read-only accessors.
 */
package com.mena97villalobos.scanner.encoding.linear

/** The 43 Code 39 data characters in value order; a character's index is its mod-43 check value. */
internal const val CODE39_ALPHABET: String = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. \$/+%"

/**
 * The encodings of [CODE39_ALPHABET], as patterns of wide and narrow bars. The 9 least-significant
 * bits of each int correspond to the pattern of wide and narrow, with 1s representing "wide" and 0s
 * representing narrow (most significant bit = first bar). Never mutated.
 */
private val CHARACTER_ENCODINGS: IntArray = intArrayOf(
    0x034, 0x121, 0x061, 0x160, 0x031, 0x130, 0x070, 0x025, 0x124, 0x064, // 0-9
    0x109, 0x049, 0x148, 0x019, 0x118, 0x058, 0x00D, 0x10C, 0x04C, 0x01C, // A-J
    0x103, 0x043, 0x142, 0x013, 0x112, 0x052, 0x007, 0x106, 0x046, 0x016, // K-T
    0x181, 0x0C1, 0x1C0, 0x091, 0x190, 0x0D0, 0x085, 0x184, 0x0C4, 0x0A8, // U-$
    0x0A2, 0x08A, 0x02A, // /-%
)

/** The wide/narrow pattern of the `*` start/stop character. */
internal const val CODE39_ASTERISK_ENCODING: Int = 0x094

/** The 9-bit wide/narrow pattern of the character at [index] of [CODE39_ALPHABET]. */
internal fun code39Encoding(index: Int): Int = CHARACTER_ENCODINGS[index]
