package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Code93EncoderTest {

    @Test
    fun test93VectorVerifiedAgainstZxing() {
        assertEquals("*TEST93+6*", code93SymbolCharacters("TEST93"))
        val matrix = encodeBarcode("TEST93", BarcodeFormat.CODE_93).assertSuccess()
        assertEquals(91, matrix.width)
        assertEquals("TEST93", matrix.encodedContents)
    }

    @Test
    fun lowerCaseIsWrittenAsShiftPairs() {
        val symbol = code93SymbolCharacters("abc")
        assertTrue(symbol.startsWith("*dAdBdC"), symbol)
        assertEquals(6 + 4, symbol.length)
        assertEquals(9 * (6 + 4) + 1, encodeCode93("abc").width)
    }

    @Test
    fun checkCharactersUseWeights20And15() {
        withSeed(0x0093_0001) { inputs ->
            repeat(300) {
                val contents = inputs.ascii(inputs.int(1..40))
                val symbol = code93SymbolCharacters(contents)
                val data = symbol.substring(1, symbol.length - 3)
                assertEquals(convertToExtended(contents), data)
                val values = data.map { CODE93_ALPHABET.indexOf(it) }
                val c = values.reversed().withIndex().sumOf { (i, v) -> v * (i % 20 + 1) } % 47
                val k = (values + c).reversed().withIndex().sumOf { (i, v) -> v * (i % 15 + 1) } % 47
                assertEquals(CODE93_ALPHABET[c], symbol[symbol.length - 3], "C check")
                assertEquals(CODE93_ALPHABET[k], symbol[symbol.length - 2], "K check")
                // Width = 9·(n + 4) + 1, where n counts characters after expansion.
                val bits = encodeCode93(contents).rowBits()
                assertEquals(9 * (data.length + 4) + 1, bits.length)
                // Every 9-module character is the table pattern of its symbol character.
                for ((k2, ch) in symbol.withIndex()) {
                    val pattern = bits.substring(9 * k2, 9 * k2 + 9).toInt(2)
                    assertEquals(code93Encoding(CODE93_ALPHABET.indexOf(ch)), pattern, "character $k2")
                }
                assertEquals('1', bits.last(), "termination bar")
            }
        }
    }

    @Test
    fun fullAsciiExpansionTable() {
        // Pairs from the ZXing test plus the rest of the table's corners.
        assertEquals("bUaAaZbAbE", convertToExtended("\u0000\u0001\u001a\u001b\u001f"))
        assertEquals(" \$%+cAcLcZ", convertToExtended(" \$%+!,:"))
        assertEquals("bFbJbVbKbObWdAdZbPbT", convertToExtended(";?@[_`az{\u007f"))
        assertEquals("09AZ-./", convertToExtended("09AZ-./"))
        // The shift symbols are never produced as plain data.
        withSeed(0x0093_0002) { inputs ->
            repeat(300) {
                val extended = convertToExtended(inputs.ascii(inputs.int(1..40)))
                var i = 0
                while (i < extended.length) {
                    val c = extended[i]
                    assertTrue(c != '*', "no start/stop character in data")
                    if (c in 'a'..'d') {
                        assertTrue(i + 1 < extended.length && extended[i + 1] in 'A'..'Z', "a shift is followed by A-Z")
                        i += 2
                    } else {
                        i += 1
                    }
                }
            }
        }
    }

    @Test
    fun nonAsciiIsRejected() {
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_93, 3, 0xE9),
            encodeBarcode("Caf\u00E9", BarcodeFormat.CODE_93).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_93, 0, 0x1F600),
            encodeBarcode(GRINNING_FACE, BarcodeFormat.CODE_93).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
        )
    }

    @Test
    fun capCountsCharactersAfterExpansion() {
        encodeCode93("A".repeat(80))
        encodeCode93("a".repeat(40))
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.CODE_93),
            encodeFailure { encodeCode93("A".repeat(81)) },
        )
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.CODE_93),
            encodeFailure { encodeCode93("A".repeat(79) + "a") },
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODE_93, 100, 0xFF),
            encodeFailure { encodeCode93("A".repeat(100) + "\u00FF") },
        )
    }
}
