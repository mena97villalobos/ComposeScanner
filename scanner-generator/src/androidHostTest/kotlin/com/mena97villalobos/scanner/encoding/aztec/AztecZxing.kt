// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.aztec

import com.google.zxing.common.BitMatrix
import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.ECI_UTF_8
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.testing.ZxingOracle
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import com.google.zxing.aztec.encoder.AztecCode as ZxingAztecCode
import com.google.zxing.aztec.encoder.Encoder as ZxingAztecEncoder

/** ZXing 3.5.4's Aztec encoder as the parity reference, and the comparison rules of spec F.3. */
internal object AztecZxing {

    /** Full-range layer counts at which ZXing 3.5.4 omits the outermost reference-grid lines. */
    val GRID_FIX_LAYERS: Set<Int> = setOf(12, 27)

    /** ZXing's signed `userSpecifiedLayers` for [options]: 0 automatic, −n compact, +n full range. */
    fun zxingLayers(options: AztecOptions): Int =
        if (options.form == AztecForm.COMPACT) -options.layers else options.layers

    /** The charset ZXing needs to write the same ECI: none, or UTF-8 for ECI 26. */
    fun charset(eci: Int?): Charset? = when (eci) {
        null -> null
        ECI_UTF_8 -> StandardCharsets.UTF_8
        else -> fail("ZXing writes ECI $eci differently (e.g. ISO-8859-1 as ECI 1); no parity for it")
    }

    /**
     * `Encoder.encode(bytes, percent, userSpecifiedLayers, charset)`, or `null` when ZXing rejects
     * the data as too large for the requested or any symbol.
     */
    fun encode(bytes: ByteArray, eci: Int?, percent: Int, userSpecifiedLayers: Int): ZxingAztecCode? =
        try {
            ZxingAztecEncoder.encode(bytes, percent, userSpecifiedLayers, charset(eci))
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("large"), "ZXing failed for another reason: ${e.message}")
            null
        }

    /**
     * Asserts that [ours] is ZXing's [theirs]: same form, layers, data words and size, and the same
     * modules, except that at full range 12 and 27 layers the difference must be exactly the
     * outer reference-grid modules ZXing 3.5.4 leaves out (spec deviation 2).
     */
    fun assertParity(theirs: ZxingAztecCode, ours: AztecCode, label: String) {
        assertEquals(theirs.isCompact, ours.isCompact, "$label compact")
        assertEquals(theirs.layers, ours.layers, "$label layers")
        assertEquals(theirs.codeWords, ours.codeWords, "$label data words")
        assertEquals(theirs.size, ours.size, "$label size")
        if (!ours.isCompact && ours.layers in GRID_FIX_LAYERS) {
            assertOnlyOuterGridDiffers(theirs.matrix, ours.matrix, label)
        } else {
            ZxingOracle.assertSameModules(theirs.matrix, ours.matrix, label)
        }
    }

    /**
     * Asserts that [ours] XOR [theirs] is exactly the set of dark reference-grid modules on the lines
     * at 1 and size − 2 that no other grid line also covers, and that each of them is dark in ours.
     */
    fun assertOnlyOuterGridDiffers(theirs: BitMatrix, ours: BarcodeMatrix, label: String) {
        val expected = omittedGridModules(ours.width)
        assertTrue(expected.isNotEmpty(), "$label: no omitted modules expected")
        val actual = mutableSetOf<Pair<Int, Int>>()
        for (y in 0 until ours.height) {
            for (x in 0 until ours.width) {
                if (theirs.get(x, y) != ours[x, y]) actual += x to y
            }
        }
        assertEquals(expected, actual, "$label: XOR with ZXing 3.5.4")
        for ((x, y) in expected) assertTrue(ours[x, y], "$label: ($x,$y) must be dark in the port")
    }

    /** The modules ZXing 3.5.4 leaves light at full range 12 and 27 layers ([size] 67 or 131). */
    fun omittedGridModules(size: Int): Set<Pair<Int, Int>> {
        val center = size / 2
        val missing = setOf(1, size - 2)
        val drawn = (-10..10).map { center + 16 * it }.filter { it in 0 until size && it !in missing }.toSet()
        fun dark(along: Int) = (along - center) % 2 == 0
        val result = mutableSetOf<Pair<Int, Int>>()
        for (y in 0 until size) {
            for (x in 0 until size) {
                val onMissing = (x in missing && dark(y)) || (y in missing && dark(x))
                val onDrawn = (x in drawn && dark(y)) || (y in drawn && dark(x))
                if (onMissing && !onDrawn) result += x to y
            }
        }
        return result
    }

    /**
     * The data-layer modules of [code]: everything outside the core (bullseye, orientation marks
     * and mode message: centre ± 5 compact, ± 7 full range) and, for full range, off the reference
     * grid lines.
     */
    fun dataModules(code: AztecCode): List<Pair<Int, Int>> {
        val center = code.size / 2
        val core = if (code.isCompact) 5 else 7
        val result = ArrayList<Pair<Int, Int>>()
        for (y in 0 until code.size) {
            for (x in 0 until code.size) {
                if (kotlin.math.abs(x - center) <= core && kotlin.math.abs(y - center) <= core) continue
                if (!code.isCompact && ((x - center) % 16 == 0 || (y - center) % 16 == 0)) continue
                result += x to y
            }
        }
        return result
    }

    /** The number of error-correction words of [code]. */
    fun ecWords(code: AztecCode): Int =
        totalBitsInLayer(code.layers, code.isCompact) / wordSizeForLayers(code.layers) - code.codeWords

    /** [matrix] with the modules at [positions] flipped. */
    fun flipped(matrix: BarcodeMatrix, positions: Collection<Pair<Int, Int>>): BarcodeMatrix {
        val modules = BooleanArray(matrix.width * matrix.height) { matrix[it % matrix.width, it / matrix.width] }
        for ((x, y) in positions) modules[y * matrix.width + x] = !modules[y * matrix.width + x]
        return barcodeMatrixOf(matrix.format, matrix.width, matrix.height, modules, matrix.encodedContents)
    }
}
