package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals

class ItfEncoderTest {

    @Test
    fun evenLengthIsRequired() {
        assertEquals(
            BarcodeEncodingError.InvalidLength(BarcodeFormat.ITF, 3),
            encodeBarcode("123", BarcodeFormat.ITF).assertFailure<BarcodeEncodingError.InvalidLength>(),
        )
        assertEquals(BarcodeEncodingError.InvalidLength(BarcodeFormat.ITF, 1), encodeFailure { encodeItf("7") })
    }

    @Test
    fun itf14Accepted() {
        val matrix = encodeBarcode("00012345678905", BarcodeFormat.ITF).assertSuccess()
        assertEquals("00012345678905", matrix.encodedContents)
        assertEquals(9 * 14 + 9, matrix.width)
    }

    @Test
    fun eightyDigitsIsTheCap() {
        encodeItf("0".repeat(80))
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.ITF),
            encodeBarcode("1".repeat(82), BarcodeFormat.ITF).assertFailure<BarcodeEncodingError.ContentTooLong>(),
        )
        // 81 digits are too many and odd: the cap is reported, since dropping a digit fixes both.
        assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.ITF), encodeFailure { encodeItf("1".repeat(81)) })
    }

    @Test
    fun onlyAsciiDigits() {
        assertEquals(
            invalidCharacterError(BarcodeFormat.ITF, 11, 'a'.code),
            encodeFailure { encodeItf("00123456789abc") },
        )
        // Characters are checked before the length.
        assertEquals(invalidCharacterError(BarcodeFormat.ITF, 1, ' '.code), encodeFailure { encodeItf("1 3") })
        assertEquals(invalidCharacterError(BarcodeFormat.ITF, 0, 0x663), encodeFailure { encodeItf("\u06631") })
        assertEquals(
            invalidCharacterError(BarcodeFormat.ITF, 0, 0x1F600),
            encodeBarcode(GRINNING_FACE, BarcodeFormat.ITF).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
        )
    }

    @Test
    fun structureAtThreeToOne() {
        withSeed(0x0171_0001) { inputs ->
            repeat(300) {
                val digits = inputs.digits(2 * inputs.int(1..40))
                val bits = encodeItf(digits).rowBits()
                assertEquals(9 * digits.length + 9, bits.length)
                assertEquals(4 + 5 * digits.length + 3, runLengths(bits).size, "start, 5 runs per digit, stop")
                val runs = runLengths(bits)
                assertEquals(listOf(1, 1, 1, 1), runs.take(4), "start")
                assertEquals(listOf(3, 1, 1), runs.takeLast(3), "stop")
                // Pair i: bars carry the first digit, spaces the second; each has 2 wide of 5.
                for (pair in 0 until digits.length / 2) {
                    val interleaved = runs.subList(4 + 10 * pair, 14 + 10 * pair)
                    for ((offset, digit) in listOf(0 to digits[2 * pair], 1 to digits[2 * pair + 1])) {
                        val elements = (0 until 5).map { interleaved[2 * it + offset] }
                        assertEquals((0 until 5).map { if (itfIsWide(digit - '0', it)) 3 else 1 }, elements, "pair $pair")
                        assertEquals(2, elements.count { it == 3 })
                    }
                }
                assertEquals(7 * digits.length + 8, encodeItf(digits, wideToNarrow = 2).width)
            }
        }
    }
}
