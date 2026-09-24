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
 * core/src/main/java/com/google/zxing/qrcode/encoder/BlockPair.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: codewords are IntArrays (0..255) instead of byte arrays.
 */
package com.mena97villalobos.scanner.encoding.qrcode

/**
 * One Reed-Solomon block of a QR code: its data codewords and their error-correction codewords,
 * each 0..255.
 *
 * @property dataBytes the data codewords.
 * @property errorCorrectionBytes the error-correction codewords.
 */
internal class QrBlockPair(val dataBytes: IntArray, val errorCorrectionBytes: IntArray)
