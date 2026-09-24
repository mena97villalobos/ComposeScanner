package com.mena97villalobos.scanner.encoding.pdf417

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Reads a PDF417 [BarcodeMatrix] back into codewords with the inverse of the codeword table, so
 * common tests can check the layout (row height, start/stop patterns, clusters, row indicators and
 * codeword order) without an external decoder.
 */
internal object Pdf417SymbolReader {

    /**
     * What a symbol carries.
     *
     * @property rows the number of symbol rows
     * @property columns the number of data columns
     * @property errorCorrectionLevel the level announced by the row indicators
     * @property rowHeight modules per row
     * @property compact whether the symbol is compact (no right row indicator, 1-module stop)
     * @property codewords every data-region codeword in reading order
     */
    class Read(
        val rows: Int,
        val columns: Int,
        val errorCorrectionLevel: Int,
        val rowHeight: Int,
        val compact: Boolean,
        val codewords: IntArray,
    ) {
        /** The symbol length descriptor, data and pad codewords (everything before the EC codewords). */
        val dataCodewords: IntArray get() = codewords.copyOf(codewords[0])

        /** The codewords between the length descriptor and the first pad codeword. */
        val sourceCodewords: IntArray
            get() {
                val data = dataCodewords
                var end = data.size
                while (end > 1 && data[end - 1] == 900) end--
                return data.copyOfRange(1, end)
            }
    }

    private val inverse: List<Map<Int, Int>> by lazy {
        PDF417_CODEWORD_TABLE.map { cluster -> cluster.withIndex().associate { (value, pattern) -> pattern to value } }
    }

    /** Reads [matrix], asserting every structural rule on the way. */
    fun read(matrix: BarcodeMatrix): Read {
        assertEquals(BarcodeFormat.PDF_417, matrix.format)
        val rowHeight = rowHeightOf(matrix)
        val rows = matrix.height / rowHeight
        // A full row ends with the 18-module stop pattern, which starts with 7 bars; no codeword has
        // a 7-module bar, so a compact row (last codeword + 1-module stop bar) never matches it.
        val compact = matrix.width < 18 || pattern(matrix, 0, matrix.width - 18, 18) != PDF417_STOP_PATTERN
        val columns = if (compact) (matrix.width - 35) / 17 else (matrix.width - 69) / 17
        assertEquals(if (compact) 17 * columns + 35 else 17 * columns + 69, matrix.width, "width")
        assertTrue(rows in 3..90, "rows $rows")
        assertTrue(columns in 1..30, "columns $columns")

        val codewords = IntArray(rows * columns)
        var ecLevel = -1
        for (y in 0 until rows) {
            val top = y * rowHeight
            for (repeat in 1 until rowHeight) {
                for (x in 0 until matrix.width) {
                    if (matrix[x, top + repeat] != matrix[x, top]) fail("row $y is not repeated uniformly")
                }
            }
            assertEquals(PDF417_START_PATTERN, pattern(matrix, top, 0, 17), "row $y start pattern")
            val cluster = y % 3
            val left = value(matrix, top, 17, cluster, "row $y left indicator")
            for (x in 0 until columns) {
                codewords[y * columns + x] = value(matrix, top, 34 + 17 * x, cluster, "row $y column $x")
            }
            val stopAt = 34 + 17 * columns
            if (compact) {
                assertTrue(matrix[stopAt, top], "row $y compact stop bar")
            } else {
                val right = value(matrix, top, stopAt, cluster, "row $y right indicator")
                assertEquals(PDF417_STOP_PATTERN, pattern(matrix, top, stopAt + 17, 18), "row $y stop pattern")
                ecLevel = checkIndicator(y, cluster, right, rows, columns, ecLevel, left = false)
            }
            ecLevel = checkIndicator(y, cluster, left, rows, columns, ecLevel, left = true)
        }
        assertTrue(ecLevel in 0..8, "error correction level $ecLevel")
        val sld = codewords[0]
        assertEquals(rows * columns - (2 shl ecLevel), sld, "symbol length descriptor")
        return Read(rows, columns, ecLevel, rowHeight, compact, codewords)
    }

    /**
     * Checks a row indicator against ISO/IEC 15438 5.7 and returns the error correction level,
     * recovered from the cluster-3 left or cluster-6 right indicator.
     */
    private fun checkIndicator(
        y: Int,
        cluster: Int,
        value: Int,
        rows: Int,
        columns: Int,
        level: Int,
        left: Boolean,
    ): Int {
        val base = 30 * (y / 3)
        val remainder = value - base
        // left: 0 → rows, 3 → level/rows, 6 → columns; right: 0 → columns, 3 → rows, 6 → level/rows
        val kind = if (left) cluster else (cluster + 2) % 3
        return when (kind) {
            0 -> {
                assertEquals((rows - 1) / 3, remainder, "row $y indicator (rows)")
                level
            }
            1 -> {
                assertEquals((rows - 1) % 3, remainder % 3, "row $y indicator (rows mod 3)")
                val announced = remainder / 3
                if (level >= 0) assertEquals(level, announced, "row $y indicator (level)")
                announced
            }
            else -> {
                assertEquals(columns - 1, remainder, "row $y indicator (columns)")
                level
            }
        }
    }

    private fun rowHeightOf(matrix: BarcodeMatrix): Int {
        // Rows of one symbol row are identical and consecutive symbol rows differ (different clusters).
        var h = 1
        while (h < matrix.height && (0 until matrix.width).all { matrix[it, h] == matrix[it, 0] }) h++
        assertEquals(0, matrix.height % h, "height ${matrix.height} is not a multiple of the row height $h")
        return h
    }

    private fun pattern(matrix: BarcodeMatrix, y: Int, x0: Int, length: Int): Int {
        var p = 0
        for (x in x0 until x0 + length) p = (p shl 1) or (if (matrix[x, y]) 1 else 0)
        return p
    }

    private fun value(matrix: BarcodeMatrix, y: Int, x0: Int, cluster: Int, label: String): Int =
        inverse[cluster][pattern(matrix, y, x0, 17)] ?: fail("$label: not a cluster ${3 * cluster} codeword")
}
