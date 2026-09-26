package com.mena97villalobos.scanner.encoding.upcean

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Seeded symbols of every EAN/UPC format read back by the independent [ReferenceUpcEanReader], on
 * the JVM and on iOS: 300 inputs per format with the check digit left out, and the same inputs
 * with it supplied (which must give an identical symbol).
 */
class UpcEanRoundTripTest {

    private fun data(format: BarcodeFormat, inputs: SeededInputs): String = when (format) {
        BarcodeFormat.EAN_13 -> inputs.digits(12)
        BarcodeFormat.EAN_8 -> inputs.digits(7)
        BarcodeFormat.UPC_A -> inputs.digits(11)
        BarcodeFormat.UPC_E -> inputs.pick(listOf("0", "1")) + inputs.digits(6)
        else -> error("not an EAN/UPC format: $format")
    }

    private fun roundTrip(format: BarcodeFormat, seed: Long) = withSeed(seed) { inputs ->
        repeat(SYMBOLS_PER_FORMAT) {
            val data = data(format, inputs)
            val computed: BarcodeMatrix = encodeBarcode(data, format).assertSuccess("$format $data")
            val full = computed.encodedContents ?: error("linear symbols carry their contents")
            assertEquals(data.length + 1, full.length, "$format $data")
            assertTrue(full.startsWith(data), "$format $data")
            assertEquals(full, ReferenceUpcEanReader.read(computed), "$format $data")
            assertEquals(computed, encodeBarcode(full, format).assertSuccess("$format $full"), "$format $full validated")
        }
    }

    @Test
    fun ean13() = roundTrip(BarcodeFormat.EAN_13, 0x5EED_0513)

    @Test
    fun ean8() = roundTrip(BarcodeFormat.EAN_8, 0x5EED_0508)

    @Test
    fun upcA() = roundTrip(BarcodeFormat.UPC_A, 0x5EED_050A)

    @Test
    fun upcE() = roundTrip(BarcodeFormat.UPC_E, 0x5EED_050E)

    @Test
    fun upcEEveryExpansionRuleAndCheckDigit() {
        // Every number system × last digit (expansion rule) × resulting check digit that occurs.
        val seen = mutableSetOf<Triple<Char, Char, Char>>()
        for (ns in listOf('0', '1')) {
            for (n in 0 until 1_000_000 step 37) {
                val data = ns + n.toString().padStart(6, '0')
                val full = encodeUpcE(data).encodedContents ?: error("UPC-E carries its contents")
                if (seen.add(Triple(ns, data[6], full[7]))) {
                    assertEquals(full, ReferenceUpcEanReader.read(encodeUpcE(data)), data)
                }
            }
        }
        assertEquals(2 * 10 * 10, seen.size, "every (number system, d6, check digit) combination was read back")
    }

    private companion object {
        const val SYMBOLS_PER_FORMAT = 300
    }
}
