/*
 * Copyright 2007 ZXing authors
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
 * core/src/main/java/com/google/zxing/qrcode/decoder/Mode.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: only the modes the encoder writes (no Kanji, Hanzi, FNC1, Structured Append or
 * terminator, and no forBits); the count widths are three Ints instead of an array.
 */
package com.mena97villalobos.scanner.encoding.qrcode

/**
 * The QR code data modes the encoder writes (ISO/IEC 18004:2015 §7.4.1, Table 2), with their
 * 4-bit mode indicators and the widths of their character count indicators (Table 3).
 *
 * @property bits the 4-bit mode indicator.
 */
internal enum class QrMode(
    private val countBitsVersions1To9: Int,
    private val countBitsVersions10To26: Int,
    private val countBitsVersions27To40: Int,
    val bits: Int,
) {
    /** Three digits per 10 bits. */
    NUMERIC(10, 12, 14, 0x01),

    /** Two characters of the 45-character set per 11 bits. */
    ALPHANUMERIC(9, 11, 13, 0x02),

    /** One byte per 8 bits. */
    BYTE(8, 16, 16, 0x04),

    /** Extended Channel Interpretation header; character counts do not apply. */
    ECI(0, 0, 0, 0x07),
    ;

    /**
     * The number of bits used in a [version] symbol to encode the count of characters that
     * follow in this mode.
     */
    fun getCharacterCountBits(version: QrVersion): Int {
        val number = version.versionNumber
        return when {
            number <= 9 -> countBitsVersions1To9
            number <= 26 -> countBitsVersions10To26
            else -> countBitsVersions27To40
        }
    }
}
