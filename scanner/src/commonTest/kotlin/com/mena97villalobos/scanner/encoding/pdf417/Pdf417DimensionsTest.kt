package com.mena97villalobos.scanner.encoding.pdf417

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Pdf417DimensionsTest {

    private val auto = Pdf417Dimensions.forDataColumns(null)

    @Test
    fun rowsAreTheCeilingOfCodewordsOverColumns() {
        for (total in 3..928) {
            for (c in 1..30) {
                val m = total - 1 - 2
                if (m < 0) continue
                assertEquals((total + c - 1) / c, calculateNumberOfRows(m, 2, c), "total $total, $c columns")
            }
        }
    }

    @Test
    fun padFillsTheSymbol() {
        assertEquals(0, getNumberOfPadCodewords(m = 5, k = 2, c = 2, r = 4))
        assertEquals(4, getNumberOfPadCodewords(m = 5, k = 8, c = 3, r = 6))
    }

    @Test
    fun everyAutomaticChoiceIsWithinIsoLimitsAndHoldsTheData() {
        for (level in 0..PDF417_MAX_EC_LEVEL) {
            val k = errorCorrectionCodewordCount(level)
            for (m in 1..(PDF417_MAX_CODEWORDS - 1 - k)) {
                val size = assertNotNull(determineDimensions(auto, m, k), "m=$m k=$k")
                assertTrue(size.columns in 1..30, "m=$m k=$k: $size")
                assertTrue(size.rows in 3..90, "m=$m k=$k: $size")
                assertTrue(size.columns * size.rows >= m + 1 + k, "m=$m k=$k: $size too small")
                assertTrue(size.columns * size.rows <= PDF417_MAX_CODEWORDS, "m=$m k=$k: $size too big")
            }
        }
    }

    @Test
    fun choiceIsTheColumnCountClosestToThreeToOne() {
        // Brute force with exact rationals: |(17c+69)·0.357/(2r) − 3| = |N| / (2000 r).
        for (level in listOf(0, 2, 5)) {
            val k = errorCorrectionCodewordCount(level)
            for (m in 1..(PDF417_MAX_CODEWORDS - 1 - k) step 7) {
                val size = assertNotNull(determineDimensions(auto, m, k))
                val best = size.let { abs(aspectRatioNumerator(it.columns, it.rows)).toDouble() / it.rows }
                for (c in 1..30) {
                    val r = calculateNumberOfRows(m, k, c)
                    if (r < 3 || r > 90 || c * r > PDF417_MAX_CODEWORDS) continue
                    val distance = abs(aspectRatioNumerator(c, r)).toDouble() / r
                    assertTrue(distance >= best, "m=$m k=$k: $c×$r is closer than $size")
                }
            }
        }
    }

    @Test
    fun tiesGoToTheLaterColumn() {
        // Search the whole automatic space for exact ties and check the later column wins.
        var ties = 0
        for (k in listOf(2, 4, 8, 16, 32, 64, 128, 256, 512)) {
            for (m in 1..(PDF417_MAX_CODEWORDS - 1 - k)) {
                var best: Pdf417Size? = null
                val candidates = (1..30).mapNotNull { c ->
                    val r = calculateNumberOfRows(m, k, c)
                    if (r < 3 || r > 90 || c * r > PDF417_MAX_CODEWORDS) null else Pdf417Size(c, r)
                }
                for (candidate in candidates) {
                    val current = best
                    if (current == null) {
                        best = candidate
                        continue
                    }
                    val lhs = abs(aspectRatioNumerator(candidate.columns, candidate.rows)) * current.rows
                    val rhs = abs(aspectRatioNumerator(current.columns, current.rows)) * candidate.rows
                    if (lhs == rhs) ties++
                    if (lhs <= rhs) best = candidate
                }
                // The loop in determineDimensions stops at the first column with < 3 rows; the
                // candidates above are all before it, because rows only fall as columns grow.
                assertEquals(best, determineDimensions(auto, m, k), "m=$m k=$k")
            }
        }
        println("PDF417 dimension ties in the automatic space: $ties")
    }

    @Test
    fun fixedColumnsUseThreeRowsWhenTheDataIsShort() {
        assertEquals(Pdf417Size(30, 3), determineDimensions(Pdf417Dimensions.forDataColumns(30), 2, 2))
        assertEquals(Pdf417Size(1, 3), determineDimensions(Pdf417Dimensions.forDataColumns(1), 0, 2))
    }

    @Test
    fun fixedColumnsThatCannotHoldTheDataGiveNull() {
        // 1 column holds at most 90 codewords.
        assertNull(determineDimensions(Pdf417Dimensions.forDataColumns(1), 80, 16))
        assertEquals(Pdf417Size(1, 90), determineDimensions(Pdf417Dimensions.forDataColumns(1), 81, 8))
        // 30 columns × 31 rows would be 930 codewords.
        assertNull(determineDimensions(Pdf417Dimensions.forDataColumns(30), 890, 16))
        assertEquals(Pdf417Size(30, 30), determineDimensions(Pdf417Dimensions.forDataColumns(30), 883, 16))
    }

    @Test
    fun neverMoreThan928Codewords() {
        for (c in 1..30) {
            val dims = Pdf417Dimensions.forDataColumns(c)
            for (total in 4..PDF417_MAX_CODEWORDS) {
                val size = determineDimensions(dims, total - 3, 2) ?: continue
                assertTrue(size.columns * size.rows <= PDF417_MAX_CODEWORDS, "$c columns, $total codewords: $size")
                assertTrue(size.columns * size.rows >= total, "$c columns, $total codewords: $size")
            }
        }
    }

    @Test
    fun tooFewRowsFallbackHoldsTheData() {
        // ZXing would return minCols × minRows = 1 × 7 for 29 codewords; the port widens to 5 × 7.
        assertEquals(Pdf417Size(5, 7), determineDimensions(Pdf417Dimensions(1, 30, 7, 7), 20, 8))
        // When minCols × minRows already fits, the fallback is ZXing's.
        assertEquals(Pdf417Size(5, 7), determineDimensions(Pdf417Dimensions(5, 30, 7, 7), 20, 8))
        // Nothing within maxCols fits minRows rows.
        assertNull(determineDimensions(Pdf417Dimensions(1, 2, 7, 7), 20, 8))
    }
}
