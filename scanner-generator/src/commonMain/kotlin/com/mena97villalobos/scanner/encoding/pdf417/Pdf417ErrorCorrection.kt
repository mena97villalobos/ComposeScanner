/*
 * Copyright 2006 Jeremias Maerki in part, and ZXing Authors in part
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modifications Copyright 2026 Bryan Mena: ported to Kotlin Multiplatform from zxing/zxing
 * core/src/main/java/com/google/zxing/pdf417/encoder/PDF417ErrorCorrection.java at tag zxing-3.5.4
 * (f651b0a0). Changes: EC_COEFFICIENTS are derived from the generator polynomial instead of being
 * a literal table; codewords are IntArrays; the recommended level returns 5 above 863 data
 * codewords instead of throwing (the encoder then falls back to a level that fits 928 codewords).
 */

/*
 * This file has been modified from its original form in Barcode4J.
 */

package com.mena97villalobos.scanner.encoding.pdf417

/** The modulus of PDF417 codeword arithmetic: codewords are the integers 0..928, i.e. GF(929). */
internal const val PDF417_MODULUS: Int = 929

/** The primitive element of GF(929) whose powers 3¹..3ᵏ are the roots of the EC generator. */
private const val GENERATOR_ROOT_BASE: Int = 3

/** The highest PDF417 error-correction level. */
internal const val PDF417_MAX_EC_LEVEL: Int = 8

/**
 * The generator coefficients per error-correction level, derived rather than copied (the
 * "Tables of coefficients" of ISO/IEC 15438 Annex F, ZXing's `EC_COEFFICIENTS`): for level L with
 * k = 2^(L+1), g(x) = ∏ᵢ₌₁ᵏ (x − 3ⁱ) mod 929, coefficients in ascending power with the leading 1
 * omitted. Level 0 is `[27, 917]`, level 1 `[522, 568, 723, 809]`. The JVM tests check all nine
 * levels against ZXing's literal table.
 */
private val EC_COEFFICIENTS: Array<IntArray> by lazy {
    Array(PDF417_MAX_EC_LEVEL + 1) { level -> deriveGeneratorCoefficients(errorCorrectionCodewordCount(level)) }
}

/**
 * Returns the coefficients of g(x) = ∏ᵢ₌₁ᵏ (x − 3ⁱ) mod 929 for k = [degree], ascending power,
 * without the leading 1 (so index j is the coefficient of xʲ).
 */
internal fun deriveGeneratorCoefficients(degree: Int): IntArray {
    // poly[j] is the coefficient of x^j; it starts as the constant 1 and gains one root per step.
    val poly = IntArray(degree + 1)
    poly[0] = 1
    var root = 1
    for (i in 1..degree) {
        root = root * GENERATOR_ROOT_BASE % PDF417_MODULUS
        // Multiply by (x - root), highest power first so each step still reads the old poly[j - 1].
        for (j in i downTo 0) {
            val shifted = if (j > 0) poly[j - 1] else 0
            poly[j] = (shifted - root * poly[j]).mod(PDF417_MODULUS)
        }
    }
    return poly.copyOf(degree)
}

/** The derived generator coefficients of [errorCorrectionLevel] (0..8), for tests. */
internal fun pdf417GeneratorCoefficients(errorCorrectionLevel: Int): IntArray =
    EC_COEFFICIENTS[errorCorrectionLevel].copyOf()

/**
 * Determines the number of error correction codewords for a specified error correction level:
 * 2^(level + 1).
 *
 * @param errorCorrectionLevel the error correction level (0-8)
 * @return the number of codewords generated for error correction
 */
internal fun errorCorrectionCodewordCount(errorCorrectionLevel: Int): Int {
    require(errorCorrectionLevel in 0..PDF417_MAX_EC_LEVEL) { "Error correction level must be between 0 and 8!" }
    return 1 shl (errorCorrectionLevel + 1)
}

/**
 * Returns the recommended minimum error correction level as described in annex E of
 * ISO/IEC 15438:2001(E): n ≤ 40 → 2, n ≤ 160 → 3, n ≤ 320 → 4, otherwise 5.
 *
 * ZXing throws above 863 codewords, where the table ends; the port returns 5 and lets the encoder
 * fall back to the highest level that still fits 928 codewords ([automaticErrorCorrectionLevel]).
 *
 * @param n the number of data codewords, including the symbol length descriptor
 * @return the recommended minimum error correction level
 */
internal fun recommendedMinimumErrorCorrectionLevel(n: Int): Int {
    require(n > 0) { "n must be > 0" }
    return when {
        n <= 40 -> 2
        n <= 160 -> 3
        n <= 320 -> 4
        else -> 5
    }
}

/**
 * Generates the error correction codewords according to 4.10 in ISO/IEC 15438:2001(E): the
 * remainder of the data polynomial times x^k divided by the level's generator, negated mod 929,
 * computed with ZXing's shift-register loop.
 *
 * @param dataCodewords the data codewords (symbol length descriptor, data and pad), each 0..928
 * @param errorCorrectionLevel the error correction level (0-8)
 * @return the error correction codewords, highest-order first
 */
internal fun generateErrorCorrection(dataCodewords: IntArray, errorCorrectionLevel: Int): IntArray {
    val k = errorCorrectionCodewordCount(errorCorrectionLevel)
    val coefficients = EC_COEFFICIENTS[errorCorrectionLevel]
    val e = IntArray(k)
    for (codeword in dataCodewords) {
        val t1 = (codeword + e[k - 1]) % PDF417_MODULUS
        for (j in k - 1 downTo 1) {
            val t2 = (t1 * coefficients[j]) % PDF417_MODULUS
            val t3 = PDF417_MODULUS - t2
            e[j] = (e[j - 1] + t3) % PDF417_MODULUS
        }
        val t2 = (t1 * coefficients[0]) % PDF417_MODULUS
        val t3 = PDF417_MODULUS - t2
        e[0] = t3 % PDF417_MODULUS
    }
    return IntArray(k) { i ->
        val value = e[k - 1 - i]
        if (value != 0) PDF417_MODULUS - value else 0
    }
}
