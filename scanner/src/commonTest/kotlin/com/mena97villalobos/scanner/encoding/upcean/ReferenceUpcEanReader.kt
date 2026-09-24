package com.mena97villalobos.scanner.encoding.upcean

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * A test-only EAN/UPC reader built from the textbook GS1 tables (the 7-module L, G and R codes
 * written out as bit strings, the EAN-13 first-digit parity table and the UPC-E number-system and
 * check-digit parity table), sharing no code or table with the encoder or with ZXing. It reads a
 * module-exact [BarcodeMatrix] (no image processing), so it runs on every platform and gives the
 * common tests an independent decoder.
 */
object ReferenceUpcEanReader {

    /** Odd-parity left-half codes (number set A). */
    private val L = listOf(
        "0001101", "0011001", "0010011", "0111101", "0100011",
        "0110001", "0101111", "0111011", "0110111", "0001011",
    )

    /** Even-parity left-half codes (number set B). */
    private val G = listOf(
        "0100111", "0110011", "0011011", "0100001", "0011101",
        "0111001", "0000101", "0010001", "0001001", "0010111",
    )

    /** Right-half codes (number set C). */
    private val R = listOf(
        "1110010", "1100110", "1101100", "1000010", "1011100",
        "1001110", "1010000", "1000100", "1001000", "1110100",
    )

    /** EAN-13: the implicit first digit (index) and the number sets of the six left-half digits. */
    val EAN13_FIRST_DIGIT_SETS: List<String> = listOf(
        "LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG",
        "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL",
    )

    /** UPC-E with number system 0: the check digit (index) and the parities (E = even/G, O = odd/L). */
    val UPCE_NS0_PARITIES: List<String> = listOf(
        "EEEOOO", "EEOEOO", "EEOOEO", "EEOOOE", "EOEEOO",
        "EOOEEO", "EOOOEE", "EOEOEO", "EOEOOE", "EOOEOE",
    )

    /** The L, G and R code of [digit], for table tests. */
    fun codes(digit: Int): Triple<String, String, String> = Triple(L[digit], G[digit], R[digit])

    /**
     * Reads [matrix] and returns what it carries, exactly as `encodedContents` should be: 13 digits
     * for EAN-13, 8 for EAN-8, 12 for UPC-A (whose implicit EAN-13 first digit must be 0) and 8 for
     * UPC-E. Fails if a guard, a character or the check digit is wrong.
     */
    fun read(matrix: BarcodeMatrix): String {
        assertEquals(1, matrix.height, "linear symbols have one row")
        val bits = (0 until matrix.width).joinToString("") { x -> if (matrix[x, 0]) "1" else "0" }
        return when (matrix.format) {
            BarcodeFormat.EAN_13 -> readEan13(bits)
            BarcodeFormat.UPC_A -> readEan13(bits).also { assertEquals('0', it[0], "UPC-A is EAN-13 with a leading 0") }.substring(1)
            BarcodeFormat.EAN_8 -> readEan8(bits)
            BarcodeFormat.UPC_E -> readUpcE(bits)
            else -> fail("${matrix.format} is not an EAN/UPC format")
        }
    }

    private fun readEan13(bits: String): String {
        assertEquals(95, bits.length, "EAN-13 width")
        expect(bits, 0, "101", "start guard")
        expect(bits, 45, "01010", "centre guard")
        expect(bits, 92, "101", "end guard")
        val sets = StringBuilder()
        val left = StringBuilder()
        for (k in 0 until 6) {
            val (digit, set) = leftDigit(bits.substring(3 + 7 * k, 10 + 7 * k), "left digit $k")
            left.append(digit)
            sets.append(set)
        }
        val first = EAN13_FIRST_DIGIT_SETS.indexOf(sets.toString())
        if (first < 0) fail("no EAN-13 first digit has the number sets $sets")
        val right = (0 until 6).joinToString("") { k -> rightDigit(bits.substring(50 + 7 * k, 57 + 7 * k), "right digit $k") }
        return "$first$left$right".also { checkDigitHolds(it) }
    }

    private fun readEan8(bits: String): String {
        assertEquals(67, bits.length, "EAN-8 width")
        expect(bits, 0, "101", "start guard")
        expect(bits, 31, "01010", "centre guard")
        expect(bits, 64, "101", "end guard")
        val left = (0 until 4).joinToString("") { k ->
            val (digit, set) = leftDigit(bits.substring(3 + 7 * k, 10 + 7 * k), "left digit $k")
            assertEquals('L', set, "EAN-8 left digits use number set A")
            digit.toString()
        }
        val right = (0 until 4).joinToString("") { k -> rightDigit(bits.substring(36 + 7 * k, 43 + 7 * k), "right digit $k") }
        return "$left$right".also { checkDigitHolds(it) }
    }

    private fun readUpcE(bits: String): String {
        assertEquals(51, bits.length, "UPC-E width")
        expect(bits, 0, "101", "start guard")
        expect(bits, 45, "010101", "end guard")
        val parities = StringBuilder()
        val digits = StringBuilder()
        for (k in 0 until 6) {
            val (digit, set) = leftDigit(bits.substring(3 + 7 * k, 10 + 7 * k), "digit $k")
            digits.append(digit)
            parities.append(if (set == 'G') 'E' else 'O')
        }
        val ns0 = UPCE_NS0_PARITIES.indexOf(parities.toString())
        val ns1 = UPCE_NS0_PARITIES.map { p -> p.map { if (it == 'E') 'O' else 'E' }.joinToString("") }.indexOf(parities.toString())
        val (numberSystem, check) = when {
            ns0 >= 0 -> 0 to ns0
            ns1 >= 0 -> 1 to ns1
            else -> fail("no UPC-E number system and check digit have the parities $parities")
        }
        val upce = "$numberSystem$digits$check"
        checkDigitHolds(expand(upce))
        return upce
    }

    /** Textbook UPC-E zero suppression, written independently of the encoder's port. */
    private fun expand(upce: String): String {
        val d = upce.substring(1, 7)
        val body = when (d[5]) {
            '0', '1', '2' -> d.substring(0, 2) + d[5] + "0000" + d.substring(2, 5)
            '3' -> d.substring(0, 3) + "00000" + d.substring(3, 5)
            '4' -> d.substring(0, 4) + "00000" + d[4]
            else -> d.substring(0, 5) + "0000" + d[5]
        }
        return "${upce[0]}$body${upce[7]}"
    }

    /** Asserts the GS1 check: the weighted sum (1 on the check digit, then 3, 1, 3, … leftwards) is a multiple of 10. */
    private fun checkDigitHolds(digits: String) {
        val sum = digits.reversed().withIndex().sumOf { (i, c) -> (c - '0') * if (i % 2 == 0) 1 else 3 }
        assertEquals(0, sum % 10, "check digit of $digits")
    }

    private fun leftDigit(code: String, what: String): Pair<Int, Char> {
        val l = L.indexOf(code)
        if (l >= 0) return l to 'L'
        val g = G.indexOf(code)
        if (g >= 0) return g to 'G'
        fail("$what: $code is neither an L nor a G code")
    }

    private fun rightDigit(code: String, what: String): String {
        val r = R.indexOf(code)
        if (r < 0) fail("$what: $code is not an R code")
        return r.toString()
    }

    private fun expect(bits: String, at: Int, pattern: String, what: String) {
        assertEquals(pattern, bits.substring(at, at + pattern.length), what)
    }
}
