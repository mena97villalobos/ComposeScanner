/*
 * Copyright 2008 ZXing authors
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
 * core/src/main/java/com/google/zxing/common/reedsolomon/ReedSolomonEncoder.java at tag zxing-3.5.4
 * (f651b0a0). Changes: top-level functions returning the EC words; the generator is rebuilt per
 * call (no shared cache); the remainder is computed by synthetic division instead of
 * GenericGFPoly.divide (same result, no per-step allocation).
 */
package com.mena97villalobos.scanner.encoding.common

/**
 * Returns the Reed-Solomon generator polynomial of [degree] over [field]:
 * g(x) = ∏ (x − α^(base+i)) for i = 0 until [degree], where base is [GenericGF.generatorBase].
 * Built fresh on every call; ZXing's shared `cachedGenerators` list is not ported because it is
 * mutable global state.
 */
internal fun reedSolomonGenerator(field: GenericGF, degree: Int): GenericGFPoly {
    var generator = field.one
    for (d in 1..degree) {
        generator = generator.multiply(GenericGFPoly(field, intArrayOf(1, field.exp(d - 1 + field.generatorBase))))
    }
    return generator
}

/**
 * Returns the [ecCount] error-correction words for [data] over [field]: the remainder of
 * data(x) · x^ecCount divided by [reedSolomonGenerator], highest power first, zero-padded on the
 * left to exactly [ecCount] words. Every data word must be in `0 until field.size`.
 *
 * The remainder is computed with a linear-feedback shift register (synthetic division), which
 * gives exactly the words ZXing's polynomial long division gives.
 *
 * @throws IllegalArgumentException if [ecCount] or [data] is empty.
 */
internal fun reedSolomonEncode(field: GenericGF, data: IntArray, ecCount: Int): IntArray {
    require(ecCount > 0) { "No error correction bytes" }
    require(data.isNotEmpty()) { "No data bytes provided" }
    // Monic, so generator[0] == 1 and generator[1..ecCount] are the feedback taps.
    val generator = reedSolomonGenerator(field, ecCount).getCoefficients()
    val ec = IntArray(ecCount)
    for (word in data) {
        val feedback = GenericGF.addOrSubtract(word, ec[0])
        for (i in 0 until ecCount - 1) {
            ec[i] = GenericGF.addOrSubtract(ec[i + 1], field.multiply(generator[i + 1], feedback))
        }
        ec[ecCount - 1] = field.multiply(generator[ecCount], feedback)
    }
    return ec
}
