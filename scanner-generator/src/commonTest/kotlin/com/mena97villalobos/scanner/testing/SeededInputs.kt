package com.mena97villalobos.scanner.testing

import kotlin.random.Random

/**
 * Deterministic generators of test inputs. Every run with the same [seed] produces the same
 * sequence, so a failure can be replayed; run the checks through [withSeed] so that the seed is
 * printed in every failure message.
 *
 * ```kotlin
 * withSeed(0x5EED_0001) { inputs ->
 *     repeat(300) { i -> checkQrParity(inputs.qrAlphanumeric(inputs.int(1..60))) }
 * }
 * ```
 */
class SeededInputs(val seed: Long) {

    /** The underlying generator; use it for anything the helpers below do not cover. */
    val random: Random = Random(seed)

    /** An int in [range]. */
    fun int(range: IntRange): Int = random.nextInt(range.first, range.last + 1)

    /** A uniformly chosen element of [items]. */
    fun <T> pick(items: List<T>): T = items[random.nextInt(items.size)]

    /** [length] ASCII digits `0-9`. */
    fun digits(length: Int): String = fromAlphabet(DIGITS, length)

    /** [length] characters of the 45-character QR alphanumeric set `0-9 A-Z space $ % * + - . / :`. */
    fun qrAlphanumeric(length: Int): String = fromAlphabet(QR_ALPHANUMERIC, length)

    /** [length] printable ASCII characters, U+0020..U+007E. */
    fun printableAscii(length: Int): String = CharArray(length) { (0x20 + random.nextInt(0x5F)).toChar() }.concatToString()

    /** [length] ASCII characters, U+0000..U+007F, control characters included. */
    fun ascii(length: Int): String = CharArray(length) { random.nextInt(0x80).toChar() }.concatToString()

    /** [length] ISO-8859-1 characters, U+0000..U+00FF. */
    fun latin1(length: Int): String = CharArray(length) { random.nextInt(0x100).toChar() }.concatToString()

    /**
     * Well-formed text of [codePoints] code points mixing ASCII, Latin-1, Greek/Cyrillic, CJK,
     * Hebrew and Arabic (right to left), combining marks and emoji (surrogate pairs). The UTF-16
     * length is between [codePoints] and twice that.
     */
    fun unicode(codePoints: Int): String = buildString {
        repeat(codePoints) {
            val range = pick(UNICODE_RANGES)
            appendCodePoint(int(range))
        }
    }

    /** [length] arbitrary bytes. */
    fun bytes(length: Int): ByteArray = random.nextBytes(length)

    private fun fromAlphabet(alphabet: String, length: Int): String =
        CharArray(length) { alphabet[random.nextInt(alphabet.length)] }.concatToString()

    companion object {
        /** The ASCII digits. */
        const val DIGITS: String = "0123456789"

        /** The QR code alphanumeric character set, in ISO/IEC 18004 order. */
        const val QR_ALPHANUMERIC: String = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"

        private val UNICODE_RANGES: List<IntRange> = listOf(
            0x20..0x7E, // ASCII
            0xA0..0xFF, // Latin-1 supplement
            0x391..0x3C9, // Greek
            0x410..0x44F, // Cyrillic
            0x5D0..0x5EA, // Hebrew (RTL)
            0x627..0x64A, // Arabic (RTL)
            0x300..0x36F, // combining diacritical marks
            0x4E00..0x9FFF, // CJK unified ideographs
            0x3040..0x309F, // Hiragana
            0x1F600..0x1F64F, // emoticons (surrogate pairs)
            0x1F300..0x1F5FF, // pictographs (surrogate pairs)
        )
    }
}

/** Appends [codePoint] as one char or a surrogate pair. */
fun StringBuilder.appendCodePoint(codePoint: Int): StringBuilder {
    if (codePoint < 0x10000) {
        append(codePoint.toChar())
    } else {
        val v = codePoint - 0x10000
        append((0xD800 + (v shr 10)).toChar())
        append((0xDC00 + (v and 0x3FF)).toChar())
    }
    return this
}

/**
 * Runs [block] with a [SeededInputs] for [seed]; any failure is rethrown as an [AssertionError]
 * whose message starts with the seed, so the exact inputs can be regenerated.
 */
fun <T> withSeed(seed: Long, block: (SeededInputs) -> T): T {
    val inputs = SeededInputs(seed)
    try {
        return block(inputs)
    } catch (e: Throwable) {
        throw AssertionError("[seed=$seed] ${e.message}", e)
    }
}
