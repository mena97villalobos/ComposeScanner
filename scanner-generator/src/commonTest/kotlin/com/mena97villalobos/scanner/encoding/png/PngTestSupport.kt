// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

import androidx.compose.ui.graphics.toArgb
import com.mena97villalobos.scanner.BarcodeStyle
import kotlin.math.floor
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/*
 * Test-side readers for the PNG writer's output, written independently of the code under test so
 * that commonTest can check the bytes on both platforms: a table-free CRC-32, a naive Adler-32, a
 * DEFLATE decoder (stored and fixed-Huffman blocks, canonical Huffman decoding as RFC 1951 §3.2.2
 * defines it) and a PNG chunk reader.
 */

/** CRC-32 computed bit by bit, with no table: the reference for [crc32]. */
fun referenceCrc32(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
    var crc = -1
    for (i in offset until offset + length) {
        crc = crc xor (data[i].toInt() and 0xFF)
        repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xEDB88320.toInt() else crc ushr 1 }
    }
    return crc.inv()
}

/** Adler-32 reduced after every byte: the reference for [adler32]. */
fun referenceAdler32(data: ByteArray): Int {
    var a = 1
    var b = 0
    for (byte in data) {
        a = (a + (byte.toInt() and 0xFF)) % 65_521
        b = (b + a) % 65_521
    }
    return (b shl 16) or a
}

/**
 * Source-over of [foreground] onto [background] (ARGB, straight alpha), computed in doubles from
 * the textbook formula α = αf + αb(1 − αf), c = (cf·αf + cb·αb(1 − αf)) / α, each value rounded
 * half up: the reference for [sourceOver]. The weights are whole numbers scaled by 255², so every
 * quotient is correctly rounded and exact ties stay exact. A result with no alpha is [background].
 */
fun referenceSourceOver(foreground: Int, background: Int): Int {
    val foregroundAlpha = (foreground ushr 24).toDouble()
    val backgroundAlpha = (background ushr 24).toDouble()
    val foregroundWeight = foregroundAlpha * 255.0
    val backgroundWeight = backgroundAlpha * (255.0 - foregroundAlpha)
    val total = foregroundWeight + backgroundWeight
    if (total == 0.0) return background
    fun channel(shift: Int): Int {
        val f = ((foreground ushr shift) and 0xFF).toDouble()
        val b = ((background ushr shift) and 0xFF).toDouble()
        return floor((f * foregroundWeight + b * backgroundWeight) / total + 0.5).toInt()
    }
    val alpha = floor(total / 255.0 + 0.5).toInt()
    return (alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

/** The ARGB colour a light pixel of [style] has in the PNG: the background. */
fun lightArgb(style: BarcodeStyle): Int = style.background.toArgb()

/** The ARGB colour a dark pixel of [style] has in the PNG: the foreground drawn over the background. */
fun darkArgb(style: BarcodeStyle): Int = referenceSourceOver(style.foreground.toArgb(), style.background.toArgb())

/** Upper-case hex of [bytes], two digits per byte. */
fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }

/** The inverse of [toHex]. */
fun hexToBytes(hex: String): ByteArray {
    require(hex.length % 2 == 0) { "odd hex length" }
    return ByteArray(hex.length / 2) { i -> hex.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
}

/**
 * What [TestInflater.inflate] saw, to check that the compressor exercised a case.
 *
 * @property output the decompressed bytes.
 * @property blockTypes the BTYPE of every block, in order.
 * @property literals how many literal symbols were decoded.
 * @property matches how many length/distance pairs were decoded.
 * @property longestMatch the longest match length decoded.
 * @property farthestDistance the largest distance decoded.
 * @property bytesConsumed how many input bytes the stream used (the last one possibly partially).
 */
class Inflated(
    val output: ByteArray,
    val blockTypes: List<Int>,
    val literals: Int,
    val matches: Int,
    val longestMatch: Int,
    val farthestDistance: Int,
    val bytesConsumed: Int,
)

/** A minimal DEFLATE decoder (RFC 1951) for stored and fixed-Huffman blocks. */
object TestInflater {

    private val LENGTH_BASE = intArrayOf(
        3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258,
    )
    private val LENGTH_EXTRA = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
    private val DISTANCE_BASE = intArrayOf(
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097,
        6145, 8193, 12289, 16385, 24577,
    )
    private val DISTANCE_EXTRA = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)

    /** A canonical Huffman code: symbol count per length and the symbols ordered by (length, value). */
    private class Huffman(lengths: IntArray) {
        val counts = IntArray(16)
        val symbols: IntArray

        init {
            for (length in lengths) counts[length]++
            counts[0] = 0
            val offsets = IntArray(16)
            for (len in 1 until 15) offsets[len + 1] = offsets[len] + counts[len]
            symbols = IntArray(lengths.size)
            for (symbol in lengths.indices) if (lengths[symbol] != 0) symbols[offsets[lengths[symbol]]++] = symbol
        }
    }

    private val FIXED_LITERALS = Huffman(IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 })
    private val FIXED_DISTANCES = Huffman(IntArray(30) { 5 })

    /** A growable byte buffer. */
    private class ByteSink {
        private var buffer = ByteArray(1024)
        var size = 0
            private set

        fun add(value: Byte) {
            if (size == buffer.size) buffer = buffer.copyOf(buffer.size * 2)
            buffer[size++] = value
        }

        operator fun get(index: Int): Byte = buffer[index]

        fun toByteArray(): ByteArray = buffer.copyOf(size)
    }

    private class Bits(val data: ByteArray, var pos: Int) {
        var bitBuffer = 0
        var bitCount = 0

        fun bits(count: Int): Int {
            var value = bitBuffer
            while (bitCount < count) {
                if (pos >= data.size) fail("DEFLATE stream ends early")
                value = value or ((data[pos++].toInt() and 0xFF) shl bitCount)
                bitCount += 8
            }
            bitBuffer = value ushr count
            bitCount -= count
            return value and ((1 shl count) - 1)
        }

        fun decode(code: Huffman): Int {
            var value = 0
            var first = 0
            var index = 0
            for (len in 1..15) {
                value = value or bits(1)
                val count = code.counts[len]
                if (value - first < count) return code.symbols[index + value - first]
                index += count
                first = (first + count) shl 1
                value = value shl 1
            }
            fail("invalid Huffman code")
        }
    }

    /** Decodes the raw DEFLATE stream starting at [offset] of [data]. Dynamic blocks fail the test. */
    fun inflate(data: ByteArray, offset: Int = 0): Inflated {
        val input = Bits(data, offset)
        val out = ByteSink()
        val blockTypes = mutableListOf<Int>()
        var literals = 0
        var matches = 0
        var longest = 0
        var farthest = 0
        do {
            val last = input.bits(1) == 1
            val type = input.bits(2)
            blockTypes += type
            when (type) {
                0 -> {
                    input.bitBuffer = 0
                    input.bitCount = 0
                    val length = input.bits(16)
                    val complement = input.bits(16)
                    assertEquals(length, complement.inv() and 0xFFFF, "stored block LEN/NLEN")
                    repeat(length) { out.add(input.bits(8).toByte()) }
                }
                1 -> while (true) {
                    val symbol = input.decode(FIXED_LITERALS)
                    when {
                        symbol < 256 -> {
                            out.add(symbol.toByte())
                            literals++
                        }
                        symbol == 256 -> break
                        else -> {
                            val index = symbol - 257
                            if (index >= 29) fail("invalid length symbol $symbol")
                            val length = LENGTH_BASE[index] + input.bits(LENGTH_EXTRA[index])
                            val distanceCode = input.decode(FIXED_DISTANCES)
                            if (distanceCode >= 30) fail("invalid distance code $distanceCode")
                            val distance = DISTANCE_BASE[distanceCode] + input.bits(DISTANCE_EXTRA[distanceCode])
                            if (distance > out.size) fail("distance $distance reaches before the start")
                            if (distance > 32_768) fail("distance $distance is outside the window")
                            repeat(length) { out.add(out[out.size - distance]) }
                            matches++
                            longest = maxOf(longest, length)
                            farthest = maxOf(farthest, distance)
                        }
                    }
                }
                else -> fail("unexpected block type $type")
            }
        } while (!last)
        return Inflated(out.toByteArray(), blockTypes, literals, matches, longest, farthest, input.pos - offset)
    }

    /** Decodes a zlib stream (RFC 1950), checking the header and the Adler-32 trailer, and that nothing follows it. */
    fun inflateZlib(stream: ByteArray): Inflated {
        val cmf = stream[0].toInt() and 0xFF
        val flg = stream[1].toInt() and 0xFF
        assertEquals(8, cmf and 0x0F, "zlib compression method")
        assertTrue((cmf ushr 4) <= 7, "zlib window size")
        assertEquals(0, (cmf * 256 + flg) % 31, "zlib FCHECK")
        assertEquals(0, flg and 0x20, "zlib preset dictionary")
        val inflated = inflate(stream, 2)
        val trailer = 2 + inflated.bytesConsumed
        assertEquals(stream.size, trailer + 4, "bytes after the zlib trailer")
        val stored = readIntBigEndian(stream, trailer)
        assertEquals(referenceAdler32(inflated.output), stored, "Adler-32 trailer")
        return inflated
    }
}

/** The big-endian Int at [offset]. */
fun readIntBigEndian(data: ByteArray, offset: Int): Int =
    ((data[offset].toInt() and 0xFF) shl 24) or ((data[offset + 1].toInt() and 0xFF) shl 16) or
        ((data[offset + 2].toInt() and 0xFF) shl 8) or (data[offset + 3].toInt() and 0xFF)

/**
 * One chunk of a PNG file.
 *
 * @property type the 4-letter chunk type.
 * @property data the chunk data.
 * @property storedCrc the CRC field as written.
 * @property computedCrc [referenceCrc32] of the type and data.
 */
class PngChunk(val type: String, val data: ByteArray, val storedCrc: Int, val computedCrc: Int)

/** The 8-byte PNG signature, spelled out independently of the writer. */
val EXPECTED_PNG_SIGNATURE: ByteArray = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

/** Splits [png] into chunks after checking the signature; fails if the file is truncated or has bytes after IEND. */
fun readPngChunks(png: ByteArray): List<PngChunk> {
    assertTrue(png.size >= 8 && png.copyOf(8).contentEquals(EXPECTED_PNG_SIGNATURE), "PNG signature")
    val chunks = mutableListOf<PngChunk>()
    var offset = 8
    while (offset < png.size) {
        assertTrue(offset + 12 <= png.size, "truncated chunk at $offset")
        val length = readIntBigEndian(png, offset)
        assertTrue(length >= 0 && offset + 12 + length <= png.size, "chunk length $length at $offset")
        val type = (0 until 4).map { (png[offset + 4 + it].toInt() and 0xFF).toChar() }.joinToString("")
        val data = png.copyOfRange(offset + 8, offset + 8 + length)
        val stored = readIntBigEndian(png, offset + 8 + length)
        chunks += PngChunk(type, data, stored, referenceCrc32(png, offset + 4, 4 + length))
        offset += 12 + length
        if (type == "IEND") break
    }
    assertEquals(png.size, offset, "bytes after IEND")
    return chunks
}

/**
 * A PNG decoded by [decodeTestPng].
 *
 * @property width image width in pixels.
 * @property height image height in pixels.
 * @property palette the PLTE colours as ARGB, alpha from tRNS (255 when absent).
 * @property scanlines the inflated IDAT data (filter byte + packed row per scanline).
 * @property chunkTypes the chunk types in file order.
 */
class TestPng(
    val width: Int,
    val height: Int,
    val palette: IntArray,
    val scanlines: ByteArray,
    val chunkTypes: List<String>,
) {
    private val stride = (width + 7) / 8 + 1

    /** The palette index of the pixel at ([x], [y]). */
    fun index(x: Int, y: Int): Int = (scanlines[y * stride + 1 + x / 8].toInt() shr (7 - x % 8)) and 1

    /** The ARGB colour of the pixel at ([x], [y]). */
    fun argb(x: Int, y: Int): Int = palette[index(x, y)]
}

/**
 * Decodes a PNG as the writer produces it (1-bit indexed colour, no interlace, filter 0 on every
 * row), checking every CRC, the chunk layout and the zlib stream on the way.
 */
fun decodeTestPng(png: ByteArray): TestPng {
    val chunks = readPngChunks(png)
    for (chunk in chunks) assertEquals(chunk.computedCrc, chunk.storedCrc, "CRC of ${chunk.type}")
    val types = chunks.map { it.type }
    assertEquals("IHDR", types.first(), "first chunk")
    assertEquals("IEND", types.last(), "last chunk")
    val ihdr = chunks.first().data
    assertEquals(13, ihdr.size, "IHDR length")
    val width = readIntBigEndian(ihdr, 0)
    val height = readIntBigEndian(ihdr, 4)
    assertEquals(listOf(1, 3, 0, 0, 0), (8 until 13).map { ihdr[it].toInt() }, "IHDR depth/type/methods")
    val plte = chunks.single { it.type == "PLTE" }.data
    assertEquals(6, plte.size, "PLTE with two entries")
    val trns = chunks.singleOrNull { it.type == "tRNS" }?.data
    val palette = IntArray(2) { i ->
        val alpha = if (trns != null && i < trns.size) trns[i].toInt() and 0xFF else 255
        (alpha shl 24) or ((plte[3 * i].toInt() and 0xFF) shl 16) or ((plte[3 * i + 1].toInt() and 0xFF) shl 8) or
            (plte[3 * i + 2].toInt() and 0xFF)
    }
    val idat = chunks.filter { it.type == "IDAT" }.fold(ByteArray(0)) { acc, chunk -> acc + chunk.data }
    val scanlines = TestInflater.inflateZlib(idat).output
    val rowBytes = (width + 7) / 8
    assertEquals(height * (rowBytes + 1), scanlines.size, "inflated size")
    for (y in 0 until height) {
        val start = y * (rowBytes + 1)
        assertEquals(0, scanlines[start].toInt(), "filter type of row $y")
        val padBits = rowBytes * 8 - width
        if (padBits > 0) {
            val last = scanlines[start + rowBytes].toInt() and ((1 shl padBits) - 1)
            assertEquals(0, last, "padding bits of row $y")
        }
    }
    return TestPng(width, height, palette, scanlines, types)
}
