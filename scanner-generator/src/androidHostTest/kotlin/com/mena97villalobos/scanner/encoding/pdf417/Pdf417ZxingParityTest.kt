package com.mena97villalobos.scanner.encoding.pdf417

import com.google.zxing.pdf417.PDF417Common
import com.google.zxing.pdf417.encoder.Compaction
import com.google.zxing.pdf417.encoder.PDF417
import com.google.zxing.pdf417.encoder.PDF417HighLevelEncoderTestAdapter
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.Pdf417Options
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.testing.SeededInputs
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.modules
import com.mena97villalobos.scanner.testing.withSeed
import java.lang.reflect.InvocationTargetException
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Bit-exact parity of the PDF417 port with ZXing 3.5.4: tables, error correction, dimension choice,
 * high-level codewords and whole symbols.
 *
 * ZXing's `PDF417` is configured to the port's limits (`setDimensions(30, 1, 90, 3)`, AUTO
 * compaction, the level the port chose) and given the Latin-1 view of the payload with no charset,
 * which is exactly what the port encodes. ZXing's `getScaledMatrix` returns the rows bottom-up (its
 * `PDF417Writer` flips them back), so row y of the port is ZXing's row r − 1 − y; for compact
 * symbols ZXing's rows keep 34 trailing light modules, which the port's matrix does not have.
 */
class Pdf417ZxingParityTest {

    private val zxingPdf417 = PDF417::class.java
    private val zxingErrorCorrection = Class.forName("com.google.zxing.pdf417.encoder.PDF417ErrorCorrection")

    private val determineDimensionsMethod = zxingPdf417.getDeclaredMethod(
        "determineDimensions",
        Int::class.java, Int::class.java, Int::class.java, Int::class.java, Int::class.java, Int::class.java,
    ).apply { isAccessible = true }

    private val zxingRecommendedLevelMethod = zxingErrorCorrection
        .getDeclaredMethod("getRecommendedMinimumErrorCorrectionLevel", Int::class.java)
        .apply { isAccessible = true }

    /** ZXing's ISO recommended level for n data codewords (n ≤ 863, where its table ends). */
    private fun zxingRecommendedLevel(n: Int): Int = zxingRecommendedLevelMethod.invoke(null, n) as Int

    private fun zxingDimensions(dimensions: Pdf417Dimensions, m: Int, k: Int): Pdf417Size? = try {
        val d = determineDimensionsMethod.invoke(
            null, dimensions.minCols, dimensions.maxCols, dimensions.minRows, dimensions.maxRows, m, k,
        ) as IntArray
        Pdf417Size(d[0], d[1])
    } catch (_: InvocationTargetException) {
        null
    }

    @Test
    fun codewordTableEqualsZxing() {
        val field = zxingPdf417.getDeclaredField("CODEWORD_TABLE").apply { isAccessible = true }
        val zxing = field.get(null) as Array<*>
        assertEquals(3, zxing.size)
        for (cluster in 0..2) {
            assertContentEquals(zxing[cluster] as IntArray, PDF417_CODEWORD_TABLE[cluster], "cluster $cluster")
        }
    }

    @Test
    fun codewordTableIntegrityAgainstZxingDecoder() {
        for (cluster in 0..2) {
            for (value in 0 until PDF417_CODEWORD_VALUES) {
                val pattern = PDF417_CODEWORD_TABLE[cluster][value]
                assertEquals(value, PDF417Common.getCodeword(pattern), "cluster $cluster value $value")
                val e = Pdf417CodewordTableTest.elementWidths(pattern, 17)
                assertEquals(3 * cluster, (e[0] - e[2] + e[4] - e[6] + 9) % 9, "cluster $cluster value $value")
            }
        }
    }

    @Test
    fun sha256HelperMatchesMessageDigest() {
        val packed = PDF417_PACKED_CLUSTERS.joinToString("").encodeToByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(packed).joinToString("") { "%02x".format(it) }
        assertEquals(expected, Sha256.hex(packed))
        assertEquals(Pdf417CodewordTableTest.PACKED_TABLE_SHA256, expected)
        withSeed(0x417_0201) { inputs ->
            repeat(200) {
                val bytes = inputs.bytes(inputs.int(0..300))
                val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                assertEquals(digest, Sha256.hex(bytes), "${bytes.size} bytes")
            }
        }
    }

    @Test
    fun derivedGeneratorCoefficientsEqualZxingTable() {
        val field = zxingErrorCorrection.getDeclaredField("EC_COEFFICIENTS").apply { isAccessible = true }
        val zxing = field.get(null) as Array<*>
        assertEquals(PDF417_MAX_EC_LEVEL + 1, zxing.size)
        for (level in 0..PDF417_MAX_EC_LEVEL) {
            assertContentEquals(zxing[level] as IntArray, pdf417GeneratorCoefficients(level), "level $level")
        }
    }

    @Test
    fun errorCorrectionEqualsZxing() {
        val method = zxingErrorCorrection.getDeclaredMethod(
            "generateErrorCorrection", CharSequence::class.java, Int::class.java,
        ).apply { isAccessible = true }
        withSeed(0x417_0202) { inputs ->
            for (level in 0..PDF417_MAX_EC_LEVEL) {
                repeat(30) {
                    val k = errorCorrectionCodewordCount(level)
                    val data = IntArray(inputs.int(1..(PDF417_MAX_CODEWORDS - k))) { inputs.int(0..928) }
                    val zxing = method.invoke(null, String(CharArray(data.size) { data[it].toChar() }), level) as String
                    assertContentEquals(
                        IntArray(zxing.length) { zxing[it].code },
                        generateErrorCorrection(data, level),
                        "level $level, ${data.size} data codewords",
                    )
                }
            }
        }
    }

    @Test
    fun recommendedLevelsEqualZxingUpTo863() {
        for (n in 1..863) assertEquals(zxingRecommendedLevel(n), recommendedMinimumErrorCorrectionLevel(n), "n=$n")
    }

    /**
     * Every (source codewords, EC level) in the automatic space and in each fixed column count:
     * the integer ratio picks ZXing's float choice in every case; the only divergence is where
     * ZXing's choice exceeds 928 codewords (fixed columns only), which the port rejects.
     */
    @Test
    fun dimensionChoiceEqualsZxingExhaustively() {
        var compared = 0
        var over928 = 0
        val limits = listOf(Pdf417Dimensions.forDataColumns(null)) + (1..30).map { Pdf417Dimensions.forDataColumns(it) }
        for (dimensions in limits) {
            for (level in 0..PDF417_MAX_EC_LEVEL) {
                val k = errorCorrectionCodewordCount(level)
                for (m in 1..(PDF417_MAX_CODEWORDS - 1 - k)) {
                    val zxing = zxingDimensions(dimensions, m, k)
                    val ours = determineDimensions(dimensions, m, k)
                    compared++
                    if (zxing != null && zxing.columns * zxing.rows > PDF417_MAX_CODEWORDS) {
                        over928++
                        assertTrue(dimensions.minCols == dimensions.maxCols, "automatic choice over 928: $zxing")
                        assertNull(ours, "$dimensions m=$m k=$k: ZXing $zxing")
                        continue
                    }
                    assertEquals(zxing, ours, "$dimensions m=$m k=$k")
                }
            }
        }
        println("PDF417 dimension parity: $compared cases, $over928 where ZXing exceeds 928 codewords")
        assertEquals(169 * 9, over928)
    }

    @Test
    fun highLevelCodewordsEqualZxing() {
        withSeed(0x417_0203) { inputs ->
            for (generator in GENERATORS) {
                repeat(300) {
                    val bytes = generator.make(inputs)
                    val ours = pdf417EncodeHighLevel(bytes, Pdf417Compaction.AUTO, null)
                    assertContentEquals(zxingHighLevel(bytes), ours, generator.name)
                }
            }
        }
    }

    @Test
    fun forcedCompactionsEqualZxing() {
        withSeed(0x417_0204) { inputs ->
            repeat(300) {
                val text = inputs.printableAscii(inputs.int(1..120))
                val bytes = text.encodeToByteArray()
                assertContentEquals(
                    zxingHighLevel(bytes, Compaction.TEXT),
                    pdf417EncodeHighLevel(bytes, Pdf417Compaction.TEXT, null),
                )
                val random = inputs.bytes(inputs.int(1..120))
                assertContentEquals(
                    zxingHighLevel(random, Compaction.BYTE),
                    pdf417EncodeHighLevel(random, Pdf417Compaction.BYTE, null),
                )
                val digits = inputs.digits(inputs.int(1..200)).encodeToByteArray()
                assertContentEquals(
                    zxingHighLevel(digits, Compaction.NUMERIC),
                    pdf417EncodeHighLevel(digits, Pdf417Compaction.NUMERIC, null),
                )
            }
        }
    }

    /**
     * UTF-8 text with ECI 26 against ZXing given the Unicode string and `CHARACTER_SET=UTF-8`
     * (which also writes `927, 26` first). ZXing cannot encode supplementary characters this way
     * (it checks `canEncode` per UTF-16 unit), so the text stays in the BMP.
     */
    @Test
    fun utf8HighLevelCodewordsEqualZxingWithCharset() {
        withSeed(0x417_0205) { inputs ->
            repeat(300) {
                val text = bmpText(inputs, inputs.int(1..80))
                val zxing = PDF417HighLevelEncoderTestAdapter
                    .encodeHighLevel(text, Compaction.AUTO, Charsets.UTF_8, false)
                assertContentEquals(
                    IntArray(zxing.length) { zxing[it].code },
                    pdf417EncodeHighLevel(text.encodeToByteArray(), Pdf417Compaction.AUTO, 26),
                )
            }
        }
    }

    /**
     * The one known UTF-8 divergence: ZXing's Mixed → Punctuation look-ahead compares an absolute
     * position with a run length (kept verbatim, see encodeText). For UTF-8 input ZXing counts that
     * position in UTF-16 units and the port in bytes, so after a multi-byte character, a 13-digit
     * run and a text run with a Mixed → Punctuation switch the two may choose shift vs latch
     * differently. Both are valid symbols carrying the same text.
     */
    @Test
    fun utf8LookAheadPositionIsCountedInBytes() {
        val text = "é1234567890123a1b1" + ";".repeat(16)
        val zxing = PDF417HighLevelEncoderTestAdapter.encodeHighLevel(text, Compaction.AUTO, Charsets.UTF_8, false)
        val ours = pdf417EncodeHighLevel(text.encodeToByteArray(), Pdf417Compaction.AUTO, 26)
        assertNotEquals(zxing.length, ours.size, "the divergence this test documents is gone")
        val latin1View = String(text.encodeToByteArray(), Charsets.ISO_8859_1)
        val sameAsLatin1 = PDF417HighLevelEncoderTestAdapter.encodeHighLevel(latin1View, Compaction.AUTO, null, false)
        assertContentEquals(intArrayOf(927, 26) + IntArray(sameAsLatin1.length) { sameAsLatin1[it].code }, ours)
    }

    /**
     * UTF-8 text built from runs that reach every compaction after ECI 26: a multi-byte character
     * first, then BMP text, 13–40-digit runs (numeric compaction) and Mixed/Punctuation-heavy text
     * runs (the look-ahead). Each result equals ZXing's `CHARACTER_SET=UTF-8` codewords or differs
     * only by the documented look-ahead unit ([assertUtf8MatchesZxing]).
     */
    @Test
    fun utf8RunsEqualZxingOrDifferOnlyByTheLookAheadUnit() {
        var equal = 0
        var numericRuns = 0
        withSeed(0x417_0208) { inputs ->
            repeat(300) { i ->
                val text = buildString {
                    append(inputs.int(inputs.pick(NON_ASCII_BMP)).toChar())
                    repeat(inputs.int(2..8)) {
                        when (inputs.int(0..3)) {
                            0 -> append(bmpText(inputs, inputs.int(1..6)))
                            1 -> append(inputs.digits(inputs.int(13..40)))
                            2 -> append(mixedAndPunctuation(inputs, inputs.int(5..30)))
                            else -> append(inputs.printableAscii(inputs.int(1..15)))
                        }
                    }
                }
                if (LATCH_TO_NUMERIC in pdf417EncodeHighLevel(text.encodeToByteArray(), Pdf417Compaction.AUTO, 26)) {
                    numericRuns++
                }
                if (assertUtf8MatchesZxing(text, "#$i")) equal++
            }
        }
        println("PDF417 UTF-8 runs: $equal of 300 equal to ZXing, $numericRuns with numeric compaction")
        assertTrue(numericRuns >= 150, "only $numericRuns inputs reached numeric compaction after ECI 26")
        assertTrue(equal >= 250, "only $equal of 300 equal ZXing")
        // The pinned divergence goes through the same checks.
        assertTrue(!assertUtf8MatchesZxing("é1234567890123a1b1" + ";".repeat(16), "pinned"))
    }

    /**
     * Returns whether the port's high-level codewords for UTF-8 [text] with ECI 26 equal ZXing's
     * with `CHARACTER_SET=UTF-8`. When they differ it asserts that the difference is the look-ahead
     * unit alone: the text has a multi-byte character, the port's codewords are exactly ZXing's for
     * the Latin-1 view of the UTF-8 bytes, and the symbol decodes to [text].
     */
    private fun assertUtf8MatchesZxing(text: String, label: String): Boolean {
        val bytes = text.encodeToByteArray()
        val zxing = PDF417HighLevelEncoderTestAdapter.encodeHighLevel(text, Compaction.AUTO, Charsets.UTF_8, false)
        val ours = pdf417EncodeHighLevel(bytes, Pdf417Compaction.AUTO, 26)
        if (IntArray(zxing.length) { zxing[it].code }.contentEquals(ours)) return true
        assertTrue(text.any { it.code > 0x7F }, "$label: ASCII text cannot diverge")
        assertContentEquals(intArrayOf(ECI_CHARSET, 26) + zxingHighLevel(bytes), ours, label)
        val matrix = encodeBarcode(text, BarcodeFormat.PDF_417).assertSuccess(label)
        assertEquals(text, ZxingOracle.decode(matrix).text, label)
        return false
    }

    @Test
    fun symbolsEqualZxingBitForBit() {
        var checked = 0
        withSeed(0x417_0206) { inputs ->
            repeat(1000) { i ->
                val generator = GENERATORS[i % GENERATORS.size]
                val bytes = generator.make(inputs)
                val compact = inputs.random.nextBoolean()
                val level = if (i % 4 == 0) inputs.int(0..8) else null
                val ours = try {
                    buildPdf417Symbol(SymbolInput(bytes, null), level, Pdf417Dimensions.forDataColumns(null), compact)
                } catch (e: EncodeFailure) {
                    // Only an explicit level can make these inputs too long.
                    assertTrue(level != null && level >= 5, "${generator.name}: ${e.error}")
                    return@repeat
                }
                assertSameAsZxing(ours, bytes, Pdf417Dimensions.forDataColumns(null), "${generator.name} #$i")
                // The entry point at the internal row height 1 draws exactly these rows.
                val entry = encodePdf417(SymbolInput(bytes, null), Pdf417Options(level, null, compact, rowHeight = 1))
                assertEquals(ours.width to ours.rows, entry.width to entry.height)
                assertContentEquals(ours.toModules(1), entry.modules(), "${generator.name} #$i via encodePdf417")
                checked++
            }
        }
        assertTrue(checked >= 950, "only $checked symbols compared")
    }

    @Test
    fun nearCapacitySymbolsEqualZxing() {
        val cases = listOf(
            ByteArray(1850) { ('A'.code + it % 26).toByte() },
            ByteArray(1826) { ('A'.code + it % 26).toByte() },
            ByteArray(2710) { ('0'.code + it % 10).toByte() },
            ByteArray(1108) { (0x80 + it % 128).toByte() },
            ByteArray(1102) { (0x80 + it % 128).toByte() },
        )
        for (bytes in cases) {
            for (compact in listOf(false, true)) {
                val auto = Pdf417Dimensions.forDataColumns(null)
                val ours = buildPdf417Symbol(SymbolInput(bytes, null), null, auto, compact)
                assertSameAsZxing(ours, bytes, auto, "${bytes.size} bytes")
            }
        }
    }

    /**
     * Fixed data columns at the automatic level. The level must be ZXing's ISO recommendation (these
     * inputs never approach 928 codewords), never lowered to fit the columns; a rejected input must
     * be one that ZXing, at that level and in those columns, cannot fit either (or fits only above
     * 928 codewords).
     */
    @Test
    fun fixedColumnSymbolsEqualZxing() {
        var checked = 0
        var rejected = 0
        withSeed(0x417_0207) { inputs ->
            repeat(300) { i ->
                val generator = GENERATORS[i % GENERATORS.size]
                val bytes = generator.make(inputs)
                val dimensions = Pdf417Dimensions.forDataColumns(inputs.int(1..30))
                val compact = inputs.random.nextBoolean()
                val label = "${generator.name} #$i, $dimensions"
                val m = zxingHighLevel(bytes).size
                val level = zxingRecommendedLevel(m + 1)
                val k = errorCorrectionCodewordCount(level)
                assertTrue(m + 1 + k <= PDF417_MAX_CODEWORDS, "$label: generator too long for this test")
                val ours = try {
                    buildPdf417Symbol(SymbolInput(bytes, null), null, dimensions, compact)
                } catch (e: EncodeFailure) {
                    assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.PDF_417), e.error, label)
                    val zxing = zxingDimensions(dimensions, m, k)
                    assertTrue(
                        zxing == null || zxing.columns * zxing.rows > PDF417_MAX_CODEWORDS,
                        "$label: rejected, but ZXing fits it at level $level in $zxing",
                    )
                    rejected++
                    return@repeat
                }
                assertEquals(level, ours.errorCorrectionLevel, "$label: level")
                assertSameAsZxing(ours, bytes, dimensions, label)
                checked++
            }
        }
        println("PDF417 fixed-column parity: $checked compared, $rejected rejected as ContentTooLong")
        assertTrue(checked >= 200, "only $checked symbols compared")
        assertTrue(rejected > 0, "no input exercised the ContentTooLong path")
    }

    /** The documented dimension divergence: 30 fixed columns and 901..928 codewords. */
    @Test
    fun fixedColumnsNeverExceed928Codewords() {
        // 1780 letters → 890 source codewords. The automatic level is 4 (level 5 would exceed 928):
        // 923 codewords, which 30 columns hold only in 31 rows (930); level 3 (907) needs 31 too.
        val bytes = ByteArray(1780) { ('A'.code + it % 26).toByte() }
        val input = SymbolInput(bytes, null)
        val thirty = Pdf417Dimensions.forDataColumns(30)
        assertEquals(890, zxingHighLevel(bytes).size)
        assertEquals(4, automaticErrorCorrectionLevel(890))
        for (level in listOf(4, 3)) {
            val zxing = PDF417(false).apply {
                setCompaction(Compaction.AUTO)
                setDimensions(30, 30, 90, 3)
                generateBarcodeLogic(String(bytes, Charsets.ISO_8859_1), level)
            }.barcodeMatrix.matrix
            assertEquals(31, zxing.size, "ZXing uses 30 × 31 = 930 codewords at level $level")
            val error = assertFailsWith<EncodeFailure>("level $level") {
                buildPdf417Symbol(input, level, thirty, false)
            }
            assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.PDF_417), error.error)
        }
        // The automatic level is not lowered to fit the columns.
        val error = assertFailsWith<EncodeFailure> { buildPdf417Symbol(input, null, thirty, false) }
        assertEquals(BarcodeEncodingError.ContentTooLong(BarcodeFormat.PDF_417), error.error)
        // Level 2, asked for explicitly, fits 30 × 30 = 900 exactly as ZXing does.
        val level2 = buildPdf417Symbol(input, 2, thirty, false)
        assertEquals(Pdf417Size(30, 30), Pdf417Size(level2.columns, level2.rows))
        assertSameAsZxing(level2, bytes, thirty, "level 2 in 30 columns")
    }

    private fun assertSameAsZxing(ours: Pdf417Symbol, bytes: ByteArray, dimensions: Pdf417Dimensions, label: String) {
        val zxing = PDF417(ours.compact).apply {
            setCompaction(Compaction.AUTO)
            setDimensions(dimensions.maxCols, dimensions.minCols, dimensions.maxRows, dimensions.minRows)
            generateBarcodeLogic(String(bytes, Charsets.ISO_8859_1), ours.errorCorrectionLevel)
        }.barcodeMatrix.matrix
        val zxingColumns = (zxing[0].size - 69) / 17
        assertEquals(Pdf417Size(zxingColumns, zxing.size), Pdf417Size(ours.columns, ours.rows), "$label: size")
        val r = ours.rows
        for (y in 0 until r) {
            val zxingRow = zxing[r - 1 - y] // getScaledMatrix emits the rows bottom-up
            for (x in zxingRow.indices) {
                val expected = zxingRow[x].toInt() == 1
                val actual = x < ours.width && ours[x, y]
                if (expected != actual) fail("$label: module ($x, $y) differs from ZXing")
            }
        }
    }

    private fun zxingHighLevel(bytes: ByteArray, compaction: Compaction = Compaction.AUTO): IntArray {
        val encoded = PDF417HighLevelEncoderTestAdapter.encodeHighLevel(
            String(bytes, Charsets.ISO_8859_1), compaction, null, false,
        )
        return IntArray(encoded.length) { encoded[it].code }
    }

    private class Generator(val name: String, val make: (SeededInputs) -> ByteArray)

    private companion object {
        val GENERATORS: List<Generator> = listOf(
            Generator("digits") { it.digits(it.int(1..400)).encodeToByteArray() },
            Generator("upper") { it.qrAlphanumeric(it.int(1..400)).encodeToByteArray() },
            Generator("printable") { it.printableAscii(it.int(1..300)).encodeToByteArray() },
            Generator("ascii") { it.ascii(it.int(1..300)).encodeToByteArray() },
            Generator("latin1") { inputs ->
                val text = inputs.latin1(inputs.int(1..300))
                ByteArray(text.length) { text[it].code.toByte() }
            },
            Generator("bytes") { it.bytes(it.int(1..300)) },
            Generator("textAndDigitRuns") { inputs ->
                buildString {
                    repeat(inputs.int(1..8)) {
                        val digits = inputs.random.nextBoolean()
                        append(
                            if (digits) inputs.digits(inputs.int(1..30)) else inputs.printableAscii(inputs.int(1..20)),
                        )
                    }
                }.encodeToByteArray()
            },
            Generator("punctuation") { inputs ->
                val alphabet = "aB1;<>@[]_`~!\r\t,:\n-.$/\"|*()?{}'&#=^% "
                val chars = CharArray(inputs.int(1..200)) { alphabet[inputs.random.nextInt(alphabet.length)] }
                chars.concatToString().encodeToByteArray()
            },
            Generator("mixedBinary") { inputs ->
                val out = mutableListOf<Byte>()
                repeat(inputs.int(1..6)) {
                    when (inputs.int(0..2)) {
                        0 -> out += inputs.printableAscii(inputs.int(1..12)).encodeToByteArray().toList()
                        1 -> out += inputs.digits(inputs.int(1..20)).encodeToByteArray().toList()
                        else -> out += inputs.bytes(inputs.int(1..8)).toList()
                    }
                }
                out.toByteArray()
            },
        )

        /** Characters of the Mixed and Punctuation sub-modes, with a few letters to leave them. */
        fun mixedAndPunctuation(inputs: SeededInputs, length: Int): String {
            val alphabet = "aZ1&,:#-.$/+%*=^;<>@[]_`~!\"|()?{}' "
            return CharArray(length) { alphabet[inputs.random.nextInt(alphabet.length)] }.concatToString()
        }

        /** Non-ASCII BMP ranges: Latin-1, Greek, CJK and Hebrew (2 or 3 UTF-8 bytes each). */
        val NON_ASCII_BMP: List<IntRange> = listOf(0xA0..0xFF, 0x391..0x3C9, 0x4E00..0x9FFF, 0x5D0..0x5EA)

        /** Text of BMP code points only (ZXing cannot encode surrogate pairs with a Charset). */
        fun bmpText(inputs: SeededInputs, length: Int): String {
            val ranges = listOf(0x20..0x7E, 0x30..0x39) + NON_ASCII_BMP
            return CharArray(length) { inputs.int(inputs.pick(ranges)).toChar() }.concatToString()
        }
    }
}
