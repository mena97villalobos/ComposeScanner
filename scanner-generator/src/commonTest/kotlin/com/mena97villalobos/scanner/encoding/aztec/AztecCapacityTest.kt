// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertSuccess
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The largest payloads at the default 33 % error correction, locked. The host test
 * `AztecCapacityParityTest` finds them by binary search and checks that ZXing 3.5.4 has the same
 * maxima.
 *
 * Binary capacity depends on the byte values, because bit stuffing adds a bit to every data word
 * whose leading bits are all 0 or all 1. [MAX_BYTES] is the best case (bytes that almost never
 * trigger stuffing). [MAX_BYTES_ANY_DATA] is the worst case: any binary payload up to it fits.
 */
internal object AztecCapacity {
    /** Most digits in any symbol (AUTO): full range, 32 layers. The same for any digits. */
    const val MAX_DIGITS: Int = 3748

    /**
     * Most bytes of the [bytes] pattern in any symbol (AUTO): full range, 32 layers. Every byte
     * takes 8 bits of Binary Shift and almost none is stuffed. Not a guarantee for other bytes:
     * those a character mode can carry cost fewer bits, and runs of 0x00 or 0xFF fit only
     * [MAX_BYTES_ANY_DATA].
     */
    const val MAX_BYTES: Int = 1872

    /**
     * Most bytes of 0x00 (or 0xFF) in any symbol (AUTO): the worst case for binary data. The
     * high-level encoder never needs more bits than Binary Shift of every byte, which is what these
     * runs get, and a data word can carry at most one stuffed bit, which almost every word of these
     * runs does. So any binary payload of at most this many bytes fits (`AztecCapacityParityTest`
     * also checks seeded adversarial payloads).
     */
    const val MAX_BYTES_ANY_DATA: Int = 1752

    /** Most digits in a compact symbol (COMPACT). */
    const val MAX_COMPACT_DIGITS: Int = 110

    /** Most bytes of the [bytes] pattern in a compact symbol (COMPACT). Not a guarantee, as [MAX_BYTES]. */
    const val MAX_COMPACT_BYTES: Int = 53

    /** Most bytes of 0x00 (or 0xFF) in a compact symbol (COMPACT): the worst case, as [MAX_BYTES_ANY_DATA]. */
    const val MAX_COMPACT_BYTES_ANY_DATA: Int = 48

    /** The byte values whose runs need a stuffed bit in almost every data word. */
    val STUFFED_BYTE_VALUES: List<Byte> = listOf(0x00, 0xFF.toByte())

    /** [count] digits, `0123456789` repeated. Digits never need bit stuffing, so any digits give the same capacity. */
    fun digits(count: Int): String = buildString(count) { repeat(count) { append('0' + it % 10) } }

    /**
     * [count] bytes 0x80, 0x81, …, 0xFF, 0x80, …: none is in a character mode, so all are Binary
     * Shift, and the pattern almost never triggers bit stuffing.
     */
    fun bytes(count: Int): ByteArray = ByteArray(count) { (0x80 + it % 128).toByte() }

    /** [count] copies of [value]. */
    fun repeatedByte(count: Int, value: Byte): ByteArray = ByteArray(count) { value }

    /** [BarcodeOptions] whose Aztec options have the default percentage and [form]. */
    fun options(form: AztecForm): BarcodeOptions = BarcodeOptions(aztec = AztecOptions(form = form))
}

class AztecCapacityTest {

    @Test
    fun maximumDigitsFitAndOneMoreDoesNot() {
        assertLimit(AztecForm.AUTO, AztecCapacity.MAX_DIGITS, 151) { encode(AztecCapacity.digits(it), AztecForm.AUTO) }
        assertLimit(AztecForm.COMPACT, AztecCapacity.MAX_COMPACT_DIGITS, 27) {
            encode(AztecCapacity.digits(it), AztecForm.COMPACT)
        }
    }

    @Test
    fun maximumBytesFitAndOneMoreDoesNot() {
        assertLimit(AztecForm.AUTO, AztecCapacity.MAX_BYTES, 151) { encode(AztecCapacity.bytes(it), AztecForm.AUTO) }
        assertLimit(AztecForm.COMPACT, AztecCapacity.MAX_COMPACT_BYTES, 27) {
            encode(AztecCapacity.bytes(it), AztecForm.COMPACT)
        }
    }

    @Test
    fun worstCaseBytesFitAndOneMoreDoesNot() {
        for (value in AztecCapacity.STUFFED_BYTE_VALUES) {
            assertLimit(AztecForm.AUTO, AztecCapacity.MAX_BYTES_ANY_DATA, 151) {
                encode(AztecCapacity.repeatedByte(it, value), AztecForm.AUTO)
            }
            assertLimit(AztecForm.COMPACT, AztecCapacity.MAX_COMPACT_BYTES_ANY_DATA, 27) {
                encode(AztecCapacity.repeatedByte(it, value), AztecForm.COMPACT)
            }
        }
    }

    private fun encode(text: String, form: AztecForm) =
        encodeBarcode(text, BarcodeFormat.AZTEC, AztecCapacity.options(form))

    private fun encode(bytes: ByteArray, form: AztecForm) =
        encodeBarcode(bytes, BarcodeFormat.AZTEC, AztecCapacity.options(form))

    private fun assertLimit(
        form: AztecForm,
        max: Int,
        expectedSize: Int,
        encode: (Int) -> com.mena97villalobos.scanner.BarcodeEncodingResult,
    ) {
        assertEquals(expectedSize, encode(max).assertSuccess("$form $max").width, "$form $max")
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.AZTEC),
            encode(max + 1).assertFailure<BarcodeEncodingError.ContentTooLong>("$form ${max + 1}"),
        )
    }
}
