package com.mena97villalobos.scanner.encoding.upcean

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The ported EAN/UPC tables against the textbook GS1 codes of [ReferenceUpcEanReader] and against
 * their structural invariants. The host test `UpcEanZxingParityTest` also compares them with
 * ZXing's own arrays.
 */
class UpcEanTablesTest {

    private fun bits(modules: BooleanArray, count: Int): String =
        (0 until count).joinToString("") { if (modules[it]) "1" else "0" }

    @Test
    fun guardsAreTheStandardPatterns() {
        val row = BooleanArray(8)
        assertEquals(3, appendStartEndGuard(row, 0))
        assertEquals("101", bits(row, 3))
        assertEquals(5, appendMiddleGuard(row.also { it.fill(true) }, 0))
        assertEquals("01010", bits(row, 5))
        assertEquals(6, appendUpcEEndGuard(row.also { it.fill(true) }, 0))
        assertEquals("010101", bits(row, 6))
    }

    @Test
    fun digitCodesAreTheTextbookLGAndRCodes() {
        for (digit in 0..9) {
            val (l, g, r) = ReferenceUpcEanReader.codes(digit)
            val row = BooleanArray(7)
            assertEquals(7, appendLeftDigit(row, 0, digit, even = false))
            assertEquals(l, bits(row, 7), "L code of $digit")
            assertEquals(7, appendLeftDigit(row, 0, digit, even = true))
            assertEquals(g, bits(row, 7), "G code of $digit")
            assertEquals(7, appendRightDigit(row, 0, digit))
            assertEquals(r, bits(row, 7), "R code of $digit")
        }
    }

    @Test
    fun gPatternsAreTheReversedLPatterns() {
        for (digit in 0..9) {
            val l = lAndGPatternWidths(digit)
            assertEquals(4, l.size)
            assertEquals(7, l.sum(), "L widths of $digit")
            assertContentEquals(l.reversedArray(), lAndGPatternWidths(digit + 10), "G widths of $digit")
            // L codes (space first) have an odd number of dark modules, G codes an even number.
            assertEquals(1, (l[1] + l[3]) % 2, "L parity of $digit")
            assertEquals(0, (l[2] + l[0]) % 2, "G parity of $digit")
        }
    }

    @Test
    fun copiesOfTheWidthsCannotAlterTheTable() {
        val copy = lAndGPatternWidths(3)
        copy.fill(9)
        assertContentEquals(intArrayOf(1, 4, 1, 1), lAndGPatternWidths(3))
    }

    @Test
    fun ean13FirstDigitParitiesAreTheTextbookTable() {
        for (first in 0..9) {
            val sets = (0 until 6).joinToString("") { k ->
                if ((ean13FirstDigitParities(first) shr (5 - k) and 1) == 1) "G" else "L"
            }
            assertEquals(ReferenceUpcEanReader.EAN13_FIRST_DIGIT_SETS[first], sets, "first digit $first")
        }
    }

    @Test
    fun upcEParitiesAreTheTextbookTable() {
        for (check in 0..9) {
            val ns0 = (0 until 6).joinToString("") { k -> if ((upcEParities(0, check) shr (5 - k) and 1) == 1) "E" else "O" }
            assertEquals(ReferenceUpcEanReader.UPCE_NS0_PARITIES[check], ns0, "NS 0, check $check")
            // Number system 1 uses the complementary parities.
            assertEquals(0x3F, upcEParities(0, check) xor upcEParities(1, check), "NS 1, check $check")
        }
    }

    @Test
    fun parityPatternsAreDistinctAndBalanced() {
        val ean = (0..9).map { ean13FirstDigitParities(it) }
        assertEquals(10, ean.toSet().size)
        assertEquals(0, ean[0], "first digit 0 is all odd, as UPC-A")
        assertTrue(ean.drop(1).all { it.countOneBits() == 3 }, "first digits 1-9 use three G codes")
        val upcE = (0..1).flatMap { ns -> (0..9).map { upcEParities(ns, it) } }
        assertEquals(20, upcE.toSet().size, "each (number system, check digit) pair has its own parities")
        assertTrue(upcE.all { it.countOneBits() == 3 })
    }
}
