package com.mena97villalobos.scanner.encoding.linear

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Code128CodeSet
import com.mena97villalobos.scanner.Code128Options
import com.mena97villalobos.scanner.Code39Options
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.VisionOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import platform.Vision.VNDetectBarcodesRequestRevision1
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Apple Vision, the independent oracle, reads the linear symbols at the shipping 3:1 ratio (spec
 * F.3): the spec vectors, then 50 seeded inputs per format and mode.
 * Codabar goes through revision 2 only (revision 1 has no Codabar). Without a booted simulator
 * every test is a no-op.
 *
 * What Vision returns (iOS 26.5 simulator, revision 2 on the CPU): Code 128 keeps control
 * characters; `Code39` returns the symbol characters as printed (check character included, Full
 * ASCII pairs unexpanded), `Code39Checksum` strips the check character and `Code39FullASCII`
 * expands the pairs; `Code93` already expands the shift pairs, like `Code93i`; Codabar comes back
 * with its normalised A-D guards, like `encodedContents`.
 *
 * Two Vision quirks the tests work around (reader behaviour, not encoder defects):
 * - `Code39FullASCII` cuts its payload at a NUL character (`%U`): `A<NUL>B` reads as `A`. The
 *   plain `Code39` symbology still returns every symbol character, so NUL is checked through it.
 * - The `I2of5` detector does not insist on a quiet zone before the start pattern, so beside the
 *   whole symbol it sometimes also reports a run of inner digit pairs that happens to begin with a
 *   narrow bar-space-bar-space sequence (for example `679573` inside `958781356795735247`).
 */
class LinearVisionTest {

    @Test
    fun code128Vectors() {
        if (!VisionOracle.availableOrSkip()) return
        val vectors = listOf("Hello128", "ABC", "123456", "ABC123456", "\u0001A", "1234567", "12ab", "a\tb\n", "ab\u0000ab")
        for (contents in vectors) {
            VisionOracle.assertDecodes(encode(contents, BarcodeFormat.CODE_128), contents)
        }
        val forced = listOf("AB123" to Code128CodeSet.A, "A\u007FB" to Code128CodeSet.B, "123456" to Code128CodeSet.C)
        for ((contents, codeSet) in forced) {
            VisionOracle.assertDecodes(encode(contents, BarcodeFormat.CODE_128, code128(codeSet)), contents)
        }
    }

    @Test
    fun code128RoundTrips() {
        if (!VisionOracle.availableOrSkip()) return
        for (codeSet in Code128CodeSet.entries) {
            withSeed(0x0128_0400L + codeSet.ordinal) { inputs ->
                repeat(VISION_COUNT) {
                    val length = inputs.int(1..MAX_LINEAR_CHARACTERS)
                    val contents = when (codeSet) {
                        Code128CodeSet.AUTO -> inputs.ascii(length)
                        Code128CodeSet.A -> charsIn(0..95, length, inputs)
                        Code128CodeSet.B -> charsIn(32..127, length, inputs)
                        Code128CodeSet.C -> inputs.digits(2 * ((length + 1) / 2))
                    }
                    VisionOracle.assertDecodes(encode(contents, BarcodeFormat.CODE_128, code128(codeSet)), contents, BULK)
                }
            }
        }
    }

    @Test
    fun code39Vectors() {
        if (!VisionOracle.availableOrSkip()) return
        val checked = encode("CODE39", BarcodeFormat.CODE_39, code39(checkDigit = true))
        VisionOracle.assertDecodes(checked, "CODE39", VisionOracle.Options(code39CheckDigit = true))
        VisionOracle.assertDecodes(checked, "CODE39W")

        val abc = encode("abc", BarcodeFormat.CODE_39, code39(fullAscii = true))
        VisionOracle.assertDecodes(abc, "abc", VisionOracle.Options(code39FullAscii = true))
        VisionOracle.assertDecodes(abc, "+A+B+C")
        VisionOracle.assertDecodes(
            encode("A\$B", BarcodeFormat.CODE_39, code39(fullAscii = true)),
            "A\$B",
            VisionOracle.Options(code39FullAscii = true),
        )
        VisionOracle.assertDecodes(encode("CODE39", BarcodeFormat.CODE_39), "CODE39")
        VisionOracle.assertDecodes(encode("7", BarcodeFormat.CODE_39), "7")
        // NUL is %U: Code39FullASCII would stop at it, so read the symbol characters instead.
        VisionOracle.assertDecodes(encode("A\u0000B", BarcodeFormat.CODE_39, code39(fullAscii = true)), "A%UB")
    }

    @Test
    fun code39RoundTrips() {
        if (!VisionOracle.availableOrSkip()) return
        for (fullAscii in listOf(false, true)) {
            for (checkDigit in listOf(false, true)) {
                withSeed(0x0039_0400L + (if (fullAscii) 2 else 0) + (if (checkDigit) 1 else 0)) { inputs ->
                    repeat(VISION_COUNT) {
                        val contents = if (fullAscii) {
                            // No NUL: Code39FullASCII cuts its payload there (see the class KDoc).
                            charsIn(1..127, inputs.int(1..MAX_LINEAR_CHARACTERS / 2), inputs)
                        } else {
                            CharArray(inputs.int(1..MAX_LINEAR_CHARACTERS)) { inputs.pick(CODE39_BASE) }.concatToString()
                        }
                        VisionOracle.assertDecodes(
                            encode(contents, BarcodeFormat.CODE_39, code39(fullAscii, checkDigit)),
                            contents,
                            BULK.copy(code39FullAscii = fullAscii, code39CheckDigit = checkDigit),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun code93Vectors() {
        if (!VisionOracle.availableOrSkip()) return
        VisionOracle.assertDecodes(encode("TEST93", BarcodeFormat.CODE_93), "TEST93")
        // spec F.3: lower case is written as shift pairs, which Code93i reads back.
        VisionOracle.assertDecodes(encode("abc", BarcodeFormat.CODE_93), "abc", VisionOracle.Options(code93Extended = true))
        VisionOracle.assertDecodes(
            encode("\u0000\u001F\u007F", BarcodeFormat.CODE_93),
            "\u0000\u001F\u007F",
            VisionOracle.Options(code93Extended = true),
        )
        VisionOracle.assertDecodes(encode("A\$%+/B", BarcodeFormat.CODE_93), "A\$%+/B")
    }

    @Test
    fun code93RoundTrips() {
        if (!VisionOracle.availableOrSkip()) return
        withSeed(0x0093_0400) { inputs ->
            repeat(VISION_COUNT) {
                val contents = inputs.ascii(inputs.int(1..MAX_LINEAR_CHARACTERS / 2))
                val matrix = encode(contents, BarcodeFormat.CODE_93)
                VisionOracle.assertDecodes(matrix, contents, BULK.copy(code93Extended = true))
            }
        }
    }

    @Test
    fun codabarVectors() {
        if (!VisionOracle.availableOrSkip()) return
        val vectors = listOf("A40156B" to "A40156B", "40156" to "A40156A", "t123n" to "A123B", "12" to "A12A")
        for ((contents, expected) in vectors) {
            VisionOracle.assertDecodes(encode(contents, BarcodeFormat.CODABAR), expected)
        }
        VisionOracle.assertDecodes(encode("*1-\$:/.+2E", BarcodeFormat.CODABAR), "C1-\$:/.+2D")
    }

    @Test
    fun codabarRoundTrips() {
        if (!VisionOracle.availableOrSkip()) return
        withSeed(0x0CBA_0400) { inputs ->
            repeat(VISION_COUNT) { i ->
                // At least 2 data characters: Vision, like ZXing, ignores a single one. At most the
                // cap, which counts guards only when the input has them.
                val guarded = i % 2 != 0
                val maxData = if (guarded) MAX_LINEAR_CHARACTERS - 2 else MAX_LINEAR_CHARACTERS
                val data = CharArray(inputs.int(2..maxData)) { inputs.pick(CODABAR_DATA) }.concatToString()
                val contents = if (guarded) "${inputs.pick(GUARDS)}$data${inputs.pick(GUARDS)}" else data
                val matrix = encode(contents, BarcodeFormat.CODABAR)
                VisionOracle.assertDecodes(matrix, matrix.encodedContents.orEmpty(), BULK)
            }
        }
    }

    @Test
    fun itfVectors() {
        if (!VisionOracle.availableOrSkip()) return
        for (contents in listOf("00012345678905", "1234", "9876543210", "0".repeat(80))) {
            assertVisionReadsItf(encode(contents, BarcodeFormat.ITF), contents)
        }
        // Revision 2 ignores a 2-digit ITF symbol; revision 1 reads it.
        val two = encode("12", BarcodeFormat.ITF)
        val revision1 = VisionOracle.attempt(two, VisionOracle.Options(), VNDetectBarcodesRequestRevision1)
        assertEquals(listOf("12"), revision1.payloads)
    }

    @Test
    fun itfRoundTrips() {
        if (!VisionOracle.availableOrSkip()) return
        withSeed(0x0171_0400) { inputs ->
            repeat(VISION_COUNT) {
                val contents = inputs.digits(2 * inputs.int(2..MAX_LINEAR_CHARACTERS / 2))
                assertVisionReadsItf(encode(contents, BarcodeFormat.ITF), contents, BULK)
            }
        }
    }

    /**
     * Vision reads the whole ITF symbol as [expected]. Any other payload must be a run of whole
     * digit pairs inside it (see the class KDoc), never different digits.
     */
    private fun assertVisionReadsItf(
        matrix: BarcodeMatrix,
        expected: String,
        options: VisionOracle.Options = VisionOracle.Options(),
    ) {
        val payloads = VisionOracle.decode(matrix, options)
        assertTrue(expected in payloads, "Vision decoded $matrix as $payloads, expected ${expected.length} digits")
        for (payload in payloads) {
            val isRunOfPairs = payload.length % 2 == 0 &&
                (0..expected.length - payload.length step 2).any { expected.startsWith(payload, it) }
            assertTrue(isRunOfPairs, "Vision read $payload, not a run of digit pairs of $expected")
        }
    }

    private fun encode(
        contents: String,
        format: BarcodeFormat,
        options: BarcodeOptions = BarcodeOptions.Default,
    ): BarcodeMatrix = encodeBarcode(contents, format, options).assertSuccess()

    private fun code128(codeSet: Code128CodeSet) = BarcodeOptions(code128 = Code128Options(codeSet))

    private fun code39(fullAscii: Boolean = false, checkDigit: Boolean = false) =
        BarcodeOptions(code39 = Code39Options(fullAscii, checkDigit))

    private fun charsIn(codes: IntRange, length: Int, inputs: SeededInputs): String =
        CharArray(length) { inputs.int(codes).toChar() }.concatToString()

    private companion object {
        /** Seeded inputs per format and mode through Vision (spec F.3). */
        const val VISION_COUNT = 50

        /**
         * The seeded round trips use the oracle's default 4 px per module. At 2 px, Vision's
         * Code 128 detector sometimes adds a spurious one-character read beside the right payload.
         */
        val BULK = VisionOracle.Options()

        val CODE39_BASE: List<Char> = CODE39_ALPHABET.toList()

        val GUARDS = listOf('A', 'B', 'C', 'D', 'a', 'd', 'T', 'N', '*', 'E', 'e')

        val CODABAR_DATA: List<Char> = CODABAR_ALPHABET.take(16).toList()
    }
}
