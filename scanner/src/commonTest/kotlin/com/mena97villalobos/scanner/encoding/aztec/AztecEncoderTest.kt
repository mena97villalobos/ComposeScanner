/*
 * Copyright 2013 ZXing authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modifications Copyright 2026 Bryan Mena: ported to Kotlin Multiplatform from zxing/zxing
 * core/src/test/java/com/google/zxing/aztec/encoder/EncoderTest.java at tag zxing-3.5.4 (f651b0a0),
 * plus testEncodeReferenceGridComplete from master commit 0cf4f20da5 (zxing/zxing#2116). Changes:
 * only the cases that need no ZXing decoder (the decoder round trips, testEncodeDecode* and
 * testAztecWriter run in the host test AztecZxingEncoderTest); signed layer counts become
 * AztecForm + layers; IllegalArgumentException becomes a typed EncodeFailure.
 */
package com.mena97villalobos.scanner.encoding.aztec

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.common.BitArray
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.parseZxingBitMatrix
import com.mena97villalobos.scanner.testing.toAsciiArt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AztecEncoderTest {

    // real life tests

    @Test
    fun testEncode1() {
        testEncode(AztecEncoderTestVectors.ENCODE_1_INPUT, true, 3, AztecEncoderTestVectors.ENCODE_1_EXPECTED)
    }

    @Test
    fun testEncode2() {
        testEncode(AztecEncoderTestVectors.ENCODE_2_INPUT, false, 6, AztecEncoderTestVectors.ENCODE_2_EXPECTED)
    }

    @Test
    fun testGenerateModeMessage() {
        testModeMessage(true, 2, 29, ".X .XXX.. ...X XX.. ..X .XX. .XX.X")
        testModeMessage(true, 4, 64, "XX XXXXXX .X.. ...X ..XX .X.. XX..")
        testModeMessage(false, 21, 660, "X.X.. .X.X..X..XX .XXX ..X.. .XXX. .X... ..XXX")
        testModeMessage(false, 32, 4096, "XXXXX XXXXXXXXXXX X.X. ..... XXX.X ..X.. X.XXX")
    }

    @Test
    fun testStuffBits() {
        testStuffBits(5, ".X.X. X.X.X .X.X.", ".X.X. X.X.X .X.X.")
        testStuffBits(5, ".X.X. ..... .X.X", ".X.X. ....X ..X.X")
        testStuffBits(3, "XX. ... ... ..X XXX .X. ..", "XX. ..X ..X ..X ..X .XX XX. .X. ..X")
        testStuffBits(6, ".X.X.. ...... ..X.XX", ".X.X.. .....X. ..X.XX XXXX.")
        testStuffBits(6, ".X.X.. ...... ...... ..X.X.", ".X.X.. .....X .....X ....X. X.XXXX")
        testStuffBits(6, ".X.X.. XXXXXX ...... ..X.XX", ".X.X.. XXXXX. X..... ...X.X XXXXX.")
        testStuffBits(
            6,
            "...... ..XXXX X..XX. .X.... .X.X.X .....X .X.... ...X.X .....X ....XX ..X... ....X. X..XXX X.XX.X",
            ".....X ...XXX XX..XX ..X... ..X.X. X..... X.X... ....X. X..... X....X X..X.. .....X X.X..X XXX.XX .XXXXX",
        )
    }

    /** `testHighLevelEncode`, `testHighLevelEncodeBinary` and `testHighLevelEncodePairs`: exact bits. */
    @Test
    fun testHighLevelEncodeExactBits() {
        for (vector in AztecEncoderTestVectors.exactBits) {
            val bits = AztecHighLevelEncoder(latin1Bytes(vector.input)).encode()
            assertEquals(
                stripSpace(vector.expectedBits),
                stripSpace(bits.toString()),
                "highLevelEncode() failed for input string of ${vector.input.length} chars",
            )
        }
    }

    /** `testHighLevelEncode` (boarding pass) and `testHighLevelEncodeBinary`: bit counts. */
    @Test
    fun testHighLevelEncodeBitCounts() {
        for (vector in AztecEncoderTestVectors.bitCounts) {
            val bits = AztecHighLevelEncoder(latin1Bytes(vector.input)).encode()
            assertEquals(
                vector.expectedBitCount,
                bits.size,
                "highLevelEncode() failed for input string of ${vector.input.length} chars",
            )
        }
    }

    /** ZXing `testUserSpecifiedLayers` and `testUserSpecifiedLayers2` (layers −2 and 32, then 33 and −1). */
    @Test
    fun testUserSpecifiedLayers() {
        val alphabet = latin1Bytes("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
        var aztec = encodeAztecCode(alphabet, null, AztecOptions(25, AztecForm.COMPACT, 2))
        assertEquals(2, aztec.layers)
        assertTrue(aztec.isCompact)

        aztec = encodeAztecCode(alphabet, null, AztecOptions(25, AztecForm.FULL_RANGE, 32))
        assertEquals(32, aztec.layers)
        assertFalse(aztec.isCompact)

        // ZXing: IllegalArgumentException("Illegal value 33 for layers").
        val tooMany = assertFailsWith<EncodeFailure> {
            encodeAztecCode(alphabet, null, AztecOptions(25, AztecForm.FULL_RANGE, 33))
        }
        assertEquals("aztec.layers", (tooMany.error as BarcodeEncodingError.InvalidOption).option)
        assertEquals(
            "aztec.layers",
            encodeBarcode(
                "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
                BarcodeFormat.AZTEC,
                BarcodeOptions(aztec = AztecOptions(25, AztecForm.FULL_RANGE, 33)),
            ).assertFailure<BarcodeEncodingError.InvalidOption>().option,
        )

        // ZXing: -1 is one compact layer, too small for the alphabet at 25 %.
        val tooSmall = assertFailsWith<EncodeFailure> {
            encodeAztecCode(alphabet, null, AztecOptions(25, AztecForm.COMPACT, 1))
        }
        assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.AZTEC), tooSmall.error)
    }

    @Test
    fun testBorderCompact4CaseFailed() {
        // Compact(4) con hold 608 bits of information, but at most 504 can be data.  Rest must
        // be error correction
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        // encodes as 26 * 5 * 4 = 520 bits of data
        val alphabet4 = alphabet + alphabet + alphabet + alphabet
        val failure = assertFailsWith<EncodeFailure> {
            encodeAztecCode(latin1Bytes(alphabet4), null, AztecOptions(0, AztecForm.COMPACT, 4))
        }
        assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.AZTEC), failure.error)
    }

    @Test
    fun testBorderCompact4Case() {
        // Compact(4) con hold 608 bits of information, but at most 504 can be data.  Rest must
        // be error correction
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        // encodes as 26 * 5 * 4 = 520 bits of data
        val alphabet4 = alphabet + alphabet + alphabet + alphabet

        // If we just try to encode it normally, it will go to a non-compact 4 layer
        var aztecCode = encodeAztecCode(latin1Bytes(alphabet4), null, AztecOptions(0))
        assertFalse(aztecCode.isCompact)
        assertEquals(4, aztecCode.layers)

        // But shortening the string to 100 bytes (500 bits of data), compact works fine, even if we
        // include more error checking.
        aztecCode = encodeAztecCode(latin1Bytes(alphabet4.substring(0, 100)), null, AztecOptions(10))
        assertTrue(aztecCode.isCompact)
        assertEquals(4, aztecCode.layers)
    }

    /** From ZXing master 0cf4f20da5: the regression test for zxing/zxing#2115 (spec deviation 2). */
    @Test
    fun testEncodeReferenceGridComplete() {
        // Regression test for https://github.com/zxing/zxing/issues/2115
        // A 12-layer full Aztec symbol is 67x67 modules and, per ISO/IEC 24778, must carry a
        // complete reference grid with lines every 16 modules. Previously the outermost grid
        // lines (one module in from each edge) were dropped because the drawing loop stopped one
        // iteration short whenever (baseMatrixSize / 2 - 1) was an exact multiple of 15.
        val aztec = encodeAztecCode(
            latin1Bytes("Hello world"),
            null,
            AztecOptions(DEFAULT_EC_PERCENT, AztecForm.FULL_RANGE, 12),
        )
        assertFalse(aztec.isCompact, "Expected a full (non-compact) symbol")
        assertEquals(12, aztec.layers, "Unexpected nr. of layers")
        val matrix = aztec.matrix
        val size = matrix.width
        assertEquals(67, size, "Unexpected symbol size")

        // The outermost reference grid lines lie at coordinate 1 and size - 2. Along a grid line
        // the encoder draws dark modules on every other position (matching the parity of the
        // symbol centre); the interleaving positions stay light. A grid line is an exclusive
        // reference column/row, so no data modules land on it.
        val parity = (size / 2) and 1
        for (coord in intArrayOf(1, size - 2)) {
            for (k in 0 until size) {
                val expectedDark = (k and 1) == parity
                assertEquals(expectedDark, matrix[coord, k], "reference grid column x=$coord, y=$k")
                assertEquals(expectedDark, matrix[k, coord], "reference grid row y=$coord, x=$k")
            }
        }
    }

    // Helper routines

    private fun testEncode(data: String, compact: Boolean, layers: Int, expected: String) {
        val aztec = encodeAztecCode(latin1Bytes(data), null, AztecOptions(33))
        assertEquals(compact, aztec.isCompact, "Unexpected symbol format (compact)")
        assertEquals(layers, aztec.layers, "Unexpected nr. of layers")
        assertEquals(
            parseZxingBitMatrix(expected, BarcodeFormat.AZTEC).toAsciiArt(),
            aztec.matrix.toAsciiArt(),
            "encode() failed",
        )
    }

    private fun testModeMessage(compact: Boolean, layers: Int, words: Int, expected: String) {
        val bits = generateModeMessage(compact, layers, words)
        assertEquals(stripSpace(expected), stripSpace(bits.toString()), "generateModeMessage() failed")
    }

    private fun testStuffBits(wordSize: Int, bits: String, expected: String) {
        val stuffed = stuffBits(toBitArray(bits), wordSize)
        assertEquals(stripSpace(expected), stripSpace(stuffed.toString()), "stuffBits() failed for input string: $bits")
    }

    private fun toBitArray(bits: String): BitArray {
        val result = BitArray()
        for (c in bits) {
            if (c == '.' || c == 'X') result.appendBit(c == 'X')
        }
        return result
    }

    private fun stripSpace(s: String): String = s.filterNot { it.isWhitespace() }
}
