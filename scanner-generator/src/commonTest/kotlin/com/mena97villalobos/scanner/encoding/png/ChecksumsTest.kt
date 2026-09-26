// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals

/** Known-answer vectors (checked against Python's zlib) and reference comparisons for [crc32] and [adler32]. */
class ChecksumsTest {

    @Test
    fun crc32KnownAnswers() {
        assertEquals(0, crc32(ByteArray(0)))
        assertEquals(0xE8B7BE43.toInt(), crc32("a".encodeToByteArray()))
        assertEquals(0xCBF43926.toInt(), crc32("123456789".encodeToByteArray()), "the CRC-32 check value")
        assertEquals(0x414FA339, crc32("The quick brown fox jumps over the lazy dog".encodeToByteArray()))
        assertEquals(0xAE426082.toInt(), crc32("IEND".encodeToByteArray()), "every PNG's IEND CRC")
    }

    @Test
    fun crc32OfASlice() {
        val data = "xx123456789yy".encodeToByteArray()
        assertEquals(0xCBF43926.toInt(), crc32(data, 2, 9))
        assertEquals(0, crc32(data, 5, 0))
    }

    @Test
    fun crc32MatchesTheBitwiseReference() {
        withSeed(0x5EED_C8C0L) { inputs ->
            repeat(200) {
                val data = inputs.bytes(inputs.int(0..600))
                assertEquals(referenceCrc32(data), crc32(data), "length ${data.size}")
                if (data.size > 4) assertEquals(referenceCrc32(data, 3, data.size - 4), crc32(data, 3, data.size - 4))
            }
        }
    }

    @Test
    fun adler32KnownAnswers() {
        assertEquals(1, adler32(ByteArray(0)))
        assertEquals(0x11E60398, adler32("Wikipedia".encodeToByteArray()))
        assertEquals(0x091E01DE, adler32("123456789".encodeToByteArray()))
        assertEquals(0x149A302C, adler32(ByteArray(100_000) { -1 }), "0xFF bytes overflow 32 bits without the NMAX reductions")
    }

    @Test
    fun adler32MatchesTheNaiveReference() {
        withSeed(0x5EED_AD1EL) { inputs ->
            for (length in listOf(0, 1, 5551, 5552, 5553, 11_104, 20_000, 65_521, 70_000)) {
                val data = inputs.bytes(length)
                assertEquals(referenceAdler32(data), adler32(data), "length $length")
            }
            val data = inputs.bytes(1000)
            assertEquals(referenceAdler32(data.copyOfRange(10, 900)), adler32(data, 10, 890), "slice")
        }
    }
}
