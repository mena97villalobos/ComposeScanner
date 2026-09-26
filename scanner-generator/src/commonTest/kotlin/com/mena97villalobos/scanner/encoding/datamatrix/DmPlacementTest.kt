/*
 * Copyright 2006 Jeremias Maerki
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
 * core/src/test/java/com/google/zxing/datamatrix/encoder/PlacementTestCase.java at tag zxing-3.5.4
 * (f651b0a0), with DebugPlacement.java (Copyright 2006 Jeremias Maerki) from the same directory.
 * Changes: DebugPlacement's bit-field rows are built from DmPlacement.getBit.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

import kotlin.test.Test
import kotlin.test.assertEquals

/** ZXing's placement test: "AIMAIM" in the 12×12 mapping matrix of the 14×14 symbol. */
class DmPlacementTest {

    @Test
    fun testPlacement() {
        val codewords = unvisualize("66 74 78 66 74 78 129 56 35 102 192 96 226 100 156 1 107 221") // "AIMAIM" encoded
        val placement = DmPlacement(codewords, 12, 12)
        placement.place()
        val expected = arrayOf(
            "011100001111",
            "001010101000",
            "010001010100",
            "001010100010",
            "000111000100",
            "011000010100",
            "000100001101",
            "011000010000",
            "001100001101",
            "100010010111",
            "011101011010",
            "001011001010",
        )
        val actual = toBitFieldStringArray(placement)
        for (i in actual.indices) {
            assertEquals(expected[i], actual[i], "Row $i")
        }
    }

    private fun unvisualize(visualized: String): IntArray =
        visualized.split(' ').map { it.toInt() }.toIntArray()

    /** DebugPlacement.toBitFieldStringArray: one "0101…" string per row of the mapping matrix. */
    private fun toBitFieldStringArray(placement: DmPlacement): Array<String> =
        Array(placement.numrows) { row ->
            buildString { for (col in 0 until placement.numcols) append(if (placement.getBit(col, row)) '1' else '0') }
        }
}
