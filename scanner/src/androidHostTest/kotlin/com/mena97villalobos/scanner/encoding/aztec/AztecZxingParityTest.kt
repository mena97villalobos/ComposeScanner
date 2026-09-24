// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.ECI_UTF_8
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Bit-exact parity with ZXing 3.5.4's `aztec.encoder.Encoder` (spec F.3): automatic sizing, every
 * forced layer count, the forms with automatic layers, the reference-grid exception, ECI and
 * damage. ASCII and binary input run with no charset; Unicode runs with UTF-8 (ECI 26) on both
 * sides.
 *
 * Spec F.3 asks for 300 seeded inputs per mode. Each sizing mode gets at least that many:
 * automatic sizing 300 per input category, COMPACT and FULL_RANGE with automatic layers 300 each,
 * and forced layers 300 compact (75 for each of 1–4) and 320 full range (10 for each of 1–32).
 */
class AztecZxingParityTest {

    /** A payload of one category: its bytes, the ECI and the text a decoder must return. */
    private class Payload(val bytes: ByteArray, val eci: Int?, val text: String)

    /** @property bitsPerUnit a generous estimate of the encoded bits per generated unit. */
    private enum class Category(val maxLength: Int, val bitsPerUnit: Int) {
        DIGITS(3200, 4),
        UPPER_AND_PUNCT(2000, 6),
        PRINTABLE_ASCII(1500, 8),
        ASCII_WITH_CONTROLS(1200, 10),
        BINARY(1500, 9),
        UNICODE_ECI(400, 26),
    }

    private fun payload(inputs: SeededInputs, category: Category, length: Int): Payload = when (category) {
        Category.DIGITS -> inputs.digits(length).let { Payload(it.encodeToByteArray(), null, it) }
        Category.UPPER_AND_PUNCT -> inputs.qrAlphanumeric(length).let { Payload(it.encodeToByteArray(), null, it) }
        Category.PRINTABLE_ASCII -> inputs.printableAscii(length).let { Payload(it.encodeToByteArray(), null, it) }
        Category.ASCII_WITH_CONTROLS -> inputs.ascii(length).let { Payload(it.encodeToByteArray(), null, it) }
        Category.BINARY -> inputs.bytes(length).let { Payload(it, null, String(it, Charsets.ISO_8859_1)) }
        Category.UNICODE_ECI -> inputs.unicode(length).let { Payload(it.encodeToByteArray(), ECI_UTF_8, it) }
    }

    /**
     * About the most units of [category] that [layers] layers hold at the default 33 %, so that
     * inputs of up to this many units mostly fit.
     */
    private fun fittingUnits(layers: Int, compact: Boolean, category: Category): Int {
        val compactLimit = if (compact) MAX_COMPACT_DATA_WORDS * wordSizeForLayers(layers) else Int.MAX_VALUE
        val bits = totalBitsInLayer(layers, compact).coerceAtMost(compactLimit)
        val dataBits = (bits - 11) * 100 / 133
        return ((dataBits - 25) / category.bitsPerUnit).coerceIn(1, category.maxLength)
    }

    /** Mostly short payloads, some medium, a few up to the category's maximum. */
    private fun length(inputs: SeededInputs, category: Category): Int = when (inputs.int(0..19)) {
        in 0..9 -> inputs.int(1..40)
        in 10..16 -> inputs.int(1..400.coerceAtMost(category.maxLength))
        else -> inputs.int(1..category.maxLength)
    }

    private fun ours(payload: Payload, options: AztecOptions): AztecCode? =
        try {
            encodeAztecCode(payload.bytes, payload.eci, options)
        } catch (e: EncodeFailure) {
            assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.AZTEC), e.error)
            null
        }

    /** ZXing 3.5.4 at DEFAULT_EC_PERCENT with [userSpecifiedLayers], or `null` if it does not fit. */
    private fun zxing(payload: Payload, userSpecifiedLayers: Int) =
        AztecZxing.encode(payload.bytes, payload.eci, DEFAULT_EC_PERCENT, userSpecifiedLayers)

    private fun assertDecodes(code: AztecCode, payload: Payload, label: String) {
        val result = ZxingOracle.decode(code.matrix)
        // Without an ECI, ZXing's Aztec decoder reads bytes as ISO-8859-1 whatever the hint says.
        if (payload.eci == null) {
            assertEquals(payload.bytes.toList(), result.text.toByteArray(Charsets.ISO_8859_1).toList(), label)
        } else {
            assertEquals(payload.text, result.text, label)
        }
    }

    @Test
    fun automaticSizingMatchesZxing() {
        withSeed(0xA27EC_1001) { inputs ->
            for (category in Category.entries) {
                var encoded = 0
                repeat(300) { i ->
                    val payload = payload(inputs, category, length(inputs, category))
                    val percent = if (inputs.int(0..2) == 0) inputs.int(5..95) else DEFAULT_EC_PERCENT
                    val label = "$category #$i (${payload.bytes.size} bytes, $percent %)"
                    val theirs = AztecZxing.encode(payload.bytes, payload.eci, percent, 0)
                    val ours = ours(payload, AztecOptions(percent))
                    if (theirs == null) {
                        assertNull(ours, "$label: ZXing rejected it but the port encoded it")
                        return@repeat
                    }
                    assertNotNull(ours, "$label: the port rejected what ZXing encoded")
                    AztecZxing.assertParity(theirs, ours, label)
                    encoded++
                    if (i % 10 == 0) assertDecodes(ours, payload, label)
                }
                assertTrue(encoded >= 250, "$category: only $encoded of 300 inputs fitted")
            }
        }
    }

    @Test
    fun everyForcedLayerCountMatchesZxing() {
        withSeed(0xA27EC_1002) { inputs ->
            val forced = (1..MAX_LAYERS_COMPACT).map { AztecForm.COMPACT to it } +
                (1..MAX_LAYERS_FULL).map { AztecForm.FULL_RANGE to it }
            val comparedPerForm = mutableMapOf<AztecForm, Int>()
            for ((form, layers) in forced) {
                val options = AztecOptions(DEFAULT_EC_PERCENT, form, layers)
                val compact = form == AztecForm.COMPACT
                // 300 or more inputs per form: 75 per compact layer count, 10 per full-range one.
                val count = if (compact) 75 else 10
                var encoded = 0
                repeat(count) { i ->
                    val category = inputs.pick(Category.entries)
                    val units = fittingUnits(layers, compact, category)
                    val payload = payload(inputs, category, inputs.int(1..units))
                    val label = "$form $layers #$i $category (${payload.bytes.size} bytes)"
                    val theirs = AztecZxing.encode(
                        payload.bytes, payload.eci, DEFAULT_EC_PERCENT, AztecZxing.zxingLayers(options),
                    )
                    val ours = ours(payload, options)
                    if (theirs == null) {
                        assertNull(ours, "$label: ZXing rejected it but the port encoded it")
                        return@repeat
                    }
                    assertNotNull(ours, "$label: the port rejected what ZXing encoded")
                    AztecZxing.assertParity(theirs, ours, label)
                    encoded++
                    if (i == 0) assertDecodes(ours, payload, label)
                }
                assertTrue(encoded * 2 >= count, "$form $layers: only $encoded of $count inputs fitted")
                comparedPerForm[form] = (comparedPerForm[form] ?: 0) + encoded
                // More binary-only bytes (8 bits each) than the layers have bits / 8: both reject it.
                val tooMuch = ByteArray(totalBitsInLayer(layers, compact) / 8 + 1) {
                    (0x80 + inputs.int(0..127)).toByte()
                }
                assertNull(AztecZxing.encode(tooMuch, null, DEFAULT_EC_PERCENT, AztecZxing.zxingLayers(options)))
                assertNull(ours(Payload(tooMuch, null, ""), options), "$form $layers accepted too much data")
            }
            for ((form, compared) in comparedPerForm) {
                assertTrue(compared >= 250, "$form: only $compared forced-layer symbols compared")
            }
        }
    }

    @Test
    fun formsWithAutomaticLayersMatchZxingAtTheChosenSize() {
        withSeed(0xA27EC_1003) { inputs ->
            for (form in listOf(AztecForm.COMPACT, AztecForm.FULL_RANGE)) {
                var compared = 0
                var rejected = 0
                repeat(300) { i ->
                    val category = inputs.pick(Category.entries)
                    val units = if (form == AztecForm.COMPACT) {
                        // Mostly what fits the largest compact symbol; one in ten up to twice that.
                        val fitting = fittingUnits(MAX_LAYERS_COMPACT, true, category)
                        if (inputs.int(0..9) == 0) inputs.int(fitting..2 * fitting) else inputs.int(1..fitting)
                    } else {
                        length(inputs, category)
                    }
                    val payload = payload(inputs, category, units)
                    val label = "$form auto #$i $category (${payload.bytes.size} bytes)"
                    val ours = ours(payload, AztecOptions(DEFAULT_EC_PERCENT, form, 0))
                    val sign = if (form == AztecForm.COMPACT) -1 else 1
                    if (ours == null) {
                        // Nothing of this form fits: not even its largest symbol in ZXing.
                        val largest = if (form == AztecForm.COMPACT) MAX_LAYERS_COMPACT else MAX_LAYERS_FULL
                        assertNull(zxing(payload, sign * largest), label)
                        rejected++
                        return@repeat
                    }
                    assertEquals(form == AztecForm.COMPACT, ours.isCompact, label)
                    val theirs = assertNotNull(zxing(payload, sign * ours.layers), label)
                    AztecZxing.assertParity(theirs, ours, label)
                    if (ours.layers > 1) {
                        // The smallest that fits: one layer fewer does not fit in ZXing either.
                        assertNull(zxing(payload, sign * (ours.layers - 1)), label)
                    }
                    compared++
                }
                assertTrue(compared >= 250, "$form: only $compared of 300 inputs compared")
                if (form == AztecForm.COMPACT) assertTrue(rejected > 0, "COMPACT: no input was too large")
            }
        }
    }

    @Test
    fun gridExceptionIsExactlyTheOuterLinesZxingOmits() {
        for (layers in AztecZxing.GRID_FIX_LAYERS) {
            val bytes = "Hello world".encodeToByteArray()
            val ours = encodeAztecCode(bytes, null, AztecOptions(DEFAULT_EC_PERCENT, AztecForm.FULL_RANGE, layers))
            val theirs = assertNotNull(AztecZxing.encode(bytes, null, DEFAULT_EC_PERCENT, layers))
            val omitted = AztecZxing.omittedGridModules(ours.size)
            // 12 layers: 2 lines × 33 dark modules each way, minus the crossings with the drawn lines.
            assertTrue(omitted.size > 100, "only ${omitted.size} omitted modules")
            AztecZxing.assertOnlyOuterGridDiffers(theirs.matrix, ours.matrix, "full $layers")
            // Negative control: ZXing's symbol really lacks them.
            assertTrue(omitted.none { (x, y) -> theirs.matrix.get(x, y) })
            // Both still decode.
            assertEquals("Hello world", ZxingOracle.decode(ours.matrix).text)
        }
    }

    @Test
    fun utf8EciDecodesExactly() {
        for (text in listOf("héllo", "héllo 日本 😀", "Ελληνικά עברית العربية")) {
            val matrix = encodeBarcode(text, BarcodeFormat.AZTEC).assertSuccess()
            assertEquals(text, ZxingOracle.decode(matrix).text, text)
            val theirs = assertNotNull(AztecZxing.encode(text.encodeToByteArray(), ECI_UTF_8, DEFAULT_EC_PERCENT, 0))
            ZxingOracle.assertSameModules(theirs.matrix, matrix, text)
        }
    }

    @Test
    fun iso88591EciAndBinaryInputDecode() {
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
        val text = "Grüße, café"
        assertEquals(text, ZxingOracle.decode(encodeBarcode(text, BarcodeFormat.AZTEC, latin1).assertSuccess()).text)
        val bytes = ByteArray(256) { it.toByte() }
        val matrix = encodeBarcode(bytes, BarcodeFormat.AZTEC).assertSuccess()
        assertEquals(bytes.toList(), ZxingOracle.decode(matrix).text.toByteArray(Charsets.ISO_8859_1).toList())
    }

    @Test
    fun smallSymbolsDecodeThroughTheDetectorPath() {
        for (text in listOf("A", "Hello, Aztec!", "0123456789", "héllo")) {
            for (form in AztecForm.entries) {
                val options = BarcodeOptions(aztec = AztecOptions(form = form))
                val matrix = encodeBarcode(text, BarcodeFormat.AZTEC, options).assertSuccess()
                val decoded = ZxingOracle.decode(matrix, ZxingOracle.DecodeOptions(detectorPath = true))
                assertEquals(text, decoded.text, "$text $form")
            }
        }
    }

    @Test
    fun damagedSymbolsStillDecode() {
        withSeed(0xA27EC_1004) { inputs ->
            val cases = listOf(
                AztecOptions() to 10, AztecOptions() to 120, AztecOptions() to 700,
                AztecOptions(form = AztecForm.COMPACT, layers = 3) to 20,
                AztecOptions(form = AztecForm.FULL_RANGE, layers = 12) to 60,
                AztecOptions(errorCorrectionPercent = 60) to 300,
                AztecOptions(form = AztecForm.FULL_RANGE, layers = 27) to 900,
            )
            for ((options, length) in cases) {
                val text = inputs.printableAscii(length)
                val code = encodeAztecCode(text.encodeToByteArray(), null, options)
                val flips = AztecZxing.ecWords(code) / 2
                val positions = AztecZxing.dataModules(code).shuffled(inputs.random).take(flips)
                assertEquals(flips, positions.size)
                val damaged = AztecZxing.flipped(code.matrix, positions)
                assertFalse(damaged == code.matrix)
                assertEquals(text, ZxingOracle.decode(damaged).text, "$code with $flips flipped modules")
            }
        }
    }
}
