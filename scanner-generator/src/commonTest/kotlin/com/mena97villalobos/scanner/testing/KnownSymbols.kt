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
 * core/src/test/java/com/google/zxing/qrcode/encoder/EncoderTestCase.java (testEncode, Copyright
 * 2008 ZXing authors) and core/src/test/java/com/google/zxing/oned/EAN13WriterTestCase.java
 * (testEncode, Copyright 2009 ZXing authors) at tag zxing-3.5.4 (f651b0a0). Changes: only the
 * expected symbols are kept, as hand-built matrices for the oracle self-tests.
 */
package com.mena97villalobos.scanner.testing

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix

/**
 * Symbols whose modules are known independently of this library's encoders: they are copied from
 * ZXing's own encoder tests. The decoding oracles (ZXing on the JVM, Apple Vision on iOS) decode
 * them in their self-tests, so the oracles are proven to work before any encoder exists.
 */
object KnownSymbols {

    /** What [qrAbcdefH] carries. */
    const val QR_ABCDEF_TEXT: String = "ABCDEF"

    /**
     * ZXing `EncoderTestCase.testEncode`: "ABCDEF" as a QR code at error-correction level H,
     * alphanumeric mode, version 1 (21×21), mask 0.
     */
    val qrAbcdefH: BarcodeMatrix = parseZxingQrMatrix(
        "" +
            " 1 1 1 1 1 1 1 0 1 1 1 1 0 0 1 1 1 1 1 1 1\n" +
            " 1 0 0 0 0 0 1 0 0 1 1 1 0 0 1 0 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 0 1 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 1 1 1 0 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 1 1 0 0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 1 0 0 0 0 1 0 0 0 0 0 1\n" +
            " 1 1 1 1 1 1 1 0 1 0 1 0 1 0 1 1 1 1 1 1 1\n" +
            " 0 0 0 0 0 0 0 0 0 0 1 0 1 0 0 0 0 0 0 0 0\n" +
            " 0 0 1 0 1 1 1 0 1 1 0 0 1 1 0 0 0 1 0 0 1\n" +
            " 1 0 1 1 1 0 0 1 0 0 0 1 0 1 0 0 0 0 0 0 0\n" +
            " 0 0 1 1 0 0 1 0 1 0 0 0 1 0 1 0 1 0 1 1 0\n" +
            " 1 1 0 1 0 1 0 1 1 1 0 1 0 1 0 0 0 0 0 1 0\n" +
            " 0 0 1 1 0 1 1 1 1 0 0 0 1 0 1 0 1 1 1 1 0\n" +
            " 0 0 0 0 0 0 0 0 1 0 0 1 1 1 0 1 0 1 0 0 0\n" +
            " 1 1 1 1 1 1 1 0 0 0 1 0 1 0 1 1 0 0 0 0 1\n" +
            " 1 0 0 0 0 0 1 0 1 1 1 1 0 1 0 1 1 1 1 0 1\n" +
            " 1 0 1 1 1 0 1 0 1 0 1 1 0 1 0 1 0 0 0 0 1\n" +
            " 1 0 1 1 1 0 1 0 0 1 1 0 1 1 1 1 0 1 0 1 0\n" +
            " 1 0 1 1 1 0 1 0 1 0 0 0 1 0 1 0 1 1 1 0 1\n" +
            " 1 0 0 0 0 0 1 0 0 1 1 0 1 1 0 1 0 0 0 1 1\n" +
            " 1 1 1 1 1 1 1 0 0 0 0 0 0 0 0 0 1 0 1 0 1\n" +
            "",
        encodedContents = QR_ABCDEF_TEXT,
    )

    /** What [ean13] carries. */
    const val EAN_13_TEXT: String = "5901234123457"

    /**
     * ZXing `EAN13WriterTestCase.testEncode`: "5901234123457" as EAN-13 (95 modules); ZXing's
     * quiet-zone margins are trimmed.
     */
    val ean13: BarcodeMatrix = parseZxingOneD(
        "00001010001011010011101100110010011011110100111010101011001101101100100001010111001001110100010010100000",
        BarcodeFormat.EAN_13,
        encodedContents = EAN_13_TEXT,
    )

    /** Every known symbol with the text a reader must return for it. */
    val all: List<Pair<BarcodeMatrix, String>> = listOf(
        qrAbcdefH to QR_ABCDEF_TEXT,
        ean13 to EAN_13_TEXT,
    )
}
