package com.mena97villalobos.scanner.encoding

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull

class TextBytesTest {

    private val utf8 = BarcodeOptions.Default
    private val utf8NoEci = BarcodeOptions(emitEci = false)
    private val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
    private val latin1NoEci = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1, emitEci = false)

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun binaryInputIsCopiedWithoutEci() {
        val caller = bytes(1, 2, 0xFF)
        val input = bytesToSymbolInput(caller)
        assertNotSame(caller, input.bytes)
        assertContentEquals(bytes(1, 2, 0xFF), input.bytes)
        assertNull(input.eci)
        caller[0] = 9
        assertContentEquals(bytes(1, 2, 0xFF), input.bytes)
    }

    @Test
    fun asciiNeverCarriesAnEci() {
        for (options in listOf(utf8, latin1)) {
            val input = textToSymbolInput("Hello, world!", BarcodeFormat.QR_CODE, options)
            assertContentEquals("Hello, world!".encodeToByteArray(), input.bytes)
            assertNull(input.eci)
        }
    }

    @Test
    fun utf8NonAsciiUsesEci26() {
        val input = textToSymbolInput("é", BarcodeFormat.QR_CODE, utf8)
        assertContentEquals(bytes(0xC3, 0xA9), input.bytes)
        assertEquals(26, input.eci)
        assertNull(textToSymbolInput("é", BarcodeFormat.QR_CODE, utf8NoEci).eci)
    }

    @Test
    fun latin1NonAsciiUsesEci3() {
        val input = textToSymbolInput("é", BarcodeFormat.AZTEC, latin1)
        assertContentEquals(bytes(0xE9), input.bytes)
        assertEquals(3, input.eci)
        assertNull(textToSymbolInput("é", BarcodeFormat.AZTEC, latin1NoEci).eci)
    }

    @Test
    fun utf8BytesAreTheSameOnEveryPlatform() {
        // "héllo 日本 😀": Latin-1, CJK and a supplementary-plane emoji.
        val expected = bytes(
            0x68, 0xC3, 0xA9, 0x6C, 0x6C, 0x6F, 0x20,
            0xE6, 0x97, 0xA5, 0xE6, 0x9C, 0xAC, 0x20,
            0xF0, 0x9F, 0x98, 0x80,
        )
        val input = textToSymbolInput("héllo 日本 😀", BarcodeFormat.DATA_MATRIX, utf8)
        assertContentEquals(expected, input.bytes)
        assertEquals(26, input.eci)
    }

    @Test
    fun latin1RejectsTheFirstCharAboveFF() {
        val failure = assertFailsWith<EncodeFailure> { textToSymbolInput("aé日", BarcodeFormat.PDF_417, latin1) }
        assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.PDF_417, 2, 0x65E5), failure.error)
    }

    @Test
    fun latin1ReportsTheFullCodePointOfASurrogatePair() {
        val failure = assertFailsWith<EncodeFailure> { textToSymbolInput("a😀", BarcodeFormat.QR_CODE, latin1) }
        assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.QR_CODE, 1, 0x1F600), failure.error)
    }

    @Test
    fun unpairedSurrogatesAreRejectedBeforeTranscoding() {
        for (options in listOf(utf8, latin1)) {
            val failure = assertFailsWith<EncodeFailure> { textToSymbolInput("ab\uDC00", BarcodeFormat.QR_CODE, options) }
            assertEquals(BarcodeEncodingError.InvalidCharacter(BarcodeFormat.QR_CODE, 2, 0xDC00), failure.error)
        }
    }

    @Test
    fun findUnpairedSurrogate() {
        assertNull(findUnpairedSurrogate(""))
        assertNull(findUnpairedSurrogate("abc"))
        assertNull(findUnpairedSurrogate("a😀b"))
        assertNull(findUnpairedSurrogate("😀😀"))
        assertEquals(0, findUnpairedSurrogate("\uD800"))
        assertEquals(0, findUnpairedSurrogate("\uDC00"))
        assertEquals(1, findUnpairedSurrogate("a\uD800b"))
        assertEquals(2, findUnpairedSurrogate("😀\uD83D"))
        assertEquals(0, findUnpairedSurrogate("\uDE00\uD83D"))
        assertEquals(0, findUnpairedSurrogate("\uD83D😀"))
    }

    @Test
    fun codePointAt() {
        assertEquals('a'.code, codePointAt("abc", 0))
        assertEquals(0x1F600, codePointAt("x😀", 1))
        assertEquals(0xDE00, codePointAt("x😀", 2)) // the low half on its own
        assertEquals(0xD83D, codePointAt("\uD83Dx", 0))
        assertEquals(0xD83D, codePointAt("\uD83D", 0))
        assertEquals(0x10FFFF, codePointAt("\uDBFF\uDFFF", 0))
    }

    @Test
    fun symbolInputToStringHasNoPayload() {
        val input = textToSymbolInput("s3cr3t-token", BarcodeFormat.QR_CODE, utf8)
        assertFalse(input.toString().contains("s3cr3t"))
        assertEquals("SymbolInput(12 bytes, eci=null)", input.toString())
    }

    @Test
    fun randomUnicodeMatchesTheStandardLibraryEncoder() {
        withSeed(0x7E47_B175) { inputs ->
            repeat(300) {
                val text = inputs.unicode(inputs.int(1..40))
                val input = textToSymbolInput(text, BarcodeFormat.QR_CODE, utf8)
                assertContentEquals(text.encodeToByteArray(throwOnInvalidSequence = true), input.bytes)
                assertEquals(if (text.all { it.code < 0x80 }) null else 26, input.eci)
            }
        }
    }
}
