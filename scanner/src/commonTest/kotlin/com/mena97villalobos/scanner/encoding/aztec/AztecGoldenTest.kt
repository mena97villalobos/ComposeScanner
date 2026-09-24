// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.parseRowHex
import com.mena97villalobos.scanner.testing.toAsciiArt
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The golden symbols, checked on the JVM and on iOS so both platforms produce the same modules.
 * The goldens were generated on the JVM by `AztecGoldenDump` after bit-exact parity with ZXing.
 */
class AztecGoldenTest {

    @Test
    fun everyCaseHasAGolden() {
        assertEquals(AZTEC_GOLDEN_CASES.map { it.name }.toSet(), AZTEC_GOLDEN_ROWS.keys)
    }

    @Test
    fun goldensMatch() {
        for (case in AZTEC_GOLDEN_CASES) {
            val actual = case.encode().assertSuccess(case.name)
            val rows = AZTEC_GOLDEN_ROWS.getValue(case.name)
            val expected = parseRowHex(rows, rows.size, BarcodeFormat.AZTEC)
            assertEquals(expected.toAsciiArt(), actual.toAsciiArt(), case.name)
        }
    }
}
