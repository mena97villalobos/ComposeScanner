package com.mena97villalobos.scanner.encoding.linear

import com.google.zxing.ResultMetadataType
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Code128CodeSet
import com.mena97villalobos.scanner.Code128Options
import com.mena97villalobos.scanner.Code39Options
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.ZxingOracle.DecodeOptions
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The linear symbols decode in ZXing 3.5.4's readers at the shipping 3:1 ratio (spec F.3): the
 * spec vectors at the oracle's default 4 px per module (plus the detector path for symbols of at
 * most 49 modules), then 300 seeded inputs per format and mode, of every length up to the caps.
 */
class LinearZxingOracleTest {

    @Test
    fun code128Vectors() {
        for (contents in listOf("Hello128", "ABC", "123456", "ABC123456", "\u0001A", "1234567", "12ab", "ab\u0000ab")) {
            assertEquals(contents, decode(encodeBarcode(contents, BarcodeFormat.CODE_128).assertSuccess()))
        }
        val forced = listOf("AB123" to Code128CodeSet.A, "1234" to Code128CodeSet.B, "123456" to Code128CodeSet.C)
        for ((contents, codeSet) in forced) {
            val matrix = encodeBarcode(contents, BarcodeFormat.CODE_128, code128(codeSet)).assertSuccess()
            assertEquals(contents, decode(matrix), "set $codeSet")
        }
        // No FNC1: the symbology identifier says plain Code 128, not GS1-128.
        val result = ZxingOracle.decode(encodeBarcode("1234", BarcodeFormat.CODE_128).assertSuccess())
        assertEquals("]C0", result.resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER])
    }

    @Test
    fun code39Vectors() {
        val checked = encodeBarcode("CODE39", BarcodeFormat.CODE_39, code39(checkDigit = true)).assertSuccess()
        assertEquals("CODE39", decode(checked, DecodeOptions(code39CheckDigit = true)))
        assertEquals("CODE39W", decode(checked))

        val fullAscii = BarcodeOptions(code39 = Code39Options(fullAscii = true))
        val abc = encodeBarcode("abc", BarcodeFormat.CODE_39, fullAscii).assertSuccess()
        assertEquals("abc", decode(abc, DecodeOptions(code39FullAscii = true)))
        assertEquals("+A+B+C", decode(abc))
        // spec B.3 #4: with fullAscii, "$" is always written as /D, so a Full ASCII reader returns "A$B".
        val dollar = encodeBarcode("A\$B", BarcodeFormat.CODE_39, fullAscii).assertSuccess()
        assertEquals("A\$B", decode(dollar, DecodeOptions(code39FullAscii = true)))
        assertEquals("A/DB", decode(dollar))
        assertEquals("A\$B", decode(encodeBarcode("A\$B", BarcodeFormat.CODE_39).assertSuccess()))
        // A single character is 47 modules at 3:1, so the detector path runs too.
        assertEquals("7", decode(encodeBarcode("7", BarcodeFormat.CODE_39).assertSuccess()))
    }

    @Test
    fun code93Vectors() {
        for (contents in listOf("TEST93", "abc", "Hello, World!", "\u0000\u001F\u007F")) {
            assertEquals(contents, decode(encodeBarcode(contents, BarcodeFormat.CODE_93).assertSuccess()))
        }
        assertEquals("Z", decode(encodeBarcode("Z", BarcodeFormat.CODE_93).assertSuccess()))
    }

    @Test
    fun codabarVectors() {
        val vectors = listOf("A40156B" to "A40156B", "40156" to "A40156A", "t123n" to "A123B", "*1-\$:/.+E" to "C1-\$:/.+D")
        for ((contents, expected) in vectors) {
            val matrix = encodeBarcode(contents, BarcodeFormat.CODABAR).assertSuccess()
            assertEquals(expected, matrix.encodedContents)
            assertEquals(expected, decode(matrix), contents)
        }
        assertEquals("A12A", decode(encodeBarcode("12", BarcodeFormat.CODABAR).assertSuccess()))
        // ZXing's CodaBarReader drops symbols of fewer than 4 characters (start, stop and one data
        // character) as "almost surely a false positive", although its writer, and this port, produce
        // them. The symbol is well formed; readers built on ZXing just ignore it.
        val single = encodeBarcode("1", BarcodeFormat.CODABAR).assertSuccess()
        assertEquals("A1A", single.encodedContents)
        assertEquals(null, ZxingOracle.decodeOrNull(single))
        // The same goes for a bare guard pair, which ZXing's writer also produces.
        val bare = encodeBarcode("AB", BarcodeFormat.CODABAR).assertSuccess()
        assertEquals("AB", bare.encodedContents)
        assertEquals(null, ZxingOracle.decodeOrNull(bare))
    }

    @Test
    fun itfVectors() {
        for (contents in listOf("00012345678905", "12", "1234", "00123456789012", "0".repeat(80))) {
            assertEquals(contents, decode(encodeBarcode(contents, BarcodeFormat.ITF).assertSuccess()))
        }
    }

    @Test
    fun code128RoundTrips() {
        for (codeSet in Code128CodeSet.entries) {
            withSeed(0x0128_0300L + codeSet.ordinal) { inputs ->
                repeat(RANDOM_COUNT) { i ->
                    val length = inputs.int(1..MAX_LINEAR_CHARACTERS)
                    val contents = when (codeSet) {
                        Code128CodeSet.AUTO -> if (i % 2 == 0) inputs.ascii(length) else digitHeavy(length, inputs)
                        Code128CodeSet.A -> CharArray(length) { inputs.int(0..95).toChar() }.concatToString()
                        Code128CodeSet.B -> CharArray(length) { inputs.int(32..127).toChar() }.concatToString()
                        Code128CodeSet.C -> inputs.digits(2 * ((length + 1) / 2))
                    }
                    val matrix = encodeBarcode(contents, BarcodeFormat.CODE_128, code128(codeSet)).assertSuccess()
                    assertEquals(contents, decode(matrix), "set $codeSet input $i")
                }
            }
        }
    }

    @Test
    fun code39RoundTrips() {
        for (fullAscii in listOf(false, true)) {
            for (checkDigit in listOf(false, true)) {
                withSeed(0x0039_0300L + (if (fullAscii) 2 else 0) + (if (checkDigit) 1 else 0)) { inputs ->
                    repeat(RANDOM_COUNT) { i ->
                        // Full ASCII pairs take up to 2 symbol characters each.
                        val contents = if (fullAscii) {
                            inputs.ascii(inputs.int(1..MAX_LINEAR_CHARACTERS / 2))
                        } else {
                            CharArray(inputs.int(1..MAX_LINEAR_CHARACTERS)) { CODE39_ALPHABET[inputs.random.nextInt(43)] }
                                .concatToString()
                        }
                        val options = BarcodeOptions(code39 = Code39Options(fullAscii, checkDigit))
                        val matrix = encodeBarcode(contents, BarcodeFormat.CODE_39, options).assertSuccess()
                        val decodeOptions =
                            DecodeOptions(code39FullAscii = fullAscii, code39CheckDigit = checkDigit, detectorPath = true)
                        assertEquals(contents, decode(matrix, decodeOptions), "fullAscii=$fullAscii checkDigit=$checkDigit #$i")
                    }
                }
            }
        }
    }

    @Test
    fun code93RoundTrips() {
        withSeed(0x0093_0300) { inputs ->
            repeat(RANDOM_COUNT) { i ->
                val contents = inputs.ascii(inputs.int(1..MAX_LINEAR_CHARACTERS / 2))
                assertEquals(contents, decode(encodeBarcode(contents, BarcodeFormat.CODE_93).assertSuccess()), "input $i")
            }
        }
    }

    @Test
    fun codabarRoundTrips() {
        withSeed(0x0CBA_0300) { inputs ->
            repeat(RANDOM_COUNT) { i ->
                // At least 2 data characters: ZXing's reader ignores shorter symbols (see codabarVectors).
                // At most the cap, which counts guards only when the input has them.
                val guarded = i % 2 != 0
                val maxData = if (guarded) MAX_LINEAR_CHARACTERS - 2 else MAX_LINEAR_CHARACTERS
                val data = CharArray(inputs.int(2..maxData)) { inputs.pick(CODABAR_DATA) }.concatToString()
                val contents = if (guarded) "${inputs.pick(GUARDS)}$data${inputs.pick(GUARDS)}" else data
                val matrix = encodeBarcode(contents, BarcodeFormat.CODABAR).assertSuccess()
                assertEquals(matrix.encodedContents, decode(matrix), "input $i")
            }
        }
    }

    @Test
    fun itfRoundTrips() {
        withSeed(0x0171_0300) { inputs ->
            repeat(RANDOM_COUNT) { i ->
                val contents = inputs.digits(2 * inputs.int(1..40))
                assertEquals(contents, decode(encodeBarcode(contents, BarcodeFormat.ITF).assertSuccess()), "input $i")
            }
        }
    }

    private fun code128(codeSet: Code128CodeSet) = BarcodeOptions(code128 = Code128Options(codeSet))

    private fun code39(fullAscii: Boolean = false, checkDigit: Boolean = false) =
        BarcodeOptions(code39 = Code39Options(fullAscii, checkDigit))

    private fun decode(matrix: BarcodeMatrix, options: DecodeOptions = DecodeOptions(detectorPath = true)): String =
        ZxingOracle.decode(matrix, options).text

    private fun digitHeavy(length: Int, inputs: SeededInputs): String = buildString {
        while (this.length < length) {
            append(inputs.digits(inputs.int(1..8)))
            append(inputs.int(0..127).toChar())
        }
    }.take(length)

    private companion object {
        /** Seeded inputs per format and mode (spec F.3). */
        const val RANDOM_COUNT = 300

        val GUARDS = listOf('A', 'B', 'C', 'D', 'a', 'd', 'T', 'N', '*', 'E', 'e')

        val CODABAR_DATA: List<Char> = CODABAR_ALPHABET.take(16).toList()
    }
}
