package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.testing.toRowHex
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The golden symbols, on every platform: the same input gives the same modules on the JVM and on
 * iOS. The goldens were produced by `DataMatrixGoldenDump` on the JVM after the encoder passed
 * bit-exact parity with ZXing 3.5.4.
 */
class DataMatrixGoldenTest {

    @Test
    fun everyInputHasOneGolden() {
        assertEquals(DM_GOLDEN_INPUTS.map { it.label }, DM_GOLDENS.map { it.label })
    }

    @Test
    fun encoderReproducesTheGoldens() {
        val goldens = DM_GOLDENS.associateBy { it.label }
        for (input in DM_GOLDEN_INPUTS) {
            val expected = goldens.getValue(input.label)
            val matrix = encodeDataMatrix(input.symbolInput(), input.options())
            assertEquals(BarcodeFormat.DATA_MATRIX, matrix.format)
            assertEquals(expected.width to expected.height, matrix.width to matrix.height, input.label)
            assertEquals(expected.rows, matrix.toRowHex(), input.label)
        }
    }
}
