package com.mena97villalobos.scanner.encoding.upcean

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertMessageHasNoPayload
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.modules
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The EAN-13, EAN-8, UPC-A and UPC-E encoders (spec B.1, C.4 and F.3): sizes, quiet zones,
 * `encodedContents`, check-digit append versus validate, the UPC-E rules and every typed error.
 */
class UpcEanEncoderTest {

    private val upcEanFormats = listOf(BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E)

    private fun encode(format: BarcodeFormat, contents: String): BarcodeMatrix = when (format) {
        BarcodeFormat.EAN_13 -> encodeEan13(contents)
        BarcodeFormat.EAN_8 -> encodeEan8(contents)
        BarcodeFormat.UPC_A -> encodeUpcA(contents)
        BarcodeFormat.UPC_E -> encodeUpcE(contents)
        else -> error("not an EAN/UPC format: $format")
    }

    private fun failure(format: BarcodeFormat, contents: String): BarcodeEncodingError {
        val internal = assertFailsWith<EncodeFailure>("$format") { encode(format, contents) }.error
        // The public entry point reports exactly the same error.
        assertEquals(BarcodeEncodingResult.Failure(internal), encodeBarcode(contents, format), "$format via encodeBarcode")
        assertEquals(format, internal.format, "every error carries the requested format")
        return internal
    }

    // --- sizes, quiet zones and encodedContents ---

    @Test
    fun moduleCountsAndQuietZones() {
        val cases = listOf(
            Triple(BarcodeFormat.EAN_13, "590123412345", 95 to QuietZone(11, 0, 7, 0)),
            Triple(BarcodeFormat.EAN_8, "9638507", 67 to QuietZone(7, 0, 7, 0)),
            Triple(BarcodeFormat.UPC_A, "03600029145", 95 to QuietZone(9, 0, 9, 0)),
            Triple(BarcodeFormat.UPC_E, "0123456", 51 to QuietZone(9, 0, 7, 0)),
        )
        for ((format, contents, expected) in cases) {
            val matrix = encodeBarcode(contents, format).assertSuccess("$format")
            assertEquals(format, matrix.format)
            assertEquals(expected.first, matrix.width, "$format width")
            assertEquals(1, matrix.height, "$format height")
            assertEquals(expected.second, matrix.quietZone, "$format quiet zone")
            assertTrue(matrix.isLinear)
        }
        assertEquals(95, EAN13_CODE_WIDTH)
        assertEquals(67, EAN8_CODE_WIDTH)
        assertEquals(51, UPCE_CODE_WIDTH)
    }

    @Test
    fun checkDigitsAreAppended() {
        assertEquals("5901234123457", encodeEan13("590123412345").encodedContents)
        assertEquals("4006381333931", encodeEan13("400638133393").encodedContents)
        assertEquals("96385074", encodeEan8("9638507").encodedContents)
        assertEquals("036000291452", encodeUpcA("03600029145").encodedContents)
        assertEquals("01234565", encodeUpcE("0123456").encodedContents)
    }

    @Test
    fun upcECheckDigitVectors() {
        val vectors = listOf(
            "0123450" to "01234505", "0123451" to "01234514", "0123452" to "01234523",
            "0123453" to "01234531", "0123454" to "01234543", "0123455" to "01234558",
            "0123456" to "01234565", "0123459" to "01234596", "0543213" to "05432135",
            "1123456" to "11234562",
        )
        for ((input, expected) in vectors) {
            val matrix = encodeUpcE(input)
            assertEquals(expected, matrix.encodedContents, input)
            assertEquals(matrix, encodeUpcE(expected), "validating $expected gives the same symbol")
            assertEquals(expected, ReferenceUpcEanReader.read(matrix), "reference reading of $input")
        }
        assertEquals("01234500006", convertUpcEToUpcA("0123456"))
    }

    @Test
    fun aValidCheckDigitGivesTheSameSymbolAsAComputedOne() {
        val cases = listOf(
            BarcodeFormat.EAN_13 to "590123412345", BarcodeFormat.EAN_13 to "400638133393",
            BarcodeFormat.EAN_8 to "9638507", BarcodeFormat.UPC_A to "03600029145",
            BarcodeFormat.UPC_A to "12345678901", BarcodeFormat.UPC_E to "0509689", BarcodeFormat.UPC_E to "1234567",
        )
        for ((format, data) in cases) {
            val computed = encode(format, data)
            val full = computed.encodedContents ?: error("linear symbols carry their contents")
            assertEquals(data.length + 1, full.length)
            assertTrue(full.startsWith(data))
            val validated = encode(format, full)
            assertEquals(computed, validated, "$format $data")
            assertEquals(full, validated.encodedContents)
        }
    }

    @Test
    fun upcAHasTheBarsOfEan13WithALeadingZero() {
        for (data in listOf("03600029145", "12345678901", "485963095124", "99999999999")) {
            val upcA = encodeUpcA(data)
            val ean13 = encodeEan13("0$data")
            assertContentEquals(ean13.modules(), upcA.modules(), data)
            assertEquals(BarcodeFormat.UPC_A, upcA.format)
            assertEquals(12, upcA.encodedContents?.length, "UPC-A carries 12 digits, without the leading 0")
            assertEquals("0${upcA.encodedContents}", ean13.encodedContents)
            assertEquals(QuietZone(9, 0, 9, 0), upcA.quietZone)
            assertEquals(QuietZone(11, 0, 7, 0), ean13.quietZone)
        }
    }

    @Test
    fun guardsSitWhereTheSymbologyPutsThem() {
        fun row(m: BarcodeMatrix, from: Int, count: Int) = (from until from + count).joinToString("") { if (m[it, 0]) "1" else "0" }
        val ean13 = encodeEan13("590123412345")
        assertEquals("101", row(ean13, 0, 3))
        assertEquals("01010", row(ean13, 45, 5))
        assertEquals("101", row(ean13, 92, 3))
        val ean8 = encodeEan8("9638507")
        assertEquals("101", row(ean8, 0, 3))
        assertEquals("01010", row(ean8, 31, 5))
        assertEquals("101", row(ean8, 64, 3))
        val upcE = encodeUpcE("0123456")
        assertEquals("101", row(upcE, 0, 3))
        assertEquals("010101", row(upcE, 45, 6))
    }

    @Test
    fun linearFormatsIgnoreTheCharacterSetAndEci() {
        val latin1NoEci = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1, emitEci = false)
        for ((format, contents) in upcEanFormats.zip(listOf("590123412345", "9638507", "03600029145", "0123456"))) {
            assertEquals(encodeBarcode(contents, format), encodeBarcode(contents, format, latin1NoEci), "$format")
        }
    }

    // --- errors ---

    @Test
    fun wrongCheckDigit() {
        assertEquals(
            BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.EAN_13, '7', '8'),
            failure(BarcodeFormat.EAN_13, "5901234123458"),
        )
        assertEquals(
            BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.EAN_8, '4', '5'),
            failure(BarcodeFormat.EAN_8, "96385075"),
        )
        assertEquals(
            BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.UPC_A, '2', '3'),
            failure(BarcodeFormat.UPC_A, "036000291453"),
        )
        assertEquals(
            BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.UPC_E, '5', '0'),
            failure(BarcodeFormat.UPC_E, "01234560"),
        )
    }

    @Test
    fun everyWrongCheckDigitIsReportedWithTheRightOne() {
        for ((format, full) in upcEanFormats.zip(listOf("5901234123457", "96385074", "036000291452", "01234565"))) {
            val data = full.dropLast(1)
            for (wrong in '0'..'9') {
                if (wrong == full.last()) continue
                assertEquals(
                    BarcodeEncodingError.InvalidCheckDigit(format, full.last(), wrong),
                    failure(format, data + wrong),
                )
            }
        }
    }

    @Test
    fun wrongLengths() {
        assertEquals(BarcodeEncodingError.InvalidLength(BarcodeFormat.EAN_13, 11), failure(BarcodeFormat.EAN_13, "59012341234"))
        assertEquals(BarcodeEncodingError.InvalidLength(BarcodeFormat.UPC_E, 6), failure(BarcodeFormat.UPC_E, "012345"))
        val accepted = mapOf(
            BarcodeFormat.EAN_13 to setOf(12, 13), BarcodeFormat.EAN_8 to setOf(7, 8),
            BarcodeFormat.UPC_A to setOf(11, 12), BarcodeFormat.UPC_E to setOf(7, 8),
        )
        for ((format, lengths) in accepted) {
            for (length in 1..20) {
                if (length in lengths) continue
                // "0" repeated: every prefix is a valid UPC-E number system and every check digit is 0.
                assertEquals(BarcodeEncodingError.InvalidLength(format, length), failure(format, "0".repeat(length)), "$format $length")
            }
        }
    }

    @Test
    fun theLengthIsCheckedAfterTheCharactersAndBeforeTheCheckDigit() {
        // 81 digits plus a letter: the letter wins over the length.
        assertEquals(
            BarcodeEncodingError.InvalidCharacter(BarcodeFormat.EAN_13, 81, 'x'.code),
            failure(BarcodeFormat.EAN_13, "1".repeat(81) + "x"),
        )
        // 81 digits: a wrong length, not ContentTooLong (these formats have fixed lengths).
        assertEquals(BarcodeEncodingError.InvalidLength(BarcodeFormat.UPC_A, 81), failure(BarcodeFormat.UPC_A, "1".repeat(81)))
    }

    @Test
    fun onlyAsciiDigitsAreAccepted() {
        assertEquals(
            BarcodeEncodingError.InvalidCharacter(BarcodeFormat.EAN_13, 11, 0x663),
            failure(BarcodeFormat.EAN_13, "59012341234٣"),
        )
        // Other scripts' digits (all of which Char.isDigit() accepts), signs, a space, a letter and
        // the ASCII neighbours of '0' and '9'.
        val otherDigits = listOf('٣', '۳', '३', '３', '᠓')
        assertTrue(otherDigits.all { it.isDigit() })
        val foreign = otherDigits + listOf('+', '-', ' ', 'A', '/', ':')
        for (format in upcEanFormats) {
            for (c in foreign) {
                val contents = "01234$c"
                assertEquals(
                    BarcodeEncodingError.InvalidCharacter(format, 5, c.code),
                    failure(format, contents),
                    "$format with U+${c.code.toString(16)}",
                )
            }
        }
    }

    @Test
    fun anEmojiIsReportedWithItsFullCodePoint() {
        // Spec F.2: "😀" in a linear format gives InvalidCharacter(0, 0x1F600), not InvalidLength(2).
        for (format in upcEanFormats) {
            assertEquals(BarcodeEncodingError.InvalidCharacter(format, 0, 0x1F600), failure(format, "😀"))
            assertEquals(BarcodeEncodingError.InvalidCharacter(format, 3, 0x1F600), failure(format, "012😀456"))
        }
    }

    @Test
    fun upcENumberSystemMustBeZeroOrOne() {
        assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.UPC_E, 0, '2'.code), failure(BarcodeFormat.UPC_E, "2123456"))
        for (ns in '2'..'9') {
            assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.UPC_E, 0, ns.code), failure(BarcodeFormat.UPC_E, "${ns}123456"))
            // Checked before the supplied check digit.
            assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.UPC_E, 0, ns.code), failure(BarcodeFormat.UPC_E, "${ns}1234567"))
        }
        // Checked after the length.
        assertEquals(BarcodeEncodingError.InvalidLength(BarcodeFormat.UPC_E, 6), failure(BarcodeFormat.UPC_E, "212345"))
        assertEquals("11234562", encodeUpcE("1123456").encodedContents)
    }

    @Test
    fun everyUpcESixDigitSuffixIsAccepted() {
        // Like ZXing, any six digits after the number system are accepted, including the second
        // encoding of an expansion (0120453 and 0120450 both expand to 01200000045).
        assertEquals(convertUpcEToUpcA("0120453"), convertUpcEToUpcA("0120450"))
        assertEquals("01204534", encodeUpcE("0120453").encodedContents)
        assertEquals("01204504", encodeUpcE("0120450").encodedContents)
    }

    @Test
    fun errorMessagesNeverContainTheContents() {
        val cases = listOf(
            BarcodeFormat.EAN_13 to "5901234123458", BarcodeFormat.EAN_8 to "96385075",
            BarcodeFormat.UPC_A to "036000291453", BarcodeFormat.UPC_E to "01234560",
            BarcodeFormat.EAN_13 to "59012341234٣", BarcodeFormat.UPC_E to "2123456",
            BarcodeFormat.EAN_8 to "123456789012345",
        )
        for ((format, contents) in cases) {
            val error = encodeBarcode(contents, format).assertFailure<BarcodeEncodingError>("$format")
            assertMessageHasNoPayload(contents, error)
        }
    }

    @Test
    fun theDocumentedTypedValidationExample() {
        // The spec C.9 / README snippet.
        val error = encodeBarcode("5901234123458", BarcodeFormat.EAN_13)
            .assertFailure<BarcodeEncodingError.InvalidCheckDigit>()
        assertEquals('7', error.expected)
        assertEquals('8', error.actual)
        assertEquals("5901234123457", encodeBarcode("590123412345", BarcodeFormat.EAN_13).assertSuccess().encodedContents)
    }
}
