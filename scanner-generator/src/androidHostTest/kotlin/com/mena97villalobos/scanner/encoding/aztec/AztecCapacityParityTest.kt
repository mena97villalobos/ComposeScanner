// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Finds the Aztec capacities at the default 33 % by binary search with the port, checks that
 * ZXing 3.5.4 has exactly the same maxima, and that they are the values locked in [AztecCapacity]:
 * digits, the best-case byte pattern and the worst-case byte runs. Also checks that seeded
 * adversarial binary payloads of the worst-case size always fit.
 */
class AztecCapacityParityTest {

    private fun fitsOurs(form: AztecForm, bytes: ByteArray): Boolean =
        encodeBarcode(bytes, BarcodeFormat.AZTEC, AztecCapacity.options(form)) is BarcodeEncodingResult.Success

    private fun fitsOurs(form: AztecForm, text: String): Boolean =
        encodeBarcode(text, BarcodeFormat.AZTEC, AztecCapacity.options(form)) is BarcodeEncodingResult.Success

    /** ZXing's automatic size (AUTO) or its largest compact symbol (COMPACT, which is what fits compact at all). */
    private fun fitsZxing(form: AztecForm, bytes: ByteArray): Boolean {
        val layers = if (form == AztecForm.COMPACT) -MAX_LAYERS_COMPACT else 0
        return AztecZxing.encode(bytes, null, DEFAULT_EC_PERCENT, layers) != null
    }

    private fun digits(count: Int): String = AztecCapacity.digits(count)

    private fun bytes(count: Int): ByteArray = AztecCapacity.bytes(count)

    /** The largest n in 0..[upper] with [fits] true, assuming [fits] is monotone. */
    private fun largest(upper: Int, fits: (Int) -> Boolean): Int {
        var low = 0
        var high = upper
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (fits(mid)) low = mid else high = mid - 1
        }
        return low
    }

    private fun check(label: String, form: AztecForm, locked: Int, ours: (Int) -> Boolean, zxing: (Int) -> Boolean) {
        val found = largest(4000) { ours(it) }
        println("Aztec capacity $label ($form, ${DEFAULT_EC_PERCENT} %): $found")
        assertTrue(ours(found) && !ours(found + 1), "$label: not a boundary at $found")
        assertTrue(zxing(found) && !zxing(found + 1), "$label: ZXing 3.5.4 has another maximum than $found")
        assertEquals(locked, found, "$label: update AztecCapacity")
    }

    @Test
    fun digitCapacityMatchesZxing() {
        check("digits", AztecForm.AUTO, AztecCapacity.MAX_DIGITS, { fitsOurs(AztecForm.AUTO, digits(it)) }) {
            fitsZxing(AztecForm.AUTO, digits(it).encodeToByteArray())
        }
    }

    @Test
    fun compactDigitCapacityMatchesZxing() {
        val ours = { n: Int -> fitsOurs(AztecForm.COMPACT, digits(n)) }
        check("compact digits", AztecForm.COMPACT, AztecCapacity.MAX_COMPACT_DIGITS, ours) {
            fitsZxing(AztecForm.COMPACT, digits(it).encodeToByteArray())
        }
    }

    @Test
    fun byteCapacityMatchesZxing() {
        check("bytes", AztecForm.AUTO, AztecCapacity.MAX_BYTES, { fitsOurs(AztecForm.AUTO, bytes(it)) }) {
            fitsZxing(AztecForm.AUTO, bytes(it))
        }
    }

    @Test
    fun compactByteCapacityMatchesZxing() {
        val ours = { n: Int -> fitsOurs(AztecForm.COMPACT, bytes(n)) }
        check("compact bytes", AztecForm.COMPACT, AztecCapacity.MAX_COMPACT_BYTES, ours) {
            fitsZxing(AztecForm.COMPACT, bytes(it))
        }
    }

    @Test
    fun worstCaseByteCapacityMatchesZxing() {
        for (value in AztecCapacity.STUFFED_BYTE_VALUES) {
            val label = "bytes of 0x%02X".format(value)
            val run = { n: Int -> AztecCapacity.repeatedByte(n, value) }
            check(label, AztecForm.AUTO, AztecCapacity.MAX_BYTES_ANY_DATA, { fitsOurs(AztecForm.AUTO, run(it)) }) {
                fitsZxing(AztecForm.AUTO, run(it))
            }
            val compact = AztecCapacity.MAX_COMPACT_BYTES_ANY_DATA
            check("compact $label", AztecForm.COMPACT, compact, { fitsOurs(AztecForm.COMPACT, run(it)) }) {
                fitsZxing(AztecForm.COMPACT, run(it))
            }
        }
    }

    /**
     * A payload of [count] bytes meant to need much bit stuffing: random bytes, bytes drawn from
     * values next to all-0 and all-1 patterns, or runs of 0x00 and 0xFF between random bytes.
     */
    private fun hardBytes(inputs: SeededInputs, count: Int): ByteArray = when (inputs.int(0..2)) {
        0 -> inputs.bytes(count)
        1 -> ByteArray(count) { inputs.pick(NEAR_STUFFING) }
        else -> ByteArray(count).also { bytes ->
            var i = 0
            while (i < count) {
                val end = (i + inputs.int(1..64)).coerceAtMost(count)
                val value = when (inputs.int(0..2)) {
                    0 -> 0x00.toByte()
                    1 -> 0xFF.toByte()
                    else -> null
                }
                while (i < end) bytes[i++] = value ?: inputs.int(0..255).toByte()
            }
        }
    }

    @Test
    fun anyBinaryPayloadOfTheWorstCaseSizeFits() {
        withSeed(0xA27EC_1005) { inputs ->
            val cases = listOf(
                Triple(AztecForm.AUTO, AztecCapacity.MAX_BYTES_ANY_DATA, 40),
                Triple(AztecForm.COMPACT, AztecCapacity.MAX_COMPACT_BYTES_ANY_DATA, 300),
            )
            for ((form, size, count) in cases) {
                repeat(count) { i ->
                    val bytes = hardBytes(inputs, size)
                    assertTrue(fitsOurs(form, bytes), "$form #$i: $size bytes did not fit")
                    assertTrue(fitsZxing(form, bytes), "$form #$i: $size bytes did not fit ZXing 3.5.4")
                }
            }
        }
    }

    @Test
    fun theMaximaUseTheLargestSymbols() {
        val maxDigitBytes = digits(AztecCapacity.MAX_DIGITS).encodeToByteArray()
        val maxDigits = assertNotNull(AztecZxing.encode(maxDigitBytes, null, DEFAULT_EC_PERCENT, 0))
        assertEquals(false to MAX_LAYERS_FULL, maxDigits.isCompact to maxDigits.layers)
        val maxBytes = assertNotNull(AztecZxing.encode(bytes(AztecCapacity.MAX_BYTES), null, DEFAULT_EC_PERCENT, 0))
        assertEquals(false to MAX_LAYERS_FULL, maxBytes.isCompact to maxBytes.layers)
        val tooManyForCompact = bytes(AztecCapacity.MAX_COMPACT_BYTES + 1)
        assertNull(AztecZxing.encode(tooManyForCompact, null, DEFAULT_EC_PERCENT, -MAX_LAYERS_COMPACT))
    }

    private companion object {
        /** Byte values whose bits are all 0 or all 1 except at one end. */
        val NEAR_STUFFING: List<Byte> = listOf(0x00, 0x01, 0x7F, 0x80, 0xFE, 0xFF).map { it.toByte() }
    }
}
