package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Code39Options
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Code39EncoderTest {

    private val fullAscii = Code39Options(fullAscii = true)

    @Test
    fun mod43CheckCharacter() {
        // spec B.3 #12: ZXing's writer has no check character option.
        assertEquals('W', code39CheckCharacter("CODE39"))
        assertEquals("CODE39W", code39SymbolCharacters("CODE39", Code39Options(checkDigit = true)))
        val checked = BarcodeOptions(code39 = Code39Options(checkDigit = true))
        val matrix = encodeBarcode("CODE39", BarcodeFormat.CODE_39, checked).assertSuccess()
        assertEquals("CODE39W", matrix.encodedContents)
        assertEquals(31 + 16 * 7, matrix.width)
        // Without the option the contents are carried unchanged.
        assertEquals("CODE39", encodeBarcode("CODE39", BarcodeFormat.CODE_39).assertSuccess().encodedContents)
    }

    @Test
    fun fullAsciiIsAppliedToEveryCharacter() {
        // spec B.3 #4
        assertEquals("+A+B+C", code39SymbolCharacters("abc", fullAscii))
        assertEquals("A/DB", code39SymbolCharacters("A\$B", fullAscii))
        assertEquals("/D/E/O/K", code39SymbolCharacters("\$%/+", fullAscii))
        assertEquals("%U\$A%A/J/Z%V%W%T", code39SymbolCharacters("\u0000\u0001\u001B*:@`\u007F", fullAscii))
        // Characters with no Full ASCII pair are unchanged.
        assertEquals("AZ09 -.", code39SymbolCharacters("AZ09 -.", fullAscii))
        // The check character is computed over the expanded characters: + A + B + C = 41+10+41+11+41+12.
        assertEquals("+A+B+C" + CODE39_ALPHABET[(41 + 10 + 41 + 11 + 41 + 12) % 43],
            code39SymbolCharacters("abc", Code39Options(fullAscii = true, checkDigit = true)))
    }

    @Test
    fun baseSetOnlyWithoutFullAscii() {
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_39, 0, 'a'.code),
            encodeBarcode("abc", BarcodeFormat.CODE_39).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_39, 1, '*'.code),
            encodeBarcode("A*B", BarcodeFormat.CODE_39).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
        )
        // '*' is the start/stop character; Full ASCII writes it as /J.
        assertEquals("A/JB", code39SymbolCharacters("A*B", fullAscii))
        // Every base character is accepted as itself.
        assertEquals(CODE39_ALPHABET, code39SymbolCharacters(CODE39_ALPHABET, Code39Options.Default))
    }

    @Test
    fun nonAsciiIsRejectedEvenWithFullAscii() {
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_39, 2, 0xE9),
            encodeFailure { encodeCode39("AA\u00E9", fullAscii) },
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_39, 0, 0x663),
            encodeFailure { encodeCode39("\u0663", Code39Options.Default) },
        )
        for (options in listOf(Code39Options.Default, fullAscii, Code39Options(fullAscii = true, checkDigit = true))) {
            assertEquals(
                invalidCharacterError(BarcodeFormat.CODE_39, 0, 0x1F600),
                encodeBarcode(GRINNING_FACE, BarcodeFormat.CODE_39, BarcodeOptions(code39 = options))
                    .assertFailure<BarcodeEncodingError.InvalidCharacter>(),
            )
        }
    }

    @Test
    fun capCountsSymbolCharactersAfterExpansion() {
        encodeCode39("A".repeat(80), Code39Options.Default)
        // The check character does not count toward the cap.
        encodeCode39("A".repeat(80), Code39Options(checkDigit = true))
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.CODE_39),
            encodeFailure { encodeCode39("A".repeat(81), Code39Options.Default) },
        )
        // 40 lower-case letters expand to 80 symbol characters, 41 to 82.
        encodeCode39("a".repeat(40), fullAscii)
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.CODE_39),
            encodeFailure { encodeCode39("a".repeat(41), fullAscii) },
        )
        // Characters are checked before the cap.
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_39, 90, 'a'.code),
            encodeFailure { encodeCode39("A".repeat(90) + "a", Code39Options.Default) },
        )
    }

    @Test
    fun widthIs31Plus16PerCharacterAtThreeToOne() {
        withSeed(0x0039_0001) { inputs ->
            repeat(300) {
                val options = Code39Options(inputs.random.nextBoolean(), inputs.random.nextBoolean())
                val contents = if (options.fullAscii) inputs.ascii(inputs.int(1..40)) else base(inputs.int(1..80), inputs)
                val symbol = code39SymbolCharacters(contents, options)
                val matrix = encodeCode39(contents, options)
                assertEquals(31 + 16 * symbol.length, matrix.width)
                assertEquals(25 + 13 * symbol.length, encodeCode39(contents, options, wideToNarrow = 2).width)
                assertStructure(matrix.rowBits(), "*$symbol*", wide = 3)
            }
        }
    }

    @Test
    fun encodeBarcodeReadsTheCode39Options() {
        val plain = encodeBarcode("A1", BarcodeFormat.CODE_39).assertSuccess()
        val checked = encodeBarcode("A1", BarcodeFormat.CODE_39, BarcodeOptions(code39 = Code39Options(checkDigit = true)))
            .assertSuccess()
        assertEquals(plain.width + 16, checked.width)
        assertEquals("A1" + CODE39_ALPHABET[(10 + 1) % 43], checked.encodedContents)
        assertTrue(plain[0, 0] && plain[plain.width - 1, 0], "starts and ends with a bar")
    }

    /**
     * Decodes [bits] back into characters by the table: every character is 9 runs (5 bars, 4
     * spaces) with exactly 3 wide ones of [wide] modules, followed by a 1-module gap.
     */
    private fun assertStructure(bits: String, expected: String, wide: Int) {
        val runs = runLengths(bits)
        assertEquals(expected.length * 10 - 1, runs.size, "run count")
        val decoded = StringBuilder()
        for (k in expected.indices) {
            val character = runs.subList(k * 10, k * 10 + 9)
            assertEquals(3, character.count { it == wide }, "3 wide elements in character $k")
            assertTrue(character.all { it == 1 || it == wide })
            if (k < expected.length - 1) assertEquals(1, runs[k * 10 + 9], "gap after character $k")
            var pattern = 0
            for (run in character) pattern = (pattern shl 1) or (if (run == wide) 1 else 0)
            val symbolCharacter = if (pattern == CODE39_ASTERISK_ENCODING) {
                '*'
            } else {
                CODE39_ALPHABET[(0 until 43).first { code39Encoding(it) == pattern }]
            }
            decoded.append(symbolCharacter)
        }
        assertEquals(expected, decoded.toString())
    }

    private fun base(length: Int, inputs: com.mena97villalobos.scanner.testing.SeededInputs): String =
        CharArray(length) { CODE39_ALPHABET[inputs.random.nextInt(CODE39_ALPHABET.length)] }.concatToString()
}
