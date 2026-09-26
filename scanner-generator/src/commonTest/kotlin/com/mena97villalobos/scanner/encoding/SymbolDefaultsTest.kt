package com.mena97villalobos.scanner.encoding

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.QuietZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SymbolDefaultsTest {

    @Test
    fun recommendedQuietZones() {
        val expected = mapOf(
            BarcodeFormat.QR_CODE to QuietZone(4, 4, 4, 4),
            BarcodeFormat.DATA_MATRIX to QuietZone(2, 2, 2, 2),
            BarcodeFormat.AZTEC to QuietZone(2, 2, 2, 2),
            BarcodeFormat.PDF_417 to QuietZone(2, 2, 2, 2),
            BarcodeFormat.EAN_13 to QuietZone(11, 0, 7, 0),
            BarcodeFormat.EAN_8 to QuietZone(7, 0, 7, 0),
            BarcodeFormat.UPC_A to QuietZone(9, 0, 9, 0),
            BarcodeFormat.UPC_E to QuietZone(9, 0, 7, 0),
            BarcodeFormat.CODE_128 to QuietZone(10, 0, 10, 0),
            BarcodeFormat.CODE_39 to QuietZone(10, 0, 10, 0),
            BarcodeFormat.CODE_93 to QuietZone(10, 0, 10, 0),
            BarcodeFormat.CODABAR to QuietZone(10, 0, 10, 0),
            BarcodeFormat.ITF to QuietZone(10, 0, 10, 0),
            BarcodeFormat.UNKNOWN to QuietZone(0, 0, 0, 0),
        )
        assertEquals(BarcodeFormat.entries.toSet(), expected.keys)
        for ((format, zone) in expected) assertEquals(zone, recommendedQuietZone(format), "$format")
    }

    @Test
    fun linearFormatsHaveNoVerticalQuietZone() {
        for (format in BarcodeFormat.all1D) {
            val zone = recommendedQuietZone(format)
            assertEquals(0, zone.top, "$format")
            assertEquals(0, zone.bottom, "$format")
        }
    }

    @Test
    fun nominalBarHeights() {
        assertEquals(69, nominalBarHeight(BarcodeFormat.EAN_13, 95))
        assertEquals(55, nominalBarHeight(BarcodeFormat.EAN_8, 67))
        assertEquals(69, nominalBarHeight(BarcodeFormat.UPC_A, 95))
        assertEquals(69, nominalBarHeight(BarcodeFormat.UPC_E, 51))
        for (format in BarcodeFormat.all2D + BarcodeFormat.UNKNOWN) {
            assertEquals(0, nominalBarHeight(format, 21), "$format")
        }
    }

    @Test
    fun otherLinearFormatsUseFifteenPercentOfTheWidthWithAFloorOf32() {
        for (format in listOf(BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93,
            BarcodeFormat.CODABAR, BarcodeFormat.ITF)) {
            assertEquals(32, nominalBarHeight(format, 1), "$format")
            assertEquals(32, nominalBarHeight(format, 213), "$format") // ceil(31.95)
            assertEquals(33, nominalBarHeight(format, 214), "$format") // ceil(32.1)
            assertEquals(45, nominalBarHeight(format, 300), "$format") // exactly 45
            assertEquals(46, nominalBarHeight(format, 301), "$format") // ceil(45.15)
            assertEquals(120, nominalBarHeight(format, 800), "$format")
        }
    }

    @Test
    fun barcodeMatrixOfFillsTheQuietZone() {
        val modules = BooleanArray(6) { it % 2 == 0 }
        val matrix = barcodeMatrixOf(BarcodeFormat.CODE_128, 6, 1, modules, "AB")
        assertEquals(QuietZone(10, 0, 10, 0), matrix.quietZone)
        assertEquals(BarcodeFormat.CODE_128, matrix.format)
        assertEquals(6, matrix.width)
        assertEquals(1, matrix.height)
        assertEquals("AB", matrix.encodedContents)
        assertTrue(matrix[0, 0])
        assertFalse(matrix[1, 0])
        assertTrue(matrix.isLinear)
    }

    @Test
    fun barcodeMatrixOfRejectsAWrongModuleCount() {
        assertFailsWith<IllegalArgumentException> { barcodeMatrixOf(BarcodeFormat.QR_CODE, 3, 3, BooleanArray(8), null) }
        assertFailsWith<IllegalArgumentException> { barcodeMatrixOf(BarcodeFormat.QR_CODE, 0, 0, BooleanArray(0), null) }
    }

    @Test
    fun isLinearFormat() {
        assertEquals(BarcodeFormat.all1D.toSet(), BarcodeFormat.entries.filter { it.isLinearFormat }.toSet())
    }
}
