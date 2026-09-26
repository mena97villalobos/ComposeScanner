// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.parseAsciiArt
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Spec F.4 WP7: the merged runs cover exactly the dark modules. */
class RunMergerTest {

    private fun ModuleRects.toList(): List<List<Int>> = (0 until count).map { listOf(x(it), y(it), width(it), height(it)) }

    @Test
    fun identicalRunsInConsecutiveRowsMergeIntoOneRectangle() {
        val matrix = parseAsciiArt(
            """
            X X
            X X
            XX.
            """.trimIndent().replace('.', ' '),
            BarcodeFormat.QR_CODE,
        )
        assertEquals(
            listOf(listOf(0, 0, 1, 2), listOf(2, 0, 1, 2), listOf(0, 2, 2, 1)),
            mergeDarkModules(matrix).toList(),
        )
    }

    @Test
    fun runsThatOnlyOverlapAreNotMerged() {
        val matrix = parseAsciiArt("XXX\n XX\n XX", BarcodeFormat.DATA_MATRIX)
        assertEquals(
            listOf(listOf(0, 0, 3, 1), listOf(1, 1, 2, 2)),
            mergeDarkModules(matrix).toList(),
        )
    }

    @Test
    fun linearSymbolsGetOneRectanglePerBar() {
        val matrix = parseAsciiArt("X XX X   XXX", BarcodeFormat.CODE_128)
        assertEquals(
            listOf(listOf(0, 0, 1, 1), listOf(2, 0, 2, 1), listOf(5, 0, 1, 1), listOf(9, 0, 3, 1)),
            mergeDarkModules(matrix).toList(),
        )
        // EAN-13: every bar is one rectangle of the single row.
        val bars = mergeDarkModules(KnownSymbols.ean13)
        assertCoversExactlyTheDarkModules(KnownSymbols.ean13, bars, "EAN-13")
        assertTrue(bars.toList().all { it[1] == 0 && it[3] == 1 })
    }

    @Test
    fun allLightAndAllDarkMatrices() {
        val light = barcodeMatrixOf(BarcodeFormat.AZTEC, 5, 4, BooleanArray(20), null)
        assertEquals(0, mergeDarkModules(light).count)
        val dark = barcodeMatrixOf(BarcodeFormat.AZTEC, 5, 4, BooleanArray(20) { true }, null)
        assertEquals(listOf(listOf(0, 0, 5, 4)), mergeDarkModules(dark).toList())
        val single = barcodeMatrixOf(BarcodeFormat.QR_CODE, 1, 1, booleanArrayOf(true), null)
        assertEquals(listOf(listOf(0, 0, 1, 1)), mergeDarkModules(single).toList())
    }

    @Test
    fun knownSymbolsAreCoveredExactly() {
        for ((matrix, _) in KnownSymbols.all) {
            assertCoversExactlyTheDarkModules(matrix, mergeDarkModules(matrix), "${matrix.format}")
        }
    }

    @Test
    fun randomMatricesAreCoveredExactlyByMaximalRuns() = withSeed(0x5EED_0701) { inputs ->
        repeat(300) { n ->
            val width = inputs.int(1..40)
            val height = inputs.int(1..40)
            // Mix sparse, dense and row-repeated (PDF417-like) matrices.
            val density = inputs.int(5..95)
            val repeatRows = inputs.int(1..3)
            val base = BooleanArray(width * height) { inputs.int(0..99) < density }
            val modules = BooleanArray(width * height) { i ->
                val y = (i / width) / repeatRows * repeatRows
                base[y * width + i % width]
            }
            val matrix = barcodeMatrixOf(BarcodeFormat.PDF_417, width, height, modules, null)
            val rects = mergeDarkModules(matrix)
            assertCoversExactlyTheDarkModules(matrix, rects, "case $n (${width}x$height)")
            assertHorizontallyMaximal(matrix, rects, "case $n")
            assertVerticallyMerged(rects, "case $n")
            assertOrdered(rects, "case $n")
        }
    }

    /** Every dark module is in exactly one rectangle and no light module is in any. */
    private fun assertCoversExactlyTheDarkModules(matrix: BarcodeMatrix, rects: ModuleRects, label: String) {
        val hits = IntArray(matrix.width * matrix.height)
        for (i in 0 until rects.count) {
            assertTrue(rects.width(i) > 0 && rects.height(i) > 0, "$label: empty rectangle $i")
            for (y in rects.y(i) until rects.y(i) + rects.height(i)) {
                for (x in rects.x(i) until rects.x(i) + rects.width(i)) hits[y * matrix.width + x]++
            }
        }
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                val expected = if (matrix[x, y]) 1 else 0
                assertEquals(expected, hits[y * matrix.width + x], "$label: module ($x, $y)")
            }
        }
    }

    /** Each rectangle is a whole run: the modules just left and right of it are light (or outside). */
    private fun assertHorizontallyMaximal(matrix: BarcodeMatrix, rects: ModuleRects, label: String) {
        for (i in 0 until rects.count) {
            val left = rects.x(i) - 1
            val right = rects.x(i) + rects.width(i)
            for (y in rects.y(i) until rects.y(i) + rects.height(i)) {
                if (left >= 0) assertTrue(!matrix[left, y], "$label: rectangle $i could extend left at row $y")
                if (right < matrix.width) assertTrue(!matrix[right, y], "$label: rectangle $i could extend right at row $y")
            }
        }
    }

    /** No rectangle sits directly on top of another with the same columns: those must have merged. */
    private fun assertVerticallyMerged(rects: ModuleRects, label: String) {
        val bottoms = (0 until rects.count).associateBy { Triple(rects.x(it), rects.width(it), rects.y(it) + rects.height(it)) }
        for (i in 0 until rects.count) {
            val above = bottoms[Triple(rects.x(i), rects.width(i), rects.y(i))]
            assertTrue(above == null, "$label: rectangles $above and $i should have merged")
        }
    }

    /** Rectangles come by top row, then left column: the output is deterministic. */
    private fun assertOrdered(rects: ModuleRects, label: String) {
        for (i in 1 until rects.count) {
            val ordered = rects.y(i - 1) < rects.y(i) || (rects.y(i - 1) == rects.y(i) && rects.x(i - 1) < rects.x(i))
            assertTrue(ordered, "$label: rectangles $i-1 and $i are out of order")
        }
    }
}
