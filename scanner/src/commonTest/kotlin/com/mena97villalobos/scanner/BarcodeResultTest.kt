package com.mena97villalobos.scanner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class BarcodeResultTest {

    @Test
    fun boundsAreOptional() {
        val result = BarcodeResult(rawValue = "9781234567897", format = BarcodeFormat.EAN_13)
        assertNull(result.bounds)
    }

    @Test
    fun resultsWithTheSamePayloadAreEqual() {
        val a = BarcodeResult("abc", BarcodeFormat.QR_CODE, BarcodeRect(0.5f, 0.5f))
        val b = BarcodeResult("abc", BarcodeFormat.QR_CODE, BarcodeRect(0.5f, 0.5f))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
    }

    @Test
    fun formatIsPartOfIdentity() {
        // The overlay keys detections by rawValue, so a value scanned as two different
        // symbologies must not silently compare equal.
        assertNotEquals(
            BarcodeResult("012345678905", BarcodeFormat.UPC_A),
            BarcodeResult("012345678905", BarcodeFormat.EAN_13)
        )
    }

    @Test
    fun barcodeRectCarriesANormalizedCentre() {
        val rect = BarcodeRect(centerX = 0.25f, centerY = 0.75f)
        assertEquals(0.25f, rect.centerX)
        assertEquals(0.75f, rect.centerY)
    }
}
