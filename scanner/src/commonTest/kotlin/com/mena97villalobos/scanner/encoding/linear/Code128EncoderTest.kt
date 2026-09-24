package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Code128CodeSet
import com.mena97villalobos.scanner.Code128Options
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertMessageHasNoPayload
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Code128EncoderTest {

    private fun codewords(contents: String, codeSet: Code128CodeSet = Code128CodeSet.AUTO): List<Int> =
        code128Codewords(contents, codeSet).toList()

    private fun options(codeSet: Code128CodeSet) = BarcodeOptions(code128 = Code128Options(codeSet))

    @Test
    fun codewordVectorsVerifiedAgainstZxing() {
        assertEquals(listOf(104, 33, 34, 35, 1, 106), codewords("ABC"))
        assertEquals(listOf(105, 12, 34, 56, 44, 106), codewords("123456"))
        assertEquals(listOf(104, 33, 34, 35, 99, 12, 34, 56, 23, 106), codewords("ABC123456"))
        assertEquals(listOf(103, 65, 33, 28, 106), codewords("\u0001A"))
        assertEquals(listOf(105, 12, 34, 56, 100, 23, 44, 106), codewords("1234567"))
        assertEquals(listOf(104, 40, 69, 76, 76, 79, 17, 18, 24, 84, 106), codewords("Hello128"))
        assertEquals(listOf(105, 12, 100, 65, 66, 55, 106), codewords("12ab"))
    }

    @Test
    fun forcedCodeSets() {
        // Set A: control characters sit after '_' (value 64 + code); upper case as in set B.
        assertEquals(listOf(103, 33, 34, 17, 18, 19, 10, 106), codewords("AB123", Code128CodeSet.A))
        // Set B never switches to C, even for digits.
        assertEquals(listOf(104, 17, 18, 19, 20, 88, 106), codewords("1234", Code128CodeSet.B))
        // DEL (127) is value 95 in set B.
        assertEquals(104, codewords("\u007F", Code128CodeSet.B).first())
        assertEquals(95, codewords("\u007F", Code128CodeSet.B)[1])
        // Set C: digit pairs.
        assertEquals(listOf(105, 12, 34, 82, 106), codewords("1234", Code128CodeSet.C))
    }

    @Test
    fun forcedSetCNeedsAnEvenDigitCount() {
        assertEquals(
            BarcodeEncodingError.InvalidLength(BarcodeFormat.CODE_128, 3),
            encodeBarcode("123", BarcodeFormat.CODE_128, options(Code128CodeSet.C))
                .assertFailure<BarcodeEncodingError.InvalidLength>(),
        )
        // Characters are checked before the length: a letter wins over the odd count.
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 1, 'a'.code),
            encodeFailure { encodeCode128("1a3", Code128Options(Code128CodeSet.C)) },
        )
    }

    @Test
    fun forcedSetsRejectCharactersOutsideTheSet() {
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 0, 'a'.code),
            encodeBarcode("a", BarcodeFormat.CODE_128, options(Code128CodeSet.A))
                .assertFailure<BarcodeEncodingError.InvalidCharacter>(),
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 2, 0x1F),
            encodeFailure { encodeCode128("AB\u001F", Code128Options(Code128CodeSet.B)) },
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 2, 'A'.code),
            encodeFailure { encodeCode128("12AB", Code128Options(Code128CodeSet.C)) },
        )
        // Set A takes 0..95, set B 32..127.
        encodeCode128("\u0000_", Code128Options(Code128CodeSet.A))
        encodeCode128(" \u007F", Code128Options(Code128CodeSet.B))
    }

    @Test
    fun characterAbove127IsRejectedWithoutFncEscapes() {
        // spec B.3 #3: ZXing would silently turn ñ into FNC1.
        val error = encodeBarcode("España", BarcodeFormat.CODE_128).assertFailure<BarcodeEncodingError.InvalidCharacter>()
        assertEquals(invalidCharacterError(BarcodeFormat.CODE_128, 4, 0xF1), error)
        assertMessageHasNoPayload("España", error)
        for (escape in '\u00F1'..'\u00F4') {
            assertEquals(
                invalidCharacterError(BarcodeFormat.CODE_128, 2, escape.code),
                encodeFailure { encodeCode128("12${escape}34", Code128Options.Default) },
            )
        }
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 1, 0x80),
            encodeFailure { encodeCode128("A\u0080", Code128Options.Default) },
        )
    }

    @Test
    fun emojiIsOneInvalidCodePoint() {
        for (codeSet in Code128CodeSet.entries) {
            assertEquals(
                invalidCharacterError(BarcodeFormat.CODE_128, 0, 0x1F600),
                encodeBarcode(GRINNING_FACE, BarcodeFormat.CODE_128, options(codeSet))
                    .assertFailure<BarcodeEncodingError.InvalidCharacter>(),
            )
        }
    }

    @Test
    fun eightyCharactersIsTheCap() {
        val eighty = "A".repeat(80)
        encodeBarcode(eighty, BarcodeFormat.CODE_128).assertSuccess()
        encodeBarcode("1".repeat(80), BarcodeFormat.CODE_128, options(Code128CodeSet.C)).assertSuccess()
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.CODE_128),
            encodeBarcode(eighty + "A", BarcodeFormat.CODE_128).assertFailure<BarcodeEncodingError.ContentTooLong>(),
        )
        // The cap comes after the character check and before the set C parity check.
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_128, 80, 0xE9),
            encodeFailure { encodeCode128(eighty + "\u00E9", Code128Options.Default) },
        )
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.CODE_128),
            encodeFailure { encodeCode128("1".repeat(81), Code128Options(Code128CodeSet.C)) },
        )
    }

    @Test
    fun matrixShapeAndContents() {
        val matrix = encodeBarcode("Hello128", BarcodeFormat.CODE_128).assertSuccess()
        assertEquals(BarcodeFormat.CODE_128, matrix.format)
        assertEquals(1, matrix.height)
        assertTrue(matrix.isLinear)
        assertEquals("Hello128", matrix.encodedContents)
        assertEquals(QuietZone(10, 0, 10, 0), matrix.quietZone)
        // 10 symbol characters of 11 modules plus the 13-module stop.
        assertEquals(10 * 11 + 13, matrix.width)
        assertTrue(matrix[0, 0] && matrix[matrix.width - 1, 0], "starts and ends with a bar")
    }

    @Test
    fun rowIsTheConcatenationOfTheCodewordPatterns() {
        withSeed(0x0128_0001) { inputs ->
            repeat(300) {
                val codeSet = inputs.pick(Code128CodeSet.entries)
                val contents = when (codeSet) {
                    Code128CodeSet.AUTO -> when (inputs.random.nextInt(3)) {
                        0 -> inputs.ascii(inputs.int(1..40))
                        1 -> inputs.digits(inputs.int(1..40))
                        else -> mixed(inputs.int(1..40), inputs)
                    }
                    Code128CodeSet.A -> CharArray(inputs.int(1..40)) { inputs.int(0..95).toChar() }.concatToString()
                    Code128CodeSet.B -> CharArray(inputs.int(1..40)) { inputs.int(32..127).toChar() }.concatToString()
                    Code128CodeSet.C -> inputs.digits(2 * inputs.int(1..40))
                }
                val values = code128Codewords(contents, codeSet)
                val bits = encodeCode128(contents, Code128Options(codeSet)).rowBits()
                val expected = values.joinToString("") { value ->
                    bitsOf(BooleanArray(code128PatternWidth(value)).also { appendCode128Pattern(it, 0, value) })
                }
                assertEquals(expected, bits, "codeSet=$codeSet")
                assertEquals(11 * values.size + 2, bits.length)
                // Start, check and stop are where they belong, and the check is the weighted mod-103 sum.
                assertTrue(values.first() in CODE128_START_A..CODE128_START_C)
                assertEquals(CODE128_STOP, values.last())
                var sum = values[0]
                for (i in 1 until values.size - 2) sum += i * values[i]
                assertEquals(sum % 103, values[values.size - 2], "check character")
                if (codeSet != Code128CodeSet.AUTO) {
                    val start = when (codeSet) {
                        Code128CodeSet.A -> CODE128_START_A
                        Code128CodeSet.B -> CODE128_START_B
                        else -> CODE128_START_C
                    }
                    assertEquals(start, values.first(), "forced set start")
                    // Data values are 0..95 in sets A and B and 0..99 (digit pairs) in set C, so a
                    // forced set never emits a code-set switch.
                    val maxData = if (codeSet == Code128CodeSet.C) 99 else 95
                    assertTrue(values.drop(1).dropLast(2).all { it in 0..maxData }, "a forced set never switches")
                }
            }
        }
    }

    @Test
    fun patternTableShape() {
        for (value in 0 until CODE128_STOP) {
            val pattern = code128Pattern(value)
            assertEquals(6, pattern.size, "value $value")
            assertEquals(11, pattern.sum(), "value $value")
            // Bars (even runs) always add up to an even module count in Code 128.
            assertEquals(0, (pattern[0] + pattern[2] + pattern[4]) % 2, "value $value")
        }
        assertContentEquals(intArrayOf(2, 3, 3, 1, 1, 1, 2), code128Pattern(CODE128_STOP))
    }

    private fun mixed(length: Int, inputs: com.mena97villalobos.scanner.testing.SeededInputs): String =
        CharArray(length) { if (inputs.random.nextInt(3) == 0) inputs.int(0..127).toChar() else inputs.pick(DIGIT_CHARS) }
            .concatToString()

    private companion object {
        val DIGIT_CHARS: List<Char> = ('0'..'9').toList()
    }
}
