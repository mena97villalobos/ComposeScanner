package com.mena97villalobos.scanner

import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.modules
import com.mena97villalobos.scanner.testing.parseZxingQrMatrix
import com.mena97villalobos.scanner.testing.parseRowHex
import com.mena97villalobos.scanner.testing.toAsciiArt
import com.mena97villalobos.scanner.testing.toRowHex
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BarcodeMatrixTest {

    private fun matrix(rows: List<String>, format: BarcodeFormat = BarcodeFormat.QR_CODE, text: String? = "x") =
        barcodeMatrixOf(
            format, rows[0].length, rows.size,
            BooleanArray(rows.size * rows[0].length) { rows[it / rows[0].length][it % rows[0].length] == 'X' },
            text,
        )

    @Test
    fun getReadsRowMajorFromTheTopLeft() {
        val m = matrix(listOf("X..", "..X"))
        assertTrue(m[0, 0])
        assertFalse(m[1, 0])
        assertTrue(m[2, 1])
        assertEquals("X  \n  X", m.toAsciiArt())
    }

    @Test
    fun outOfRangeCoordinatesThrow() {
        val m = matrix(listOf("X.", ".X"))
        for ((x, y) in listOf(-1 to 0, 2 to 0, 0 to -1, 0 to 2)) {
            assertFailsWith<IndexOutOfBoundsException>("($x, $y)") { m[x, y] }
        }
    }

    @Test
    fun equalityCoversEveryProperty() {
        val a = matrix(listOf("X.", ".X"))
        assertEquals(a, matrix(listOf("X.", ".X")))
        assertEquals(a.hashCode(), matrix(listOf("X.", ".X")).hashCode())
        assertNotEquals(a, matrix(listOf("X.", "XX")))
        assertNotEquals(a, matrix(listOf("X.", ".X"), text = "y"))
        assertNotEquals(a, matrix(listOf("X.", ".X"), text = null))
        assertNotEquals(a, matrix(listOf("X.", ".X"), format = BarcodeFormat.AZTEC))
        assertNotEquals(a, matrix(listOf("X..X")))
    }

    @Test
    fun toStringNeverIncludesTheContents() {
        val m = matrix(listOf("X.", ".X"), text = "s3cr3t")
        assertEquals("BarcodeMatrix(QR_CODE, 2x2)", m.toString())
    }

    @Test
    fun isLinearFollowsTheFormat() {
        assertTrue(KnownSymbols.ean13.isLinear)
        assertFalse(KnownSymbols.qrAbcdefH.isLinear)
        assertEquals(1, KnownSymbols.ean13.height)
        assertEquals(95, KnownSymbols.ean13.width)
        assertEquals(21, KnownSymbols.qrAbcdefH.width)
    }

    @Test
    fun withEncodedContentsSharesModules() {
        val m = KnownSymbols.qrAbcdefH
        assertSame(m, m.withEncodedContents(m.encodedContents))
        val stripped = m.withEncodedContents(null)
        assertEquals(null, stripped.encodedContents)
        assertContentEquals(m.modules(), stripped.modules())
        assertNotEquals(m, stripped)
    }

    @Test
    fun rowHexRoundTrips() {
        val m = KnownSymbols.qrAbcdefH
        val hex = m.toRowHex()
        assertEquals("FEF3F8", hex[0]) // 1111 1110 1111 0011 1111 1(000): 21 modules, 3 padding bits
        assertEquals(m, parseRowHex(hex, 21, BarcodeFormat.QR_CODE, m.encodedContents))
    }

    @Test
    fun zxingQrParserRejectsTriStateGoldens() {
        // Two rows of ZXing MatrixUtilTestCase.testEmbedBasicPatterns1: empty (-1) cells print as two spaces.
        val triState = " 1 1 1 1 1 1 1 0           0 1 1 1 1 1 1 1\n" +
            "             1                            \n"
        val error = assertFailsWith<IllegalArgumentException> { parseZxingQrMatrix(triState) }
        assertTrue(error.message.orEmpty().contains("empty (-1) cell"), error.message)
        // A fully set golden parses whether or not its rows keep ByteMatrix's leading space.
        assertEquals(parseZxingQrMatrix(" 1 0\n 0 1\n"), parseZxingQrMatrix("1 0\n0 1"))
    }

    @Test
    fun quietZoneIsAValue() {
        assertEquals(QuietZone(1, 2, 3, 4), QuietZone(1, 2, 3, 4))
        assertEquals("QuietZone(left=1, top=2, right=3, bottom=4)", QuietZone(1, 2, 3, 4).toString())
    }
}
