// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.pdf417

/**
 * A growable list of PDF417 codewords (0..928) backed by an [IntArray], standing in for the
 * `StringBuilder` of chars that ZXing's encoder appends codewords to (spec D.3 #2: codewords are
 * never strings). Local to one encoding call.
 */
internal class CodewordBuffer(initialCapacity: Int = 16) {
    private var values = IntArray(maxOf(initialCapacity, 1))

    /** The number of codewords appended so far. */
    var size: Int = 0
        private set

    /** Appends [codeword]. */
    fun add(codeword: Int) {
        if (size == values.size) values = values.copyOf(values.size * 2)
        values[size++] = codeword
    }

    /** The codeword at [index]. */
    operator fun get(index: Int): Int {
        if (index !in 0..<size) throw IndexOutOfBoundsException("index $index, size $size")
        return values[index]
    }

    /** A copy of the codewords appended so far. */
    fun toIntArray(): IntArray = values.copyOf(size)
}
