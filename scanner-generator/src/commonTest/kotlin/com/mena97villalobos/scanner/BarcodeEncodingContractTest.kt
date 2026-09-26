package com.mena97villalobos.scanner

import com.mena97villalobos.scanner.encoding.MAX_BYTES_LENGTH
import com.mena97villalobos.scanner.encoding.MAX_TEXT_LENGTH
import com.mena97villalobos.scanner.encoding.guardEncoding
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertMessageHasNoPayload
import com.mena97villalobos.scanner.testing.assertSuccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The encodeBarcode contract of spec C.1, C.5 and F.2: the pre-checks, their order, and the
 * never-throw guarantee. Everything here holds whether or not a format's encoder has landed.
 */
class BarcodeEncodingContractTest {

    private val allFormats = BarcodeFormat.allFormats
    private val lowSurrogate = "\uDC00"

    @Test
    fun unknownIsUnsupportedEvenWhenEmpty() {
        for (contents in listOf("", "hello")) {
            val error = encodeBarcode(contents, BarcodeFormat.UNKNOWN).assertFailure<BarcodeEncodingError.UnsupportedFormat>()
            assertEquals(BarcodeFormat.UNKNOWN, error.format)
        }
        for (bytes in listOf(ByteArray(0), byteArrayOf(1, 2, 3))) {
            encodeBarcode(bytes, BarcodeFormat.UNKNOWN).assertFailure<BarcodeEncodingError.UnsupportedFormat>()
        }
    }

    @Test
    fun emptyContentsAreRejectedForEveryFormat() {
        for (format in allFormats) {
            val error = encodeBarcode("", format).assertFailure<BarcodeEncodingError.EmptyContents>("$format")
            assertEquals(format, error.format)
        }
        for (format in BarcodeFormat.all2D) {
            encodeBarcode(ByteArray(0), format).assertFailure<BarcodeEncodingError.EmptyContents>("$format")
        }
    }

    @Test
    fun linearFormatsRejectBinaryContentBeforeCheckingForEmptiness() {
        for (format in BarcodeFormat.all1D) {
            for (bytes in listOf(byteArrayOf(0x41), ByteArray(0))) {
                val error = encodeBarcode(bytes, format, BarcodeOptions.Default)
                    .assertFailure<BarcodeEncodingError.BinaryContentNotSupported>("$format")
                assertEquals(format, error.format)
            }
        }
    }

    @Test
    fun emptinessIsCheckedBeforeOptions() {
        val invalidQr = BarcodeOptions(qrCode = QrCodeOptions(minVersion = 0))
        encodeBarcode("", BarcodeFormat.QR_CODE, invalidQr).assertFailure<BarcodeEncodingError.EmptyContents>()
        encodeBarcode(ByteArray(0), BarcodeFormat.QR_CODE, invalidQr).assertFailure<BarcodeEncodingError.EmptyContents>()
    }

    @Test
    fun everyInvalidOptionRuleIsReported() {
        val cases = listOf(
            Triple(BarcodeFormat.QR_CODE, BarcodeOptions(qrCode = QrCodeOptions(minVersion = 0)), "qrCode.minVersion"),
            Triple(BarcodeFormat.QR_CODE, BarcodeOptions(qrCode = QrCodeOptions(maxVersion = 41)), "qrCode.maxVersion"),
            Triple(BarcodeFormat.QR_CODE, BarcodeOptions(qrCode = QrCodeOptions(minVersion = 9, maxVersion = 8)), "qrCode.minVersion"),
            Triple(BarcodeFormat.AZTEC, BarcodeOptions(aztec = AztecOptions(errorCorrectionPercent = 4)), "aztec.errorCorrectionPercent"),
            Triple(BarcodeFormat.AZTEC, BarcodeOptions(aztec = AztecOptions(errorCorrectionPercent = 96)), "aztec.errorCorrectionPercent"),
            Triple(BarcodeFormat.AZTEC, BarcodeOptions(aztec = AztecOptions(layers = 3)), "aztec.layers"),
            Triple(BarcodeFormat.AZTEC, BarcodeOptions(aztec = AztecOptions(form = AztecForm.COMPACT, layers = 5)), "aztec.layers"),
            Triple(BarcodeFormat.AZTEC, BarcodeOptions(aztec = AztecOptions(form = AztecForm.FULL_RANGE, layers = 33)), "aztec.layers"),
            Triple(BarcodeFormat.PDF_417, BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 9)), "pdf417.errorCorrectionLevel"),
            Triple(BarcodeFormat.PDF_417, BarcodeOptions(pdf417 = Pdf417Options(dataColumns = 31)), "pdf417.dataColumns"),
            Triple(BarcodeFormat.PDF_417, BarcodeOptions(pdf417 = Pdf417Options(rowHeight = 2)), "pdf417.rowHeight"),
        )
        for ((format, options, option) in cases) {
            val error = encodeBarcode("HELLO", format, options).assertFailure<BarcodeEncodingError.InvalidOption>(option)
            assertEquals(option, error.option)
            assertEquals(format, error.format)
            encodeBarcode(byteArrayOf(1), format, options).assertFailure<BarcodeEncodingError.InvalidOption>(option)
        }
    }

    @Test
    fun anotherFormatsInvalidOptionsDoNotAffectTheRequest() {
        val badAztec = BarcodeOptions(aztec = AztecOptions(errorCorrectionPercent = 0, layers = 99))
        val result = encodeBarcode("HELLO", BarcodeFormat.QR_CODE, badAztec)
        assertFalse(result is BarcodeEncodingResult.Failure && result.error is BarcodeEncodingError.InvalidOption)
        assertEquals(encodeBarcode("HELLO", BarcodeFormat.QR_CODE), result)
    }

    @Test
    fun optionsAreCheckedBeforeTheLengthCap() {
        val invalidPdf = BarcodeOptions(pdf417 = Pdf417Options(rowHeight = 1))
        encodeBarcode("9".repeat(MAX_TEXT_LENGTH + 1), BarcodeFormat.PDF_417, invalidPdf)
            .assertFailure<BarcodeEncodingError.InvalidOption>()
        encodeBarcode(ByteArray(MAX_BYTES_LENGTH + 1), BarcodeFormat.PDF_417, invalidPdf)
            .assertFailure<BarcodeEncodingError.InvalidOption>()
    }

    @Test
    fun tooLongInputFailsFastForEveryFormat() {
        assertEquals(7089, MAX_TEXT_LENGTH)
        assertEquals(2953, MAX_BYTES_LENGTH)
        val text = "7".repeat(7090)
        for (format in allFormats) {
            val error = encodeBarcode(text, format).assertFailure<BarcodeEncodingError.ContentTooLong>("$format")
            assertEquals(format, error.format)
        }
        for (format in BarcodeFormat.all2D) {
            encodeBarcode(ByteArray(2954), format).assertFailure<BarcodeEncodingError.ContentTooLong>("$format")
        }
    }

    @Test
    fun theLengthCapIsCheckedBeforeSurrogates() {
        val text = lowSurrogate + "7".repeat(7089)
        for (format in allFormats) {
            encodeBarcode(text, format).assertFailure<BarcodeEncodingError.ContentTooLong>("$format")
        }
    }

    @Test
    fun unpairedSurrogatesAreRejectedForEveryFormat() {
        for (format in allFormats) {
            val error = encodeBarcode("a\uD800b", format).assertFailure<BarcodeEncodingError.InvalidCharacter>("$format")
            assertEquals(BarcodeEncodingError.InvalidCharacter(format, 1, 0xD800), error)
            val low = encodeBarcode("ab$lowSurrogate", format).assertFailure<BarcodeEncodingError.InvalidCharacter>()
            assertEquals(BarcodeEncodingError.InvalidCharacter(format, 2, 0xDC00), low)
        }
    }

    @Test
    fun latin1RejectsCodePointsAboveFFWithTheirFullValue() {
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
        for (format in BarcodeFormat.all2D) {
            assertEquals(
                BarcodeEncodingError.InvalidCharacter(format, 2, 0x65E5),
                encodeBarcode("aé日", format, latin1).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
            )
            assertEquals(
                BarcodeEncodingError.InvalidCharacter(format, 1, 0x1F600),
                encodeBarcode("a😀", format, latin1).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
            )
        }
    }

    @Test
    fun guardEncodingTurnsForeignExceptionsIntoUnexpected() {
        val secret = "s3cr3t-Pa55word"
        val result = guardEncoding(BarcodeFormat.AZTEC) { throw IllegalStateException(secret) }
        val error = result.assertFailure<BarcodeEncodingError.Unexpected>()
        assertEquals(BarcodeFormat.AZTEC, error.format)
        assertIs<IllegalStateException>(error.cause)
        assertFalse(error.message.contains("secret") || error.message.contains(secret))
        assertFalse(error.toString().contains(secret))
        assertMessageHasNoPayload(secret, error)
    }

    @Test
    fun guardEncodingPassesTypedFailuresAndMatricesThrough() {
        val typed = BarcodeEncodingError.InvalidLength(BarcodeFormat.ITF, 3)
        assertEquals(
            BarcodeEncodingResult.Failure(typed),
            guardEncoding(BarcodeFormat.ITF) { throw com.mena97villalobos.scanner.encoding.EncodeFailure(typed) },
        )
        val matrix = KnownSymbols.qrAbcdefH
        assertSame(matrix, guardEncoding(BarcodeFormat.QR_CODE) { matrix }.assertSuccess())
    }

    @Test
    fun guardEncodingDoesNotSwallowErrors() {
        assertFailsWith<AssertionError> { guardEncoding(BarcodeFormat.QR_CODE) { throw AssertionError("not an Exception") } }
    }

    @Test
    fun getOrThrowAndGetOrNull() {
        val failure = encodeBarcode("", BarcodeFormat.CODE_128)
        assertNull(failure.getOrNull())
        val thrown = assertFailsWith<BarcodeEncodingException> { failure.getOrThrow() }
        assertEquals(BarcodeEncodingError.EmptyContents(BarcodeFormat.CODE_128), thrown.error)
        assertEquals(thrown.error.message, thrown.message)

        val success = BarcodeEncodingResult.Success(KnownSymbols.ean13)
        assertSame(KnownSymbols.ean13, success.getOrNull())
        assertSame(KnownSymbols.ean13, success.getOrThrow())
    }

    @Test
    fun failureMessagesNeverContainThePayload() {
        val payload = "WIFI:S:home;T:WPA;P:hunter2-s3cret;;"
        val failures = listOf(
            encodeBarcode(payload + lowSurrogate, BarcodeFormat.QR_CODE),
            encodeBarcode(payload.repeat(300), BarcodeFormat.DATA_MATRIX),
            encodeBarcode(payload + "日", BarcodeFormat.AZTEC, BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)),
            encodeBarcode(payload, BarcodeFormat.PDF_417, BarcodeOptions(pdf417 = Pdf417Options(rowHeight = 0))),
            encodeBarcode(payload.encodeToByteArray(), BarcodeFormat.EAN_13),
        )
        for (result in failures) {
            val error = result.assertFailure<BarcodeEncodingError>()
            assertMessageHasNoPayload(payload, error)
            assertMessageHasNoPayload("hunter2-s3cret", error)
        }
    }

    @Test
    fun everyErrorHasAMessageNamingItsFormat() {
        val errors = listOf(
            BarcodeEncodingError.EmptyContents(BarcodeFormat.QR_CODE),
            BarcodeEncodingError.UnsupportedFormat(BarcodeFormat.UNKNOWN),
            BarcodeEncodingError.BinaryContentNotSupported(BarcodeFormat.ITF),
            BarcodeEncodingError.InvalidCharacter(BarcodeFormat.CODE_128, 4, 0xF1),
            BarcodeEncodingError.InvalidLength(BarcodeFormat.EAN_13, 11),
            BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.EAN_13, '7', '8'),
            BarcodeEncodingError.InvalidOption(BarcodeFormat.QR_CODE, "qrCode.minVersion", "must be in 1..40, was 0"),
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.DATA_MATRIX),
            BarcodeEncodingError.Unexpected(BarcodeFormat.AZTEC, IllegalStateException("boom")),
        )
        for (error in errors) {
            assertFalse(error.message.isBlank())
            assertTrue(error.message.contains(error.format.name), "${error::class.simpleName}: ${error.message}")
        }
        assertEquals(
            "The character at index 4 cannot be encoded in CODE_128.",
            BarcodeEncodingError.InvalidCharacter(BarcodeFormat.CODE_128, 4, 0xF1).message,
        )
        assertEquals(
            "Wrong EAN_13 check digit: expected '7', found '8'.",
            BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.EAN_13, '7', '8').message,
        )
        assertEquals(
            "Unexpected(format=AZTEC, cause=IllegalStateException)",
            BarcodeEncodingError.Unexpected(BarcodeFormat.AZTEC, IllegalStateException("boom")).toString(),
        )
    }

    @Test
    fun invalidCharacterMessageDoesNotNameTheCodePoint() {
        // A one-character payload's code point is the whole payload, so the message must not
        // name it in any form (the character, U+65E5, 0x65E5 or decimal).
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
        val error = encodeBarcode("日", BarcodeFormat.QR_CODE, latin1)
            .assertFailure<BarcodeEncodingError.InvalidCharacter>()
        assertEquals(0x65E5, error.codePoint)
        for (form in listOf("日", "65E5", "65e5", "26085")) {
            assertFalse(error.message.contains(form), "message names the code point as $form: ${error.message}")
        }
    }
}
