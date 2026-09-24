// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeMatrix
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec deviation 2: every full-range symbol carries its complete reference grid. ZXing 3.5.4 drops
 * the outermost lines at 12 and 27 layers; the port has the loop bound of ZXing master 0cf4f20da5.
 */
class AztecReferenceGridTest {

    @Test
    fun everyGridLineIsCompleteAlternatingAndEdgeToEdgeForAllFullRangeLayerCounts() {
        for (layers in 1..MAX_LAYERS_FULL) {
            val code = encodeAztecCode(
                "Hello world".encodeToByteArray(),
                null,
                AztecOptions(DEFAULT_EC_PERCENT, AztecForm.FULL_RANGE, layers),
            )
            val matrix = code.matrix
            val size = matrix.width
            val center = size / 2
            val lines = gridLines(size)
            // Lines every 16 modules from the centre, as far as the symbol reaches; the outermost
            // ones lie at most 16 modules from an edge (for 12 and 27 layers, 1 module from it).
            assertTrue(lines.first() in 0..15 && lines.last() in size - 16 until size, "full $layers: lines $lines")
            for (line in lines) {
                for (t in 0 until size) {
                    val dark = (t - center) % 2 == 0
                    assertEquals(dark, matrix[line, t], "full $layers: column $line, row $t")
                    assertEquals(dark, matrix[t, line], "full $layers: row $line, column $t")
                }
            }
        }
    }

    @Test
    fun twelveAndTwentySevenLayersHaveTheirOutermostLinesOneModuleFromTheEdge() {
        for ((layers, size) in listOf(12 to 67, 27 to 131)) {
            val matrix = encodeAztecCode(
                "Hello world".encodeToByteArray(),
                null,
                AztecOptions(DEFAULT_EC_PERCENT, AztecForm.FULL_RANGE, layers),
            ).matrix
            assertEquals(size, matrix.width)
            assertEquals(listOf(1, size - 2), gridLines(size).let { listOf(it.first(), it.last()) })
            assertEquals(size / 2, darkOnLine(matrix, 1), "full $layers: dark modules on column 1")
        }
    }

    /** The reference-grid lines of a full-range symbol of [size] modules: centre ± 16k inside it. */
    private fun gridLines(size: Int): List<Int> {
        val center = size / 2
        return (-10..10).map { center + 16 * it }.filter { it in 0 until size }
    }

    private fun darkOnLine(matrix: BarcodeMatrix, column: Int): Int =
        (0 until matrix.height).count { matrix[column, it] }
}
