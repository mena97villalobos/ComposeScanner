package com.mena97villalobos.scanner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class FormatNormalizationTest {

    @Test
    fun emptyFilterFallsBackToEveryFormat() {
        // Regression: an empty list used to mean "scan everything" on Android and "scan nothing"
        // on iOS. Both platforms now receive the same non-empty list.
        assertEquals(BarcodeFormat.allFormats, normalizeFormats(emptyList()))
    }

    @Test
    fun unknownIsStrippedBecauseNoPlatformAcceptsItAsAFilter() {
        val normalized = normalizeFormats(listOf(BarcodeFormat.QR_CODE, BarcodeFormat.UNKNOWN))
        assertEquals(listOf(BarcodeFormat.QR_CODE), normalized)
        assertFalse(BarcodeFormat.UNKNOWN in normalized)
    }

    @Test
    fun aFilterOfOnlyUnknownFallsBackToEveryFormat() {
        assertEquals(BarcodeFormat.allFormats, normalizeFormats(listOf(BarcodeFormat.UNKNOWN)))
    }

    @Test
    fun duplicatesAreCollapsed() {
        val normalized = normalizeFormats(
            listOf(BarcodeFormat.QR_CODE, BarcodeFormat.QR_CODE, BarcodeFormat.EAN_13)
        )
        assertEquals(listOf(BarcodeFormat.QR_CODE, BarcodeFormat.EAN_13), normalized)
    }

    @Test
    fun callerOrderIsPreserved() {
        val requested = listOf(BarcodeFormat.AZTEC, BarcodeFormat.EAN_8, BarcodeFormat.CODE_39)
        assertEquals(requested, normalizeFormats(requested))
    }

    @Test
    fun anAlreadyValidFilterIsUnchanged() {
        assertEquals(BarcodeFormat.all2D, normalizeFormats(BarcodeFormat.all2D))
    }
}
