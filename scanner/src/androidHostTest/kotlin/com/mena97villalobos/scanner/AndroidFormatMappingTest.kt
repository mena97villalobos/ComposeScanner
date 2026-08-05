package com.mena97villalobos.scanner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Android maps every symbology one-to-one onto an ML Kit constant, so the mapping must round-trip
 * exactly. (iOS cannot: UPC-A has no native AVFoundation type — see the iOS test suite.)
 */
class AndroidFormatMappingTest {

    @Test
    fun everySupportedFormatMapsToAnMlKitConstant() {
        BarcodeFormat.allFormats.forEach { format ->
            assertNotNull(format.toMlKitFormatOrNull(), "$format has no ML Kit constant")
        }
    }

    @Test
    fun unknownHasNoMlKitConstant() {
        assertNull(BarcodeFormat.UNKNOWN.toMlKitFormatOrNull())
    }

    @Test
    fun formatMappingRoundTrips() {
        BarcodeFormat.allFormats.forEach { format ->
            val mlKit = format.toMlKitFormatOrNull()
            assertNotNull(mlKit)
            assertEquals(format, mlKit.toBarcodeFormat(), "$format did not survive the round trip")
        }
    }

    @Test
    fun distinctFormatsMapToDistinctConstants() {
        val constants = BarcodeFormat.allFormats.mapNotNull { it.toMlKitFormatOrNull() }
        assertEquals(constants.size, constants.distinct().size)
    }

    @Test
    fun anUnrecognisedConstantBecomesUnknown() {
        assertEquals(BarcodeFormat.UNKNOWN, 0x7FFFFFFF.toBarcodeFormat())
    }
}
