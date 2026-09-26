package com.mena97villalobos.scanner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BarcodeFormatTest {

    @Test
    fun allFormatsIsExactlyOneDimensionalPlusTwoDimensional() {
        assertEquals(BarcodeFormat.all1D + BarcodeFormat.all2D, BarcodeFormat.allFormats)
    }

    @Test
    fun formatSubsetsContainNoDuplicates() {
        assertEquals(BarcodeFormat.all1D.size, BarcodeFormat.all1D.distinct().size)
        assertEquals(BarcodeFormat.all2D.size, BarcodeFormat.all2D.distinct().size)
        assertEquals(BarcodeFormat.allFormats.size, BarcodeFormat.allFormats.distinct().size)
    }

    @Test
    fun oneDimensionalAndTwoDimensionalDoNotOverlap() {
        assertTrue(BarcodeFormat.all1D.intersect(BarcodeFormat.all2D.toSet()).isEmpty())
    }

    @Test
    fun unknownIsNeverOfferedAsAFilter() {
        assertFalse(BarcodeFormat.UNKNOWN in BarcodeFormat.allFormats)
        assertFalse(BarcodeFormat.UNKNOWN in BarcodeFormat.all1D)
        assertFalse(BarcodeFormat.UNKNOWN in BarcodeFormat.all2D)
    }

    @Test
    fun allFormatsCoversEveryEnumEntryExceptUnknown() {
        val expected = BarcodeFormat.entries.filter { it != BarcodeFormat.UNKNOWN }
        assertEquals(expected.toSet(), BarcodeFormat.allFormats.toSet())
    }
}
