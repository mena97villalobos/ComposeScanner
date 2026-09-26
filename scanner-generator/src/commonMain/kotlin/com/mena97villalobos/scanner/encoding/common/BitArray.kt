/*
 * Copyright 2007 ZXing authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modifications Copyright 2026 Bryan Mena: ported to Kotlin Multiplatform from zxing/zxing
 * core/src/main/java/com/google/zxing/common/BitArray.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: only the subset the encoders use (append, get/set, xor, toBytes, equality, toString);
 * integer capacity growth instead of a float load factor; an IntArray overload of toBytes.
 */
package com.mena97villalobos.scanner.encoding.common

/**
 * A growable array of bits, packed into ints (bit i is bit `i and 31` of word `i / 32`). Used by
 * the QR and Aztec encoders to assemble their bit streams. Not thread-safe; every encoder call
 * uses its own instances.
 */
internal class BitArray private constructor(private var bits: IntArray, size: Int) {

    /** The number of bits. */
    var size: Int = size
        private set

    /** An empty array. */
    constructor() : this(IntArray(0), 0)

    /** An array of [size] bits, all unset. */
    constructor(size: Int) : this(makeArray(size), size)

    /** The number of bytes needed to hold [size] bits. */
    val sizeInBytes: Int
        get() = (size + 7) / 8

    private fun ensureCapacity(newSize: Int) {
        if (newSize > bits.size * 32) {
            // ZXing grows to ceil(newSize / 0.75f) bits. newSize + newSize / 3 + 1 is an integer
            // approximation of that ~4/3 growth that never allocates less than ZXing (one bit more
            // when newSize is a multiple of 3). Only the spare capacity differs, which equals and
            // hashCode ignore.
            bits = bits.copyOf(makeArray(newSize + newSize / 3 + 1).size)
        }
    }

    /** Returns `true` if bit [i] is set. */
    operator fun get(i: Int): Boolean = (bits[i / 32] and (1 shl (i and 0x1F))) != 0

    /** Sets bit [i]. */
    fun set(i: Int) {
        bits[i / 32] = bits[i / 32] or (1 shl (i and 0x1F))
    }

    /** Flips bit [i]. */
    fun flip(i: Int) {
        bits[i / 32] = bits[i / 32] xor (1 shl (i and 0x1F))
    }

    /** Appends one bit. */
    fun appendBit(bit: Boolean) {
        ensureCapacity(size + 1)
        if (bit) {
            bits[size / 32] = bits[size / 32] or (1 shl (size and 0x1F))
        }
        size++
    }

    /**
     * Appends the [numBits] least-significant bits of [value], most significant first. For
     * example, appending 6 bits from 0x1E appends 0, 1, 1, 1, 1, 0 in that order.
     */
    fun appendBits(value: Int, numBits: Int) {
        require(numBits in 0..32) { "Num bits must be between 0 and 32" }
        var nextSize = size
        ensureCapacity(nextSize + numBits)
        for (numBitsLeft in numBits - 1 downTo 0) {
            if ((value and (1 shl numBitsLeft)) != 0) {
                bits[nextSize / 32] = bits[nextSize / 32] or (1 shl (nextSize and 0x1F))
            }
            nextSize++
        }
        size = nextSize
    }

    /** Appends every bit of [other]. */
    fun appendBitArray(other: BitArray) {
        val otherSize = other.size
        ensureCapacity(size + otherSize)
        for (i in 0 until otherSize) {
            appendBit(other[i])
        }
    }

    /** XORs [other] into this array; both must have the same [size]. */
    fun xor(other: BitArray) {
        require(size == other.size) { "Sizes don't match" }
        for (i in 0 until minOf(bits.size, other.bits.size)) {
            // The last int could be incomplete (i.e. not have 32 bits in
            // it) but there is no problem since 0 XOR 0 == 0.
            bits[i] = bits[i] xor other.bits[i]
        }
    }

    /**
     * Writes [numBytes] bytes starting at bit [bitOffset] into [array] at [offset], most
     * significant bit first.
     */
    fun toBytes(bitOffset: Int, array: ByteArray, offset: Int, numBytes: Int) {
        var bit = bitOffset
        for (i in 0 until numBytes) {
            var theByte = 0
            for (j in 0 until 8) {
                if (get(bit)) {
                    theByte = theByte or (1 shl (7 - j))
                }
                bit++
            }
            array[offset + i] = theByte.toByte()
        }
    }

    /**
     * Like the [ByteArray] overload, but writes each byte as an unsigned `Int` (0..255), the form
     * the Reed-Solomon encoder takes (spec D.3: codewords are `IntArray`s).
     */
    fun toBytes(bitOffset: Int, array: IntArray, offset: Int, numBytes: Int) {
        var bit = bitOffset
        for (i in 0 until numBytes) {
            var theByte = 0
            for (j in 0 until 8) {
                if (get(bit)) {
                    theByte = theByte or (1 shl (7 - j))
                }
                bit++
            }
            array[offset + i] = theByte
        }
    }

    override fun equals(other: Any?): Boolean {
        if (other !is BitArray) return false
        if (size != other.size) return false
        for (i in 0 until size) {
            if (get(i) != other[i]) return false
        }
        return true
    }

    override fun hashCode(): Int {
        var result = size
        val words = (size + 31) / 32
        for (i in 0 until words) {
            // Only bits below size take part, so equal arrays hash equally whatever lies beyond.
            val valid = if (i == words - 1 && size % 32 != 0) (1 shl (size % 32)) - 1 else -1
            result = 31 * result + (bits[i] and valid)
        }
        return result
    }

    /** ZXing's format: a space before every 8 bits, then `X` for set and `.` for unset bits. */
    override fun toString(): String {
        val result = StringBuilder(size + (size / 8) + 1)
        for (i in 0 until size) {
            if ((i and 0x07) == 0) {
                result.append(' ')
            }
            result.append(if (get(i)) 'X' else '.')
        }
        return result.toString()
    }

    private companion object {
        fun makeArray(size: Int): IntArray = IntArray((size + 31) / 32)
    }
}
