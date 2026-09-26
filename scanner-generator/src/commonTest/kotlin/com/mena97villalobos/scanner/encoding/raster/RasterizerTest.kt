// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.raster

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.encoding.png.PngTestSymbols
import com.mena97villalobos.scanner.testing.KnownSymbols
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Geometry, coercion and pixel content of the 1-bit [rasterize]r. */
class RasterizerTest {

    private val qr = KnownSymbols.qrAbcdefH
    private val ean13 = KnownSymbols.ean13

    private fun geometry(matrix: BarcodeMatrix, module: Int = 8, quietZone: Int? = null, barHeight: Int? = null) =
        rasterGeometry(matrix, module, quietZone, barHeight)

    @Test
    fun qrCodeGetsItsRecommendedQuietZoneOnEverySide() {
        val g = geometry(qr)
        assertEquals(RasterGeometry(8, 4, 4, 4, 4, 21, 21), g)
        assertEquals(29 * 8, g.widthPx)
        assertEquals(29 * 8, g.heightPx)
    }

    @Test
    fun styleQuietZoneReplacesEverySideOf2DSymbols() {
        assertEquals(RasterGeometry(3, 1, 1, 1, 1, 21, 21), geometry(qr, 3, quietZone = 1))
        assertEquals(RasterGeometry(3, 0, 0, 0, 0, 21, 21), geometry(qr, 3, quietZone = 0))
        assertEquals(RasterGeometry(3, 0, 0, 0, 0, 21, 21), geometry(qr, 3, quietZone = -4), "negative counts as 0")
        assertEquals(RasterGeometry(3, 0, 0, 0, 0, 21, 21), geometry(qr, 3, quietZone = Int.MIN_VALUE))
        val dm = PngTestSymbols.dataMatrix.matrix
        assertEquals(RasterGeometry(2, 2, 2, 2, 2, 10, 10), geometry(dm, 2), "Data Matrix recommends 2")
    }

    @Test
    fun linearSymbolsUseLeftAndRightMarginsAndTheNominalBarHeight() {
        assertEquals(RasterGeometry(2, 11, 0, 7, 0, 95, 69), geometry(ean13, 2))
        assertEquals(RasterGeometry(2, 5, 0, 5, 0, 95, 69), geometry(ean13, 2, quietZone = 5), "no top or bottom margin")
        assertEquals(RasterGeometry(2, 0, 0, 0, 0, 95, 69), geometry(ean13, 2, quietZone = -1))
        assertEquals(RasterGeometry(1, 7, 0, 7, 0, 67, 55), geometry(PngTestSymbols.ean8.matrix, 1), "EAN-8 is 55 tall")
        val upcE = PngTestSymbols.upcE.matrix
        assertEquals(RasterGeometry(1, 9, 0, 7, 0, 51, 69), geometry(upcE, 1))
        // Other linear formats: max(32, ceil(0.15 × width)).
        val code128 = PngTestSymbols.code128.matrix
        assertEquals(RasterGeometry(1, 10, 0, 10, 0, code128.width, 32), geometry(code128, 1))
        val wide = barcodeMatrixOf(BarcodeFormat.CODE_128, 250, 1, BooleanArray(250) { it % 3 == 0 }, "x")
        assertEquals(38, geometry(wide, 1).symbolRows, "ceil(0.15 × 250) = 38")
    }

    @Test
    fun barHeightOverridesTheNominalHeightOfLinearSymbolsOnly() {
        assertEquals(10, geometry(ean13, 2, barHeight = 10).symbolRows)
        assertEquals(20, geometry(ean13, 2, barHeight = 10).heightPx)
        for (tooSmall in listOf(0, -1, Int.MIN_VALUE)) {
            assertEquals(1, geometry(ean13, 2, barHeight = tooSmall).symbolRows, "barHeight $tooSmall")
        }
        assertEquals(geometry(qr, 2), geometry(qr, 2, barHeight = 500), "ignored for 2-D")
        val pdf = PngTestSymbols.pdf417.matrix
        assertEquals(RasterGeometry(1, 2, 2, 2, 2, 103, 28), geometry(pdf, 1, barHeight = 3))
    }

    @Test
    fun moduleSizeIsCoercedIntoOneToSixtyFour() {
        assertEquals(1, geometry(qr, 0).moduleSizePx, "0 gives 1")
        assertEquals(1, geometry(qr, -7).moduleSizePx)
        assertEquals(1, geometry(qr, Int.MIN_VALUE).moduleSizePx)
        assertEquals(64, geometry(qr, 64).moduleSizePx)
        assertEquals(64, geometry(qr, 65).moduleSizePx)
        assertEquals(64, geometry(qr, 10_000).moduleSizePx, "29 × 64 = 1856 px fits")
        assertEquals(64, geometry(qr, Int.MAX_VALUE).moduleSizePx)
    }

    @Test
    fun moduleSizeIsReducedUntilEachSideFits() {
        // The largest PDF417 (30 data columns, 90 rows of 10) and QR (version 40) symbols.
        val pdf = PngTestSymbols.pattern(17 * 30 + 69, 900)
        val g = geometry(pdf, 10_000)
        assertEquals(18, g.moduleSizePx, "904 × 18 = 16272 fits, 904 × 19 = 17176 does not")
        assertEquals(583 * 18, g.widthPx)
        assertEquals(904 * 18, g.heightPx)
        val cases = listOf(
            pdf to null,
            PngTestSymbols.pattern(177, 177, BarcodeFormat.QR_CODE) to null,
            PngTestSymbols.pattern(151, 151, BarcodeFormat.AZTEC) to null,
            ean13 to 1000,
            ean13 to 16_384,
            PngTestSymbols.pattern(2000, 1, BarcodeFormat.CODE_128) to null,
        )
        for ((matrix, barHeight) in cases) {
            for (requested in listOf(1, 8, 64, 10_000)) {
                val r = geometry(matrix, requested, barHeight = barHeight)
                val label = "$matrix barHeight=$barHeight requested=$requested"
                assertTrue(r.widthPx <= MAX_RASTER_SIDE_PX && r.heightPx <= MAX_RASTER_SIDE_PX, "$label: ${r.widthPx}x${r.heightPx}")
                val largest = maxOf(r.widthModules, r.heightModules)
                val expected = minOf(requested, MAX_MODULE_SIZE_PX, MAX_RASTER_SIDE_PX / largest).coerceAtLeast(1)
                assertEquals(expected, r.moduleSizePx, label)
            }
        }
        assertEquals(1, geometry(ean13, 64, barHeight = 16_384).moduleSizePx)
        assertEquals(16_384, geometry(ean13, 64, barHeight = 16_384).heightPx)
    }

    @Test
    fun hugeQuietZonesAndBarHeightsAreClampedToTheLimit() {
        // The override is capped at (16 384 − the longer matrix side) / 2 on every side.
        val g = geometry(qr, 8, quietZone = Int.MAX_VALUE)
        assertEquals(RasterGeometry(1, 8181, 8181, 8181, 8181, 21, 21), g)
        assertEquals(16_383, g.widthPx)
        assertEquals(16_383, g.heightPx)
        val dm = geometry(PngTestSymbols.dataMatrix.matrix, 8, quietZone = Int.MAX_VALUE)
        assertEquals(RasterGeometry(1, 8187, 8187, 8187, 8187, 10, 10), dm, "an even side fills the limit exactly")
        assertEquals(MAX_RASTER_SIDE_PX, dm.widthPx)
        val pdf = geometry(PngTestSymbols.pdf417.matrix, 8, quietZone = 10_000)
        assertEquals(RasterGeometry(1, 8140, 8140, 8140, 8140, 103, 28), pdf, "uniform, from the longer side")
        assertEquals(RasterGeometry(1, 8144, 0, 8144, 0, 95, 69), geometry(ean13, 8, quietZone = 10_000), "linear: left and right")
        val tall = geometry(ean13, 8, barHeight = Int.MAX_VALUE)
        assertEquals(RasterGeometry(1, 11, 0, 7, 0, 95, MAX_RASTER_SIDE_PX), tall)
        val both = geometry(ean13, 8, quietZone = 100_000, barHeight = 100_000)
        assertEquals(RasterGeometry(1, 8144, 0, 8144, 0, 95, MAX_RASTER_SIDE_PX), both)
        assertEquals(16_383, both.widthPx)
        assertEquals(MAX_RASTER_SIDE_PX, both.heightPx)
    }

    @Test
    fun theQuietZoneOverrideStaysUniformAndWithinTheLimit() {
        val matrices = listOf(
            qr, ean13, PngTestSymbols.pdf417.matrix, PngTestSymbols.dataMatrix.matrix, PngTestSymbols.code128.matrix,
            PngTestSymbols.pattern(17 * 30 + 69, 900), PngTestSymbols.pattern(177, 177, BarcodeFormat.QR_CODE),
            PngTestSymbols.pattern(2000, 1, BarcodeFormat.CODE_128),
        )
        val quietZones = listOf(Int.MIN_VALUE, -1, 0, 1, 4, 7000, 7740, 7741, 8000, 8191, 8192, 100_000, Int.MAX_VALUE)
        for (matrix in matrices) {
            val longest = if (matrix.isLinear) matrix.width else maxOf(matrix.width, matrix.height)
            val cap = (MAX_RASTER_SIDE_PX - longest) / 2
            for (quietZone in quietZones) {
                val g = geometry(matrix, 64, quietZone)
                val label = "$matrix quietZone=$quietZone"
                val expected = quietZone.coerceIn(0, cap)
                assertEquals(expected, g.quietLeft, label)
                assertEquals(expected, g.quietRight, label)
                assertEquals(if (matrix.isLinear) 0 else expected, g.quietTop, label)
                assertEquals(if (matrix.isLinear) 0 else expected, g.quietBottom, label)
                assertTrue(g.widthPx <= MAX_RASTER_SIDE_PX && g.heightPx <= MAX_RASTER_SIDE_PX, "$label: ${g.widthPx}x${g.heightPx}")
            }
        }
    }

    @Test
    fun pixelsMatchTheMatrix() {
        val matrices = listOf(qr, PngTestSymbols.tiny(), PngTestSymbols.pattern(5, 3), ean13, PngTestSymbols.pdf417.matrix)
        for (matrix in matrices) {
            for (module in listOf(1, 2, 3, 8)) {
                for (quietZone in listOf(null, 0, 2)) {
                    for (barHeight in listOf(null, 7)) {
                        val raster = rasterize(matrix, module, BarcodeStyle(quietZone = quietZone), barHeight)
                        val g = raster.geometry
                        val label = "$matrix module=$module quietZone=$quietZone barHeight=$barHeight"
                        assertEquals(rasterGeometry(matrix, module, quietZone, barHeight), g, label)
                        assertEquals(g.widthPx, raster.width, label)
                        assertEquals(g.heightPx, raster.height, label)
                        assertEquals((raster.width + 7) / 8, raster.rowBytes, label)
                        for (y in 0 until raster.height) {
                            val row = raster.packedRow(y)
                            for (x in 0 until raster.width) {
                                val expected = referenceDark(matrix, g, x, y)
                                if (raster[x, y] != expected) throw AssertionError("$label: pixel ($x, $y)")
                                if (((row[x / 8].toInt() shr (7 - x % 8)) and 1 == 1) != expected) {
                                    throw AssertionError("$label: packed bit ($x, $y)")
                                }
                            }
                            for (bit in raster.width until raster.rowBytes * 8) {
                                assertEquals(0, (row[bit / 8].toInt() shr (7 - bit % 8)) and 1, "$label: padding bit $bit of row $y")
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun rowsArePackedMostSignificantBitFirst() {
        val one = barcodeMatrixOf(BarcodeFormat.QR_CODE, 1, 1, booleanArrayOf(true), null)
        assertContentEquals(byteArrayOf(0x80.toByte()), rasterize(one, 1, BarcodeStyle(quietZone = 0), null).packedRow(0))
        val nine = barcodeMatrixOf(BarcodeFormat.QR_CODE, 9, 1, BooleanArray(9) { it == 0 || it == 7 || it == 8 }, null)
        val raster = rasterize(nine, 1, BarcodeStyle(quietZone = 0), null)
        assertContentEquals(byteArrayOf(0x81.toByte(), 0x80.toByte()), raster.packedRow(0))
        val scaled = rasterize(nine, 3, BarcodeStyle(quietZone = 1), null)
        // 1 light module, dark, 6 light, dark, dark, 1 light; 3 px each: 33 px in 5 bytes.
        assertEquals(33, scaled.width)
        assertContentEquals(
            byteArrayOf(0x1C, 0x00, 0x00, 0xFC.toByte(), 0x00),
            scaled.packedRow(3),
        )
        assertContentEquals(ByteArray(5), scaled.packedRow(0), "quiet-zone row")
    }

    @Test
    fun copyRowIntoWritesAtTheOffset() {
        val raster = rasterize(PngTestSymbols.tiny(), 1, BarcodeStyle(quietZone = 0), null)
        val destination = ByteArray(4) { 0x55 }
        raster.copyRowInto(2, destination, 2)
        assertContentEquals(byteArrayOf(0x55, 0x55, 0xC0.toByte(), 0x55), destination)
    }

    @Test
    fun linearSymbolsRepeatTheirRowOverTheBarHeight() {
        val raster = rasterize(ean13, 2, BarcodeStyle.Default, 5)
        assertEquals(10, raster.height)
        val first = raster.packedRow(0)
        for (y in 1 until raster.height) assertContentEquals(first, raster.packedRow(y), "row $y")
    }

    @Test
    fun outOfRangeAccessThrows() {
        val raster = rasterize(PngTestSymbols.tiny(), 2, BarcodeStyle(quietZone = 0), null)
        assertFailsWith<IndexOutOfBoundsException> { raster[6, 0] }
        assertFailsWith<IndexOutOfBoundsException> { raster[0, 6] }
        assertFailsWith<IndexOutOfBoundsException> { raster[-1, 0] }
        assertFailsWith<IndexOutOfBoundsException> { raster.packedRow(-1) }
    }

    @Test
    fun hugeQuietZoneRasterStoresOnlyDistinctRows() {
        val raster = rasterize(qr, 8, BarcodeStyle(quietZone = Int.MAX_VALUE), null)
        assertEquals(16_383, raster.width)
        assertEquals(16_383, raster.height)
        assertTrue(raster[8181, 8181], "top-left finder module")
        assertTrue(raster[8181 + 20, 8181] && raster[8181, 8181 + 20], "the top-right and bottom-left finder corners")
        assertTrue(!raster[8180, 8181] && !raster[8181, 8180] && !raster[8181 + 21, 8181 + 20], "quiet zone")
        assertTrue(!raster[0, 0] && !raster[16_382, 16_382])
    }

    @Test
    fun copyRowIntoCopiesARangeOfBytes() {
        val raster = rasterize(PngTestSymbols.pattern(40, 2), 1, BarcodeStyle(quietZone = 0), null)
        val row = raster.packedRow(1)
        val destination = ByteArray(6)
        raster.copyRowInto(1, destination, 1, 2, 5)
        assertContentEquals(byteArrayOf(0) + row.copyOfRange(2, 5) + byteArrayOf(0, 0), destination)
    }

    @Test
    fun fillBitsSetsExactlyTheRange() {
        fun filled(size: Int, start: Int, end: Int) = ByteArray(size).also { fillBits(it, start, end) }
        assertContentEquals(ByteArray(2), filled(2, 5, 5))
        assertContentEquals(byteArrayOf(0x18, 0), filled(2, 3, 5))
        assertContentEquals(byteArrayOf(-1, 0), filled(2, 0, 8))
        assertContentEquals(byteArrayOf(0x01, -1, 0x80.toByte()), filled(3, 7, 17))
        assertContentEquals(byteArrayOf(0x0F, -1, -1, 0xF0.toByte()), filled(4, 4, 28))
        for (start in 0..24) {
            for (end in start..24) {
                val row = filled(3, start, end)
                for (bit in 0 until 24) {
                    assertEquals(bit in start until end, (row[bit / 8].toInt() shr (7 - bit % 8)) and 1 == 1, "[$start, $end) bit $bit")
                }
            }
        }
    }
}
