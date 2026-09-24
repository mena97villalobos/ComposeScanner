/*
 * Copyright 2009 ZXing authors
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
 * core/src/main/java/com/google/zxing/oned/EAN13Writer.java, oned/EAN8Writer.java,
 * oned/UPCEWriter.java, oned/UPCEANWriter.java (Copyright 2009 ZXing authors) and
 * oned/UPCAWriter.java (Copyright 2010 ZXing authors) at tag zxing-3.5.4 (f651b0a0). Changes:
 * typed EncodeFailure errors instead of IllegalArgumentException (ASCII digits only, checked
 * first), results are BarcodeMatrix values carrying the check-digit-completed contents, and the
 * UPC/EAN margin of 9 is replaced by the per-format quiet zones of SymbolDefaults.
 */
package com.mena97villalobos.scanner.encoding.upcean

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.encoding.codePointAt

/*
 * Validation order, shared by the four formats (the first failure wins):
 * 1. every character must be an ASCII digit '0'..'9' → InvalidCharacter(index, full code point).
 *    Char.isDigit() is never used: it accepts other scripts' digits such as '٣' (U+0663);
 * 2. the length must be the data length or one more → InvalidLength(length);
 * 3. UPC-E only: the number system (first digit) must be 0 or 1 → InvalidCharacter(0, digit);
 * 4. a supplied check digit must be right → InvalidCheckDigit(expected, actual).
 */

/** Modules in an EAN-13 (and UPC-A) symbol: start guard, 6 left digits, centre guard, 6 right digits, end guard. */
internal const val EAN13_CODE_WIDTH: Int = 3 + (7 * 6) + 5 + (7 * 6) + 3

/** Modules in an EAN-8 symbol: start guard, 4 left digits, centre guard, 4 right digits, end guard. */
internal const val EAN8_CODE_WIDTH: Int = 3 + (7 * 4) + 5 + (7 * 4) + 3

/** Modules in a UPC-E symbol: start guard, 6 digits, end guard (there is no second half). */
internal const val UPCE_CODE_WIDTH: Int = 3 + (7 * 6) + 6

/**
 * Encodes [contents] (12 ASCII digits, or 13 with a check digit that is validated) as a 95-module
 * EAN-13 symbol whose `encodedContents` has the check digit appended. Throws [EncodeFailure] with
 * `InvalidCharacter`, `InvalidLength` or `InvalidCheckDigit`, always for `EAN_13`.
 */
internal fun encodeEan13(contents: String): BarcodeMatrix {
    val format = BarcodeFormat.EAN_13
    val digits = withGtinCheckDigit(contents, format, dataLength = 12)
    return barcodeMatrixOf(format, EAN13_CODE_WIDTH, 1, ean13Modules(digits), digits)
}

/**
 * Encodes 7 digits (or 8 with a validated check digit) as a 67-module EAN-8 symbol whose
 * `encodedContents` is the 8 digits; errors as for [encodeEan13], for `EAN_8`.
 */
internal fun encodeEan8(contents: String): BarcodeMatrix {
    val format = BarcodeFormat.EAN_8
    val digits = withGtinCheckDigit(contents, format, dataLength = 7)
    return barcodeMatrixOf(format, EAN8_CODE_WIDTH, 1, ean8Modules(digits), digits)
}

/**
 * Encodes 11 digits (or 12 with a validated check digit) as a UPC-A symbol: the EAN-13 bars of
 * `"0" + contents`, but with format `UPC_A`, a 12-digit `encodedContents` (no leading 0) and 9/9
 * quiet zones. Errors are those of [encodeEan13] for `UPC_A`, with indices and lengths relative to
 * [contents].
 */
internal fun encodeUpcA(contents: String): BarcodeMatrix {
    val format = BarcodeFormat.UPC_A
    // The check digit of the 11 digits equals the EAN-13 one of "0" + the 11 digits (a leading 0
    // adds nothing to the weighted sum), which is what ZXing's UPCAWriter computes.
    val digits = withGtinCheckDigit(contents, format, dataLength = 11)
    // Transform a UPC-A code into the equivalent EAN-13 code and write it that way
    return barcodeMatrixOf(format, EAN13_CODE_WIDTH, 1, ean13Modules("0$digits"), digits)
}

/**
 * Encodes a number system (0 or 1) plus 6 digits, optionally followed by a validated check digit,
 * as a 51-module UPC-E symbol whose `encodedContents` is the 8 digits. The check digit is the one
 * of the UPC-A expansion ([convertUpcEToUpcA]); it is not drawn as a character but selects, with
 * the number system, the parities of the six digits. A number system other than 0 or 1 gives
 * `InvalidCharacter(0, …)`; the other errors are as for [encodeEan13], for `UPC_E`.
 */
internal fun encodeUpcE(contents: String): BarcodeMatrix {
    val format = BarcodeFormat.UPC_E
    requireAsciiDigits(contents, format)
    requireLength(contents, format, dataLength = 7)
    val numberSystem = contents[0]
    if (numberSystem != '0' && numberSystem != '1') {
        throw EncodeFailure(BarcodeEncodingError.InvalidCharacter(format, 0, numberSystem.code))
    }
    val check = gtinCheckDigit(convertUpcEToUpcA(contents), length = 11)
    val digits = appendOrValidateCheckDigit(contents, format, dataLength = 7, checkDigit = check)
    return barcodeMatrixOf(format, UPCE_CODE_WIDTH, 1, upcEModules(digits), digits)
}

/**
 * Validates [contents] as [dataLength] ASCII digits, or [dataLength] + 1 whose last digit is the
 * GS1 check digit, and returns the digits including the check digit.
 */
private fun withGtinCheckDigit(contents: String, format: BarcodeFormat, dataLength: Int): String {
    requireAsciiDigits(contents, format)
    requireLength(contents, format, dataLength)
    return appendOrValidateCheckDigit(contents, format, dataLength, gtinCheckDigit(contents, dataLength))
}

/** Throws `InvalidCharacter` with the full code point of the first char of [contents] that is not `'0'..'9'`. */
private fun requireAsciiDigits(contents: String, format: BarcodeFormat) {
    for (i in contents.indices) {
        if (contents[i] !in '0'..'9') {
            throw EncodeFailure(BarcodeEncodingError.InvalidCharacter(format, i, codePointAt(contents, i)))
        }
    }
}

/**
 * Throws `InvalidLength` unless [contents] has [dataLength] characters or one more (the check digit).
 * These formats are fixed-length, so every wrong length, including more than 80 digits, is
 * `InvalidLength` (spec C.1); the 80-character `ContentTooLong` cap of spec B.2 does not apply here.
 */
private fun requireLength(contents: String, format: BarcodeFormat, dataLength: Int) {
    val length = contents.length
    if (length != dataLength && length != dataLength + 1) {
        throw EncodeFailure(BarcodeEncodingError.InvalidLength(format, length))
    }
}

/**
 * Returns [contents] with [checkDigit] appended when it has [dataLength] digits; otherwise returns
 * it unchanged after checking that its last digit is [checkDigit] (`InvalidCheckDigit` if not).
 */
private fun appendOrValidateCheckDigit(contents: String, format: BarcodeFormat, dataLength: Int, checkDigit: Int): String {
    val expected = '0' + checkDigit
    if (contents.length == dataLength) return contents + expected
    val actual = contents[dataLength]
    if (actual != expected) {
        throw EncodeFailure(BarcodeEncodingError.InvalidCheckDigit(format, expected, actual))
    }
    return contents
}

/** The 95 modules of the EAN-13 symbol for 13 validated [digits] (`EAN13Writer.encode`). */
private fun ean13Modules(digits: String): BooleanArray {
    val firstDigit = digits[0] - '0'
    val parities = ean13FirstDigitParities(firstDigit)
    val result = BooleanArray(EAN13_CODE_WIDTH)
    var pos = 0

    pos += appendStartEndGuard(result, pos)

    // See UpcEanTables (EAN13Reader) for a description of how the first digit & left bars are encoded
    for (i in 1..6) {
        val even = (parities shr (6 - i) and 1) == 1
        pos += appendLeftDigit(result, pos, digits[i] - '0', even)
    }

    pos += appendMiddleGuard(result, pos)

    for (i in 7..12) {
        pos += appendRightDigit(result, pos, digits[i] - '0')
    }
    appendStartEndGuard(result, pos)

    return result
}

/** The 67 modules of the EAN-8 symbol for 8 validated [digits] (`EAN8Writer.encode`). */
private fun ean8Modules(digits: String): BooleanArray {
    val result = BooleanArray(EAN8_CODE_WIDTH)
    var pos = 0

    pos += appendStartEndGuard(result, pos)

    for (i in 0..3) {
        pos += appendLeftDigit(result, pos, digits[i] - '0', even = false)
    }

    pos += appendMiddleGuard(result, pos)

    for (i in 4..7) {
        pos += appendRightDigit(result, pos, digits[i] - '0')
    }
    appendStartEndGuard(result, pos)

    return result
}

/**
 * The 51 modules of the UPC-E symbol for 8 validated [digits] whose number system is 0 or 1
 * (`UPCEWriter.encode`).
 */
private fun upcEModules(digits: String): BooleanArray {
    val firstDigit = digits[0] - '0'
    val checkDigit = digits[7] - '0'
    val parities = upcEParities(firstDigit, checkDigit)
    val result = BooleanArray(UPCE_CODE_WIDTH)

    var pos = appendStartEndGuard(result, 0)

    for (i in 1..6) {
        val even = (parities shr (6 - i) and 1) == 1
        pos += appendLeftDigit(result, pos, digits[i] - '0', even)
    }

    appendUpcEEndGuard(result, pos)

    return result
}
