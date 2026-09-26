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

class CodabarEncoderTest {

    @Test
    fun guardsAreAddedOrKept() {
        assertEquals("A40156B", encodeBarcode("A40156B", BarcodeFormat.CODABAR).assertSuccess().encodedContents)
        assertEquals("A40156A", encodeBarcode("40156", BarcodeFormat.CODABAR).assertSuccess().encodedContents)
        assertEquals("A1A", codabarSymbolCharacters("1"))
    }

    @Test
    fun aliasesAndLowerCaseGuardsAreNormalised() {
        // spec B.3 #11
        assertEquals("A123B", encodeBarcode("t123n", BarcodeFormat.CODABAR).assertSuccess().encodedContents)
        assertEquals("C123D", codabarSymbolCharacters("*123E"))
        assertEquals("D123C", codabarSymbolCharacters("d123c"))
        // Any pair is allowed after normalisation, including a mix of the two families (ZXing refuses A…N).
        assertEquals("A123B", codabarSymbolCharacters("A123N"))
        assertEquals("B-\$:/.+C", codabarSymbolCharacters("N-\$:/.+c"))
        // An alias and its canonical guard give the same symbol.
        assertEquals(encodeCodabar("A40156B").rowBits(), encodeCodabar("t40156N").rowBits())
    }

    @Test
    fun guardsMustBeOnBothEndsOrNeither() {
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODABAR, 0, 'A'.code),
            encodeBarcode("A123", BarcodeFormat.CODABAR).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODABAR, 3, 'n'.code),
            encodeFailure { encodeCodabar("123n") },
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODABAR, 2, 'A'.code),
            encodeBarcode("12A3", BarcodeFormat.CODABAR).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODABAR, 2, '*'.code),
            encodeFailure { encodeCodabar("A1*2B") },
        )
        // A single guard character cannot be both guards.
        assertEquals(invalidCharacterError(BarcodeFormat.CODABAR, 0, 'B'.code), encodeFailure { encodeCodabar("B") })
    }

    @Test
    fun onlyTheCodabarAlphabetIsData() {
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODABAR, 2, 'X'.code),
            encodeFailure { encodeCodabar("12X") },
        )
        // Digits mean ASCII digits only (ZXing's Character.isDigit would take the Arabic-Indic ٣).
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODABAR, 1, 0x663),
            encodeFailure { encodeCodabar("A\u0663B") },
        )
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODABAR, 0, 0x1F600),
            encodeBarcode(GRINNING_FACE, BarcodeFormat.CODABAR).assertFailure<BarcodeEncodingError.InvalidCharacter>(),
        )
        assertEquals("A0123456789-\$:/.+A", codabarSymbolCharacters("0123456789-\$:/.+"))
    }

    @Test
    fun guardsWithoutDataAreEncodedLikeZxing() {
        // ZXing's writer encodes a bare guard pair, so the port does too (spec D.3 #1: B.3 has no
        // entry for rejecting it). Readers ignore the symbol, as they ignore "A1A".
        val matrix = encodeBarcode("AB", BarcodeFormat.CODABAR).assertSuccess()
        assertEquals("AB", matrix.encodedContents)
        // A (0011010) and B (0101001) at 3:1, with the 1-module gap between them.
        assertEquals("1011100010001" + "0" + "1000100010111", matrix.rowBits())
        assertEquals(matrix, encodeBarcode("tn", BarcodeFormat.CODABAR).assertSuccess())
        assertEquals("CD", codabarSymbolCharacters("*E"))
        assertEquals("AA", codabarSymbolCharacters("Ta"))
    }

    @Test
    fun capCountsTheInputWithItsGuards() {
        // Spec B.1: 1-80 characters including the guards, when the input has them. The default
        // guards the encoder adds are not counted, so 80 bare data characters fit.
        val digits80 = "1".repeat(80)
        assertEquals("A${digits80}A", encodeBarcode(digits80, BarcodeFormat.CODABAR).assertSuccess().encodedContents)
        val guarded80 = "A${"1".repeat(78)}D"
        assertEquals(guarded80, encodeBarcode(guarded80, BarcodeFormat.CODABAR).assertSuccess().encodedContents)
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.CODABAR),
            encodeBarcode("1".repeat(81), BarcodeFormat.CODABAR).assertFailure<BarcodeEncodingError.ContentTooLong>(),
        )
        assertEquals(
            BarcodeEncodingError.ContentTooLong(BarcodeFormat.CODABAR),
            encodeFailure { encodeCodabar("A${"1".repeat(79)}D") },
        )
        // An invalid character is reported before the cap, wherever it is.
        assertEquals(
            invalidCharacterError(BarcodeFormat.CODABAR, 85, 'X'.code),
            encodeFailure { encodeCodabar("1".repeat(85) + "X") },
        )
    }

    @Test
    fun widthAndStructureAtThreeToOne() {
        withSeed(0x0CBA_0001) { inputs ->
            repeat(300) {
                // Up to the cap: 80 bare data characters, or 78 between guards (none is allowed too).
                val guarded = inputs.random.nextBoolean()
                val dataLength = if (guarded) inputs.int(0..78) else inputs.int(1..80)
                val data = CharArray(dataLength) { CODABAR_ALPHABET[inputs.random.nextInt(16)] }.concatToString()
                val contents = if (guarded) "${inputs.pick(GUARDS)}$data${inputs.pick(GUARDS)}" else data
                val symbol = codabarSymbolCharacters(contents)
                val bits = encodeCodabar(contents).rowBits()
                // Digits, '-' and '$' have 2 wide elements; ':', '/', '.', '+' and the guards have 3.
                val wideCount = symbol.sumOf { c -> if (c in "0123456789-\$") 2 else 3 }
                assertEquals(symbol.length * 7 + wideCount * 2 + symbol.length - 1, bits.length)
                assertEquals(symbol.length * 8 - 1, runLengths(bits).size, "7 runs per character plus the gaps")
                val runs = runLengths(bits)
                for ((k, c) in symbol.withIndex()) {
                    var pattern = 0
                    for (run in runs.subList(k * 8, k * 8 + 7)) pattern = (pattern shl 1) or (if (run == 3) 1 else 0)
                    assertEquals(codabarEncoding(CODABAR_ALPHABET.indexOf(c)), pattern, "character $k")
                    if (k < symbol.length - 1) assertEquals(1, runs[k * 8 + 7], "gap after character $k")
                }
                assertEquals(
                    symbol.length * 7 + wideCount + symbol.length - 1,
                    encodeCodabar(contents, wideToNarrow = 2).width,
                )
                assertTrue(bits.first() == '1' && bits.last() == '1')
            }
        }
    }

    private companion object {
        val GUARDS = listOf('A', 'B', 'C', 'D', 'a', 'b', 'c', 'd', 'T', 'N', '*', 'E', 't', 'n', 'e')
    }
}
