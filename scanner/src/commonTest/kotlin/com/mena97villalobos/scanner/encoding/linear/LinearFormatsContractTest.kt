package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Code128CodeSet
import com.mena97villalobos.scanner.Code128Options
import com.mena97villalobos.scanner.Code39Options
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertMessageHasNoPayload
import com.mena97villalobos.scanner.testing.assertSuccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The contract of `encodeBarcode` (spec C.1, C.5, F.2) for the five formats of this package. */
class LinearFormatsContractTest {

    @Test
    fun emojiIsInvalidCharacterAtIndexZero() {
        // spec F.2: a surrogate pair is one code point, reported at the index of its high surrogate.
        for (format in FORMATS) {
            assertEquals(
                BarcodeEncodingError.InvalidCharacter(format, 0, 0x1F600),
                encodeBarcode(GRINNING_FACE, format).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
                "$format",
            )
            // After valid characters, the index is the UTF-16 index of the pair.
            val prefix = if (format == BarcodeFormat.ITF) "12" else "1"
            assertEquals(
                BarcodeEncodingError.InvalidCharacter(format, prefix.length, 0x1F600),
                encodeBarcode(prefix + GRINNING_FACE, format).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
                "$format after $prefix",
            )
        }
    }

    @Test
    fun linearFormatsIgnoreTheCharacterSetOptions() {
        // spec C.6: linear formats validate their own ASCII alphabets.
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1, emitEci = false)
        for ((format, contents) in SAMPLES) {
            val default = encodeBarcode(contents, format).assertSuccess()
            assertEquals(default, encodeBarcode(contents, format, latin1).assertSuccess(), "$format")
        }
    }

    @Test
    fun matricesAreOneRowWithTenModuleQuietZones() {
        for ((format, contents) in SAMPLES) {
            val matrix = encodeBarcode(contents, format).assertSuccess()
            assertEquals(format, matrix.format)
            assertEquals(1, matrix.height, "$format")
            assertTrue(matrix.isLinear, "$format")
            assertEquals(QuietZone(10, 0, 10, 0), matrix.quietZone, "$format")
            assertTrue(matrix[0, 0] && matrix[matrix.width - 1, 0], "$format starts and ends with a bar")
            // Same input, same symbol.
            assertEquals(matrix, encodeBarcode(contents, format).assertSuccess(), "$format is deterministic")
        }
    }

    @Test
    fun errorsCarryTheFormatAndNeverThePayload() {
        val setC = BarcodeOptions(code128 = Code128Options(Code128CodeSet.C))
        val fullAscii = BarcodeOptions(code39 = Code39Options(fullAscii = true))
        val cases = listOf(
            Triple("Secret\u00E9", BarcodeFormat.CODE_128, BarcodeOptions.Default),
            Triple("SecretCode", BarcodeFormat.CODE_128, setC),
            Triple("1234567", BarcodeFormat.CODE_128, setC),
            Triple("secret", BarcodeFormat.CODE_39, BarcodeOptions.Default),
            Triple("secret\u00E9", BarcodeFormat.CODE_39, fullAscii),
            Triple("Pass\u00E9word", BarcodeFormat.CODE_93, BarcodeOptions.Default),
            Triple("12A3456", BarcodeFormat.CODABAR, BarcodeOptions.Default),
            Triple("ABCD", BarcodeFormat.CODABAR, BarcodeOptions.Default),
            Triple("12345", BarcodeFormat.ITF, BarcodeOptions.Default),
            Triple("1234x", BarcodeFormat.ITF, BarcodeOptions.Default),
        ) + FORMATS.map { format -> Triple("9".repeat(82), format, BarcodeOptions.Default) }
        for ((contents, format, options) in cases) {
            val error = encodeBarcode(contents, format, options).assertFailure<BarcodeEncodingError>("$format")
            assertEquals(format, error.format, "the error carries the encoder's own format")
            assertMessageHasNoPayload(contents, error)
        }
    }

    private companion object {
        val FORMATS = listOf(
            BarcodeFormat.CODE_128,
            BarcodeFormat.CODE_39,
            BarcodeFormat.CODE_93,
            BarcodeFormat.CODABAR,
            BarcodeFormat.ITF,
        )

        val SAMPLES = listOf(
            BarcodeFormat.CODE_128 to "ComposeScanner-128",
            BarcodeFormat.CODE_39 to "CODE39",
            BarcodeFormat.CODE_93 to "TEST93",
            BarcodeFormat.CODABAR to "A40156B",
            BarcodeFormat.ITF to "00012345678905",
        )
    }
}
