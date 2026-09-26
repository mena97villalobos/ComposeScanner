package com.mena97villalobos.scanner.encoding

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Pdf417Options
import com.mena97villalobos.scanner.QrCodeOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OptionsValidationTest {

    private fun qr(min: Int, max: Int) = BarcodeOptions(qrCode = QrCodeOptions(minVersion = min, maxVersion = max))
    private fun aztec(percent: Int = 33, form: AztecForm = AztecForm.AUTO, layers: Int = 0) =
        BarcodeOptions(aztec = AztecOptions(percent, form, layers))
    private fun pdf(level: Int? = null, columns: Int? = null, rowHeight: Int = 3) =
        BarcodeOptions(pdf417 = Pdf417Options(level, columns, rowHeight = rowHeight))

    private fun rejectedOption(format: BarcodeFormat, options: BarcodeOptions): String {
        val error = assertNotNull(validateOptions(format, options), "expected an InvalidOption")
        assertEquals(format, error.format)
        assertTrue(error.reason.isNotBlank())
        return error.option
    }

    @Test
    fun defaultsAreValidForEveryFormat() {
        for (format in BarcodeFormat.entries) assertNull(validateOptions(format, BarcodeOptions.Default), "$format")
    }

    @Test
    fun qrVersionBounds() {
        assertNull(validateOptions(BarcodeFormat.QR_CODE, qr(1, 40)))
        assertNull(validateOptions(BarcodeFormat.QR_CODE, qr(7, 7)))
        assertEquals("qrCode.minVersion", rejectedOption(BarcodeFormat.QR_CODE, qr(0, 40)))
        assertEquals("qrCode.minVersion", rejectedOption(BarcodeFormat.QR_CODE, qr(41, 41)))
        assertEquals("qrCode.maxVersion", rejectedOption(BarcodeFormat.QR_CODE, qr(1, 41)))
        assertEquals("qrCode.maxVersion", rejectedOption(BarcodeFormat.QR_CODE, qr(1, 0)))
        assertEquals("qrCode.minVersion", rejectedOption(BarcodeFormat.QR_CODE, qr(5, 4)))
    }

    @Test
    fun aztecErrorCorrectionPercent() {
        assertNull(validateOptions(BarcodeFormat.AZTEC, aztec(percent = 5)))
        assertNull(validateOptions(BarcodeFormat.AZTEC, aztec(percent = 95)))
        assertEquals("aztec.errorCorrectionPercent", rejectedOption(BarcodeFormat.AZTEC, aztec(percent = 4)))
        assertEquals("aztec.errorCorrectionPercent", rejectedOption(BarcodeFormat.AZTEC, aztec(percent = 96)))
    }

    @Test
    fun aztecLayers() {
        assertNull(validateOptions(BarcodeFormat.AZTEC, aztec(form = AztecForm.COMPACT, layers = 0)))
        assertNull(validateOptions(BarcodeFormat.AZTEC, aztec(form = AztecForm.COMPACT, layers = 4)))
        assertNull(validateOptions(BarcodeFormat.AZTEC, aztec(form = AztecForm.FULL_RANGE, layers = 1)))
        assertNull(validateOptions(BarcodeFormat.AZTEC, aztec(form = AztecForm.FULL_RANGE, layers = 32)))
        assertEquals("aztec.layers", rejectedOption(BarcodeFormat.AZTEC, aztec(form = AztecForm.AUTO, layers = 1)))
        assertEquals("aztec.layers", rejectedOption(BarcodeFormat.AZTEC, aztec(form = AztecForm.COMPACT, layers = 5)))
        assertEquals("aztec.layers", rejectedOption(BarcodeFormat.AZTEC, aztec(form = AztecForm.FULL_RANGE, layers = 33)))
        assertEquals("aztec.layers", rejectedOption(BarcodeFormat.AZTEC, aztec(form = AztecForm.FULL_RANGE, layers = -1)))
    }

    @Test
    fun pdf417Ranges() {
        assertNull(validateOptions(BarcodeFormat.PDF_417, pdf(level = 0, columns = 1, rowHeight = 3)))
        assertNull(validateOptions(BarcodeFormat.PDF_417, pdf(level = 8, columns = 30, rowHeight = 10)))
        assertEquals("pdf417.errorCorrectionLevel", rejectedOption(BarcodeFormat.PDF_417, pdf(level = -1)))
        assertEquals("pdf417.errorCorrectionLevel", rejectedOption(BarcodeFormat.PDF_417, pdf(level = 9)))
        assertEquals("pdf417.dataColumns", rejectedOption(BarcodeFormat.PDF_417, pdf(columns = 0)))
        assertEquals("pdf417.dataColumns", rejectedOption(BarcodeFormat.PDF_417, pdf(columns = 31)))
        assertEquals("pdf417.rowHeight", rejectedOption(BarcodeFormat.PDF_417, pdf(rowHeight = 2)))
        assertEquals("pdf417.rowHeight", rejectedOption(BarcodeFormat.PDF_417, pdf(rowHeight = 11)))
    }

    @Test
    fun onlyTheRequestedFormatsOptionsAreValidated() {
        val everythingInvalid = BarcodeOptions(
            qrCode = QrCodeOptions(minVersion = 0, maxVersion = 99),
            aztec = AztecOptions(errorCorrectionPercent = 1, form = AztecForm.AUTO, layers = 7),
            pdf417 = Pdf417Options(errorCorrectionLevel = 42, dataColumns = 0, rowHeight = 0),
        )
        for (format in BarcodeFormat.entries - setOf(BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417)) {
            assertNull(validateOptions(format, everythingInvalid), "$format")
        }
        assertEquals("qrCode.minVersion", rejectedOption(BarcodeFormat.QR_CODE, everythingInvalid))
        assertEquals("aztec.errorCorrectionPercent", rejectedOption(BarcodeFormat.AZTEC, everythingInvalid))
        assertEquals("pdf417.errorCorrectionLevel", rejectedOption(BarcodeFormat.PDF_417, everythingInvalid))
    }
}
