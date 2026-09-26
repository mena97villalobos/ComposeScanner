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
 * core/src/test/java/com/google/zxing/aztec/encoder/EncoderTest.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: the cases that need ZXing's decoder (testEncodeDecode*, testAztecWriter and the
 * Decoder.highLevelDecode round trips of the testHighLevelEncode* vectors) encode with the port and
 * decode with ZXing 3.5.4; the ECI of a charset is passed as its number.
 */
package com.mena97villalobos.scanner.encoding.aztec

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.ResultPoint
import com.google.zxing.aztec.AztecDetectorResult
import com.google.zxing.aztec.AztecWriter
import com.google.zxing.aztec.decoder.Decoder
import com.google.zxing.common.CharacterSetECI
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.encoding.common.BitArray
import com.mena97villalobos.scanner.testing.ZxingOracle
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.EnumMap
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class AztecZxingEncoderTest {

    @Test
    fun testAztecWriter() {
        testWriter("Español", null, 25, true, 1) // Without ECI (implicit ISO-8859-1)
        testWriter("Español", ISO_8859_1, 25, true, 1) // Explicit ISO-8859-1
        testWriter("€ 1 sample data.", WINDOWS_1252, 25, true, 2) // ISO-8859-1 can't encode Euro; Windows-1252 can
        testWriter("€ 1 sample data.", ISO_8859_15, 25, true, 2)
        testWriter("€ 1 sample data.", UTF_8, 25, true, 2)
        testWriter("€ 1 sample data.", UTF_8, 100, true, 3)
        testWriter("€ 1 sample data.", UTF_8, 300, true, 4)
        testWriter("€ 1 sample data.", UTF_8, 500, false, 5)
        testWriter("The capital of Japan is named 東京.", SHIFT_JIS, 25, true, 3)
        // Test AztecWriter defaults
        val data = "In ut magna vel mauris malesuada"
        val writer = AztecWriter()
        val matrix = writer.encode(data, BarcodeFormat.AZTEC, 0, 0)
        val aztec = encodeAztecCode(latin1Bytes(data), null, AztecOptions(DEFAULT_EC_PERCENT))
        assertEquals(matrix, ZxingOracle.toBitMatrix(aztec.matrix))
    }

    // synthetic tests (encode-decode round-trip)

    @Test
    fun testEncodeDecode1() {
        testEncodeDecode("Abc123!", true, 1)
    }

    @Test
    fun testEncodeDecode2() {
        testEncodeDecode("Lorem ipsum. http://test/", true, 2)
    }

    @Test
    fun testEncodeDecode3() {
        testEncodeDecode("AAAANAAAANAAAANAAAANAAAANAAAANAAAANAAAANAAAANAAAAN", true, 3)
    }

    @Test
    fun testEncodeDecode4() {
        testEncodeDecode("http://test/~!@#*^%&)__ ;:'\"[]{}\\|-+-=`1029384", true, 4)
    }

    @Test
    fun testEncodeDecode5() {
        testEncodeDecode(
            "http://test/~!@#*^%&)__ ;:'\"[]{}\\|-+-=`1029384756<>/?abc" +
            "Four score and seven our forefathers brought forth",
            false,
            5,
        )
    }

    @Test
    fun testEncodeDecode10() {
        testEncodeDecode(
            "In ut magna vel mauris malesuada dictum. Nulla ullamcorper metus quis diam" +
            " cursus facilisis. Sed mollis quam id justo rutrum sagittis. Donec laoreet rutrum" +
            " est, nec convallis mauris condimentum sit amet. Phasellus gravida, justo et congue" +
            " auctor, nisi ipsum viverra erat, eget hendrerit felis turpis nec lorem. Nulla" +
            " ultrices, elit pellentesque aliquet laoreet, justo erat pulvinar nisi, id" +
            " elementum sapien dolor et diam.",
            false,
            10,
        )
    }

    @Test
    fun testEncodeDecode23() {
        testEncodeDecode(
            "In ut magna vel mauris malesuada dictum. Nulla ullamcorper metus quis diam" +
            " cursus facilisis. Sed mollis quam id justo rutrum sagittis. Donec laoreet rutrum" +
            " est, nec convallis mauris condimentum sit amet. Phasellus gravida, justo et congue" +
            " auctor, nisi ipsum viverra erat, eget hendrerit felis turpis nec lorem. Nulla" +
            " ultrices, elit pellentesque aliquet laoreet, justo erat pulvinar nisi, id" +
            " elementum sapien dolor et diam. Donec ac nunc sodales elit placerat eleifend." +
            " Sed ornare luctus ornare. Vestibulum vehicula, massa at pharetra fringilla, risus" +
            " justo faucibus erat, nec porttitor nibh tellus sed est. Ut justo diam, lobortis eu" +
            " tristique ac, p.In ut magna vel mauris malesuada dictum. Nulla ullamcorper metus" +
            " quis diam cursus facilisis. Sed mollis quam id justo rutrum sagittis. Donec" +
            " laoreet rutrum est, nec convallis mauris condimentum sit amet. Phasellus gravida," +
            " justo et congue auctor, nisi ipsum viverra erat, eget hendrerit felis turpis nec" +
            " lorem. Nulla ultrices, elit pellentesque aliquet laoreet, justo erat pulvinar" +
            " nisi, id elementum sapien dolor et diam. Donec ac nunc sodales elit placerat" +
            " eleifend. Sed ornare luctus ornare. Vestibulum vehicula, massa at pharetra" +
            " fringilla, risus justo faucibus erat, nec porttitor nibh tellus sed est. Ut justo" +
            " diam, lobortis eu tristique ac, p. In ut magna vel mauris malesuada dictum. Nulla" +
            " ullamcorper metus quis diam cursus facilisis. Sed mollis quam id justo rutrum" +
            " sagittis. Donec laoreet rutrum est, nec convallis mauris condimentum sit amet." +
            " Phasellus gravida, justo et congue auctor, nisi ipsum viverra erat, eget hendrerit" +
            " felis turpis nec lorem. Nulla ultrices, elit pellentesque aliquet laoreet, justo" +
            " erat pulvinar nisi, id elementum sapien dolor et diam.",
            false,
            23,
        )
    }

    @Test
    fun testEncodeDecode31() {
        testEncodeDecode(
            "In ut magna vel mauris malesuada dictum. Nulla ullamcorper metus quis diam" +
            " cursus facilisis. Sed mollis quam id justo rutrum sagittis. Donec laoreet rutrum" +
            " est, nec convallis mauris condimentum sit amet. Phasellus gravida, justo et congue" +
            " auctor, nisi ipsum viverra erat, eget hendrerit felis turpis nec lorem. Nulla" +
            " ultrices, elit pellentesque aliquet laoreet, justo erat pulvinar nisi, id" +
            " elementum sapien dolor et diam. Donec ac nunc sodales elit placerat eleifend." +
            " Sed ornare luctus ornare. Vestibulum vehicula, massa at pharetra fringilla, risus" +
            " justo faucibus erat, nec porttitor nibh tellus sed est. Ut justo diam, lobortis eu" +
            " tristique ac, p.In ut magna vel mauris malesuada dictum. Nulla ullamcorper metus" +
            " quis diam cursus facilisis. Sed mollis quam id justo rutrum sagittis. Donec" +
            " laoreet rutrum est, nec convallis mauris condimentum sit amet. Phasellus gravida," +
            " justo et congue auctor, nisi ipsum viverra erat, eget hendrerit felis turpis nec" +
            " lorem. Nulla ultrices, elit pellentesque aliquet laoreet, justo erat pulvinar" +
            " nisi, id elementum sapien dolor et diam. Donec ac nunc sodales elit placerat" +
            " eleifend. Sed ornare luctus ornare. Vestibulum vehicula, massa at pharetra" +
            " fringilla, risus justo faucibus erat, nec porttitor nibh tellus sed est. Ut justo" +
            " diam, lobortis eu tristique ac, p. In ut magna vel mauris malesuada dictum. Nulla" +
            " ullamcorper metus quis diam cursus facilisis. Sed mollis quam id justo rutrum" +
            " sagittis. Donec laoreet rutrum est, nec convallis mauris condimentum sit amet." +
            " Phasellus gravida, justo et congue auctor, nisi ipsum viverra erat, eget hendrerit" +
            " felis turpis nec lorem. Nulla ultrices, elit pellentesque aliquet laoreet, justo" +
            " erat pulvinar nisi, id elementum sapien dolor et diam. Donec ac nunc sodales elit" +
            " placerat eleifend. Sed ornare luctus ornare. Vestibulum vehicula, massa at" +
            " pharetra fringilla, risus justo faucibus erat, nec porttitor nibh tellus sed est." +
            " Ut justo diam, lobortis eu tristique ac, p.In ut magna vel mauris malesuada" +
            " dictum. Nulla ullamcorper metus quis diam cursus facilisis. Sed mollis quam id" +
            " justo rutrum sagittis. Donec laoreet rutrum est, nec convallis mauris condimentum" +
            " sit amet. Phasellus gravida, justo et congue auctor, nisi ipsum viverra erat," +
            " eget hendrerit felis turpis nec lorem. Nulla ultrices, elit pellentesque aliquet" +
            " laoreet, justo erat pulvinar nisi, id elementum sapien dolor et diam. Donec ac" +
            " nunc sodales elit placerat eleifend. Sed ornare luctus ornare. Vestibulum vehicula," +
            " massa at pharetra fringilla, risus justo faucibus erat, nec porttitor nibh tellus" +
            " sed est. Ut justo diam, lobortis eu tris. In ut magna vel mauris malesuada dictum." +
            " Nulla ullamcorper metus quis diam cursus facilisis. Sed mollis quam id justo rutrum" +
            " sagittis. Donec laoreet rutrum est, nec convallis mauris condimentum sit amet." +
            " Phasellus gravida, justo et congue auctor, nisi ipsum viverra erat, eget" +
            " hendrerit felis turpis nec lorem.",
            false,
            31,
        )
    }

    /** The high-level vectors of the common test, decoded back by ZXing's `Decoder.highLevelDecode`. */
    @Test
    fun testHighLevelEncodeRoundTrips() {
        val inputs = AztecEncoderTestVectors.exactBits.map { it.input } +
            AztecEncoderTestVectors.bitCounts.map { it.input }
        for (s in inputs) {
            val bits = AztecHighLevelEncoder(latin1Bytes(s)).encode()
            assertEquals(s, Decoder.highLevelDecode(toBooleanArray(bits)), "round trip of ${s.length} chars")
        }
    }

    // Helper routines

    private fun testEncodeDecode(data: String, compact: Boolean, layers: Int) {
        val aztec = encodeAztecCode(latin1Bytes(data), null, AztecOptions(25))
        assertEquals(compact, aztec.isCompact, "Unexpected symbol format (compact)")
        assertEquals(layers, aztec.layers, "Unexpected nr. of layers")
        val matrix = ZxingOracle.toBitMatrix(aztec.matrix)
        var r = AztecDetectorResult(matrix, NO_POINTS, aztec.isCompact, aztec.codeWords, aztec.layers, 0)
        var res = Decoder().decode(r)
        assertEquals(data, res.text)
        // Check error correction by introducing a few minor errors
        val random = pseudoRandom()
        matrix.flip(random.nextInt(matrix.width), random.nextInt(2))
        matrix.flip(random.nextInt(matrix.width), matrix.height - 2 + random.nextInt(2))
        matrix.flip(random.nextInt(2), random.nextInt(matrix.height))
        matrix.flip(matrix.width - 2 + random.nextInt(2), random.nextInt(matrix.height))
        r = AztecDetectorResult(matrix, NO_POINTS, aztec.isCompact, aztec.codeWords, aztec.layers, 0)
        res = Decoder().decode(r)
        assertEquals(data, res.text)
    }

    private fun testWriter(data: String, charset: Charset?, eccPercent: Int, compact: Boolean, layers: Int) {
        // Perform an encode-decode round-trip because it can be lossy.
        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java)
        if (charset != null) {
            hints[EncodeHintType.CHARACTER_SET] = charset.name()
        }
        hints[EncodeHintType.ERROR_CORRECTION] = eccPercent
        val writer = AztecWriter()
        val matrix = writer.encode(data, BarcodeFormat.AZTEC, 0, 0, hints)
        val eci = charset?.let { CharacterSetECI.getCharacterSetECI(it).value }
        val aztec = encodeAztecCode(data.toByteArray(charset ?: ISO_8859_1), eci, AztecOptions(eccPercent))
        assertEquals(compact, aztec.isCompact, "Unexpected symbol format (compact)")
        assertEquals(layers, aztec.layers, "Unexpected nr. of layers")
        val matrix2 = ZxingOracle.toBitMatrix(aztec.matrix)
        assertEquals(matrix, matrix2)
        var r = AztecDetectorResult(matrix, NO_POINTS, aztec.isCompact, aztec.codeWords, aztec.layers, 0)
        var res = Decoder().decode(r)
        assertEquals(data, res.text)
        // Check error correction by introducing up to eccPercent/2 errors
        val ecWords = aztec.codeWords * eccPercent / 100 / 2
        val random = pseudoRandom()
        for (i in 0 until ecWords) {
            // don't touch the core
            val x = if (random.nextBoolean()) {
                random.nextInt(aztec.layers * 2)
            } else {
                matrix.width - 1 - random.nextInt(aztec.layers * 2)
            }
            val y = if (random.nextBoolean()) {
                random.nextInt(aztec.layers * 2)
            } else {
                matrix.height - 1 - random.nextInt(aztec.layers * 2)
            }
            matrix.flip(x, y)
        }
        r = AztecDetectorResult(matrix, NO_POINTS, aztec.isCompact, aztec.codeWords, aztec.layers, 0)
        res = Decoder().decode(r)
        assertEquals(data, res.text)
    }

    /** ZXing's `new Random(0xDEADBEEF)`: the int literal sign-extended to a long seed. */
    private fun pseudoRandom(): Random = Random(0xDEADBEEF.toInt().toLong())

    private fun toBooleanArray(bitArray: BitArray): BooleanArray = BooleanArray(bitArray.size) { bitArray[it] }

    private companion object {
        val ISO_8859_1: Charset = StandardCharsets.ISO_8859_1
        val UTF_8: Charset = StandardCharsets.UTF_8
        val SHIFT_JIS: Charset = Charset.forName("Shift_JIS")
        val ISO_8859_15: Charset = Charset.forName("ISO-8859-15")
        val WINDOWS_1252: Charset = Charset.forName("Windows-1252")
        val NO_POINTS: Array<ResultPoint> = emptyArray()
    }
}
