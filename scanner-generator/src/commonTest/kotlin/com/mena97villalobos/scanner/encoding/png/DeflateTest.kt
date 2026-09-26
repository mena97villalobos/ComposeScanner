// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

import com.mena97villalobos.scanner.testing.withSeed
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Scanline-like data larger than several DEFLATE windows: [rows] rows of [stride] bytes (a zero
 * filter byte, then runs of 0x00 and 0xFF with an occasional mixed byte), each repeated [repeat]
 * times. `Random(seed)` is the same generator on every platform, so the bytes are too.
 */
internal fun syntheticScanlines(seed: Long, rows: Int, stride: Int, repeat: Int): ByteArray {
    val random = Random(seed)
    val data = ByteArray(rows * repeat * stride)
    for (moduleRow in 0 until rows) {
        val row = ByteArray(stride)
        var i = 1
        while (i < stride) {
            val run = 1 + random.nextInt(12)
            val value: Byte = when (random.nextInt(10)) {
                0 -> random.nextInt(256).toByte()
                in 1..4 -> -1
                else -> 0
            }
            for (j in i until minOf(stride, i + run)) row[j] = value
            i += run
        }
        for (copy in 0 until repeat) row.copyInto(data, (moduleRow * repeat + copy) * stride)
    }
    return data
}

/**
 * 150 000 bytes whose 1 KB blocks are either fresh random bytes or copies from far back (1 byte,
 * 20 000 bytes, and up to the whole 32 768-byte window), so matches reach the window's edge.
 */
internal fun farRepeats(seed: Long): ByteArray {
    val random = Random(seed)
    val data = ByteArray(150_000)
    val distances = intArrayOf(1, 20_000, 32_500, 32_767, DEFLATE_WINDOW)
    for (block in 0 until data.size / 1000) {
        val start = block * 1000
        val distance = distances[random.nextInt(distances.size)]
        val copy = start >= 40_000 && random.nextInt(3) != 0
        for (i in start until start + 1000) data[i] = if (copy) data[i - distance] else random.nextInt(256).toByte()
    }
    return data
}

/** Round trips of the fixed-Huffman DEFLATE and zlib writer through the test-side [TestInflater]. */
class DeflateTest {

    private fun rawDeflate(data: ByteArray, repeatDistance: Int = 0): ByteArray {
        val out = BitWriter(16)
        deflateFixedHuffman(data, out, repeatDistance)
        out.alignToByte()
        return out.toByteArray()
    }

    private fun roundTrip(data: ByteArray, repeatDistance: Int = 0, label: String = "size ${data.size}"): Inflated {
        val compressed = rawDeflate(data, repeatDistance)
        val inflated = TestInflater.inflate(compressed)
        assertContentEquals(data, inflated.output, label)
        assertEquals(listOf(1), inflated.blockTypes, "$label: one fixed-Huffman block")
        assertEquals(compressed.size, inflated.bytesConsumed, "$label: no trailing bytes")
        val zlib = zlibCompress(data, repeatDistance)
        assertContentEquals(data, TestInflater.inflateZlib(zlib).output, "$label (zlib)")
        return inflated
    }

    @Test
    fun blockHeaderIsFinalFixedHuffman() {
        val compressed = rawDeflate(ByteArray(0))
        // BFINAL = 1, BTYPE = 01, then the 7-bit end-of-block code 0000000: 0b0000_0011, 0b0000_0000.
        assertContentEquals(byteArrayOf(0x03, 0x00), compressed)
        assertEquals(0b011, rawDeflate("hello".encodeToByteArray())[0].toInt() and 0b111)
    }

    @Test
    fun zlibHeaderAndTrailer() {
        val data = "PNG".encodeToByteArray()
        val zlib = zlibCompress(data)
        assertEquals(0x78, zlib[0].toInt() and 0xFF, "CMF: deflate, 32 KB window")
        assertEquals(0x5E, zlib[1].toInt() and 0xFF, "FLG")
        assertEquals(0, (ZLIB_CMF * 256 + ZLIB_FLG) % 31, "FCHECK")
        assertEquals(adler32(data), readIntBigEndian(zlib, zlib.size - 4), "Adler-32 trailer, big-endian")
        assertEquals(0x01D600E6, adler32(data))
    }

    @Test
    fun smallInputsRoundTrip() {
        for (text in listOf("", "a", "ab", "abc", "aaaa", "abcabcabcabcabc", "the quick brown fox jumps over the lazy dog")) {
            roundTrip(text.encodeToByteArray(), label = "\"$text\"")
        }
        for (byte in 0..255) roundTrip(byteArrayOf(byte.toByte(), byte.toByte(), 7), label = "byte $byte")
    }

    @Test
    fun runsUseTheLongestMatch() {
        val zeros = roundTrip(ByteArray(1000))
        assertEquals(1, zeros.literals, "one literal, then distance-1 copies")
        assertEquals(4, zeros.matches, "258 + 258 + 258 + 225")
        assertEquals(DEFLATE_MAX_MATCH, zeros.longestMatch)
        assertEquals(1, zeros.farthestDistance, "runs use the distance code without extra bits")
        val rows = roundTrip(ByteArray(1000) { if (it % 10 == 0) 7 else 0 }, repeatDistance = 10)
        assertEquals(10, rows.farthestDistance, "the repeat distance beats short runs")
        // Every length from 3 to 258 at the end of a run exercises each length code and its extra bits.
        for (length in DEFLATE_MIN_MATCH..DEFLATE_MAX_MATCH + 1) {
            roundTrip(ByteArray(length + 1) { if (it == 0) 9 else 0 }, label = "run of $length")
        }
    }

    @Test
    fun matchesReachTheWholeWindow() {
        withSeed(0x5EED_DEF1L) { inputs ->
            val head = inputs.bytes(300)
            val middle = inputs.bytes(DEFLATE_WINDOW - 300)
            val data = head + middle + head
            val inflated = roundTrip(data, repeatDistance = DEFLATE_WINDOW)
            assertEquals(DEFLATE_WINDOW, inflated.farthestDistance, "distance code 29 with all 13 extra bits set")
            // Beyond the window the repeat cannot be referenced and is written as literals.
            val far = head + inputs.bytes(DEFLATE_WINDOW) + head
            assertTrue(roundTrip(far, repeatDistance = DEFLATE_WINDOW + 300).farthestDistance < DEFLATE_WINDOW)
        }
    }

    @Test
    fun randomInputsRoundTrip() {
        withSeed(0x5EED_DEF2L) { inputs ->
            repeat(60) {
                val alphabet = inputs.int(1..256)
                val data = ByteArray(inputs.int(0..5000)) { inputs.random.nextInt(alphabet).toByte() }
                roundTrip(data, repeatDistance = inputs.int(0..300), label = "alphabet $alphabet size ${data.size}")
            }
            roundTrip(inputs.bytes(70_000), label = "incompressible, larger than the window")
        }
    }

    @Test
    fun repeatDistanceFindsRepeatedRowsBeyondTheHashChains() {
        withSeed(0x5EED_DEF3L) { inputs ->
            // Scanline-like data: 40 rows of 1001 bytes drawn from {0x00, 0xFF}, each row repeated 8 times.
            val stride = 1001
            val data = ByteArray(40 * 8 * stride)
            for (moduleRow in 0 until 40) {
                val row = ByteArray(stride) { if (it == 0) 0 else if (inputs.random.nextBoolean()) -1 else 0 }
                for (copy in 0 until 8) row.copyInto(data, (moduleRow * 8 + copy) * stride)
            }
            val plain = rawDeflate(data)
            val hinted = rawDeflate(data, repeatDistance = stride)
            assertContentEquals(data, TestInflater.inflate(hinted).output)
            assertContentEquals(data, TestInflater.inflate(plain).output)
            assertTrue(hinted.size <= plain.size, "hinted ${hinted.size} vs plain ${plain.size}")
            assertTrue(hinted.size < data.size / 5, "hinted ${hinted.size} of ${data.size}")
        }
    }

    /**
     * The compressor holds a sliding buffer of 3 windows, not the whole input. These inputs span
     * many slides; their zlib streams keep the exact bytes (size and CRC-32) the whole-array
     * compressor of WP8 commit 8846ed5 produced, on both platforms.
     */
    @Test
    fun largeInputsAreByteForByteUnchangedByStreaming() {
        fun assertStream(stream: ByteArray, size: Int, crc: Int, label: String) {
            assertEquals(size, stream.size, "$label: size")
            assertEquals(crc, crc32(stream), "$label: CRC-32")
        }
        val scanlines = syntheticScanlines(0x5EED_5CA1L, 60, 1313, 18)
        assertStream(zlibCompress(scanlines, repeatDistance = 1313), 26_934, 0x9A0DC63B.toInt(), "scanlines, hinted")
        assertStream(zlibCompress(scanlines), 51_774, 0x61B04E7E, "scanlines, no hint")
        assertStream(zlibCompress(syntheticScanlines(0x5EED_5CA2L, 700, 97, 3), repeatDistance = 97), 13_446, 0xDEC99719.toInt(), "narrow rows")
        val far = farRepeats(0x5EED_FA11L)
        assertStream(zlibCompress(far), 90_846, 0xE060B9BD.toInt(), "far repeats")
        assertStream(zlibCompress(far, repeatDistance = 32_767), 90_092, 0xCB821B83.toInt(), "far repeats, hinted")
        val random = Random(0x5EED_A1F3L)
        assertStream(zlibCompress(ByteArray(100_000) { random.nextInt(3).toByte() }), 37_241, 0x75C4D459, "3-symbol alphabet")
    }

    @Test
    fun matchesReachTheWholeWindowAcrossSlides() {
        val far = farRepeats(0x5EED_FA11L)
        val inflated = roundTrip(far, label = "far repeats")
        assertEquals(DEFLATE_WINDOW, inflated.farthestDistance, "a 32 768-byte distance after the buffer has slid")
    }

    @Test
    fun theOutputDoesNotDependOnHowTheSourceSplitsItsReads() {
        withSeed(0x5EED_DEF5L) { inputs ->
            val cases = listOf(
                syntheticScanlines(inputs.random.nextLong(), 30, 701, 9) to 701,
                farRepeats(inputs.random.nextLong()) to 0,
                ByteArray(0) to 0,
                inputs.bytes(3 * DEFLATE_WINDOW + 1) to 0,
            )
            for ((data, repeatDistance) in cases) {
                val expected = zlibCompress(data, repeatDistance)
                var position = 0
                val choppy = ByteSource { destination, offset, length ->
                    val count = minOf(length, data.size - position, inputs.int(1..9) * inputs.int(1..400))
                    data.copyInto(destination, offset, position, position + count)
                    position += count
                    count
                }
                assertContentEquals(expected, zlibCompress(choppy, repeatDistance), "size ${data.size}")
            }
        }
    }

    @Test
    fun outputIsDeterministic() {
        withSeed(0x5EED_DEF4L) { inputs ->
            val data = ByteArray(20_000) { (inputs.random.nextInt(4) * 85).toByte() }
            assertContentEquals(zlibCompress(data, 97), zlibCompress(data.copyOf(), 97))
        }
    }

    @Test
    fun fixedCodeTables() {
        assertEquals(8, fixedLiteralLength(0))
        assertEquals(8, fixedLiteralLength(143))
        assertEquals(9, fixedLiteralLength(144))
        assertEquals(9, fixedLiteralLength(255))
        assertEquals(7, fixedLiteralLength(256))
        assertEquals(7, fixedLiteralLength(279))
        assertEquals(8, fixedLiteralLength(280))
        assertEquals(8, fixedLiteralLength(287))
        assertEquals(0b0001011, reverseBits(0b1101000, 7))
        assertEquals(0b1, reverseBits(0b1, 1))
        assertEquals(0, reverseBits(0, 5))
    }

    @Test
    fun bitWriterPacksLeastSignificantBitFirst() {
        val out = BitWriter(1)
        out.writeBits(1, 1)
        out.writeBits(1, 2)
        out.writeBits(0x1F, 5)
        out.writeBits(0x3, 3)
        out.alignToByte()
        out.writeIntBigEndian(0x01020304)
        repeat(100) { out.writeBits(0xAB, 8) }
        val bytes = out.toByteArray()
        assertEquals(0xFB, bytes[0].toInt() and 0xFF)
        assertEquals(0x03, bytes[1].toInt() and 0xFF)
        assertContentEquals(byteArrayOf(1, 2, 3, 4), bytes.copyOfRange(2, 6))
        assertEquals(106, bytes.size, "grows past its initial capacity")
        assertTrue(bytes.drop(6).all { it == 0xAB.toByte() })
    }
}
