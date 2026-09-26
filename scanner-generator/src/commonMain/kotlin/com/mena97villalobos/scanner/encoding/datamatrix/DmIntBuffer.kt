// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.datamatrix

/**
 * A growable list of ints with O(1) removal from the front. The Data Matrix port uses it wherever
 * ZXing uses a `StringBuilder` of chars: the codeword stream, and the pending C40/Text/X12,
 * EDIFACT and Base 256 values (spec D.3 #2: codewords are ints, never chars). Not thread-safe;
 * every encoder run uses its own instances.
 */
internal class DmIntBuffer(initialCapacity: Int = 16) {

    private var data = IntArray(maxOf(initialCapacity, 4))
    private var head = 0
    private var tail = 0

    /** The number of values. */
    val size: Int
        get() = tail - head

    /** The value at [index], counted from the front. */
    operator fun get(index: Int): Int {
        checkIndex(index)
        return data[head + index]
    }

    /** Replaces the value at [index], counted from the front. */
    operator fun set(index: Int, value: Int) {
        checkIndex(index)
        data[head + index] = value
    }

    /** Appends [value]. */
    fun add(value: Int) {
        ensureRoom(1)
        data[tail++] = value
    }

    /** Inserts [value] before position [index] (`0..size`), shifting the rest back. */
    fun insert(index: Int, value: Int) {
        if (index < 0 || index > size) throw IndexOutOfBoundsException("index $index, size $size")
        ensureRoom(1)
        val at = head + index
        data.copyInto(data, destinationOffset = at + 1, startIndex = at, endIndex = tail)
        data[at] = value
        tail++
    }

    /** Removes the first [count] values (`StringBuilder.delete(0, count)`). */
    fun removeFirst(count: Int) {
        require(count in 0..size) { "count $count, size $size" }
        head += count
        if (head == tail) {
            head = 0
            tail = 0
        }
    }

    /** Keeps only the first [newSize] values (`StringBuilder.setLength` to a smaller length). */
    fun truncate(newSize: Int) {
        require(newSize in 0..size) { "newSize $newSize, size $size" }
        tail = head + newSize
    }

    /** A copy of the values, front first. */
    fun toIntArray(): IntArray = data.copyOfRange(head, tail)

    private fun checkIndex(index: Int) {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException("index $index, size $size")
    }

    /** Makes room for [extra] more values at the back, compacting or growing the array. */
    private fun ensureRoom(extra: Int) {
        if (tail + extra <= data.size) return
        val count = tail - head
        val target = if (count + extra <= data.size) data else IntArray(maxOf(data.size * 2, count + extra))
        data.copyInto(target, destinationOffset = 0, startIndex = head, endIndex = tail)
        data = target
        head = 0
        tail = count
    }
}
