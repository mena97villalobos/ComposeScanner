package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Pdf417Options
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.VisionOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test

/**
 * Generated PDF417 symbols decoded by Apple Vision (`VNDetectBarcodesRequest` revision 2 on the
 * CPU), the oracle independent of ZXing. Needs a booted simulator
 * (`-Pscanner.iosSimulator=<UDID>`); otherwise every test is a logged no-op.
 */
class Pdf417VisionTest {

    private fun assertVisionDecodes(contents: String, options: BarcodeOptions = BarcodeOptions.Default) {
        val matrix = encodeBarcode(contents, BarcodeFormat.PDF_417, options).assertSuccess()
        VisionOracle.assertDecodes(matrix, contents)
    }

    private fun pdf417(options: Pdf417Options) = BarcodeOptions(pdf417 = options)

    @Test
    fun visionDecodesTheVectors() {
        if (!VisionOracle.availableOrSkip()) return
        assertVisionDecodes("PDF417")
        assertVisionDecodes("Hello, World!")
        assertVisionDecodes("PDF417 boarding pass sample 1234567890")
        assertVisionDecodes("12345678901234567890123456789012345678901234")
        assertVisionDecodes("a;b<c>d@e[f]g_h`i~j!k{l}m|n\"o'p(q)r?s")
        assertVisionDecodes("Line 1\nLine 2\tTab\r\nEnd")
        assertVisionDecodes("Error correction level 0", pdf417(Pdf417Options(errorCorrectionLevel = 0)))
        assertVisionDecodes("Error correction level 8", pdf417(Pdf417Options(errorCorrectionLevel = 8)))
        assertVisionDecodes("One column", pdf417(Pdf417Options(dataColumns = 1)))
        assertVisionDecodes("Thirty columns, three rows", pdf417(Pdf417Options(dataColumns = 30)))
        assertVisionDecodes("Row height 10", pdf417(Pdf417Options(rowHeight = 10)))
        assertVisionDecodes("Mixed 0123456789012 text and control bytes \u0001\u0002 end")
        assertVisionDecodes("The quick brown fox jumps over the lazy dog. ".repeat(20))
    }

    @Test
    fun visionDecodesEci26() {
        if (!VisionOracle.availableOrSkip()) return
        assertVisionDecodes("héllo 日本 😀")
    }

    @Test
    fun visionDecodesEci3() {
        if (!VisionOracle.availableOrSkip()) return
        assertVisionDecodes("Ünïcödé ÿ", BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1))
    }

    @Test
    fun visionDecodesCompactPdf417() {
        if (!VisionOracle.availableOrSkip()) return
        assertVisionDecodes("Compact PDF417", pdf417(Pdf417Options(compact = true)))
    }

    @Test
    fun visionDecodesGoldens() {
        if (!VisionOracle.availableOrSkip()) return
        for (golden in PDF417_GOLDEN_INPUTS) {
            val text = golden.text ?: continue // Vision reports bytes as a string; binary is left to ZXing
            VisionOracle.assertDecodes(golden.encode().assertSuccess(golden.name), text)
        }
    }

    @Test
    fun visionDecodesSeededInputs() {
        if (!VisionOracle.availableOrSkip()) return
        withSeed(0x417_0401) { inputs ->
            repeat(50) { i ->
                val contents = when (i % 3) {
                    0 -> inputs.printableAscii(inputs.int(1..100))
                    1 -> inputs.digits(inputs.int(1..150))
                    else -> inputs.unicode(inputs.int(1..30))
                }
                val options = Pdf417Options(
                    errorCorrectionLevel = if (inputs.random.nextBoolean()) null else inputs.int(0..6),
                    dataColumns = if (inputs.random.nextBoolean()) null else inputs.int(2..20),
                    rowHeight = inputs.int(3..6),
                )
                val matrix = encodeBarcode(contents, BarcodeFormat.PDF_417, pdf417(options))
                    .assertSuccess("input $i")
                VisionOracle.assertDecodes(matrix, contents)
            }
        }
    }
}
