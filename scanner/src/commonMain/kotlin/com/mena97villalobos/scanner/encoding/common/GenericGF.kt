/*
 * Copyright 2007 ZXing authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modifications Copyright 2026 Bryan Mena: ported to Kotlin Multiplatform from zxing/zxing
 * core/src/main/java/com/google/zxing/common/reedsolomon/GenericGF.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: Kotlin class with read-only tables; the field constants moved to the Fields object.
 */
package com.mena97villalobos.scanner.encoding.common

/**
 * Arithmetic over the Galois field GF([size]) defined by the [primitive] polynomial, whose bits are
 * the coefficients (least-significant bit = constant term). The exp/log tables are built once in
 * the constructor and never mutated, so an instance is safe to share between threads.
 *
 * @property primitive the irreducible polynomial, as bits.
 * @property size the field size, a power of two.
 * @property generatorBase the exponent b of the first Reed-Solomon generator root: g(x) =
 *   (x + α^b)(x + α^(b+1))…; 0 for QR codes and 1 for every other symbology.
 */
internal class GenericGF(val primitive: Int, val size: Int, val generatorBase: Int) {

    private val expTable = IntArray(size)
    private val logTable = IntArray(size)

    init {
        var x = 1
        for (i in 0 until size) {
            expTable[i] = x
            x *= 2 // 2 (the polynomial x) is a primitive element
            if (x >= size) {
                x = x xor primitive
                x = x and (size - 1)
            }
        }
        for (i in 0 until size - 1) {
            logTable[expTable[i]] = i
        }
        // logTable[0] == 0 but this should never be used
    }

    /** The zero polynomial over this field. */
    val zero: GenericGFPoly = GenericGFPoly(this, intArrayOf(0))

    /** The constant polynomial 1 over this field. */
    val one: GenericGFPoly = GenericGFPoly(this, intArrayOf(1))

    /** Returns the monomial [coefficient] · x^[degree]. */
    fun buildMonomial(degree: Int, coefficient: Int): GenericGFPoly {
        require(degree >= 0)
        if (coefficient == 0) {
            return zero
        }
        val coefficients = IntArray(degree + 1)
        coefficients[0] = coefficient
        return GenericGFPoly(this, coefficients)
    }

    /** Returns 2 (the primitive element α) to the power [a] in GF(size). */
    fun exp(a: Int): Int = expTable[a]

    /** Returns the base-2 (α) logarithm of [a] in GF(size); [a] must not be 0. */
    fun log(a: Int): Int {
        require(a != 0)
        return logTable[a]
    }

    /** Returns the multiplicative inverse of [a]; [a] must not be 0. */
    fun inverse(a: Int): Int {
        if (a == 0) {
            throw ArithmeticException()
        }
        return expTable[size - logTable[a] - 1]
    }

    /** Returns the product of [a] and [b] in GF(size). */
    fun multiply(a: Int, b: Int): Int {
        if (a == 0 || b == 0) {
            return 0
        }
        return expTable[(logTable[a] + logTable[b]) % (size - 1)]
    }

    override fun toString(): String = "GF(0x${primitive.toString(16)},$size)"

    companion object {
        /** Addition and subtraction, which are the same operation (XOR) in GF(2^m). */
        fun addOrSubtract(a: Int, b: Int): Int = a xor b
    }
}

/** The fields used by the symbologies. Each is immutable and shared. */
internal object Fields {
    /** x^8 + x^4 + x^3 + x^2 + 1, generator base 0: QR codes. */
    val QR_256: GenericGF = GenericGF(0b100011101, 256, 0)

    /** x^8 + x^5 + x^3 + x^2 + 1, generator base 1: Data Matrix and 8-bit Aztec words. */
    val DM_256: GenericGF = GenericGF(0b100101101, 256, 1)

    /** x^6 + x + 1: 6-bit Aztec data words. */
    val AZTEC_6: GenericGF = GenericGF(0b1000011, 64, 1)

    /** x^10 + x^3 + 1: 10-bit Aztec data words. */
    val AZTEC_10: GenericGF = GenericGF(0b10000001001, 1024, 1)

    /** x^12 + x^6 + x^5 + x^3 + 1: 12-bit Aztec data words. */
    val AZTEC_12: GenericGF = GenericGF(0b1000001101001, 4096, 1)

    /** x^4 + x + 1: the Aztec mode message. */
    val AZTEC_PARAM: GenericGF = GenericGF(0b10011, 16, 1)
}
