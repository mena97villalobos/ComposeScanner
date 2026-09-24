// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

/** The DEFLATE sliding window: the largest back-reference distance (RFC 1951 §2). */
internal const val DEFLATE_WINDOW: Int = 32_768

/** Shortest back-reference DEFLATE can express. */
internal const val DEFLATE_MIN_MATCH: Int = 3

/** Longest back-reference DEFLATE can express. */
internal const val DEFLATE_MAX_MATCH: Int = 258

/** zlib CMF byte: compression method 8 (DEFLATE) with a 32 KB window (CINFO 7), RFC 1950 §2.2. */
internal const val ZLIB_CMF: Int = 0x78

/**
 * zlib FLG byte: FLEVEL 1 ("fast", informational only), no preset dictionary, and the FCHECK bits
 * that make `(CMF * 256 + FLG) % 31 == 0` (0x785E = 30 814 = 31 × 994).
 */
internal const val ZLIB_FLG: Int = 0x5E

private const val HASH_BITS = 15
private const val HASH_SIZE = 1 shl HASH_BITS
private const val HASH_MASK = HASH_SIZE - 1
private const val WINDOW_MASK = DEFLATE_WINDOW - 1

/**
 * How many earlier positions with the same 3-byte hash are tried per position. Bounds the work
 * per byte; the [deflateFixedHuffman] `repeatDistance` candidate finds the repeated rows of a
 * raster whatever this limit.
 */
private const val MAX_CHAIN = 32

/**
 * Matches up to this length have every position they cover added to the hash chains; longer ones
 * (the long runs of repeated raster rows) skip that work, as zlib's fast mode does.
 */
private const val MAX_INSERT = 32

/** Base match length of length symbols 257..285 (RFC 1951 §3.2.5). */
private val LENGTH_BASE = intArrayOf(
    3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258,
)

/** Extra bits of length symbols 257..285 (RFC 1951 §3.2.5). */
private val LENGTH_EXTRA = intArrayOf(
    0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0,
)

/** Base distance of distance codes 0..29 (RFC 1951 §3.2.5). */
private val DISTANCE_BASE = intArrayOf(
    1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145,
    8193, 12289, 16385, 24577,
)

/** Extra bits of distance codes 0..29 (RFC 1951 §3.2.5). */
private val DISTANCE_EXTRA = intArrayOf(
    0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13,
)

/**
 * The fixed literal/length code of each symbol 0..287 (RFC 1951 §3.2.6: 0–143 are 8 bits from
 * 0x30, 144–255 are 9 bits from 0x190, 256–279 are 7 bits from 0, 280–287 are 8 bits from 0xC0),
 * bit-reversed because Huffman codes are packed most significant bit first into the LSB-first
 * stream. The code length is in [fixedLiteralLength].
 */
private val FIXED_LITERAL_CODES: IntArray = IntArray(288) { symbol ->
    val code = when {
        symbol < 144 -> 0x30 + symbol
        symbol < 256 -> 0x190 + symbol - 144
        symbol < 280 -> symbol - 256
        else -> 0xC0 + symbol - 280
    }
    reverseBits(code, fixedLiteralLength(symbol))
}

/** The fixed code length of literal/length [symbol] (RFC 1951 §3.2.6). */
internal fun fixedLiteralLength(symbol: Int): Int = when {
    symbol < 144 -> 8
    symbol < 256 -> 9
    symbol < 280 -> 7
    else -> 8
}

/** The low [length] bits of [code] in reverse order. */
internal fun reverseBits(code: Int, length: Int): Int {
    var result = 0
    for (i in 0 until length) result = (result shl 1) or ((code ushr i) and 1)
    return result
}

/**
 * A growable byte buffer with DEFLATE's bit order (RFC 1951 §3.1.1): values are packed starting at
 * the least significant bit of each byte.
 */
internal class BitWriter(initialCapacity: Int) {
    private var buffer = ByteArray(initialCapacity.coerceAtLeast(64))
    private var size = 0
    private var pending = 0L
    private var pendingBits = 0

    /** Appends the low [count] bits of [value] (0..32 bits), least significant first. */
    fun writeBits(value: Int, count: Int) {
        pending = pending or ((value.toLong() and ((1L shl count) - 1)) shl pendingBits)
        pendingBits += count
        while (pendingBits >= 8) {
            appendByte(pending.toInt() and 0xFF)
            pending = pending ushr 8
            pendingBits -= 8
        }
    }

    /** Pads the current byte with zero bits. */
    fun alignToByte() {
        if (pendingBits > 0) writeBits(0, 8 - pendingBits)
    }

    /** Appends [value] as 4 bytes, most significant first, after aligning to a byte. */
    fun writeIntBigEndian(value: Int) {
        alignToByte()
        appendByte(value ushr 24)
        appendByte(value ushr 16)
        appendByte(value ushr 8)
        appendByte(value)
    }

    /** The bytes written so far; call [alignToByte] first to include a partial byte. */
    fun toByteArray(): ByteArray = buffer.copyOf(size)

    private fun appendByte(value: Int) {
        if (size == buffer.size) buffer = buffer.copyOf(buffer.size * 2)
        buffer[size++] = value.toByte()
    }
}

/**
 * Bytes kept available past the current position: the longest match plus the 2 bytes a hash reads
 * past a match's last position, so the compressor never sees the end of its buffer before the end
 * of the data.
 */
private const val LOOKAHEAD = DEFLATE_MAX_MATCH + DEFLATE_MIN_MATCH - 1

/**
 * Size of the compressor's sliding buffer: the whole window behind the current position, with room
 * to read about 2 windows ahead between slides. Bounds the memory of compressing any amount of data.
 */
private const val BUFFER_SIZE = 3 * DEFLATE_WINDOW

/** A sequential source of the bytes to compress, so large data never has to be held whole. */
internal fun interface ByteSource {
    /**
     * Copies the next bytes, at most [length] of them, into [destination] from [offset], and
     * returns how many it copied: 0 only once the source is exhausted.
     */
    fun read(destination: ByteArray, offset: Int, length: Int): Int
}

/** A [ByteSource] over [data], from the start. */
internal class ByteArraySource(private val data: ByteArray) : ByteSource {
    private var position = 0

    override fun read(destination: ByteArray, offset: Int, length: Int): Int {
        val count = minOf(length, data.size - position)
        data.copyInto(destination, offset, position, position + count)
        position += count
        return count
    }
}

/**
 * Compresses [data] into a zlib stream (RFC 1950): the [ZLIB_CMF]/[ZLIB_FLG] header, one
 * [deflateFixedHuffman] block and the big-endian [adler32] of [data]. Deterministic: the same
 * input always gives the same bytes, on every platform.
 *
 * @param repeatDistance a distance at which [data] tends to repeat (the scanline stride of an
 *   image), tried as a match candidate at every position; 0 for none.
 */
internal fun zlibCompress(data: ByteArray, repeatDistance: Int = 0): ByteArray =
    zlibCompress(ByteArraySource(data), repeatDistance, initialCapacity = data.size / 16 + 64)

/**
 * Compresses everything [source] supplies into a zlib stream, exactly as the [ByteArray] overload
 * compresses the same bytes, while holding only a [BUFFER_SIZE] window of them.
 *
 * @param initialCapacity the output buffer's starting size; it grows as needed.
 */
internal fun zlibCompress(source: ByteSource, repeatDistance: Int = 0, initialCapacity: Int = 64): ByteArray {
    val out = BitWriter(initialCapacity)
    out.writeBits(ZLIB_CMF, 8)
    out.writeBits(ZLIB_FLG, 8)
    val adler = RunningAdler32()
    val checksummed = ByteSource { destination, offset, length ->
        source.read(destination, offset, length).also { count -> if (count > 0) adler.update(destination, offset, count) }
    }
    deflateFixedHuffman(checksummed, out, repeatDistance)
    out.writeIntBigEndian(adler.value)
    return out.toByteArray()
}

/** [deflateFixedHuffman] of [data]. */
internal fun deflateFixedHuffman(data: ByteArray, out: BitWriter, repeatDistance: Int = 0) {
    deflateFixedHuffman(ByteArraySource(data), out, repeatDistance)
}

/**
 * Writes everything [source] supplies to [out] as one final DEFLATE block with the fixed Huffman
 * codes (BFINAL = 1, BTYPE = 01, RFC 1951 §3.2.6), ending with the end-of-block symbol; the last
 * byte is left partial. Fixed codes need no code tables in the stream, which suits the short,
 * repetitive scanlines of a barcode raster.
 *
 * Greedy LZ77 over a 32 KB window: at each position the candidates are, in order, 1 byte back,
 * [repeatDistance] back, and up to [MAX_CHAIN] earlier positions with the same 3-byte hash, most
 * recent first; the longest match of at least 3 bytes wins (the first one found on a tie),
 * otherwise a literal is written.
 *
 * The data passes through a sliding buffer of [BUFFER_SIZE] bytes. Positions (and the hash chains)
 * are absolute offsets into the data; the buffer always holds the [DEFLATE_WINDOW] bytes behind
 * the current position and at least [LOOKAHEAD] bytes ahead of it (or up to the end), which is
 * everything a match can reach, so the output does not depend on how the source splits its reads.
 */
internal fun deflateFixedHuffman(source: ByteSource, out: BitWriter, repeatDistance: Int = 0) {
    out.writeBits(1, 1) // BFINAL
    out.writeBits(1, 2) // BTYPE = 01, fixed Huffman codes
    val buffer = ByteArray(BUFFER_SIZE)
    var base = 0 // data position of buffer[0]
    var limit = 0 // data position just after the last byte read
    var exhausted = false
    val head = IntArray(HASH_SIZE) { -1 }
    val previous = IntArray(DEFLATE_WINDOW)
    var pos = 0
    while (true) {
        if (!exhausted && limit - pos < LOOKAHEAD) {
            if (limit - base == BUFFER_SIZE) {
                // Slide: keep the window behind pos. A full buffer with too little lookahead means
                // pos is past 2 windows from base, so this always frees room.
                val keep = pos - DEFLATE_WINDOW
                buffer.copyInto(buffer, 0, keep - base, limit - base)
                base = keep
            }
            while (limit - base < BUFFER_SIZE) {
                val count = source.read(buffer, limit - base, BUFFER_SIZE - (limit - base))
                if (count <= 0) {
                    exhausted = true
                    break
                }
                limit += count
            }
        }
        if (pos >= limit) break
        // With the lookahead above, `limit` stands in for the end of the data in every test below:
        // until the source is exhausted it is at least LOOKAHEAD bytes past pos.
        var bestLength = 0
        var bestDistance = 0
        if (pos + DEFLATE_MIN_MATCH <= limit) {
            val maxLength = minOf(DEFLATE_MAX_MATCH, limit - pos)
            // Distance 1 first: a run of one byte value (the quiet zone) is then coded with the
            // cheapest distance code, which has no extra bits.
            if (pos >= 1) {
                val length = matchLength(buffer, pos - 1 - base, pos - base, maxLength)
                if (length >= DEFLATE_MIN_MATCH) {
                    bestLength = length
                    bestDistance = 1
                }
            }
            if (repeatDistance in 2..minOf(pos, DEFLATE_WINDOW) && bestLength < maxLength) {
                val length = matchLength(buffer, pos - repeatDistance - base, pos - base, maxLength)
                if (length > bestLength && length >= DEFLATE_MIN_MATCH) {
                    bestLength = length
                    bestDistance = repeatDistance
                }
            }
            val hash = hash3(buffer, pos - base)
            var candidate = head[hash]
            var chain = MAX_CHAIN
            while (candidate >= 0 && pos - candidate <= DEFLATE_WINDOW && chain > 0 && bestLength < maxLength) {
                val length = matchLength(buffer, candidate - base, pos - base, maxLength)
                if (length > bestLength && length >= DEFLATE_MIN_MATCH) {
                    bestLength = length
                    bestDistance = pos - candidate
                }
                candidate = previous[candidate and WINDOW_MASK]
                chain--
            }
            previous[pos and WINDOW_MASK] = head[hash]
            head[hash] = pos
        }
        if (bestLength == 0) {
            writeLiteral(out, buffer[pos - base].toInt() and 0xFF)
            pos++
            continue
        }
        writeMatch(out, bestLength, bestDistance)
        val matchEnd = pos + bestLength
        pos++
        if (bestLength <= MAX_INSERT) {
            while (pos < matchEnd && pos + DEFLATE_MIN_MATCH <= limit) {
                val hash = hash3(buffer, pos - base)
                previous[pos and WINDOW_MASK] = head[hash]
                head[hash] = pos
                pos++
            }
        }
        pos = matchEnd
    }
    writeLiteral(out, 256) // end of block
}

/** A 15-bit hash of the 3 bytes at [pos] of [data]. */
private fun hash3(data: ByteArray, pos: Int): Int =
    (((data[pos].toInt() and 0xFF) shl 10) xor ((data[pos + 1].toInt() and 0xFF) shl 5) xor (data[pos + 2].toInt() and 0xFF)) and
        HASH_MASK

/** How many bytes from [candidate] equal those from [pos], up to [maxLength]; overlapping runs are allowed. */
private fun matchLength(data: ByteArray, candidate: Int, pos: Int, maxLength: Int): Int {
    var length = 0
    while (length < maxLength && data[candidate + length] == data[pos + length]) length++
    return length
}

private fun writeLiteral(out: BitWriter, symbol: Int) {
    out.writeBits(FIXED_LITERAL_CODES[symbol], fixedLiteralLength(symbol))
}

/** Writes a back-reference: the length symbol and extra bits, then the 5-bit distance code and extra bits. */
private fun writeMatch(out: BitWriter, length: Int, distance: Int) {
    val lengthIndex = lastIndexAtMost(LENGTH_BASE, length)
    writeLiteral(out, 257 + lengthIndex)
    out.writeBits(length - LENGTH_BASE[lengthIndex], LENGTH_EXTRA[lengthIndex])
    val distanceIndex = lastIndexAtMost(DISTANCE_BASE, distance)
    out.writeBits(reverseBits(distanceIndex, 5), 5)
    out.writeBits(distance - DISTANCE_BASE[distanceIndex], DISTANCE_EXTRA[distanceIndex])
}

/** The index of the last entry of the ascending [bases] that is at most [value]. */
private fun lastIndexAtMost(bases: IntArray, value: Int): Int {
    var low = 0
    var high = bases.size - 1
    while (low < high) {
        val mid = (low + high + 1) ushr 1
        if (bases[mid] <= value) low = mid else high = mid - 1
    }
    return low
}
