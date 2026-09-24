// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

import com.mena97villalobos.scanner.encoding.raster.referenceDark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * The PNG export is byte-for-byte deterministic: the same goldens pass on the JVM and on the iOS
 * simulator. Each golden is also checked on its own (CRCs, zlib stream, pixels), so a golden can
 * never pin a wrong file.
 */
class PngGoldenTest {

    @Test
    fun everyCaseHasAGolden() {
        assertEquals(PngGoldenCases.all.map { it.name }.toSet(), PngGoldens.hex.keys, "run PngGoldenDump and copy build/goldens/PngGoldens.kt")
    }

    @Test
    fun exportsEqualTheGoldens() {
        for (case in PngGoldenCases.all) {
            val golden = assertNotNull(PngGoldens.hex[case.name], "no golden for $case")
            assertEquals(golden, case.render().toHex(), "PNG bytes of $case")
        }
    }

    @Test
    fun goldensAreValidPngsOfTheirMatrices() {
        for (case in PngGoldenCases.all) {
            val golden = hexToBytes(assertNotNull(PngGoldens.hex[case.name], "no golden for $case"))
            val png = decodeTestPng(golden) // checks every CRC, the zlib header, stream and Adler-32
            val geometry = case.geometry()
            assertEquals(geometry.widthPx to geometry.heightPx, png.width to png.height, "size of $case")
            val dark = darkArgb(case.style)
            val light = lightArgb(case.style)
            for (y in 0 until png.height) {
                for (x in 0 until png.width) {
                    val expected = if (referenceDark(case.matrix, geometry, x, y)) dark else light
                    if (png.argb(x, y) != expected) throw AssertionError("$case: pixel ($x, $y)")
                }
            }
        }
    }
}
