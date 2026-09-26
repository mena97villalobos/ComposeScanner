// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.VisionOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test

/**
 * Apple Vision (revision 2 on the CPU) as the independent Aztec oracle. Mandatory with
 * `-Pscanner.iosSimulator=<UDID>` on a booted simulator; a no-op otherwise.
 */
class AztecVisionTest {

    private fun options(form: AztecForm, layers: Int = 0) =
        BarcodeOptions(aztec = AztecOptions(form = form, layers = layers))

    private fun assertVisionDecodes(text: String, options: BarcodeOptions = BarcodeOptions.Default) {
        val matrix = encodeBarcode(text, BarcodeFormat.AZTEC, options).assertSuccess(options.aztec.toString())
        VisionOracle.assertDecodes(matrix, text)
    }

    @Test
    fun seededInputsDecode() {
        if (!VisionOracle.availableOrSkip()) return
        withSeed(0xA27EC_2001) { inputs ->
            repeat(50) { i ->
                val text = when (i % 5) {
                    0 -> inputs.digits(inputs.int(1..300))
                    1 -> inputs.qrAlphanumeric(inputs.int(1..200))
                    2 -> inputs.printableAscii(inputs.int(1..40))
                    3 -> inputs.printableAscii(inputs.int(40..400))
                    // Without combining marks, so a reader's Unicode normalisation cannot change the text.
                    else -> inputs.unicode(inputs.int(1..30)).filterNot { it.code in 0x300..0x36F }.ifEmpty { "日本" }
                }
                val percent = if (i % 3 == 0) inputs.int(5..95) else DEFAULT_EC_PERCENT
                assertVisionDecodes(text, BarcodeOptions(aztec = AztecOptions(errorCorrectionPercent = percent)))
            }
        }
    }

    @Test
    fun eciDecodesExactly() {
        if (!VisionOracle.availableOrSkip()) return
        assertVisionDecodes("héllo")
        assertVisionDecodes("héllo 日本 😀")
        assertVisionDecodes("Grüße, café", BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1))
    }

    @Test
    fun everyFormAndSelectedLayerCountsDecode() {
        if (!VisionOracle.availableOrSkip()) return
        for (layers in 1..MAX_LAYERS_COMPACT) {
            assertVisionDecodes("C$layers", options(AztecForm.COMPACT, layers))
        }
        // Short payloads so that one layer fits. Full range: the small sizes only FULL_RANGE produces,
        // the grid-fix sizes 12 and 27, and the largest.
        for (layers in listOf(1, 2, 3, 5, 12, 27, 32)) {
            assertVisionDecodes("F$layers", options(AztecForm.FULL_RANGE, layers))
        }
        assertVisionDecodes("Hello", options(AztecForm.FULL_RANGE))
        assertVisionDecodes("Hello", options(AztecForm.COMPACT))
    }

    @Test
    fun largestSymbolsDecode() {
        if (!VisionOracle.availableOrSkip()) return
        assertVisionDecodes(AztecCapacity.digits(AztecCapacity.MAX_DIGITS))
        assertVisionDecodes(AztecCapacity.digits(AztecCapacity.MAX_COMPACT_DIGITS), options(AztecForm.COMPACT))
    }

    @Test
    fun goldensDecode() {
        if (!VisionOracle.availableOrSkip()) return
        for (case in AZTEC_GOLDEN_CASES) {
            val text = case.visionText ?: continue
            VisionOracle.assertDecodes(case.encode().assertSuccess(case.name), text)
        }
    }
}
