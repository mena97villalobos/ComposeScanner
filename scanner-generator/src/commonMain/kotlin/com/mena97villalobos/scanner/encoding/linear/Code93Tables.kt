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
 * core/src/main/java/com/google/zxing/oned/Code93Reader.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: only ALPHABET_STRING, CHARACTER_ENCODINGS and ASTERISK_ENCODING, behind read-only accessors.
 */
package com.mena97villalobos.scanner.encoding.linear

/**
 * The 48 Code 93 symbol characters in value order; a character's index is its check value. Note
 * that 'abcd' are dummy characters in place of the four shift symbols ($), (%), (/) and (+), and
 * `*` is the start/stop character.
 */
internal const val CODE93_ALPHABET: String = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. \$/+%abcd*"

/**
 * The encodings of [CODE93_ALPHABET], as 9-module patterns: each of the 9 least-significant bits is
 * one module, 1 = bar, most significant bit first. Never mutated.
 */
private val CHARACTER_ENCODINGS: IntArray = intArrayOf(
    0x114, 0x148, 0x144, 0x142, 0x128, 0x124, 0x122, 0x150, 0x112, 0x10A, // 0-9
    0x1A8, 0x1A4, 0x1A2, 0x194, 0x192, 0x18A, 0x168, 0x164, 0x162, 0x134, // A-J
    0x11A, 0x158, 0x14C, 0x146, 0x12C, 0x116, 0x1B4, 0x1B2, 0x1AC, 0x1A6, // K-T
    0x196, 0x19A, 0x16C, 0x166, 0x136, 0x13A, // U-Z
    0x12E, 0x1D4, 0x1D2, 0x1CA, 0x16E, 0x176, 0x1AE, // - - %
    0x126, 0x1DA, 0x1D6, 0x132, 0x15E, // Control chars? $-*
)

/** The 9-module pattern of the `*` start/stop character (`CHARACTER_ENCODINGS[47]`). */
internal const val CODE93_ASTERISK_ENCODING: Int = 0x15E

/** The 9-module pattern of the character at [index] of [CODE93_ALPHABET]. */
internal fun code93Encoding(index: Int): Int = CHARACTER_ENCODINGS[index]
