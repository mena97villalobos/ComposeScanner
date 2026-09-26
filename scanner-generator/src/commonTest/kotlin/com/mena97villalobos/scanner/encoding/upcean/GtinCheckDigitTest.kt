package com.mena97villalobos.scanner.encoding.upcean

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The GS1 check digit and the UPC-E → UPC-A expansion (spec B.1 and F.3), as known-answer
 * vectors verified against ZXing 3.5.4. The host test `UpcEanZxingParityTest` compares
 * `convertUpcEToUpcA` with ZXing exhaustively (all 2,000,000 UPC-E inputs) and `gtinCheckDigit`
 * on 10,000 seeded inputs of 1-30 digits.
 */
class GtinCheckDigitTest {

    @Test
    fun checkDigitVectors() {
        assertEquals(7, gtinCheckDigit("590123412345"))
        assertEquals(1, gtinCheckDigit("400638133393"))
        assertEquals(4, gtinCheckDigit("9638507"))
        assertEquals(2, gtinCheckDigit("03600029145"))
        assertEquals(0, gtinCheckDigit("000000000000"))
        // 12 nines: 6·9·3 + 6·9 = 216 → 4.
        assertEquals(4, gtinCheckDigit("999999999999"))
    }

    @Test
    fun checkDigitCoversOnlyTheGivenPrefix() {
        assertEquals(7, gtinCheckDigit("5901234123457", length = 12))
        assertEquals(7, gtinCheckDigit("5901234123458", length = 12))
        assertEquals(4, gtinCheckDigit("96385074", length = 7))
    }

    @Test
    fun aLeadingZeroDoesNotChangeTheCheckDigit() {
        // Why UPC-A's check digit over 11 digits equals EAN-13's over "0" + the same 11 digits.
        for (data in listOf("03600029145", "12345678901", "48596309512", "99999999999", "00000000000")) {
            assertEquals(gtinCheckDigit("0$data"), gtinCheckDigit(data), data)
        }
    }

    @Test
    fun checkDigitWeightsAlternateFromTheRight() {
        // A single 1 in position p (from the right, 0-based) weighs 3 when p is even, 1 when odd.
        for (p in 0 until 12) {
            val data = CharArray(12) { '0' }.also { it[11 - p] = '1' }.concatToString()
            val weight = if (p % 2 == 0) 3 else 1
            assertEquals((10 - weight) % 10, gtinCheckDigit(data), "1 at position $p from the right")
        }
    }

    @Test
    fun upcEExpansionRules() {
        // d6 in 0-2: NS d1 d2 d6 0000 d3 d4 d5
        assertEquals("01200000345", convertUpcEToUpcA("0123450"))
        assertEquals("01210000345", convertUpcEToUpcA("0123451"))
        assertEquals("01220000345", convertUpcEToUpcA("0123452"))
        // d6 = 3: NS d1 d2 d3 00000 d4 d5
        assertEquals("01230000045", convertUpcEToUpcA("0123453"))
        // d6 = 4: NS d1 d2 d3 d4 00000 d5
        assertEquals("01234000005", convertUpcEToUpcA("0123454"))
        // d6 in 5-9: NS d1 d2 d3 d4 d5 0000 d6
        assertEquals("01234500005", convertUpcEToUpcA("0123455"))
        assertEquals("01234500006", convertUpcEToUpcA("0123456"))
        assertEquals("01234500009", convertUpcEToUpcA("0123459"))
        // Number system 1 is copied like 0.
        assertEquals("15430000021", convertUpcEToUpcA("1543213"))
    }

    @Test
    fun upcEExpansionCopiesASuppliedCheckDigit() {
        assertEquals("012345000065", convertUpcEToUpcA("01234565"))
        assertEquals("150900000683", convertUpcEToUpcA("15096833"))
    }

    @Test
    fun upcECheckDigitsAreThoseOfTheExpansion() {
        val vectors = mapOf(
            "0123450" to 5, "0123451" to 4, "0123452" to 3, "0123453" to 1, "0123454" to 3,
            "0123455" to 8, "0123456" to 5, "0123459" to 6, "0543213" to 5, "1123456" to 2,
        )
        for ((upce, check) in vectors) {
            assertEquals(check, gtinCheckDigit(convertUpcEToUpcA(upce)), upce)
        }
    }
}
