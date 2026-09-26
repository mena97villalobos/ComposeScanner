package com.mena97villalobos.scanner.encoding.pdf417

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Pdf417CodewordTableTest {

    @Test
    fun packedTableMatchesItsPinnedSha256() {
        val packed = PDF417_PACKED_CLUSTERS.joinToString("")
        assertEquals(3 * 929 * 5, packed.length)
        assertEquals(PACKED_TABLE_SHA256, Sha256.hex(packed.encodeToByteArray()))
    }

    @Test
    fun sha256HelperMatchesKnownDigests() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Sha256.hex(ByteArray(0)),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Sha256.hex("abc".encodeToByteArray()),
        )
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            Sha256.hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray()),
        )
    }

    @Test
    fun everyPatternIsAValidCodewordOfItsCluster() {
        val table = PDF417_CODEWORD_TABLE
        assertEquals(3, table.size)
        for (cluster in 0..2) {
            assertEquals(PDF417_CODEWORD_VALUES, table[cluster].size)
            assertEquals(PDF417_CODEWORD_VALUES, table[cluster].toSet().size, "cluster $cluster has duplicates")
            for (value in 0 until PDF417_CODEWORD_VALUES) {
                val widths = elementWidths(table[cluster][value], 17)
                val label = "cluster $cluster value $value"
                // 4 bars and 4 spaces, starting with a bar, 17 modules, each element 1..6 modules
                assertEquals(8, widths.size, label)
                assertEquals(17, widths.sum(), label)
                assertTrue(widths.all { it in 1..6 }, label)
                // ISO/IEC 15438 cluster number: (E1 − E3 + E5 − E7 + 9) mod 9 = 0, 3 or 6
                val clusterNumber = (widths[0] - widths[2] + widths[4] - widths[6] + 9) % 9
                assertEquals(3 * cluster, clusterNumber, label)
            }
        }
    }

    @Test
    fun startAndStopPatterns() {
        assertContentEquals(intArrayOf(8, 1, 1, 1, 1, 1, 1, 3), elementWidths(PDF417_START_PATTERN, 17))
        assertContentEquals(intArrayOf(7, 1, 1, 3, 1, 1, 1, 2, 1), elementWidths(PDF417_STOP_PATTERN, 18))
    }

    @Test
    fun firstAndLastValuesMatchIsoAnnexA() {
        // Spot checks of the table as printed in ZXing / ISO/IEC 15438 Annex A.
        assertEquals(0x1d5c0, PDF417_CODEWORD_TABLE[0][0])
        assertEquals(0x1bef4, PDF417_CODEWORD_TABLE[0][928])
        assertEquals(0x13f26, PDF417_CODEWORD_TABLE[1][928])
        assertEquals(0x1c7ea, PDF417_CODEWORD_TABLE[2][928])
    }

    companion object {
        /** SHA-256 of the three packed cluster strings, concatenated, as UTF-8. */
        const val PACKED_TABLE_SHA256: String = "5110e4c04dd882717c87d04b162f7325f91263fd39ccda7a34abc98dc63d4ac4"

        /** The run lengths of the [length] low bits of [pattern], most significant first. */
        fun elementWidths(pattern: Int, length: Int): IntArray {
            val widths = mutableListOf<Int>()
            var current = (pattern shr (length - 1)) and 1
            var run = 0
            for (bit in length - 1 downTo 0) {
                val b = (pattern shr bit) and 1
                if (b == current) {
                    run++
                } else {
                    widths += run
                    current = b
                    run = 1
                }
            }
            widths += run
            return widths.toIntArray()
        }
    }
}
