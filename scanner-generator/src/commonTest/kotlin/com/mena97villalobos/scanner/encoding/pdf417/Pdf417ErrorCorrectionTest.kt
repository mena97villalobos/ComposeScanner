package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class Pdf417ErrorCorrectionTest {

    @Test
    fun generatorVectorsMatchIsoAnnexF() {
        assertContentEquals(intArrayOf(27, 917), pdf417GeneratorCoefficients(0))
        assertContentEquals(intArrayOf(522, 568, 723, 809), pdf417GeneratorCoefficients(1))
        // Level 2 as printed in ISO/IEC 15438 Annex F (ZXing EC_COEFFICIENTS[2]).
        assertContentEquals(intArrayOf(237, 308, 436, 284, 646, 653, 428, 379), pdf417GeneratorCoefficients(2))
    }

    @Test
    fun everyGeneratorVanishesAtItsRoots() {
        for (level in 0..PDF417_MAX_EC_LEVEL) {
            val k = errorCorrectionCodewordCount(level)
            val coefficients = pdf417GeneratorCoefficients(level)
            assertEquals(k, coefficients.size, "level $level degree")
            var root = 1
            for (i in 1..k) {
                root = root * 3 % PDF417_MODULUS
                // g(root) with the omitted leading 1 · x^k
                var value = power(root, k)
                var xj = 1
                for (j in 0 until k) {
                    value = (value + coefficients[j] * xj) % PDF417_MODULUS
                    xj = xj * root % PDF417_MODULUS
                }
                assertEquals(0, value, "level $level: g(3^$i) != 0")
            }
        }
    }

    @Test
    fun errorCorrectionCodewordCountIsTwoToTheLevelPlusOne() {
        assertContentEquals(
            intArrayOf(2, 4, 8, 16, 32, 64, 128, 256, 512),
            IntArray(9) { errorCorrectionCodewordCount(it) },
        )
        assertFailsWith<IllegalArgumentException> { errorCorrectionCodewordCount(-1) }
        assertFailsWith<IllegalArgumentException> { errorCorrectionCodewordCount(9) }
    }

    @Test
    fun recommendedLevelFollowsTheIsoTable() {
        val expected = mapOf(
            1 to 2, 40 to 2, 41 to 3, 160 to 3, 161 to 4, 320 to 4, 321 to 5, 863 to 5, 864 to 5, 928 to 5,
        )
        for ((n, level) in expected) assertEquals(level, recommendedMinimumErrorCorrectionLevel(n), "n=$n")
        assertFailsWith<IllegalArgumentException> { recommendedMinimumErrorCorrectionLevel(0) }
    }

    @Test
    fun codewordsWithErrorCorrectionAreMultiplesOfTheGenerator() {
        // A PDF417 codeword sequence c₀…c_{n−1} (data then EC, c₀ highest power) must vanish at 3¹…3ᵏ.
        withSeed(0x417_0001) { inputs ->
            for (level in 0..PDF417_MAX_EC_LEVEL) {
                repeat(20) {
                    val k = errorCorrectionCodewordCount(level)
                    val data = IntArray(inputs.int(1..(PDF417_MAX_CODEWORDS - k))) { inputs.int(0..928) }
                    val all = data + generateErrorCorrection(data, level)
                    assertTrue(all.all { it in 0..928 })
                    var root = 1
                    for (i in 1..k) {
                        root = root * 3 % PDF417_MODULUS
                        var value = 0
                        for (c in all) value = (value * root + c) % PDF417_MODULUS
                        assertEquals(0, value, "level $level, ${data.size} data codewords: syndrome $i")
                    }
                }
            }
        }
    }

    @Test
    fun knownErrorCorrectionVectors() {
        // "PDF417": length descriptor 5, then text codewords 453 178 121 239 (ISO/IEC 15438's worked
        // example; level 1 gives 452 327 657 619). Levels 0 and 2 were checked against ZXing 3.5.4.
        val data = intArrayOf(5, 453, 178, 121, 239)
        assertContentEquals(intArrayOf(471, 661), generateErrorCorrection(data, 0))
        assertContentEquals(intArrayOf(452, 327, 657, 619), generateErrorCorrection(data, 1))
        assertContentEquals(intArrayOf(807, 896, 604, 841, 445, 798, 896, 674), generateErrorCorrection(data, 2))
        for (level in 0..PDF417_MAX_EC_LEVEL) {
            assertContentEquals(
                remainderEc(data, pdf417GeneratorCoefficients(level)),
                generateErrorCorrection(data, level),
                "level $level",
            )
        }
    }

    /** Independent long division: −(d(x)·x^k mod g(x)), highest power first. */
    private fun remainderEc(data: IntArray, coefficients: IntArray): IntArray {
        val k = coefficients.size
        val work = IntArray(data.size + k)
        data.copyInto(work)
        for (i in data.indices) {
            val lead = work[i]
            if (lead == 0) continue
            // subtract lead · g(x) aligned at i; g's coefficient of x^(k-j) is coefficients[k - j] (leading 1)
            for (j in 1..k) {
                work[i + j] = (work[i + j] - lead * coefficients[k - j]).mod(PDF417_MODULUS)
            }
            work[i] = 0
        }
        return IntArray(k) { (PDF417_MODULUS - work[data.size + it]) % PDF417_MODULUS }
    }

    private fun power(base: Int, exponent: Int): Int {
        var result = 1
        repeat(exponent) { result = result * base % PDF417_MODULUS }
        return result
    }
}
