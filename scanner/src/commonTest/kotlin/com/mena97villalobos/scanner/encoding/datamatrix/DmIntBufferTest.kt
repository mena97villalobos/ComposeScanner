package com.mena97villalobos.scanner.encoding.datamatrix

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The int buffer that stands in for ZXing's StringBuilders, checked against a plain list. */
class DmIntBufferTest {

    @Test
    fun behavesLikeAList() {
        val buffer = DmIntBuffer(initialCapacity = 1)
        val list = mutableListOf<Int>()
        var next = 0
        repeat(2_000) { step ->
            when (step % 7) {
                0, 1, 2 -> {
                    buffer.add(next)
                    list.add(next++)
                }
                3 -> if (list.size >= 3) {
                    buffer.removeFirst(3)
                    repeat(3) { list.removeAt(0) }
                }
                4 -> {
                    val at = if (list.isEmpty()) 0 else step % (list.size + 1)
                    buffer.insert(at, -step)
                    list.add(at, -step)
                }
                5 -> if (list.isNotEmpty()) {
                    buffer[0] = step
                    list[0] = step
                }
                else -> if (list.size > 5) {
                    buffer.truncate(list.size - 2)
                    list.subList(list.size - 2, list.size).clear()
                }
            }
            assertEquals(list.size, buffer.size, "size at step $step")
        }
        assertContentEquals(list.toIntArray(), buffer.toIntArray())
        for (i in list.indices) assertEquals(list[i], buffer[i])
    }

    @Test
    fun rejectsOutOfRangeAccess() {
        val buffer = DmIntBuffer()
        buffer.add(1)
        assertFailsWith<IndexOutOfBoundsException> { buffer[1] }
        assertFailsWith<IndexOutOfBoundsException> { buffer[-1] }
        assertFailsWith<IndexOutOfBoundsException> { buffer.insert(2, 0) }
        assertFailsWith<IllegalArgumentException> { buffer.removeFirst(2) }
        assertFailsWith<IllegalArgumentException> { buffer.truncate(2) }
        buffer.removeFirst(1)
        assertEquals(0, buffer.size)
        assertContentEquals(IntArray(0), buffer.toIntArray())
    }
}
