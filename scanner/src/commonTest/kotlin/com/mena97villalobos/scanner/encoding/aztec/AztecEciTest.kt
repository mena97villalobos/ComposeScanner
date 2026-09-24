// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.ECI_ISO_8859_1
import com.mena97villalobos.scanner.encoding.ECI_UTF_8
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.textToSymbolInput
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.toAsciiArt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ECI in Aztec (spec C.6): `P/S FLG(n)` followed by the designator's digits in DIGIT codes, written
 * first and only when the bytes contain a value above 0x7F.
 */
class AztecEciTest {

    /** `P/S` (00000), `FLG(n)` (00000), n = 2 (010), '2' (0100), '6' (1000). */
    private val flg26 = "00000" + "00000" + "010" + "0100" + "1000"

    /** `P/S`, `FLG(n)`, n = 1 (001), '3' (0101). */
    private val flg3 = "00000" + "00000" + "001" + "0101"

    private fun bits(input: SymbolInput): String {
        val bits = AztecHighLevelEncoder(input.bytes, input.eci).encode()
        return buildString { for (i in 0 until bits.size) append(if (bits[i]) '1' else '0') }
    }

    private fun symbolInput(text: String, options: BarcodeOptions = BarcodeOptions.Default) =
        textToSymbolInput(text, BarcodeFormat.AZTEC, options)

    @Test
    fun utf8NonAsciiStartsWithFlg26() {
        val input = symbolInput("héllo")
        assertEquals(ECI_UTF_8, input.eci)
        assertTrue(bits(input).startsWith(flg26), bits(input))
    }

    @Test
    fun iso88591NonAsciiStartsWithFlg3() {
        val input = symbolInput("é", BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1))
        assertEquals(ECI_ISO_8859_1, input.eci)
        assertTrue(bits(input).startsWith(flg3), bits(input))
    }

    @Test
    fun asciiAndDisabledEciCarryNoFlg() {
        val ascii = symbolInput("hello")
        assertNull(ascii.eci)
        assertEquals(bits(SymbolInput("hello".encodeToByteArray(), null)), bits(ascii))

        val noEci = symbolInput("héllo", BarcodeOptions(emitEci = false))
        assertNull(noEci.eci)
        assertFalse(bits(noEci).startsWith("0000000000"))
    }

    @Test
    fun publicApiWritesTheEciTheInternalEncoderIsGiven() {
        val text = "héllo 日本 😀"
        val viaApi = encodeBarcode(text, BarcodeFormat.AZTEC).assertSuccess()
        val direct = encodeAztec(SymbolInput(text.encodeToByteArray(), ECI_UTF_8), AztecOptions.Default)
        assertSameModules(direct, viaApi)

        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
        val viaApiLatin1 = encodeBarcode("é", BarcodeFormat.AZTEC, latin1).assertSuccess()
        val directLatin1 = encodeAztec(SymbolInput(byteArrayOf(0xE9.toByte()), ECI_ISO_8859_1), AztecOptions.Default)
        assertSameModules(directLatin1, viaApiLatin1)
    }

    @Test
    fun bytesAreEncodedAsGivenWithoutEci() {
        val bytes = byteArrayOf(0x00, 0x7F, 0x80.toByte(), 0xFF.toByte(), 'A'.code.toByte())
        val viaApi = encodeBarcode(bytes, BarcodeFormat.AZTEC).assertSuccess()
        val direct = encodeAztec(SymbolInput(bytes.copyOf(), null), AztecOptions.Default)
        assertSameModules(direct, viaApi)
    }

    private fun assertSameModules(expected: BarcodeMatrix, actual: BarcodeMatrix) {
        assertEquals(expected.width, actual.width)
        assertEquals(expected.toAsciiArt(), actual.toAsciiArt())
    }
}
