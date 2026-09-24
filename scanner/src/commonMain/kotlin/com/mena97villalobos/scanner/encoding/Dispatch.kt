// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.encoding.aztec.encodeAztec
import com.mena97villalobos.scanner.encoding.datamatrix.encodeDataMatrix
import com.mena97villalobos.scanner.encoding.linear.encodeCodabar
import com.mena97villalobos.scanner.encoding.linear.encodeCode128
import com.mena97villalobos.scanner.encoding.linear.encodeCode39
import com.mena97villalobos.scanner.encoding.linear.encodeCode93
import com.mena97villalobos.scanner.encoding.linear.encodeItf
import com.mena97villalobos.scanner.encoding.pdf417.encodePdf417
import com.mena97villalobos.scanner.encoding.qrcode.encodeQrCode
import com.mena97villalobos.scanner.encoding.upcean.encodeEan13
import com.mena97villalobos.scanner.encoding.upcean.encodeEan8
import com.mena97villalobos.scanner.encoding.upcean.encodeUpcA
import com.mena97villalobos.scanner.encoding.upcean.encodeUpcE

/**
 * Fast-fail cap on text input: 7,089 is the most characters any symbol can hold (QR version 40-L,
 * numeric), so anything longer is rejected before an encoder runs.
 */
internal const val MAX_TEXT_LENGTH: Int = 7089

/** Fast-fail cap on binary input: 2,953 bytes is QR version 40-L in byte mode, the largest symbol. */
internal const val MAX_BYTES_LENGTH: Int = 2953

/**
 * Implements the text overloads of `encodeBarcode`. The pre-checks run in the order of spec C.5 and
 * the first failure wins:
 * 1. [BarcodeFormat.UNKNOWN] → `UnsupportedFormat` (even for empty contents);
 * 2. (bytes only);
 * 3. empty contents → `EmptyContents`;
 * 4. [validateOptions] → `InvalidOption`;
 * 5. more than [MAX_TEXT_LENGTH] chars → `ContentTooLong`;
 * 6. an unpaired surrogate → `InvalidCharacter(index, codeUnit)`;
 * 7. the format encoder, inside [guardEncoding].
 *
 * The 2-D encoders see only a [SymbolInput] and return `encodedContents = null`; the text is filled
 * in here.
 */
internal fun encodeText(contents: String, format: BarcodeFormat, options: BarcodeOptions): BarcodeEncodingResult {
    return guardEncoding(format) {
        when {
            format == BarcodeFormat.UNKNOWN ->
                return failure(BarcodeEncodingError.UnsupportedFormat(format))
            contents.isEmpty() ->
                return failure(BarcodeEncodingError.EmptyContents(format))
        }
        validateOptions(format, options)?.let { return failure(it) }
        if (contents.length > MAX_TEXT_LENGTH) return failure(BarcodeEncodingError.ContentTooLong(format))
        findUnpairedSurrogate(contents)?.let { index ->
            return failure(BarcodeEncodingError.InvalidCharacter(format, index, contents[index].code))
        }
        when (format) {
            BarcodeFormat.QR_CODE ->
                encodeQrCode(textToSymbolInput(contents, format, options), options.qrCode)
                    .withEncodedContents(contents)
            BarcodeFormat.DATA_MATRIX ->
                encodeDataMatrix(textToSymbolInput(contents, format, options), options.dataMatrix)
                    .withEncodedContents(contents)
            BarcodeFormat.AZTEC ->
                encodeAztec(textToSymbolInput(contents, format, options), options.aztec)
                    .withEncodedContents(contents)
            BarcodeFormat.PDF_417 ->
                encodePdf417(textToSymbolInput(contents, format, options), options.pdf417)
                    .withEncodedContents(contents)
            BarcodeFormat.EAN_13 -> encodeEan13(contents)
            BarcodeFormat.EAN_8 -> encodeEan8(contents)
            BarcodeFormat.UPC_A -> encodeUpcA(contents)
            BarcodeFormat.UPC_E -> encodeUpcE(contents)
            BarcodeFormat.CODE_128 -> encodeCode128(contents, options.code128)
            BarcodeFormat.CODE_39 -> encodeCode39(contents, options.code39)
            BarcodeFormat.CODE_93 -> encodeCode93(contents)
            BarcodeFormat.CODABAR -> encodeCodabar(contents)
            BarcodeFormat.ITF -> encodeItf(contents)
            BarcodeFormat.UNKNOWN -> throw EncodeFailure(BarcodeEncodingError.UnsupportedFormat(format))
        }
    }
}

/**
 * Implements the `ByteArray` overloads of `encodeBarcode`, with the pre-checks of spec C.5 in
 * order (see [encodeText]); a linear [format] gives `BinaryContentNotSupported`. The bytes are
 * copied once the size checks pass, then encoded as given, with no ECI. `encodedContents` is
 * `null`.
 */
internal fun encodeBytes(bytes: ByteArray, format: BarcodeFormat, options: BarcodeOptions): BarcodeEncodingResult {
    return guardEncoding(format) {
        when {
            format == BarcodeFormat.UNKNOWN ->
                return failure(BarcodeEncodingError.UnsupportedFormat(format))
            format.isLinearFormat ->
                return failure(BarcodeEncodingError.BinaryContentNotSupported(format))
            bytes.isEmpty() ->
                return failure(BarcodeEncodingError.EmptyContents(format))
        }
        validateOptions(format, options)?.let { return failure(it) }
        if (bytes.size > MAX_BYTES_LENGTH) return failure(BarcodeEncodingError.ContentTooLong(format))
        val input = bytesToSymbolInput(bytes)
        when (format) {
            BarcodeFormat.QR_CODE -> encodeQrCode(input, options.qrCode)
            BarcodeFormat.DATA_MATRIX -> encodeDataMatrix(input, options.dataMatrix)
            BarcodeFormat.AZTEC -> encodeAztec(input, options.aztec)
            BarcodeFormat.PDF_417 -> encodePdf417(input, options.pdf417)
            else -> throw EncodeFailure(BarcodeEncodingError.BinaryContentNotSupported(format))
        }.withEncodedContents(null)
    }
}

/**
 * Runs a format encoder so that nothing escapes to the host app: the matrix becomes `Success`, an
 * [EncodeFailure] becomes `Failure(its error)`, and any other [Exception] becomes
 * `Failure(Unexpected(format, e))`, whose message names only the exception class. [Error]s (out of
 * memory, stack overflow) are not caught.
 */
internal inline fun guardEncoding(format: BarcodeFormat, block: () -> BarcodeMatrix): BarcodeEncodingResult =
    try {
        BarcodeEncodingResult.Success(block())
    } catch (e: EncodeFailure) {
        BarcodeEncodingResult.Failure(e.error)
    } catch (e: Exception) {
        BarcodeEncodingResult.Failure(BarcodeEncodingError.Unexpected(format, e))
    }

/** Wraps [error] as a result, for the pre-checks that return before an encoder runs. */
private fun failure(error: BarcodeEncodingError): BarcodeEncodingResult = BarcodeEncodingResult.Failure(error)
