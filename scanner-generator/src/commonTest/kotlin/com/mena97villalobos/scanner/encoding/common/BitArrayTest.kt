/*
 * Copyright 2008 ZXing authors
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
 * core/src/test/java/com/google/zxing/qrcode/encoder/BitVectorTestCase.java (Copyright 2008 ZXing
 * authors) and core/src/test/java/com/google/zxing/common/BitArrayTestCase.java (testGetSet and
 * testFlip, Copyright 2007 ZXing authors) at tag zxing-3.5.4 (f651b0a0). Changes: Kotlin test
 * names; toBytes, equality and growth checks added.
 */
package com.mena97villalobos.scanner.encoding.common

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BitArrayTest {

    /** The first 32 bits as an unsigned value, bit 0 most significant (BitVectorTestCase.getUnsignedInt). */
    private fun unsignedInt(v: BitArray): Long {
        var result = 0L
        for (i in 0 until 32) {
            if (i < v.size && v[i]) {
                result = result or (1L shl (31 - i))
            }
        }
        return result
    }

    // --- ported from BitVectorTestCase ---

    @Test
    fun testAppendBit() {
        val v = BitArray()
        assertEquals(0, v.sizeInBytes)
        val expected = longArrayOf(
            0x80000000L, 0x80000000L, 0xa0000000L, 0xa0000000L, 0xa8000000L,
            0xa8000000L, 0xaa000000L, 0xaa000000L, 0xaa800000L, 0xaa800000L,
        )
        for (i in expected.indices) {
            v.appendBit(i % 2 == 0) // 1010101010
            assertEquals(i + 1, v.size)
            assertEquals(expected[i], unsignedInt(v))
        }
    }

    @Test
    fun testAppendBits() {
        var v = BitArray()
        v.appendBits(0x1, 1)
        assertEquals(1, v.size)
        assertEquals(0x80000000L, unsignedInt(v))
        v = BitArray()
        v.appendBits(0xff, 8)
        assertEquals(8, v.size)
        assertEquals(0xff000000L, unsignedInt(v))
        v = BitArray()
        v.appendBits(0xff7, 12)
        assertEquals(12, v.size)
        assertEquals(0xff700000L, unsignedInt(v))
    }

    @Test
    fun testNumBytes() {
        val v = BitArray()
        assertEquals(0, v.sizeInBytes)
        v.appendBit(false)
        // 1 bit was added in the vector, so 1 byte should be consumed.
        assertEquals(1, v.sizeInBytes)
        v.appendBits(0, 7)
        assertEquals(1, v.sizeInBytes)
        v.appendBits(0, 8)
        assertEquals(2, v.sizeInBytes)
        v.appendBits(0, 1)
        // We now have 17 bits, so 3 bytes should be consumed.
        assertEquals(3, v.sizeInBytes)
    }

    @Test
    fun testAppendBitVector() {
        val v1 = BitArray()
        v1.appendBits(0xbe, 8)
        val v2 = BitArray()
        v2.appendBits(0xef, 8)
        v1.appendBitArray(v2)
        // beef = 1011 1110 1110 1111
        assertEquals(" X.XXXXX. XXX.XXXX", v1.toString())
    }

    @Test
    fun testXOR() {
        val v1 = BitArray()
        v1.appendBits(0x5555aaaa, 32)
        val v2 = BitArray()
        v2.appendBits(0xaaaa5555.toInt(), 32)
        v1.xor(v2)
        assertEquals(0xffffffffL, unsignedInt(v1))
    }

    @Test
    fun testXOR2() {
        val v1 = BitArray()
        v1.appendBits(0x2a, 7) // 010 1010
        val v2 = BitArray()
        v2.appendBits(0x55, 7) // 101 0101
        v1.xor(v2)
        assertEquals(0xfe000000L, unsignedInt(v1)) // 1111 1110
    }

    @Test
    fun testAt() {
        val v = BitArray()
        v.appendBits(0xdead, 16) // 1101 1110 1010 1101
        val expected = "1101111010101101"
        for (i in expected.indices) {
            assertEquals(expected[i] == '1', v[i], "bit $i")
        }
    }

    @Test
    fun testToString() {
        val v = BitArray()
        v.appendBits(0xdead, 16) // 1101 1110 1010 1101
        assertEquals(" XX.XXXX. X.X.XX.X", v.toString())
    }

    // --- ported from BitArrayTestCase ---

    @Test
    fun testGetSet() {
        val array = BitArray(33)
        for (i in 0 until 33) {
            assertFalse(array[i])
            array.set(i)
            assertTrue(array[i])
        }
    }

    @Test
    fun testFlip() {
        val array = BitArray(32)
        assertFalse(array[5])
        array.flip(5)
        assertTrue(array[5])
        array.flip(5)
        assertFalse(array[5])
    }

    // --- additions ---

    @Test
    fun toBytesWritesMostSignificantBitFirst() {
        val v = BitArray()
        v.appendBits(0xdeadbeef.toInt(), 32)
        v.appendBits(0x5, 3) // a partial last byte: 101 -> 1010 0000
        val bytes = ByteArray(5)
        v.toBytes(0, bytes, 0, 5)
        assertContentEquals(byteArrayOf(0xde.toByte(), 0xad.toByte(), 0xbe.toByte(), 0xef.toByte(), 0xa0.toByte()), bytes)
        val ints = IntArray(6)
        v.toBytes(8, ints, 1, 3)
        assertContentEquals(intArrayOf(0, 0xad, 0xbe, 0xef, 0, 0), ints)
    }

    @Test
    fun growsAcrossManyWords() {
        val v = BitArray()
        repeat(1000) { v.appendBits(it and 0x7, 3) }
        assertEquals(3000, v.size)
        for (i in 0 until 1000) {
            val value = (if (v[3 * i]) 4 else 0) + (if (v[3 * i + 1]) 2 else 0) + (if (v[3 * i + 2]) 1 else 0)
            assertEquals(i and 0x7, value, "group $i")
        }
    }

    @Test
    fun equalityIgnoresCapacity() {
        val grown = BitArray()
        repeat(100) { grown.appendBit(it % 3 == 0) }
        val exact = BitArray(100)
        for (i in 0 until 100) if (i % 3 == 0) exact.set(i)
        assertEquals(exact, grown)
        assertEquals(exact.hashCode(), grown.hashCode())
        grown.appendBit(false)
        assertNotEquals(exact, grown)
    }

    @Test
    fun rejectsBadArguments() {
        assertFailsWith<IllegalArgumentException> { BitArray().appendBits(0, 33) }
        assertFailsWith<IllegalArgumentException> { BitArray(3).xor(BitArray(4)) }
    }
}
