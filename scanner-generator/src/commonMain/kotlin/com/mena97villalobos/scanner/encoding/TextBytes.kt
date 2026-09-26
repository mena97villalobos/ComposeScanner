// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions

/** ECI designator for UTF-8. */
internal const val ECI_UTF_8: Int = 26

/** ECI designator for ISO-8859-1. */
internal const val ECI_ISO_8859_1: Int = 3

/**
 * A 2-D payload: the [bytes] to encode plus an optional ECI designator ([eci] is `null` for no ECI
 * segment). The 2-D format encoders receive this instead of text, so they never transcode.
 *
 * @property bytes the payload bytes. Owned by this instance; encoders must not mutate them.
 * @property eci the ECI assignment number to announce before the data, or `null`.
 */
internal class SymbolInput(val bytes: ByteArray, val eci: Int?) {
    /** Never includes the payload. */
    override fun toString(): String = "SymbolInput(${bytes.size} bytes, eci=$eci)"
}

/**
 * Turns [contents] into the bytes of a 2-D [format] symbol according to [options]
 * (`characterSet` and `emitEci`); see spec C.6.
 *
 * - UTF-8: `encodeToByteArray()`, ECI 26 when a byte is above 0x7F and `emitEci` is on.
 * - ISO-8859-1: one byte per char; the first char above U+00FF gives `InvalidCharacter` carrying
 *   its full code point. ECI 3 when a byte is above 0x7F and `emitEci` is on.
 *
 * Pure ASCII never carries an ECI.
 *
 * @throws EncodeFailure with `InvalidCharacter` for an unpaired surrogate or an unmappable char.
 */
internal fun textToSymbolInput(contents: String, format: BarcodeFormat, options: BarcodeOptions): SymbolInput {
    findUnpairedSurrogate(contents)?.let { index ->
        throw EncodeFailure(BarcodeEncodingError.InvalidCharacter(format, index, contents[index].code))
    }
    val bytes: ByteArray
    val eciIfNonAscii: Int
    when (options.characterSet) {
        BarcodeCharacterSet.UTF_8 -> {
            bytes = contents.encodeToByteArray()
            eciIfNonAscii = ECI_UTF_8
        }
        BarcodeCharacterSet.ISO_8859_1 -> {
            bytes = ByteArray(contents.length)
            for (i in contents.indices) {
                val c = contents[i].code
                if (c > 0xFF) {
                    throw EncodeFailure(BarcodeEncodingError.InvalidCharacter(format, i, codePointAt(contents, i)))
                }
                bytes[i] = c.toByte()
            }
            eciIfNonAscii = ECI_ISO_8859_1
        }
    }
    val nonAscii = bytes.any { it < 0 }
    return SymbolInput(bytes, if (nonAscii && options.emitEci) eciIfNonAscii else null)
}

/**
 * Wraps caller-supplied [bytes] (the `ByteArray` overloads of `encodeBarcode`) as a [SymbolInput]
 * with no ECI. The array is copied, so a caller mutating it from another thread while the encoder
 * runs cannot change the symbol mid-encode.
 */
internal fun bytesToSymbolInput(bytes: ByteArray): SymbolInput = SymbolInput(bytes.copyOf(), eci = null)

/**
 * Returns the UTF-16 index of the first unpaired surrogate in [s] (a high surrogate not followed
 * by a low one, or a low surrogate not preceded by a high one), or `null` if [s] is well formed.
 * Checked before transcoding because `encodeToByteArray` silently replaces lone surrogates, with
 * `?` on the JVM and U+FFFD on Kotlin/Native.
 */
internal fun findUnpairedSurrogate(s: String): Int? {
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c.isHighSurrogate()) {
            if (i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                i += 2
                continue
            }
            return i
        }
        if (c.isLowSurrogate()) return i
        i++
    }
    return null
}

/**
 * Returns the Unicode code point starting at UTF-16 [index] of [s]: a surrogate pair is combined,
 * any other char (including a lone surrogate) is returned as its own code unit.
 */
internal fun codePointAt(s: String, index: Int): Int {
    val high = s[index]
    if (high.isHighSurrogate() && index + 1 < s.length) {
        val low = s[index + 1]
        if (low.isLowSurrogate()) {
            return 0x10000 + ((high.code - 0xD800) shl 10) + (low.code - 0xDC00)
        }
    }
    return high.code
}
