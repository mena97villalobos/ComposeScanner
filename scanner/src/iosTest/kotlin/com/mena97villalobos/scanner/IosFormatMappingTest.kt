package com.mena97villalobos.scanner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeITF14Code
import platform.AVFoundation.AVMetadataObjectTypeInterleaved2of5Code
import platform.AVFoundation.AVMetadataObjectTypeQRCode

class IosFormatMappingTest {

    @Test
    fun everyFormatExceptCodabarRequestsAtLeastOneAvFoundationType() {
        BarcodeFormat.allFormats
            .filter { it != BarcodeFormat.CODABAR }
            .forEach { format ->
                assertTrue(
                    listOf(format).toAVFoundationTypes().isNotEmpty(),
                    "$format requests no AVFoundation metadata type"
                )
            }
    }

    @Test
    fun codabarRequestsNoAvFoundationTypeBecauseVisionHandlesIt() {
        assertTrue(listOf(BarcodeFormat.CODABAR).toAVFoundationTypes().isEmpty())
    }

    @Test
    fun unknownRequestsNoAvFoundationType() {
        assertTrue(listOf(BarcodeFormat.UNKNOWN).toAVFoundationTypes().isEmpty())
    }

    @Test
    fun requestedTypesAreDeduplicated() {
        // UPC_A and EAN_13 both map onto the EAN-13 type; requesting both must not duplicate it.
        val types = listOf(BarcodeFormat.UPC_A, BarcodeFormat.EAN_13).toAVFoundationTypes()
        assertEquals(types.size, types.distinct().size)
        assertEquals(listOf(AVMetadataObjectTypeEAN13Code), types)
    }

    @Test
    fun itfRequestsBothInterleavedAndItf14() {
        // Regression: only Interleaved2of5 was ever requested, which made the ITF14 branch of
        // String.toBarcodeFormat() unreachable dead code.
        val types = listOf(BarcodeFormat.ITF).toAVFoundationTypes()
        assertTrue(AVMetadataObjectTypeInterleaved2of5Code in types)
        assertTrue(AVMetadataObjectTypeITF14Code in types)
    }

    @Test
    fun bothItfTypesDecodeBackToItf() {
        assertEquals(BarcodeFormat.ITF, AVMetadataObjectTypeInterleaved2of5Code!!.toBarcodeFormat())
        assertEquals(BarcodeFormat.ITF, AVMetadataObjectTypeITF14Code!!.toBarcodeFormat())
    }

    @Test
    fun anUnrecognisedTypeBecomesUnknown() {
        assertEquals(BarcodeFormat.UNKNOWN, "org.example.not-a-symbology".toBarcodeFormat())
    }

    @Test
    fun qrCodeRoundTrips() {
        val types = listOf(BarcodeFormat.QR_CODE).toAVFoundationTypes()
        assertEquals(listOf(AVMetadataObjectTypeQRCode), types)
        assertEquals(BarcodeFormat.QR_CODE, types.single().toBarcodeFormat())
    }

    @Test
    fun upcAIsRecoveredWhenEan13WasNotRequested() {
        // AVFoundation reports UPC-A as a 13-digit EAN-13 with a leading zero. With EAN-13 absent
        // from the filter that payload is unambiguous, so it is reported as UPC-A in its
        // canonical 12-digit form.
        val (format, value) = resolveFormat(
            AVMetadataObjectTypeEAN13Code,
            "0012345678905",
            listOf(BarcodeFormat.UPC_A)
        )
        assertEquals(BarcodeFormat.UPC_A, format)
        assertEquals("012345678905", value)
    }

    @Test
    fun upcARecoveryIsSkippedWhenEan13WasAlsoRequested() {
        // Genuinely ambiguous — a real EAN-13 may also start with 0 — so it stays EAN-13.
        val (format, value) = resolveFormat(
            AVMetadataObjectTypeEAN13Code,
            "0012345678905",
            listOf(BarcodeFormat.UPC_A, BarcodeFormat.EAN_13)
        )
        assertEquals(BarcodeFormat.EAN_13, format)
        assertEquals("0012345678905", value)
    }

    @Test
    fun aGenuineEan13IsNeverRewritten() {
        val (format, value) = resolveFormat(
            AVMetadataObjectTypeEAN13Code,
            "9781234567897",
            listOf(BarcodeFormat.UPC_A)
        )
        assertEquals(BarcodeFormat.EAN_13, format)
        assertEquals("9781234567897", value)
    }

    @Test
    fun nonDigitPayloadsAreNeverTreatedAsUpcA() {
        val (format, _) = resolveFormat(
            AVMetadataObjectTypeEAN13Code,
            "0abcdefghijkl",
            listOf(BarcodeFormat.UPC_A)
        )
        assertEquals(BarcodeFormat.EAN_13, format)
    }

    @Test
    fun aNullTypeBecomesUnknown() {
        val (format, value) = resolveFormat(null, "whatever", BarcodeFormat.allFormats)
        assertEquals(BarcodeFormat.UNKNOWN, format)
        assertEquals("whatever", value)
    }

    @Test
    fun theDefaultFilterRequestsNoDuplicateTypes() {
        val types = BarcodeFormat.allFormats.toAVFoundationTypes()
        assertEquals(types.size, types.distinct().size)
        assertFalse(types.isEmpty())
    }
}
