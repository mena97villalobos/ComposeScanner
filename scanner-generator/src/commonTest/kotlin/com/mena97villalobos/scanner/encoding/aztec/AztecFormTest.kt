// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.QuietZone
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertMessageHasNoPayload
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Spec deviation 10: the forms AUTO, COMPACT and FULL_RANGE with automatic or forced layers, and
 * the matrix contract of the Aztec entry point.
 */
class AztecFormTest {

    private fun aztec(form: AztecForm = AztecForm.AUTO, layers: Int = 0, percent: Int = DEFAULT_EC_PERCENT) =
        AztecOptions(percent, form, layers)

    private fun code(text: String, options: AztecOptions): AztecCode =
        encodeAztecCode(text.encodeToByteArray(), null, options)

    @Test
    fun symbolSizesFollowIso24778() {
        // Compact 1..4 are 15..27 modules; full range 1..32 are 19..151 with the reference grid.
        val compactSizes = listOf(15, 19, 23, 27)
        val fullSizes = listOf(
            19, 23, 27, 31, 37, 41, 45, 49, 53, 57, 61, 67, 71, 75, 79, 83,
            87, 91, 95, 101, 105, 109, 113, 117, 121, 125, 131, 135, 139, 143, 147, 151,
        )
        for (layers in 1..MAX_LAYERS_COMPACT) {
            val code = code("A", aztec(AztecForm.COMPACT, layers))
            assertTrue(code.isCompact)
            assertEquals(layers, code.layers)
            assertEquals(compactSizes[layers - 1], code.size, "compact $layers")
            assertEquals(code.size, code.matrix.width)
            assertEquals(code.size, code.matrix.height)
        }
        for (layers in 1..MAX_LAYERS_FULL) {
            val code = code("A", aztec(AztecForm.FULL_RANGE, layers))
            assertFalse(code.isCompact)
            assertEquals(layers, code.layers)
            assertEquals(fullSizes[layers - 1], code.size, "full $layers")
        }
    }

    @Test
    fun autoPicksZxingsSmallestSymbol() {
        val one = code("A", aztec())
        assertTrue(one.isCompact)
        assertEquals(1, one.layers)
        assertEquals(15, one.size)
        // Past compact 4, AUTO continues at full range 4 (full 1..3 are never smaller).
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val big = encodeAztecCode(latin1Bytes(alphabet.repeat(4)), null, aztec(percent = 0))
        assertFalse(big.isCompact)
        assertEquals(4, big.layers)
    }

    @Test
    fun compactWithAutomaticLayersPicksTheSmallestCompactSymbol() {
        withSeed(0xA27EC_0001) { inputs ->
            repeat(60) {
                val text = inputs.printableAscii(inputs.int(1..60))
                val chosen = try {
                    code(text, aztec(AztecForm.COMPACT))
                } catch (e: EncodeFailure) {
                    // Nothing compact fits: then compact 4 must not fit either.
                    assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.AZTEC), e.error)
                    assertTooLong { code(text, aztec(AztecForm.COMPACT, MAX_LAYERS_COMPACT)) }
                    return@repeat
                }
                assertTrue(chosen.isCompact, "COMPACT produced a full-range symbol")
                assertEquals(chosen.size, code(text, aztec(AztecForm.COMPACT, chosen.layers)).size)
                if (chosen.layers > 1) {
                    assertTooLong { code(text, aztec(AztecForm.COMPACT, chosen.layers - 1)) }
                }
            }
        }
    }

    @Test
    fun compactRejectsDataBeyond64Words() {
        // 104 letters are 520 bits: 65 eight-bit words. At 5 % EC they fit compact 4's 608 bits,
        // but its mode message can only announce 64 data words.
        val alphabet4 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".repeat(4)
        val compact = BarcodeOptions(aztec = aztec(AztecForm.COMPACT, percent = 5))
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.AZTEC),
            encodeBarcode(alphabet4, BarcodeFormat.AZTEC, compact).assertFailure<BarcodeEncodingError.ContentTooLong>(),
        )
        assertEquals(64, code(alphabet4.dropLast(2), aztec(AztecForm.COMPACT, percent = 5)).codeWords)
        val auto = code(alphabet4, aztec(percent = 5))
        assertFalse(auto.isCompact)
        assertEquals(4, auto.layers)
    }

    @Test
    fun fullRangeWithAutomaticLayersNeverProducesACompactSymbol() {
        val single = code("A", aztec(AztecForm.FULL_RANGE))
        assertFalse(single.isCompact)
        assertEquals(1, single.layers)
        assertEquals(19, single.size)
        withSeed(0xA27EC_0002) { inputs ->
            repeat(60) {
                val text = inputs.printableAscii(inputs.int(1..400))
                val chosen = code(text, aztec(AztecForm.FULL_RANGE))
                assertFalse(chosen.isCompact, "FULL_RANGE produced a compact symbol")
                assertEquals(chosen.size, code(text, aztec(AztecForm.FULL_RANGE, chosen.layers)).size)
                if (chosen.layers > 1) {
                    assertTooLong { code(text, aztec(AztecForm.FULL_RANGE, chosen.layers - 1)) }
                }
            }
        }
    }

    @Test
    fun forcedLayersThatAreTooSmallGiveContentTooLong() {
        val text = "The quick brown fox jumps over the lazy dog"
        for ((form, layers) in listOf(AztecForm.COMPACT to 1, AztecForm.FULL_RANGE to 1)) {
            val result = encodeBarcode(text, BarcodeFormat.AZTEC, BarcodeOptions(aztec = aztec(form, layers)))
            assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.AZTEC), result.assertFailure())
        }
    }

    @Test
    fun dataBeyondTheLargestSymbolGivesContentTooLong() {
        val tooMuch = "0123456789".repeat(400)
        for (form in AztecForm.entries) {
            val result = encodeBarcode(tooMuch, BarcodeFormat.AZTEC, BarcodeOptions(aztec = aztec(form)))
            val error = result.assertFailure<BarcodeEncodingError.ContentTooLong>(form.name)
            assertEquals(BarcodeFormat.AZTEC, error.format)
            assertMessageHasNoPayload(tooMuch, error)
        }
    }

    @Test
    fun invalidLayersAreRejectedBeforeEncoding() {
        val cases = listOf(
            aztec(AztecForm.AUTO, 1),
            aztec(AztecForm.COMPACT, 5),
            aztec(AztecForm.FULL_RANGE, 33),
            aztec(AztecForm.COMPACT, -1),
        )
        for (options in cases) {
            val error = encodeBarcode("HELLO", BarcodeFormat.AZTEC, BarcodeOptions(aztec = options))
                .assertFailure<BarcodeEncodingError.InvalidOption>(options.toString())
            assertEquals("aztec.layers", error.option)
            // The internal entry point applies the same rule rather than indexing out of range.
            val failure = assertFailsWith<EncodeFailure>(options.toString()) {
                encodeAztec(SymbolInput("HELLO".encodeToByteArray(), null), options)
            }
            assertEquals(BarcodeFormat.AZTEC, failure.error.format)
            assertTrue(failure.error is BarcodeEncodingError.InvalidOption)
        }
    }

    @Test
    fun higherErrorCorrectionNeverGivesASmallerSymbol() {
        val text = "Aztec error correction"
        var previous = 0
        for (percent in listOf(5, 23, 33, 50, 75, 95)) {
            val size = encodeBarcode(text, BarcodeFormat.AZTEC, BarcodeOptions(aztec = aztec(percent = percent)))
                .assertSuccess().width
            assertTrue(size >= previous, "$percent % gave $size, smaller than $previous")
            previous = size
        }
        assertTrue(previous > 15)
    }

    @Test
    fun encoderLeavesEncodedContentsToTheDispatcher() {
        val direct = encodeAztec(SymbolInput("Hello".encodeToByteArray(), null), AztecOptions.Default)
        assertNull(direct.encodedContents)
        assertEquals(BarcodeFormat.AZTEC, direct.format)
        assertEquals(QuietZone(2, 2, 2, 2), direct.quietZone)
        assertFalse(direct.isLinear)

        val text = encodeBarcode("Hello", BarcodeFormat.AZTEC).assertSuccess()
        assertEquals("Hello", text.encodedContents)
        assertEquals(direct.width, text.width)
        for (y in 0 until text.height) for (x in 0 until text.width) assertEquals(direct[x, y], text[x, y])

        assertNull(encodeBarcode("Hello".encodeToByteArray(), BarcodeFormat.AZTEC).assertSuccess().encodedContents)
    }

    @Test
    fun encodingIsDeterministic() {
        val options = BarcodeOptions(aztec = aztec(AztecForm.FULL_RANGE, 7, 40))
        val first = encodeBarcode("héllo 日本 😀", BarcodeFormat.AZTEC, options).assertSuccess()
        val second = encodeBarcode("héllo 日本 😀", BarcodeFormat.AZTEC, options).assertSuccess()
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    private fun assertTooLong(block: () -> Unit) {
        val failure = assertFailsWith<EncodeFailure> { block() }
        assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.AZTEC), failure.error)
    }
}
