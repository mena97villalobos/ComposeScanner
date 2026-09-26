/*
 * Copyright 2018 ZXing authors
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
 * core/src/test/java/com/google/zxing/common/reedsolomon/GenericGFPolyTestCase.java at tag
 * zxing-3.5.4 (f651b0a0). Changes: testZero and testEvaluate ported (the polynomial toString is not
 * ported); field-table and polynomial arithmetic checks added.
 */
package com.mena97villalobos.scanner.encoding.common

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GenericGFTest {

    private val allFields = listOf(
        Fields.QR_256, Fields.DM_256, Fields.AZTEC_6, Fields.AZTEC_10, Fields.AZTEC_12, Fields.AZTEC_PARAM,
    )

    // --- ported from GenericGFPolyTestCase ---

    @Test
    fun testZero() {
        val field = Fields.QR_256
        assertContentEquals(field.zero.getCoefficients(), field.buildMonomial(1, 0).getCoefficients())
        assertContentEquals(field.zero.getCoefficients(), field.buildMonomial(1, 2).multiply(0).getCoefficients())
    }

    @Test
    fun testEvaluate() {
        assertEquals(3, Fields.QR_256.buildMonomial(0, 3).evaluateAt(0))
    }

    // --- field tables ---

    @Test
    fun fieldParameters() {
        assertEquals(listOf(0x11D, 0x12D, 0x43, 0x409, 0x1069, 0x13), allFields.map { it.primitive })
        assertEquals(listOf(256, 256, 64, 1024, 4096, 16), allFields.map { it.size })
        assertEquals(listOf(0, 1, 1, 1, 1, 1), allFields.map { it.generatorBase })
        assertEquals("GF(0x11d,256)", Fields.QR_256.toString())
    }

    @Test
    fun alphaIsPrimitiveInEveryField() {
        // α^0..α^(size-2) must enumerate every non-zero element exactly once.
        for (field in allFields) {
            val seen = (0 until field.size - 1).map { field.exp(it) }.toSet()
            assertEquals(field.size - 1, seen.size, "$field")
            assertTrue(0 !in seen, "$field")
        }
    }

    @Test
    fun knownPowers() {
        // α^8 reduced by the primitive polynomial.
        assertEquals(0x1D, Fields.QR_256.exp(8))
        assertEquals(0x2D, Fields.DM_256.exp(8))
        assertEquals(0x03, Fields.AZTEC_6.exp(6))
        assertEquals(0x03, Fields.AZTEC_PARAM.exp(4))
        assertEquals(0x09, Fields.AZTEC_10.exp(10))
        assertEquals(0x69, Fields.AZTEC_12.exp(12))
    }

    @Test
    fun logInvertsExp() {
        for (field in allFields) {
            for (a in 1 until field.size) {
                assertEquals(a, field.exp(field.log(a)), "$field a=$a")
            }
        }
    }

    @Test
    fun multiplicationAndInverse() {
        for (field in listOf(Fields.AZTEC_PARAM, Fields.AZTEC_6, Fields.QR_256)) {
            for (a in 0 until field.size) {
                assertEquals(0, field.multiply(a, 0))
                if (a != 0) assertEquals(1, field.multiply(a, field.inverse(a)), "$field a=$a")
                for (b in 0 until field.size) {
                    assertEquals(field.multiply(a, b), field.multiply(b, a))
                    assertEquals(slowMultiply(field, a, b), field.multiply(a, b), "$field $a*$b")
                }
            }
        }
    }

    @Test
    fun zeroHasNoLogAndNoInverse() {
        assertFailsWith<IllegalArgumentException> { Fields.QR_256.log(0) }
        assertFailsWith<ArithmeticException> { Fields.QR_256.inverse(0) }
    }

    // --- polynomials ---

    @Test
    fun leadingZerosAreStripped() {
        val p = GenericGFPoly(Fields.QR_256, intArrayOf(0, 0, 5, 1))
        assertEquals(1, p.degree)
        assertContentEquals(intArrayOf(5, 1), p.getCoefficients())
        assertTrue(GenericGFPoly(Fields.QR_256, intArrayOf(0, 0, 0)).isZero)
    }

    @Test
    fun divisionReconstructsTheDividend() {
        val field = Fields.DM_256
        val a = GenericGFPoly(field, intArrayOf(7, 0, 200, 13, 99, 1, 250))
        val b = GenericGFPoly(field, intArrayOf(3, 17, 45))
        val (quotient, remainder) = a.divide(b)
        assertTrue(remainder.degree < b.degree)
        assertContentEquals(a.getCoefficients(), quotient.multiply(b).addOrSubtract(remainder).getCoefficients())
    }

    @Test
    fun polynomialsAreImmutable() {
        val coefficients = intArrayOf(1, 2, 3)
        val p = GenericGFPoly(Fields.QR_256, coefficients)
        coefficients[0] = 9
        p.getCoefficients()[1] = 9
        assertContentEquals(intArrayOf(1, 2, 3), p.getCoefficients())
    }

    /** Carry-less multiplication reduced by the primitive polynomial, independent of the tables. */
    private fun slowMultiply(field: GenericGF, a: Int, b: Int): Int {
        var result = 0
        var x = a
        var y = b
        while (y != 0) {
            if (y and 1 != 0) result = result xor x
            y = y shr 1
            x = x shl 1
            if (x >= field.size) x = x xor field.primitive
        }
        return result
    }
}
