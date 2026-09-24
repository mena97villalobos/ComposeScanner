package com.mena97villalobos.scanner.encoding.upcean

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.parseZxingOneD
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The encoder reproduces every [UpcEanGoldens] symbol module for module, on the JVM and on iOS
 * (the goldens are ZXing-verified by the host test `UpcEanGoldenDump`).
 */
class UpcEanGoldenTest {

    @Test
    fun everyGoldenIsReproduced() {
        for (golden in UpcEanGoldens.all) {
            val label = "${golden.format} ${golden.contents}"
            val matrix = encodeBarcode(golden.contents, golden.format).assertSuccess(label)
            val expected = parseZxingOneD(golden.modules, golden.format, trimQuietZone = false, encodedContents = golden.encodedContents)
            assertEquals(expected, matrix, label)
            assertEquals(golden.encodedContents, ReferenceUpcEanReader.read(matrix), label)
        }
    }

    @Test
    fun everyFormatHasFiveToTenGoldens() {
        val counts = UpcEanGoldens.all.groupingBy { it.format }.eachCount()
        for (format in listOf(BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E)) {
            assertEquals(true, (counts[format] ?: 0) in 5..10, "$format has ${counts[format] ?: 0} goldens")
        }
    }
}
