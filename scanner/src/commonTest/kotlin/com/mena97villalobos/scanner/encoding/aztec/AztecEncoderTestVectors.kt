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
 * core/src/test/java/com/google/zxing/aztec/encoder/EncoderTest.java at tag zxing-3.5.4 (f651b0a0)
 * (unchanged on master 0cf4f20da5 for these cases). Changes: the high-level vectors of
 * testHighLevelEncode, testHighLevelEncodeBinary and testHighLevelEncodePairs and the goldens of
 * testEncode1/2 are data here, shared by the common test and the host round-trip test.
 */
package com.mena97villalobos.scanner.encoding.aztec

/** The vectors of ZXing's Aztec `EncoderTest`, as data. Strings are ISO-8859-1 (one byte per char). */
internal object AztecEncoderTestVectors {

    /** One `testHighLevelEncodeString(s, expectedBits)` call. */
    class ExactBits(val input: String, val expectedBits: String)

    /** One `testHighLevelEncodeString(s, expectedReceivedBits)` call. */
    class BitCount(val input: String, val expectedBitCount: Int)

    /** `testHighLevelEncode`, `testHighLevelEncodeBinary` and `testHighLevelEncodePairs`, exact bits. */
    val exactBits: List<ExactBits> = listOf(
        // testHighLevelEncode
        ExactBits(
            "A. b.",
            // 'A'  P/S   '. ' L/L    b    D/L    '.'
            "...X. ..... ...XX XXX.. ...XX XXXX. XX.X",
        ),
        ExactBits(
            "Lorem ipsum.",
            // 'L'  L/L   'o'   'r'   'e'   'm'   ' '   'i'   'p'   's'   'u'   'm'   D/L   '.'
            ".XX.X XXX.. X.... X..XX ..XX. .XXX. ....X .X.X. X...X X.X.. X.XX. .XXX. XXXX. XX.X",
        ),
        ExactBits(
            "Lo. Test 123.",
            // 'L'  L/L   'o'   P/S   '. '  U/S   'T'   'e'   's'   't'    D/L   ' '  '1'  '2'  '3'  '.'
            ".XX.X XXX.. X.... ..... ...XX XXX.. X.X.X ..XX. X.X.. X.X.X  XXXX. ...X ..XX .X.. .X.X XX.X",
        ),
        ExactBits(
            "Lo...x",
            // 'L'  L/L   'o'   D/L   '.'  '.'  '.'  U/L  L/L   'x'
            ".XX.X XXX.. X.... XXXX. XX.X XX.X XX.X XXX. XXX.. XX..X",
        ),
        ExactBits(
            ". x://abc/.",
            // P/S   '. '  L/L   'x'   P/S   ':'   P/S   '/'   P/S   '/'   'a'   'b'   'c'   P/S   '/'   D/L   '.'
            "..... ...XX XXX.. XX..X ..... X.X.X ..... X.X.. ..... X.X.. ...X. ...XX ..X.. ..... X.X.. XXXX. XX.X",
        ),
        // Uses Binary/Shift rather than Lower/Shift to save two bits.
        ExactBits(
            "ABCdEFG",
            // 'A'   'B'   'C'   B/S    =1    'd'     'E'   'F'   'G'
            "...X. ...XX ..X.. XXXXX ....X .XX..X.. ..XX. ..XXX .X...",
        ),
        // testHighLevelEncodeBinary: binary short form single byte
        ExactBits(
            "N\u0000N",
            // 'N'  B/S    =1   '\0'      N
            ".XXXX XXXXX ....X ........ .XXXX", // Encode "N" in UPPER
        ),
        ExactBits(
            "N\u0000n",
            // 'N'  B/S    =2   '\0'       'n'
            ".XXXX XXXXX ...X. ........ .XX.XXX.", // Encode "n" in BINARY
        ),
        // binary short form consecutive bytes
        ExactBits(
            "N\u0000\u0080 A",
            // 'N'  B/S    =2    '\0'    \u0080   ' '  'A'
            ".XXXX XXXXX ...X. ........ X....... ....X ...X.",
        ),
        // binary skipping over single character
        ExactBits(
            "\u0000a\u00FF\u0080 A",
            // B/S  =4    '\0'      'a'     '\3ff'   '\200'   ' '   'A'
            "XXXXX ..X.. ........ .XX....X XXXXXXXX X....... ....X ...X.",
        ),
        // getting into binary mode from digit mode
        ExactBits(
            "1234\u0000",
            // D/L   '1'  '2'  '3'  '4'  U/L  B/S    =1    \0
            "XXXX. ..XX .X.. .X.X .XX. XXX. XXXXX ....X ........",
        ),
        // testHighLevelEncodePairs: typical usage
        ExactBits(
            "ABC. DEF\r\n",
            //  A     B    C    P/S   .<sp>   D    E     F    P/S   \r\n
            "...X. ...XX ..X.. ..... ...XX ..X.X ..XX. ..XXX ..... ...X.",
        ),
        // We should latch to PUNCT mode, rather than shift.  Also check all pairs
        ExactBits(
            "A. : , \r\n",
            // 'A'    M/L   P/L   ". "  ": "   ", " "\r\n"
            "...X. XXX.X XXXX. ...XX ..X.X  ..X.. ...X.",
        ),
        // Latch to DIGIT rather than shift to PUNCT
        ExactBits(
            "A. 1234",
            // 'A'  D/L   '.'  ' '  '1' '2'   '3'  '4'
            "...X. XXXX. XX.X ...X ..XX .X.. .X.X .X X.",
        ),
        // Don't bother leaving Binary Shift.
        ExactBits(
            "A\u0080. \u0080",
            // 'A'  B/S    =2    \200      "."     " "     \200
            "...X. XXXXX ..X.. X....... ..X.XXX. ..X..... X.......",
        ),
    )

    /** `testHighLevelEncode` (boarding pass) and `testHighLevelEncodeBinary`, bit counts only. */
    val bitCounts: List<BitCount> = buildList {
        // Found on an airline boarding pass.  Several stretches of Binary shift are
        // necessary to keep the bitcount so low.
        add(
            BitCount(
                "09  UAG    ^160MEUCIQC0sYS/HpKxnBELR1uB85R20OoqqwFGa0q2uEi" +
                    "Ygh6utAIgLl1aBVM4EOTQtMQQYH9M2Z3Dp4qnA/fwWuQ+M8L3V8U=",
                823,
            ),
        )

        // Create a string in which every character requires binary
        val sb = StringBuilder()
        for (i in 0..3000) {
            sb.append((128 + (i % 30)).toChar())
        }
        // Test the output generated by Binary/Switch, particularly near the
        // places where the encoding changes: 31, 62, and 2047+31=2078
        for (i in intArrayOf(1, 2, 3, 10, 29, 30, 31, 32, 33, 60, 61, 62, 63, 64, 2076, 2077, 2078, 2079, 2080, 2100)) {
            // This is the expected length of a binary string of length "i"
            val expectedLength = (8 * i) +
                if (i <= 31) 10 else if (i <= 62) 20 else if (i <= 2078) 21 else 31
            // Verify that we are correct about the length.
            add(BitCount(sb.substring(0, i), expectedLength))
            if (i != 1 && i != 32 && i != 2079) {
                // The addition of an 'a' at the beginning or end gets merged into the binary code
                // in those cases where adding another binary character only adds 8 or 9 bits to the result.
                // So we exclude the border cases i=1,32,2079
                // A lower case letter at the beginning will be merged into binary mode
                add(BitCount("a" + sb.substring(0, i - 1), expectedLength))
                // A lower case letter at the end will also be merged into binary mode
                add(BitCount(sb.substring(0, i - 1) + "a", expectedLength))
            }
            // A lower case letter at both ends will enough to latch us into LOWER.
            add(BitCount("a" + sb.substring(0, i) + "b", expectedLength + 15))
        }

        // expect B/S(1) A B/S(30)
        add(BitCount(sections(32, 1), 5 + 20 + 31 * 8))
        // expect B/S(31)
        add(BitCount(sections(31, 1), 10 + 31 * 8))
        // expect B/S(31) B/S(3)
        add(BitCount(sections(34, 1), 20 + 34 * 8))
        // expect B/S(64)
        add(BitCount(sections(64, 30), 21 + 64 * 8))
    }

    /** [length] times `§` (which forces binary encoding) with an `A` at [aIndex]. */
    private fun sections(length: Int, aIndex: Int): String =
        CharArray(length) { if (it == aIndex) 'A' else '\u00A7' }.concatToString()

    /** `testEncode1`: compact, 3 layers. */
    const val ENCODE_1_INPUT: String = "This is an example Aztec symbol for Wikipedia."

    /** ZXing's `BitMatrix.toString()` of [ENCODE_1_INPUT]. */
    const val ENCODE_1_EXPECTED: String =
        "X     X X       X     X X     X     X         \n" +
        "X         X     X X     X   X X   X X       X \n" +
        "X X   X X X X X   X X X                 X     \n" +
        "X X                 X X   X       X X X X X X \n" +
        "    X X X   X   X     X X X X         X X     \n" +
        "  X X X   X X X X   X     X   X     X X   X   \n" +
        "        X X X X X     X X X X   X   X     X   \n" +
        "X       X   X X X X X X X X X X X     X   X X \n" +
        "X   X     X X X               X X X X   X X   \n" +
        "X     X X   X X   X X X X X   X X   X   X X X \n" +
        "X   X         X   X       X   X X X X       X \n" +
        "X       X     X   X   X   X   X   X X   X     \n" +
        "      X   X X X   X       X   X     X X X     \n" +
        "    X X X X X X   X X X X X   X X X X X X   X \n" +
        "  X X   X   X X               X X X   X X X X \n" +
        "  X   X       X X X X X X X X X X X X   X X   \n" +
        "  X X   X       X X X   X X X       X X       \n" +
        "  X               X   X X     X     X X X     \n" +
        "  X   X X X   X X   X   X X X X   X   X X X X \n" +
        "    X   X   X X X   X   X   X X X X     X     \n" +
        "        X               X                 X   \n" +
        "        X X     X   X X   X   X   X       X X \n" +
        "  X   X   X X       X   X         X X X     X \n"

    /** `testEncode2`: full range, 6 layers. */
    const val ENCODE_2_INPUT: String = "Aztec Code is a public domain 2D matrix barcode symbology" +
        " of nominally square symbols built on a square grid with a " +
        "distinctive square bullseye pattern at their center."

    /** ZXing's `BitMatrix.toString()` of [ENCODE_2_INPUT]. */
    const val ENCODE_2_EXPECTED: String =
        "        X X     X X     X     X     X   X X X         X   X         X   X X       \n" +
        "  X       X X     X   X X   X X       X             X     X   X X   X           X \n" +
        "  X   X X X     X   X   X X     X X X   X   X X               X X       X X     X \n" +
        "X X X             X   X         X         X     X     X   X     X X       X   X   \n" +
        "X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X \n" +
        "    X X   X   X   X X X               X       X       X X     X X   X X       X   \n" +
        "X X     X       X       X X X X   X   X X       X   X X   X       X X   X X   X   \n" +
        "  X       X   X     X X   X   X X   X X   X X X X X X   X X           X   X   X X \n" +
        "X X   X X   X   X X X X   X X X X X X X X   X   X       X X   X X X X   X X X     \n" +
        "  X       X   X     X       X X     X X   X   X   X     X X   X X X   X     X X X \n" +
        "  X   X X X   X X       X X X         X X           X   X   X   X X X   X X     X \n" +
        "    X     X   X X     X X X X     X   X     X X X X   X X   X X   X X X     X   X \n" +
        "X X X   X             X         X X X X X   X   X X   X   X   X X   X   X   X   X \n" +
        "          X       X X X   X X     X   X           X   X X X X   X X               \n" +
        "  X     X X   X   X       X X X X X X X X X X X X X X X   X   X X   X   X X X     \n" +
        "    X X                 X   X                       X X   X       X         X X X \n" +
        "        X   X X   X X X X X X   X X X X X X X X X   X     X X           X X X X   \n" +
        "          X X X   X     X   X   X               X   X X     X X X   X X           \n" +
        "X X     X     X   X   X   X X   X   X X X X X   X   X X X X X X X       X   X X X \n" +
        "X X X X       X       X   X X   X   X       X   X   X     X X X     X X       X X \n" +
        "X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X \n" +
        "    X     X       X         X   X   X       X   X   X     X   X X                 \n" +
        "        X X     X X X X X   X   X   X X X X X   X   X X X     X X X X   X         \n" +
        "X     X   X   X         X   X   X               X   X X   X X   X X X     X   X   \n" +
        "  X   X X X   X   X X   X X X   X X X X X X X X X   X X         X X     X X X X   \n" +
        "    X X   X   X   X X X     X                       X X X   X X   X   X     X     \n" +
        "    X X X X   X         X   X X X X X X X X X X X X X X   X       X X   X X   X X \n" +
        "            X   X   X X       X X X X X     X X X       X       X X X         X   \n" +
        "X       X         X   X X X X   X     X X     X X     X X           X   X       X \n" +
        "X     X       X X X X X     X   X X X X   X X X     X       X X X X   X   X X   X \n" +
        "  X X X X X               X     X X X   X       X X   X X   X X X X     X X       \n" +
        "X             X         X   X X   X X     X     X     X   X   X X X X             \n" +
        "    X   X X       X     X       X   X X X X X X   X X   X X X X X X X X X   X   X \n" +
        "    X         X X   X       X     X   X   X       X     X X X     X       X X X X \n" +
        "X     X X     X X X X X X             X X X   X               X   X     X     X X \n" +
        "X   X X     X               X X X X X     X X     X X X X X X X X     X   X   X X \n" +
        "X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X   X \n" +
        "X           X     X X X X     X     X         X         X   X       X X   X X X   \n" +
        "X   X   X X   X X X   X         X X     X X X X     X X   X   X     X   X       X \n" +
        "      X     X     X     X X     X   X X   X X   X         X X       X       X   X \n" +
        "X       X           X   X   X     X X   X               X     X     X X X         \n"
}

/** [s] as ISO-8859-1 bytes; every char must be at most U+00FF (ZXing's `getBytes(ISO_8859_1)`). */
internal fun latin1Bytes(s: String): ByteArray = ByteArray(s.length) { i ->
    val c = s[i].code
    require(c <= 0xFF) { "not ISO-8859-1 at $i" }
    c.toByte()
}
