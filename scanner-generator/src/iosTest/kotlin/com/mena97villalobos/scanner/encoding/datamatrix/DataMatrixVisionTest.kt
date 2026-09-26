package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.DataMatrixOptions
import com.mena97villalobos.scanner.DataMatrixShape
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.encoding.textToSymbolInput
import com.mena97villalobos.scanner.testing.VisionOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Apple Vision as the independent Data Matrix oracle (spec F.3): 20 vectors covering every
 * encodation, both shapes, ECI 26 and 3, Macro 05 and the 144×144 symbol (B.3 #1), 50 seeded
 * inputs, and the 144×144 negative control. No-ops unless Vision works in this process
 * (`-Pscanner.iosSimulator=<UDID>` on a booted simulator makes it mandatory).
 */
class DataMatrixVisionTest {

    private val dm = BarcodeFormat.DATA_MATRIX
    private val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
    private val latin1NoEci = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1, emitEci = false)

    private fun shape(shape: DataMatrixShape) = BarcodeOptions(dataMatrix = DataMatrixOptions(shape))

    @Test
    fun twentyVectorsDecode() {
        if (!VisionOracle.availableOrSkip()) return
        val vectors: List<Pair<String, BarcodeOptions>> = listOf(
            "ComposeScanner 2026" to BarcodeOptions(),
            "123456" to BarcodeOptions(),
            "Hello World!" to BarcodeOptions(),
            "AIMAIMAIMAIMAIMAIMAIM" to BarcodeOptions(), // C40
            "aimaimaimaim12345678" to BarcodeOptions(), // Text, then ASCII digits
            "ABC>ABC123>ABCDEF*DTCP01" to BarcodeOptions(), // X12
            ".A.C1.3.DATA.123DATA.123DATA" to BarcodeOptions(), // EDIFACT
            "https://github.com/mena97villalobos/ComposeScanner" to BarcodeOptions(),
            "Hello" to shape(DataMatrixShape.RECTANGLE),
            "ComposeScanner 2026" to shape(DataMatrixShape.RECTANGLE),
            "123456789012345678" to shape(DataMatrixShape.ANY), // 32×8
            "héllo 日本 😀" to BarcodeOptions(), // ECI 26
            "Grüße aus Köln, ¿qué tal? Ωμέγα" to BarcodeOptions(), // ECI 26, Base 256
            "é" to latin1, // ECI 3
            "Ærøskøbing ÅÄÖ" to latin1, // ECI 3
            "[)>\u001E05\u001D5555\u001C6666\u001E\u0004" to BarcodeOptions(), // Macro 05
            "a" + " ".repeat(30) + "+".repeat(12) to BarcodeOptions(), // look-ahead veto
            "The quick brown fox jumps over the lazy dog 0123456789. ".repeat(8) to BarcodeOptions(), // multi-region
            "1234567890".repeat(311) + "123456" to BarcodeOptions(), // 3,116 digits: 144×144
            "A".repeat(2335) to BarcodeOptions(), // C40 at capacity: 144×144
        )
        assertEquals(20, vectors.size)
        for ((text, options) in vectors) {
            val matrix = encodeBarcode(text, dm, options).assertSuccess()
            VisionOracle.assertDecodes(matrix, text)
        }
    }

    /** B.3 #1: the largest symbol with 1,556 bytes (0xE9, ISO-8859-1 without ECI) decodes. */
    @Test
    fun maximumBytesDecode() {
        if (!VisionOracle.availableOrSkip()) return
        val text = "é".repeat(1556)
        val matrix = encodeBarcode(text, dm, latin1NoEci).assertSuccess()
        assertEquals(144, matrix.width)
        VisionOracle.assertDecodes(matrix, text)
    }

    /** Negative control: ZXing 3.5.4's unrotated 144×144 interleave does not decode in Vision either. */
    @Test
    fun unrotated144DoesNotDecode() {
        if (!VisionOracle.availableOrSkip()) return
        val digits = "1234567890".repeat(311) + "123456"
        val input = textToSymbolInput(digits, dm, BarcodeOptions())
        val unrotated = encodeDmSymbol(input, DataMatrixShape.SQUARE, rotate144 = false)
        val matrix = barcodeMatrixOf(dm, 144, 144, unrotated.modules, digits)
        assertNotEquals(listOf(digits), VisionOracle.decode(matrix), "the unrotated 144×144 symbol decoded")
        // The same data with the rotation decodes (checked in twentyVectorsDecode).
    }

    @Test
    fun seededInputsDecode() {
        if (!VisionOracle.availableOrSkip()) return
        withSeed(0x0D15_1011) { inputs ->
            repeat(50) { i ->
                val text = when (i % 5) {
                    0 -> inputs.digits(inputs.int(1..200))
                    1 -> inputs.qrAlphanumeric(inputs.int(1..150))
                    2 -> inputs.printableAscii(inputs.int(1..150))
                    3 -> inputs.unicode(inputs.int(1..40))
                    else -> CharArray(inputs.int(1..80)) { (0xA0 + inputs.random.nextInt(0x60)).toChar() }.concatToString()
                }
                val options = if (i % 5 == 4) latin1 else shape(if (i % 2 == 0) DataMatrixShape.SQUARE else DataMatrixShape.ANY)
                val matrix = encodeBarcode(text, dm, options).assertSuccess()
                VisionOracle.assertDecodes(matrix, text)
            }
        }
    }
}
