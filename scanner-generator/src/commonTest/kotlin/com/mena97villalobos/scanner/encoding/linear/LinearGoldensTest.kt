package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertSuccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The encoders reproduce the committed [LinearGoldens] module for module. It runs on the JVM and
 * on iOS, so it also proves that both platforms produce identical symbols.
 */
class LinearGoldensTest {

    @Test
    fun everyGoldenIsReproduced() {
        for (golden in LinearGoldens.all) {
            val label = "${golden.format} golden \"${golden.encodedContents}\""
            val matrix = encodeBarcode(golden.contents, golden.format, golden.options).assertSuccess(label)
            assertEquals(golden.bits, matrix.rowBits(), label)
            assertEquals(golden.encodedContents, matrix.encodedContents, label)
            assertEquals(golden.bits.length, matrix.width, label)
        }
    }

    @Test
    fun goldensCoverEveryFormatOfThePackage() {
        val formats = listOf(
            BarcodeFormat.CODE_128,
            BarcodeFormat.CODE_39,
            BarcodeFormat.CODE_93,
            BarcodeFormat.CODABAR,
            BarcodeFormat.ITF,
        )
        for (format in formats) {
            val count = LinearGoldens.all.count { it.format == format }
            assertTrue(count in 5..10, "$format has $count goldens, expected 5 to 10")
        }
    }
}
