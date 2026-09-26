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
 * core/src/main/java/com/google/zxing/oned/UPCEANReader.java (getStandardUPCEANChecksum) and
 * oned/UPCEReader.java (convertUPCEtoUPCA) at tag zxing-3.5.4 (f651b0a0). Changes: the digits are
 * validated by the caller instead of throwing FormatException, the checksum covers a given prefix
 * length, and it is reduced as (10 - sum mod 10) mod 10, which equals ZXing's (1000 - sum) mod 10
 * for every input ZXing accepts.
 */
package com.mena97villalobos.scanner.encoding.upcean

/**
 * The GS1 mod-10 check digit (UPC/EAN "standard" checksum) of the first [length] characters of [s]:
 * from the right, the digits are weighted 3, 1, 3, 1, …, and the check digit brings the weighted
 * sum up to a multiple of 10.
 *
 * ```
 * gtinCheckDigit("590123412345")  // 7, so the EAN-13 is 5901234123457
 * ```
 *
 * Every one of those characters must be an ASCII digit; the encoders validate before calling.
 */
internal fun gtinCheckDigit(s: CharSequence, length: Int = s.length): Int {
    var sum = 0
    var i = length - 1
    while (i >= 0) {
        sum += s[i] - '0'
        i -= 2
    }
    sum *= 3
    i = length - 2
    while (i >= 0) {
        sum += s[i] - '0'
        i -= 2
    }
    return (10 - sum % 10) % 10
}

/**
 * Expands the UPC-E digits [upce] (number system and six digits d1…d6, optionally followed by the
 * check digit, which is copied) to the equivalent UPC-A digits. d6 selects where the suppressed
 * zeros go:
 * - d6 in 0–2: `NS d1 d2 d6 0000 d3 d4 d5`
 * - d6 = 3: `NS d1 d2 d3 00000 d4 d5`
 * - d6 = 4: `NS d1 d2 d3 d4 00000 d5`
 * - d6 in 5–9: `NS d1 d2 d3 d4 d5 0000 d6`
 *
 * ```
 * convertUpcEToUpcA("0123456")   // "01234500006"
 * convertUpcEToUpcA("01234565")  // "012345000065"
 * ```
 *
 * [upce] must hold at least 7 ASCII digits; the encoder validates before calling.
 */
internal fun convertUpcEToUpcA(upce: String): String {
    // upceChars[k] is d(k+1): the six digits after the number system.
    val upceChars = upce.substring(1, 7)
    val result = StringBuilder(12)
    result.append(upce[0])
    val lastChar = upceChars[5]
    when (lastChar) {
        '0', '1', '2' -> {
            result.appendRange(upceChars, 0, 2)
            result.append(lastChar)
            result.append("0000")
            result.appendRange(upceChars, 2, 5)
        }
        '3' -> {
            result.appendRange(upceChars, 0, 3)
            result.append("00000")
            result.appendRange(upceChars, 3, 5)
        }
        '4' -> {
            result.appendRange(upceChars, 0, 4)
            result.append("00000")
            result.append(upceChars[4])
        }
        else -> {
            result.appendRange(upceChars, 0, 5)
            result.append("0000")
            result.append(lastChar)
        }
    }
    // Only append check digit in conversion if supplied
    if (upce.length >= 8) {
        result.append(upce[7])
    }
    return result.toString()
}
