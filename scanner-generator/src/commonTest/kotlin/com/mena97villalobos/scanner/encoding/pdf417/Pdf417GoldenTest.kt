package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.parseRowHex
import com.mena97villalobos.scanner.testing.toAsciiArt
import com.mena97villalobos.scanner.testing.toRowHex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * The PDF417 goldens, checked on every platform (JVM and iOS), so both produce the same modules as
 * ZXing did when the goldens were generated.
 */
class Pdf417GoldenTest {

    @Test
    fun everyGoldenInputHasAGolden() {
        assertEquals(PDF417_GOLDEN_INPUTS.map { it.name }.toSet(), Pdf417Goldens.expected.keys)
    }

    @Test
    fun symbolsMatchTheirGoldens() {
        for (input in PDF417_GOLDEN_INPUTS) {
            val (width, rows) = Pdf417Goldens.expected[input.name] ?: fail("no golden for ${input.name}")
            val matrix = input.encode().assertSuccess(input.name)
            assertEquals(width, matrix.width, "${input.name}: width")
            assertEquals(rows.size, matrix.height, "${input.name}: height")
            if (matrix.toRowHex() != rows) {
                val expected = parseRowHex(rows, width, BarcodeFormat.PDF_417)
                fail(
                    "${input.name} differs from its golden:\n${matrix.toAsciiArt()}\n" +
                        "expected:\n${expected.toAsciiArt()}",
                )
            }
        }
    }

    @Test
    fun goldensAreWellFormedSymbols() {
        for (input in PDF417_GOLDEN_INPUTS) {
            val (width, rows) = Pdf417Goldens.expected.getValue(input.name)
            val read = Pdf417SymbolReader.read(parseRowHex(rows, width, BarcodeFormat.PDF_417))
            assertEquals(input.options.pdf417.rowHeight, read.rowHeight, input.name)
            assertEquals(input.options.pdf417.compact, read.compact, input.name)
            input.options.pdf417.dataColumns?.let { assertEquals(it, read.columns, input.name) }
            input.options.pdf417.errorCorrectionLevel?.let { assertEquals(it, read.errorCorrectionLevel, input.name) }
        }
    }
}
