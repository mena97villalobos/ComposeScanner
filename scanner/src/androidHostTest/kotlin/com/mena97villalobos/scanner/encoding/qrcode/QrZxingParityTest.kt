package com.mena97villalobos.scanner.encoding.qrcode

import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.common.BitArray as ZxingBitArray
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.decoder.Version
import com.google.zxing.qrcode.encoder.Encoder
import com.google.zxing.qrcode.encoder.QRCode
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.QrCodeOptions
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.common.BitArray
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.assertFailure
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import java.util.EnumMap
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Bit-exact parity with ZXing 3.5.4's `qrcode.encoder.Encoder.encode` (spec F.3 "Parity"), plus
 * the ported tables checked against ZXing's own.
 *
 * ASCII input goes to ZXing with no hints; non-ASCII input with `CHARACTER_SET=UTF-8`, which makes
 * ZXing write ECI 26 exactly as our UTF-8 default does. Every comparison asserts the same version,
 * the same mask and identical modules (which also catches a transposed or mirrored symbol that a
 * reader would tolerate), or that both sides reject the input.
 */
class QrZxingParityTest {

    private fun zxingLevel(level: QrErrorCorrection): ErrorCorrectionLevel = ErrorCorrectionLevel.valueOf(level.name)

    /** ZXing's symbol for [content], or `null` if ZXing rejects it. */
    private fun zxingEncode(content: String, level: QrErrorCorrection, extraHints: Map<EncodeHintType, Any> = emptyMap()): QRCode? {
        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java)
        if (content.any { it.code > 0x7F }) hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        hints.putAll(extraHints)
        return try {
            Encoder.encode(content, zxingLevel(level), hints)
        } catch (_: WriterException) {
            null
        }
    }

    /** Asserts that [ours] is [theirs] module for module, or that both failed with ContentTooLong. */
    private fun assertSameSymbol(theirs: QRCode?, ours: BarcodeEncodingResult, label: String) {
        if (theirs == null) {
            ours.assertFailure<BarcodeEncodingError.ContentTooLong>("$label: ZXing rejected it")
            return
        }
        val matrix = ours.assertSuccess("$label: ZXing encoded it as version ${theirs.version}")
        assertEquals(theirs.version.versionNumber, matrix.qrVersion, "$label version")
        assertEquals(theirs.maskPattern, matrix.qrMaskPattern, "$label mask")
        ZxingOracle.assertSameModules(ZxingOracle.toBitMatrix(theirs.matrix), matrix, label)
    }

    private fun options(level: QrErrorCorrection, minVersion: Int = 1, maxVersion: Int = 40) =
        BarcodeOptions(qrCode = QrCodeOptions(level, minVersion, maxVersion))

    /** The version-40 capacity of [alphabet] at [level] (ISO/IEC 18004 Table 7), in characters or bytes. */
    private fun capacity(alphabet: String, level: QrErrorCorrection): Int {
        val index = level.ordinal
        return when (alphabet) {
            "digits" -> intArrayOf(7089, 5596, 3993, 3057)[index]
            "alphanumeric" -> intArrayOf(4296, 3391, 2420, 1852)[index]
            // Printable ASCII is byte mode; Unicode code points average about 2.5 UTF-8 bytes.
            "ascii" -> intArrayOf(2953, 2331, 1663, 1273)[index]
            else -> intArrayOf(2953, 2331, 1663, 1273)[index] / 3
        }
    }

    /**
     * A length that covers every version: mostly small symbols, a third medium, and one in ten
     * up to 5 % past the version-40 capacity (so some inputs must fail on both sides).
     */
    private fun length(inputs: SeededInputs, max: Int): Int = when (inputs.int(0..9)) {
        in 0..5 -> inputs.int(1..maxOf(1, max / 40))
        in 6..8 -> inputs.int(1..maxOf(1, max / 4))
        else -> inputs.int(1..max + max / 20)
    }

    private fun generate(alphabet: String, inputs: SeededInputs, length: Int): String = when (alphabet) {
        "digits" -> inputs.digits(length)
        "alphanumeric" -> inputs.qrAlphanumeric(length)
        "ascii" -> inputs.printableAscii(length)
        else -> inputs.unicode(length)
    }

    @Test
    fun parityOn300InputsPerLevelAndAlphabet() {
        val alphabets = listOf("digits", "alphanumeric", "ascii", "unicode")
        var compared = 0
        var failedOnBothSides = 0
        val versions = sortedSetOf<Int>()
        for ((alphabetIndex, alphabet) in alphabets.withIndex()) {
            for (level in QrErrorCorrection.entries) {
                withSeed(0x0051_0000L + alphabetIndex * 16 + level.ordinal) { inputs ->
                    repeat(300) { i ->
                        val content = generate(alphabet, inputs, length(inputs, capacity(alphabet, level)))
                        val theirs = zxingEncode(content, level)
                        val label = "$alphabet/$level #$i (${content.length} chars)"
                        assertSameSymbol(theirs, encodeBarcode(content, BarcodeFormat.QR_CODE, options(level)), label)
                        compared++
                        if (theirs == null) failedOnBothSides++ else versions += theirs.version.versionNumber
                    }
                }
            }
        }
        assertEquals(4800, compared)
        // The inputs really span the version range and include rejections.
        assertTrue(versions.first() == 1 && versions.last() == 40, "versions covered: $versions")
        assertTrue(versions.size >= 35, "only ${versions.size} distinct versions covered: $versions")
        assertTrue(failedOnBothSides in 10..600, "$failedOnBothSides inputs failed on both sides")
    }

    @Test
    fun parityOnBinaryInput() {
        // ByteArray input carries no ECI; ZXing's default ISO-8859-1 maps each char to the same byte.
        withSeed(0x0051_B17EL) { inputs ->
            repeat(100) { i ->
                val level = inputs.pick(QrErrorCorrection.entries)
                val bytes = inputs.bytes(length(inputs, capacity("ascii", level)))
                val content = String(bytes, Charsets.ISO_8859_1)
                val theirs = try {
                    Encoder.encode(content, zxingLevel(level))
                } catch (_: WriterException) {
                    null
                }
                assertSameSymbol(theirs, encodeBarcode(bytes, BarcodeFormat.QR_CODE, options(level)), "bytes/$level #$i (${bytes.size})")
            }
        }
    }

    @Test
    fun fixedVersionMatchesZxingQrVersionHint() {
        // minVersion = maxVersion = v is ZXing's QR_VERSION hint; a lower bound alone is the larger
        // of that bound and ZXing's automatic choice.
        withSeed(0x0051_7E45L) { inputs ->
            repeat(120) { i ->
                val level = inputs.pick(QrErrorCorrection.entries)
                val alphabet = inputs.pick(listOf("digits", "alphanumeric", "ascii", "unicode"))
                val content = generate(alphabet, inputs, inputs.int(1..maxOf(1, capacity(alphabet, level) / 6)))
                val v = inputs.int(1..40)
                val label = "$alphabet/$level #$i v$v"
                assertSameSymbol(
                    zxingEncode(content, level, mapOf(EncodeHintType.QR_VERSION to v)),
                    encodeBarcode(content, BarcodeFormat.QR_CODE, options(level, v, v)),
                    "$label fixed",
                )
                val automatic = zxingEncode(content, level) ?: return@repeat
                val expected = maxOf(v, automatic.version.versionNumber)
                assertSameSymbol(
                    zxingEncode(content, level, mapOf(EncodeHintType.QR_VERSION to expected)),
                    encodeBarcode(content, BarcodeFormat.QR_CODE, options(level, minVersion = v)),
                    "$label lower bound",
                )
            }
        }
    }

    @Test
    fun maskOverrideMatchesZxingMaskHint() {
        withSeed(0x0051_3A5CL) { inputs ->
            repeat(30) { i ->
                val level = inputs.pick(QrErrorCorrection.entries)
                val content = inputs.printableAscii(inputs.int(1..300))
                val input = SymbolInput(content.encodeToByteArray(), null)
                for (mask in 0 until 8) {
                    val theirs = zxingEncode(content, level, mapOf(EncodeHintType.QR_MASK_PATTERN to mask))
                    val ours = BarcodeEncodingResult.Success(encodeQrCode(input, QrCodeOptions(level), maskOverride = mask))
                    assertSameSymbol(theirs, ours, "#$i $level mask $mask")
                }
            }
        }
    }

    @Test
    fun versionTableMatchesZxing() {
        for (v in 1..40) {
            val ours = QrVersion.forNumber(v)
            val theirs = Version.getVersionForNumber(v)
            assertEquals(theirs.totalCodewords, ours.totalCodewords, "total codewords of $v")
            assertEquals(theirs.dimensionForVersion, ours.dimensionForVersion, "dimension of $v")
            assertEquals(theirs.alignmentPatternCenters.toList(), ours.alignmentPatternCenters, "alignment centres of $v")
            for (level in QrErrorCorrection.entries) {
                val ourBlocks = ours.getECBlocksForLevel(level)
                val theirBlocks = theirs.getECBlocksForLevel(zxingLevel(level))
                assertEquals(theirBlocks.ecCodewordsPerBlock, ourBlocks.ecCodewordsPerBlock, "EC per block of $v-$level")
                assertEquals(theirBlocks.numBlocks, ourBlocks.numBlocks, "blocks of $v-$level")
                assertEquals(theirBlocks.totalECCodewords, ourBlocks.totalECCodewords, "EC codewords of $v-$level")
                assertEquals(
                    theirBlocks.ecBlocks.map { it.count to it.dataCodewords },
                    ourBlocks.ecBlocks.map { it.count to it.dataCodewords },
                    "block groups of $v-$level",
                )
            }
        }
    }

    @Test
    fun alignmentCentresMatchZxingMatrixUtilTable() {
        // The builder reads the centres from QrVersion instead of MatrixUtil's duplicate table.
        val field = Class.forName("com.google.zxing.qrcode.encoder.MatrixUtil")
            .getDeclaredField("POSITION_ADJUSTMENT_PATTERN_COORDINATE_TABLE")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val table = field.get(null) as Array<IntArray>
        for (v in 1..40) {
            assertEquals(table[v - 1].filter { it >= 0 }, QrVersion.forNumber(v).alignmentPatternCenters, "version $v")
        }
    }

    @Test
    fun functionModulesMatchZxingFunctionPattern() {
        val buildFunctionPattern = Version::class.java.getDeclaredMethod("buildFunctionPattern")
        buildFunctionPattern.isAccessible = true
        for (v in 1..40) {
            val theirs = buildFunctionPattern.invoke(Version.getVersionForNumber(v)) as BitMatrix
            val ours = qrFunctionModules(v)
            val size = 4 * v + 17
            // ZXing's decoder pattern also reserves the dark module's cell with the format area.
            for (y in 0 until size) {
                for (x in 0 until size) {
                    assertEquals(theirs.get(x, y), ours[y * size + x], "version $v module ($x, $y)")
                }
            }
        }
    }

    @Test
    fun formatAndVersionInformationMatchZxing() {
        val matrixUtil = Class.forName("com.google.zxing.qrcode.encoder.MatrixUtil")
        val makeTypeInfoBits = matrixUtil.getDeclaredMethod(
            "makeTypeInfoBits",
            ErrorCorrectionLevel::class.java,
            Int::class.javaPrimitiveType,
            ZxingBitArray::class.java,
        )
        makeTypeInfoBits.isAccessible = true
        for (level in QrErrorCorrection.entries) {
            for (mask in 0 until 8) {
                val theirs = ZxingBitArray()
                makeTypeInfoBits.invoke(null, zxingLevel(level), mask, theirs)
                val ours = BitArray()
                QrMatrixBuilder.makeTypeInfoBits(level, mask, ours)
                assertEquals(theirs.toString(), ours.toString(), "format information $level mask $mask")
            }
        }
        // ZXing's decoder table of the 18-bit version information words for versions 7..40.
        val decodeInfo = Version::class.java.getDeclaredField("VERSION_DECODE_INFO")
        decodeInfo.isAccessible = true
        val words = decodeInfo.get(null) as IntArray
        for (v in 7..40) {
            val bits = BitArray()
            QrMatrixBuilder.makeVersionInfoBits(QrVersion.forNumber(v), bits)
            var word = 0
            for (i in 0 until bits.size) word = (word shl 1) or (if (bits[i]) 1 else 0)
            assertEquals(words[v - 7], word, "version information of $v")
        }
    }

    @Test
    fun zxingTwoPassVersionChoiceEqualsTheScan() {
        // Exhaustively around every count-width boundary (versions 9/10 and 26/27) at every level:
        // the smallest-fitting scan and ZXing's provisional-then-final choice agree.
        for (level in QrErrorCorrection.entries) {
            for (boundary in listOf(9, 26)) {
                val version = QrVersion.forNumber(boundary)
                val dataBytes = version.totalCodewords - version.getECBlocksForLevel(level).totalECCodewords
                for ((alphabet, perByte) in listOf("digits" to 2.4, "alphanumeric" to 1.45, "ascii" to 1.0)) {
                    val around = (dataBytes * perByte).toInt()
                    for (length in around - 8..around + 8) {
                        val content = when (alphabet) {
                            "digits" -> "7".repeat(length)
                            "alphanumeric" -> "Q".repeat(length)
                            else -> "q".repeat(length)
                        }
                        assertSameSymbol(
                            zxingEncode(content, level),
                            encodeBarcode(content, BarcodeFormat.QR_CODE, options(level)),
                            "$alphabet x$length at $level near version $boundary",
                        )
                    }
                }
            }
        }
    }

    @Test
    fun zxingEncoderGoldensThroughThePublicApi() {
        // ZXing's own EncoderTestCase.testEncode symbol, reached through encodeBarcode.
        val theirs = Encoder.encode("ABCDEF", ErrorCorrectionLevel.H)
        val ours: BarcodeMatrix = encodeBarcode("ABCDEF", BarcodeFormat.QR_CODE, options(QrErrorCorrection.H)).assertSuccess()
        ZxingOracle.assertSameModules(ZxingOracle.toBitMatrix(theirs.matrix), ours, "ABCDEF-H")
        assertContentEquals(
            ByteArray(21 * 21) { theirs.matrix.get(it % 21, it / 21) },
            ByteArray(21 * 21) { if (ours[it % 21, it / 21]) 1 else 0 },
        )
    }
}
