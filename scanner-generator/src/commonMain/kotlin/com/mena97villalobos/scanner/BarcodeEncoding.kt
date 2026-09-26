package com.mena97villalobos.scanner

import com.mena97villalobos.scanner.encoding.encodeBytes
import com.mena97villalobos.scanner.encoding.encodeText

/**
 * Encodes [contents] as a [format] symbol with [BarcodeOptions.Default].
 *
 * The function is pure, deterministic and thread-safe, and it **never throws**: every problem is
 * reported as a [BarcodeEncodingResult.Failure] carrying a typed [BarcodeEncodingError]. The same
 * input produces the same symbol, module for module, on Android and iOS.
 *
 * ```kotlin
 * when (val r = encodeBarcode("5901234123458", BarcodeFormat.EAN_13)) {
 *     is BarcodeEncodingResult.Failure -> r.error   // InvalidCheckDigit(format=EAN_13, expected=7, actual=8)
 *     is BarcodeEncodingResult.Success -> r.matrix.encodedContents
 * }
 * ```
 *
 * From Swift this is `BarcodeEncodingKt.encodeBarcode(contents:format:)`:
 * ```swift
 * let r = BarcodeEncodingKt.encodeBarcode(contents: "hello", format: .qrCode)
 * if let ok = r as? BarcodeEncodingResultSuccess { let dark = ok.matrix.get(x: 0, y: 0) }
 * do { let m = try r.getOrThrow() } catch { /* BarcodeEncodingException */ }
 * ```
 *
 * @param contents the text to encode. Empty contents are rejected for every format. The 2-D
 *   formats accept any well-formed UTF-16 text; the linear formats accept only their own alphabets.
 * @param format the symbology to generate. [BarcodeFormat.UNKNOWN] is rejected.
 * @return the encoded symbol, or the reason no symbol could be produced.
 */
fun encodeBarcode(contents: String, format: BarcodeFormat): BarcodeEncodingResult =
    encodeText(contents, format, BarcodeOptions.Default)

/**
 * Encodes [contents] as a [format] symbol with explicit [options].
 *
 * Only [BarcodeOptions.characterSet], [BarcodeOptions.emitEci] and the sub-options that belong to
 * [format] (for example [BarcodeOptions.qrCode] for [BarcodeFormat.QR_CODE]) are read and
 * validated. An out-of-range value in another format's options never affects this call. An
 * invalid option for [format] is reported as [BarcodeEncodingError.InvalidOption]; this function
 * never throws.
 *
 * ```kotlin
 * val matrix = encodeBarcode(
 *     payload,
 *     BarcodeFormat.PDF_417,
 *     BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 5, dataColumns = 6)),
 * ).getOrNull()
 * ```
 *
 * @param contents the text to encode. See [encodeBarcode].
 * @param format the symbology to generate. [BarcodeFormat.UNKNOWN] is rejected.
 * @param options character-set and per-format settings.
 * @return the encoded symbol, or the reason no symbol could be produced.
 */
fun encodeBarcode(contents: String, format: BarcodeFormat, options: BarcodeOptions): BarcodeEncodingResult =
    encodeText(contents, format, options)

/**
 * Encodes raw [bytes] as a [format] symbol with [BarcodeOptions.Default], with no transcoding and
 * no ECI designator.
 *
 * Only the 2-D formats ([BarcodeFormat.all2D]) accept binary content; a linear [format] returns
 * [BarcodeEncodingError.BinaryContentNotSupported]. The array is copied, so later changes to it do
 * not affect the result. [BarcodeMatrix.encodedContents] is `null` for binary input.
 *
 * @param bytes the bytes to encode. An empty array is rejected.
 * @param format a 2-D symbology.
 * @return the encoded symbol, or the reason no symbol could be produced.
 */
fun encodeBarcode(bytes: ByteArray, format: BarcodeFormat): BarcodeEncodingResult =
    encodeBytes(bytes, format, BarcodeOptions.Default)

/**
 * Encodes raw [bytes] as a [format] symbol with explicit [options], with no transcoding and no
 * ECI designator.
 *
 * [BarcodeOptions.characterSet] and [BarcodeOptions.emitEci] do not apply to binary input; only
 * the sub-options that belong to [format] are read and validated. See [encodeBarcode].
 *
 * @param bytes the bytes to encode. An empty array is rejected. The array is copied.
 * @param format a 2-D symbology.
 * @param options per-format settings.
 * @return the encoded symbol, or the reason no symbol could be produced.
 */
fun encodeBarcode(bytes: ByteArray, format: BarcodeFormat, options: BarcodeOptions): BarcodeEncodingResult =
    encodeBytes(bytes, format, options)

/**
 * Outcome of [encodeBarcode]: either a [Success] holding the [BarcodeMatrix] or a [Failure]
 * holding the [BarcodeEncodingError].
 *
 * ```kotlin
 * val matrix: BarcodeMatrix? = encodeBarcode("hello", BarcodeFormat.QR_CODE).getOrNull()
 * ```
 */
sealed interface BarcodeEncodingResult {

    /**
     * Returns the matrix on success, or `null` on failure.
     *
     * @return the encoded symbol, or `null`.
     */
    fun getOrNull(): BarcodeMatrix? = (this as? Success)?.matrix

    /**
     * Returns the matrix, or throws a [BarcodeEncodingException] carrying the typed error. Swift
     * sees this as a `throws` method: `let m = try result.getOrThrow()`.
     *
     * @return the encoded symbol.
     * @throws BarcodeEncodingException if this result is a [Failure].
     */
    @Throws(BarcodeEncodingException::class)
    fun getOrThrow(): BarcodeMatrix = when (this) {
        is Success -> matrix
        is Failure -> throw BarcodeEncodingException(error)
    }

    /**
     * The symbol was encoded.
     *
     * @property matrix the encoded symbol.
     */
    @ConsistentCopyVisibility
    data class Success internal constructor(val matrix: BarcodeMatrix) : BarcodeEncodingResult

    /**
     * No symbol was produced.
     *
     * @property error why no symbol was produced.
     */
    @ConsistentCopyVisibility
    data class Failure internal constructor(val error: BarcodeEncodingError) : BarcodeEncodingResult
}

/**
 * Thrown only by [BarcodeEncodingResult.getOrThrow]. [encodeBarcode] itself never throws.
 *
 * Its message is [BarcodeEncodingError.message], which never contains the encoded contents.
 *
 * @property error the typed reason no symbol was produced.
 */
class BarcodeEncodingException internal constructor(val error: BarcodeEncodingError) :
    IllegalArgumentException(error.message)
