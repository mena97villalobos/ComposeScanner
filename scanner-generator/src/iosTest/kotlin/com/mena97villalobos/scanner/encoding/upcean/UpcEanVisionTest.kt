package com.mena97villalobos.scanner.encoding.upcean

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.VisionOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test

/**
 * Apple Vision as the independent oracle (spec F.3): the known-answer vectors and 50 seeded symbols
 * per format decode to `encodedContents` (UPC-A is read by Vision as EAN-13, so as `"0" + 12`
 * digits; [VisionOracle.assertDecodes] expects that). The tests are no-ops unless Vision works in
 * this process (a booted simulator run with `-Pscanner.iosSimulator=<UDID>`), where they are
 * mandatory.
 */
class UpcEanVisionTest {

    private fun assertVisionReads(matrix: BarcodeMatrix) {
        VisionOracle.assertDecodes(matrix, matrix.encodedContents ?: error("linear symbols carry their contents"))
    }

    @Test
    fun specVectorsDecode() {
        if (!VisionOracle.availableOrSkip()) return
        val vectors = listOf(
            BarcodeFormat.EAN_13 to "590123412345", BarcodeFormat.EAN_13 to "4006381333931",
            BarcodeFormat.EAN_8 to "9638507", BarcodeFormat.UPC_A to "03600029145",
            BarcodeFormat.UPC_A to "12345678901", BarcodeFormat.UPC_E to "0123450",
            BarcodeFormat.UPC_E to "0123453", BarcodeFormat.UPC_E to "0123454", BarcodeFormat.UPC_E to "0123456",
            BarcodeFormat.UPC_E to "0543213", BarcodeFormat.UPC_E to "1123456", BarcodeFormat.UPC_E to "05096893",
        )
        for ((format, contents) in vectors) {
            assertVisionReads(encodeBarcode(contents, format).assertSuccess("$format $contents"))
        }
    }

    private fun seeded(format: BarcodeFormat, seed: Long, data: (SeededInputs) -> String) {
        if (!VisionOracle.availableOrSkip()) return
        withSeed(seed) { inputs ->
            repeat(SYMBOLS_PER_FORMAT) {
                assertVisionReads(encodeBarcode(data(inputs), format).assertSuccess("$format"))
            }
        }
    }

    @Test
    fun seededEan13Decode() = seeded(BarcodeFormat.EAN_13, 0x5EED_2513) { it.digits(12) }

    @Test
    fun seededEan8Decode() = seeded(BarcodeFormat.EAN_8, 0x5EED_2508) { it.digits(7) }

    @Test
    fun seededUpcADecode() = seeded(BarcodeFormat.UPC_A, 0x5EED_250A) { it.digits(11) }

    @Test
    fun seededUpcEDecode() = seeded(BarcodeFormat.UPC_E, 0x5EED_250E) { it.pick(listOf("0", "1")) + it.digits(6) }

    private companion object {
        const val SYMBOLS_PER_FORMAT = 50
    }
}
