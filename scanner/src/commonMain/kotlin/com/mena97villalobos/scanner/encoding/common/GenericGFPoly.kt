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
 * core/src/main/java/com/google/zxing/common/reedsolomon/GenericGFPoly.java at tag zxing-3.5.4
 * (f651b0a0). Changes: Kotlin class; the coefficient array is copied defensively; toString omitted.
 */
package com.mena97villalobos.scanner.encoding.common

/**
 * A polynomial whose coefficients are elements of [field], stored from the most significant
 * (highest-power) coefficient to the least significant. Instances are immutable.
 *
 * Much credit is due to William Rucklidge since portions of this code are an indirect port of his
 * C++ Reed-Solomon implementation.
 *
 * @property field the field the coefficients live in.
 */
internal class GenericGFPoly(val field: GenericGF, coefficients: IntArray) {

    private val coefficients: IntArray

    init {
        require(coefficients.isNotEmpty())
        val coefficientsLength = coefficients.size
        if (coefficientsLength > 1 && coefficients[0] == 0) {
            // Leading term must be non-zero for anything except the constant polynomial "0"
            var firstNonZero = 1
            while (firstNonZero < coefficientsLength && coefficients[firstNonZero] == 0) {
                firstNonZero++
            }
            this.coefficients = if (firstNonZero == coefficientsLength) {
                intArrayOf(0)
            } else {
                coefficients.copyOfRange(firstNonZero, coefficientsLength)
            }
        } else {
            this.coefficients = coefficients.copyOf()
        }
    }

    /** A copy of the coefficients, most significant first; the leading one is non-zero unless this is "0". */
    fun getCoefficients(): IntArray = coefficients.copyOf()

    /** The degree of this polynomial. */
    val degree: Int
        get() = coefficients.size - 1

    /** `true` if this is the monomial "0". */
    val isZero: Boolean
        get() = coefficients[0] == 0

    /** Returns the coefficient of the x^[degree] term. */
    fun getCoefficient(degree: Int): Int = coefficients[coefficients.size - 1 - degree]

    /** Returns this polynomial evaluated at [a]. */
    fun evaluateAt(a: Int): Int {
        if (a == 0) {
            // Just return the x^0 coefficient
            return getCoefficient(0)
        }
        if (a == 1) {
            // Just the sum of the coefficients
            var result = 0
            for (coefficient in coefficients) {
                result = GenericGF.addOrSubtract(result, coefficient)
            }
            return result
        }
        var result = coefficients[0]
        for (i in 1 until coefficients.size) {
            result = GenericGF.addOrSubtract(field.multiply(a, result), coefficients[i])
        }
        return result
    }

    /** Returns this + [other] (which is also this − [other]). */
    fun addOrSubtract(other: GenericGFPoly): GenericGFPoly {
        require(field == other.field) { "GenericGFPolys do not have same GenericGF field" }
        if (isZero) {
            return other
        }
        if (other.isZero) {
            return this
        }

        var smallerCoefficients = this.coefficients
        var largerCoefficients = other.coefficients
        if (smallerCoefficients.size > largerCoefficients.size) {
            val temp = smallerCoefficients
            smallerCoefficients = largerCoefficients
            largerCoefficients = temp
        }
        val sumDiff = IntArray(largerCoefficients.size)
        val lengthDiff = largerCoefficients.size - smallerCoefficients.size
        // Copy high-order terms only found in higher-degree polynomial's coefficients
        largerCoefficients.copyInto(sumDiff, 0, 0, lengthDiff)

        for (i in lengthDiff until largerCoefficients.size) {
            sumDiff[i] = GenericGF.addOrSubtract(smallerCoefficients[i - lengthDiff], largerCoefficients[i])
        }

        return GenericGFPoly(field, sumDiff)
    }

    /** Returns this × [other]. */
    fun multiply(other: GenericGFPoly): GenericGFPoly {
        require(field == other.field) { "GenericGFPolys do not have same GenericGF field" }
        if (isZero || other.isZero) {
            return field.zero
        }
        val aCoefficients = this.coefficients
        val aLength = aCoefficients.size
        val bCoefficients = other.coefficients
        val bLength = bCoefficients.size
        val product = IntArray(aLength + bLength - 1)
        for (i in 0 until aLength) {
            val aCoeff = aCoefficients[i]
            for (j in 0 until bLength) {
                product[i + j] = GenericGF.addOrSubtract(product[i + j], field.multiply(aCoeff, bCoefficients[j]))
            }
        }
        return GenericGFPoly(field, product)
    }

    /** Returns this × [scalar]. */
    fun multiply(scalar: Int): GenericGFPoly {
        if (scalar == 0) {
            return field.zero
        }
        if (scalar == 1) {
            return this
        }
        val size = coefficients.size
        val product = IntArray(size)
        for (i in 0 until size) {
            product[i] = field.multiply(coefficients[i], scalar)
        }
        return GenericGFPoly(field, product)
    }

    /** Returns this × [coefficient] · x^[degree]. */
    fun multiplyByMonomial(degree: Int, coefficient: Int): GenericGFPoly {
        require(degree >= 0)
        if (coefficient == 0) {
            return field.zero
        }
        val size = coefficients.size
        val product = IntArray(size + degree)
        for (i in 0 until size) {
            product[i] = field.multiply(coefficients[i], coefficient)
        }
        return GenericGFPoly(field, product)
    }

    /** Returns the quotient and the remainder of this ÷ [other]. */
    fun divide(other: GenericGFPoly): Pair<GenericGFPoly, GenericGFPoly> {
        require(field == other.field) { "GenericGFPolys do not have same GenericGF field" }
        require(!other.isZero) { "Divide by 0" }

        var quotient = field.zero
        var remainder = this

        val denominatorLeadingTerm = other.getCoefficient(other.degree)
        val inverseDenominatorLeadingTerm = field.inverse(denominatorLeadingTerm)

        while (remainder.degree >= other.degree && !remainder.isZero) {
            val degreeDifference = remainder.degree - other.degree
            val scale = field.multiply(remainder.getCoefficient(remainder.degree), inverseDenominatorLeadingTerm)
            val term = other.multiplyByMonomial(degreeDifference, scale)
            val iterationQuotient = field.buildMonomial(degreeDifference, scale)
            quotient = quotient.addOrSubtract(iterationQuotient)
            remainder = remainder.addOrSubtract(term)
        }

        return Pair(quotient, remainder)
    }
}
