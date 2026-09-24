// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

/**
 * The 256-entry table of the reflected CRC-32 of ISO 3309 / ITU-T V.42 (polynomial 0xEDB88320),
 * derived at first use: entry n is n shifted right through 8 rounds of the polynomial, as in the
 * sample code of the PNG specification (ISO/IEC 15948, Annex D). Immutable once built.
 */
private val CRC_TABLE: IntArray by lazy {
    IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }
        c
    }
}

/**
 * The CRC-32 that PNG stores after every chunk (over the chunk type and data): initial value
 * all ones, reflected, final XOR all ones. The same checksum as zlib's and gzip's `crc32`.
 *
 * @return the checksum of `data[offset until offset + length]` as the 32 bits of an Int.
 */
internal fun crc32(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
    val table = CRC_TABLE
    var c = -1
    for (i in offset until offset + length) {
        c = table[(c xor data[i].toInt()) and 0xFF] xor (c ushr 8)
    }
    return c.inv()
}

/** The Adler-32 modulus: the largest prime below 2^16. */
private const val ADLER_BASE: Int = 65_521

/**
 * How many bytes are summed between reductions modulo [ADLER_BASE]: zlib's bound, the largest n
 * with 255·n·(n+1)/2 + (n+1)·(BASE−1) ≤ 2^32 − 1. The sums are held in Longs, so this only keeps
 * the number of `%` operations low.
 */
private const val ADLER_NMAX: Int = 5552

/**
 * A running Adler-32 (RFC 1950 §8), the checksum that ends a zlib stream, for data that arrives in
 * pieces: [update] with each piece in order, then read [value]. A new instance holds the checksum
 * of no data, 1.
 */
internal class RunningAdler32 {
    private var a = 1L
    private var b = 0L

    /** Adds `data[offset until offset + length]` to the checksum. */
    fun update(data: ByteArray, offset: Int = 0, length: Int = data.size - offset) {
        var i = offset
        val end = offset + length
        while (i < end) {
            val chunkEnd = minOf(end, i + ADLER_NMAX)
            while (i < chunkEnd) {
                a += data[i].toInt() and 0xFF
                b += a
                i++
            }
            a %= ADLER_BASE
            b %= ADLER_BASE
        }
    }

    /** The checksum of everything added so far, as the 32 bits of an Int. */
    val value: Int get() = ((b shl 16) or a).toInt()
}

/**
 * The Adler-32 checksum (RFC 1950 §8) that ends a zlib stream, over the uncompressed data.
 *
 * @return the checksum of `data[offset until offset + length]` as the 32 bits of an Int.
 */
internal fun adler32(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int =
    RunningAdler32().apply { update(data, offset, length) }.value
