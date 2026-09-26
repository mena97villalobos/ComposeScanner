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
 * core/src/main/java/com/google/zxing/qrcode/decoder/ErrorCorrectionLevel.java at tag zxing-3.5.4
 * (f651b0a0). Changes: the public QrErrorCorrection enum stands in for ErrorCorrectionLevel; only
 * getBits is ported (forBits is decoder-only).
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.QrErrorCorrection

/**
 * The two error-correction bits of the format information (ISO/IEC 18004:2015 Table 12):
 * L = 01, M = 00, Q = 11, H = 10. They are not in the L < M < Q < H order of the levels.
 */
internal val QrErrorCorrection.formatBits: Int
    get() = when (this) {
        QrErrorCorrection.L -> 0x01
        QrErrorCorrection.M -> 0x00
        QrErrorCorrection.Q -> 0x03
        QrErrorCorrection.H -> 0x02
    }
