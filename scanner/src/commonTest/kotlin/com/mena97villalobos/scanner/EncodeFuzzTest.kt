package com.mena97villalobos.scanner

import com.mena97villalobos.scanner.testing.SeededInputs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Spec F.5 fuzzing of `encodeBarcode`, on the JVM and on iOS.
 *
 * [EncodeFuzz] draws seeded random strings (arbitrary UTF-16 with lone surrogates, NUL, emoji,
 * the formats' own alphabets, 0–300 chars) and random byte arrays, and encodes each one in every
 * [BarcodeFormat], `UNKNOWN` included, with random valid and invalid [BarcodeOptions]. For every
 * call it checks that:
 * - nothing is thrown, and the result is never [BarcodeEncodingError.Unexpected];
 * - encoding the same input again, with a new but equal string and options, gives an equal result;
 * - a success is a matrix of the requested format, and a failure carries the requested format and
 *   a message that does not quote a long payload;
 * - for QR codes, a prefix of an input that encodes never needs a larger version, so a longer input
 *   never gives a smaller symbol.
 *
 * This class runs [COMMON_STRINGS] strings, which keeps the Kotlin/Native run short.
 * `EncodeFuzzJvmTest` (androidHostTest) runs the rest of the 10,000-string campaign on the JVM with
 * the same driver and different seeds.
 */
class EncodeFuzzTest {

    @Test
    fun randomInputsNeverThrowNeverFailUnexpectedlyAndAreDeterministic() {
        val stats = EncodeFuzz.run(seed = COMMON_SEED, strings = COMMON_STRINGS)
        println("EncodeFuzzTest: $stats")
        stats.assertCoverage()
    }

    @Test
    fun handPickedEdgeCasesAreTypedResults() {
        val edgeCases = listOf(
            "\u0000",
            "\u0000".repeat(300),
            "\uD800",
            "\uDC00",
            "\uDBFF\uDFFF",
            "a\uDC00\uD800b",
            "\uD83D\uDE00",
            "\uD83D\uDE00".repeat(150),
            "\uFEFF\u200B\u202E",
            "\u00F1\u00F2\u00F3\u00F4",
            "[)>\u001E05\u001D0123\u001E\u0004",
            "[)>\u001E06\u001D\u001E\u0004",
            "A\u0000B",
            "*",
            "AB",
            "tn",
            "0".repeat(80),
            "0".repeat(81),
            "0".repeat(300),
            "\u0663".repeat(12),
            "\uFF10".repeat(13),
            " ".repeat(300),
            "\u007F".repeat(300),
            "\u00FF".repeat(300),
        )
        for (contents in edgeCases) {
            for (format in BarcodeFormat.entries) {
                for (options in EDGE_OPTIONS) {
                    EncodeFuzz.checkText(contents, format, options, where = "edge case ${EncodeFuzz.describe(contents)}")
                }
            }
        }
        for (bytes in listOf(byteArrayOf(0), ByteArray(300) { it.toByte() }, ByteArray(2953) { 0xFF.toByte() })) {
            for (format in BarcodeFormat.entries) {
                EncodeFuzz.checkBytes(bytes, format, BarcodeOptions.Default, where = "edge bytes of ${bytes.size}")
            }
        }
    }

    private companion object {
        const val COMMON_SEED: Long = 0xF022_0000
        const val COMMON_STRINGS: Int = 300

        val EDGE_OPTIONS: List<BarcodeOptions> = listOf(
            BarcodeOptions.Default,
            BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1, emitEci = false),
            BarcodeOptions(
                qrCode = QrCodeOptions(QrErrorCorrection.H, minVersion = 1, maxVersion = 2),
                dataMatrix = DataMatrixOptions(DataMatrixShape.RECTANGLE),
                aztec = AztecOptions(errorCorrectionPercent = 95, form = AztecForm.COMPACT, layers = 1),
                pdf417 = Pdf417Options(errorCorrectionLevel = 8, dataColumns = 1, compact = true, rowHeight = 10),
                code128 = Code128Options(Code128CodeSet.C),
                code39 = Code39Options(fullAscii = true, checkDigit = true),
            ),
        )
    }
}

/**
 * The fuzzing driver shared by [EncodeFuzzTest] (commonTest) and `EncodeFuzzJvmTest`
 * (androidHostTest). Every failure message names the seed, the string index and the format, so a
 * failure can be replayed with `EncodeFuzz.run(seed, index + 1)`.
 */
internal object EncodeFuzz {

    /**
     * What a fuzz run covered: outcomes per format (`Success` or the error subtype name), and how
     * many QR prefix checks ran.
     */
    class Stats(val strings: Int) {
        /** Outcome counts, keyed by format and then by `Success` or the error subtype. */
        val outcomes: MutableMap<BarcodeFormat, MutableMap<String, Int>> = mutableMapOf()

        /** QR prefix-monotonicity checks performed. */
        var qrPrefixChecks: Int = 0

        /** Encodes performed, repeats for determinism included. */
        var encodes: Int = 0

        internal fun record(format: BarcodeFormat, result: BarcodeEncodingResult) {
            val key = when (result) {
                is BarcodeEncodingResult.Success -> "Success"
                is BarcodeEncodingResult.Failure -> result.error::class.simpleName ?: "?"
            }
            val perFormat = outcomes.getOrPut(format) { mutableMapOf() }
            perFormat[key] = (perFormat[key] ?: 0) + 1
        }

        /** Asserts that every generatable format produced symbols and typed failures. */
        fun assertCoverage() {
            for (format in BarcodeFormat.allFormats) {
                val perFormat = outcomes[format].orEmpty()
                assertTrue((perFormat["Success"] ?: 0) > 0, "$format never encoded: $perFormat")
                assertTrue(perFormat.keys.any { it != "Success" }, "$format never failed: $perFormat")
            }
            assertTrue(qrPrefixChecks > 0, "no QR prefix check ran")
        }

        override fun toString(): String = buildString {
            append("$strings strings, $encodes encodes, $qrPrefixChecks QR prefix checks; ")
            append(outcomes.entries.sortedBy { it.key.name }.joinToString("; ") { (format, counts) ->
                "$format " + counts.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }
            })
        }
    }

    /** Runs [strings] seeded strings (and as many byte arrays) through every format. */
    fun run(seed: Long, strings: Int, first: Int = 0): Stats {
        val stats = Stats(strings)
        for (index in first until first + strings) {
            // One generator per string, seeded from (seed, index), so any string replays alone.
            val inputs = SeededInputs(seed * 1_000_003L + index)
            val (generator, contents) = randomString(inputs)
            val where = "seed=$seed index=$index generator=$generator ${describe(contents)}"
            for (format in BarcodeFormat.entries) {
                val options = randomOptions(inputs)
                val result = checkText(contents, format, options, where, stats)
                if (format == BarcodeFormat.QR_CODE && result is BarcodeEncodingResult.Success) {
                    checkQrPrefix(contents, options, result.matrix, inputs, where)
                    stats.qrPrefixChecks++
                }
            }
            val bytes = inputs.bytes(lengthOf(inputs))
            for (format in BarcodeFormat.entries) {
                checkBytes(bytes, format, randomOptions(inputs), "$where bytes=${bytes.size}", stats)
            }
        }
        return stats
    }

    /** Encodes [contents] twice and checks the result; returns the first result. */
    fun checkText(
        contents: String,
        format: BarcodeFormat,
        options: BarcodeOptions,
        where: String,
        stats: Stats? = null,
    ): BarcodeEncodingResult {
        val first = encodeOrFail(where, format) { encodeBarcode(contents, format, options) }
        // A new String instance and new, equal options: equal input must give an equal result.
        val again = encodeOrFail(where, format) {
            encodeBarcode(contents.toCharArray().concatToString(), format, copyOf(options))
        }
        assertEquals(first, again, "$where $format: the same input gave a different result")
        checkShape(first, format, where)
        if (first is BarcodeEncodingResult.Success && format in BarcodeFormat.all2D) {
            assertEquals(contents, first.matrix.encodedContents, "$where $format: encodedContents")
        }
        if (first is BarcodeEncodingResult.Failure && contents.length >= 16) {
            assertTrue(!first.error.message.contains(contents), "$where $format: the error message quotes the payload")
        }
        stats?.apply { record(format, first); encodes += 2 }
        return first
    }

    /** Encodes [bytes] twice and checks the result. */
    fun checkBytes(bytes: ByteArray, format: BarcodeFormat, options: BarcodeOptions, where: String, stats: Stats? = null) {
        val first = encodeOrFail(where, format) { encodeBarcode(bytes, format, options) }
        val again = encodeOrFail(where, format) { encodeBarcode(bytes.copyOf(), format, copyOf(options)) }
        assertEquals(first, again, "$where $format: the same bytes gave a different result")
        checkShape(first, format, where)
        if (first is BarcodeEncodingResult.Success) {
            assertEquals(null, first.matrix.encodedContents, "$where $format: encodedContents of binary input")
        }
        stats?.apply { record(format, first); encodes += 2 }
    }

    private inline fun encodeOrFail(where: String, format: BarcodeFormat, encode: () -> BarcodeEncodingResult): BarcodeEncodingResult {
        val result = try {
            encode()
        } catch (e: Throwable) {
            fail("$where $format: encodeBarcode threw ${e::class.simpleName}", e)
        }
        val error = (result as? BarcodeEncodingResult.Failure)?.error
        if (error is BarcodeEncodingError.Unexpected) {
            fail("$where $format: Unexpected ${error.cause::class.simpleName}: ${error.cause.message}", error.cause)
        }
        return result
    }

    private fun checkShape(result: BarcodeEncodingResult, format: BarcodeFormat, where: String) {
        when (result) {
            is BarcodeEncodingResult.Success -> {
                val matrix = result.matrix
                assertEquals(format, matrix.format, "$where: matrix format")
                assertTrue(matrix.width > 0 && matrix.height > 0, "$where $format: empty matrix")
                assertEquals(format in BarcodeFormat.all1D, matrix.isLinear, "$where $format: isLinear")
                if (matrix.isLinear) assertEquals(1, matrix.height, "$where $format: linear height")
            }
            is BarcodeEncodingResult.Failure -> {
                assertEquals(format, result.error.format, "$where: error format")
                if (result.error is BarcodeEncodingError.InvalidOption) {
                    assertTrue(format in OPTION_VALIDATED_FORMATS, "$where $format: InvalidOption for a format without checked options")
                }
            }
        }
    }

    /**
     * A prefix of [contents] (cut on a code-point boundary) must encode, with the same options, at
     * a version no larger than [matrix]'s: the mode can only widen and the bit count only grow as
     * the input gets longer.
     */
    private fun checkQrPrefix(contents: String, options: BarcodeOptions, matrix: BarcodeMatrix, inputs: SeededInputs, where: String) {
        if (contents.length < 2) return
        var cut = inputs.int(1..contents.length - 1)
        if (contents[cut - 1].isHighSurrogate()) cut--
        if (cut == 0) return
        val prefix = contents.substring(0, cut)
        val prefixResult = encodeOrFail(where, BarcodeFormat.QR_CODE) { encodeBarcode(prefix, BarcodeFormat.QR_CODE, options) }
        val prefixMatrix = (prefixResult as? BarcodeEncodingResult.Success)?.matrix
            ?: fail("$where: a ${cut}-char prefix of a QR input that fits gave $prefixResult")
        val version = (matrix.width - 17) / 4
        val prefixVersion = (prefixMatrix.width - 17) / 4
        assertTrue(prefixVersion <= version, "$where: the ${cut}-char prefix needs version $prefixVersion, the whole input $version")
    }

    /** A random string and the name of its generator. */
    fun randomString(inputs: SeededInputs): Pair<String, String> {
        val length = lengthOf(inputs)
        return when (inputs.int(0..11)) {
            0 -> "utf16" to CharArray(length) { inputs.random.nextInt(0x10000).toChar() }.concatToString()
            1 -> "unicode+lone" to buildString {
                append(inputs.unicode(length / 2))
                if (isNotEmpty() || inputs.int(0..1) == 0) {
                    val lone = if (inputs.int(0..1) == 0) inputs.int(0xD800..0xDBFF) else inputs.int(0xDC00..0xDFFF)
                    insert(inputs.int(0..length / 2).coerceAtMost(this.length), lone.toChar())
                }
            }.take(300)
            2 -> "unicode" to inputs.unicode(length / 2).take(300)
            3 -> "ascii" to inputs.ascii(length)
            4 -> "digits" to inputs.digits(length)
            5 -> "gtin" to gtin(inputs)
            6 -> "qr-alnum" to inputs.qrAlphanumeric(length)
            7 -> "latin1" to inputs.latin1(length)
            8 -> "codabar" to codabar(inputs, length)
            9 -> "code39" to fromAlphabet(inputs, CODE39_ALPHABET + "*abc", length)
            10 -> "controls" to CharArray(length) { inputs.pick(CONTROLS) }.concatToString()
            else -> "macro" to "[)>\u001E0${inputs.int(5..6)}\u001D" + inputs.printableAscii(length / 2) + "\u001E\u0004"
        }
    }

    /** 0–300, skewed to short inputs so the run stays fast: a tenth up to 3, half up to 40. */
    private fun lengthOf(inputs: SeededInputs): Int = when (inputs.int(0..9)) {
        0 -> inputs.int(0..3)
        in 1..5 -> inputs.int(1..40)
        in 6..8 -> inputs.int(41..120)
        else -> inputs.int(121..300)
    }

    /**
     * Digits at the lengths the fixed-length formats take (and a few they do not), starting with 0
     * or 1 half the time (a UPC-E number system), with a correct GS1 check digit appended half the
     * time.
     */
    private fun gtin(inputs: SeededInputs): String {
        val base = inputs.digits(inputs.pick(FIXED_LENGTHS))
        val start = if (inputs.int(0..1) == 0) inputs.pick(listOf("0", "1")) + base.drop(1) else base
        if (start.isEmpty() || inputs.int(0..1) == 0) return start
        var sum = 0
        for (i in start.indices) {
            val digit = start[start.length - 1 - i] - '0'
            sum += if (i % 2 == 0) digit * 3 else digit
        }
        return start + ('0' + (10 - sum % 10) % 10)
    }

    private fun codabar(inputs: SeededInputs, length: Int): String = buildString {
        val guards = "ABCDTN*Eabcdtne"
        if (inputs.int(0..2) > 0) append(inputs.pick(guards.toList()))
        append(fromAlphabet(inputs, "0123456789-\$:/.+", (length - 2).coerceAtLeast(0)))
        if (inputs.int(0..2) > 0) append(inputs.pick(guards.toList()))
        if (inputs.int(0..9) == 0) insert(inputs.int(0..this.length), inputs.pick(guards.toList()))
    }

    private fun fromAlphabet(inputs: SeededInputs, alphabet: String, length: Int): String =
        CharArray(length) { alphabet[inputs.random.nextInt(alphabet.length)] }.concatToString()

    /** Random options: every sub-option valid about four times in five, otherwise out of range. */
    fun randomOptions(inputs: SeededInputs): BarcodeOptions {
        fun chance(n: Int) = inputs.int(0 until n) == 0
        val qr = when {
            chance(5) -> QrCodeOptions(inputs.pick(QrErrorCorrection.entries), inputs.pick(listOf(-1, 0, 41, 1000)), 40)
            chance(8) -> QrCodeOptions(inputs.pick(QrErrorCorrection.entries), 9, inputs.int(1..8))
            chance(3) -> inputs.int(1..40).let { low -> QrCodeOptions(inputs.pick(QrErrorCorrection.entries), low.coerceAtMost(10), inputs.int(low..40)) }
            else -> QrCodeOptions(inputs.pick(QrErrorCorrection.entries))
        }
        val form = inputs.pick(AztecForm.entries)
        val layers = when {
            chance(5) -> inputs.pick(listOf(-1, 5, 33, 99)) // out of range for some or every form
            chance(3) -> when (form) {
                AztecForm.AUTO -> 0
                AztecForm.COMPACT -> inputs.int(1..4)
                AztecForm.FULL_RANGE -> inputs.int(1..32)
            }
            else -> 0
        }
        val aztec = AztecOptions(
            errorCorrectionPercent = if (chance(5)) inputs.pick(listOf(0, 4, 96, 200)) else inputs.pick(listOf(33, 5, 23, 50, 95)),
            form = form,
            layers = layers,
        )
        val pdf417 = Pdf417Options(
            errorCorrectionLevel = when {
                chance(6) -> inputs.pick(listOf(-1, 9))
                chance(2) -> null
                else -> inputs.int(0..8)
            },
            dataColumns = when {
                chance(6) -> inputs.pick(listOf(0, 31))
                chance(2) -> null
                else -> inputs.int(1..30)
            },
            compact = chance(3),
            rowHeight = if (chance(6)) inputs.pick(listOf(0, 2, 11)) else inputs.int(3..10),
        )
        return BarcodeOptions(
            characterSet = inputs.pick(BarcodeCharacterSet.entries),
            emitEci = !chance(4),
            qrCode = qr,
            dataMatrix = DataMatrixOptions(inputs.pick(DataMatrixShape.entries)),
            aztec = aztec,
            pdf417 = pdf417,
            code128 = Code128Options(inputs.pick(Code128CodeSet.entries)),
            code39 = Code39Options(fullAscii = chance(2), checkDigit = chance(2)),
        )
    }

    /** A new [BarcodeOptions] equal to [options], built from new sub-option instances. */
    private fun copyOf(options: BarcodeOptions): BarcodeOptions = BarcodeOptions(
        characterSet = options.characterSet,
        emitEci = options.emitEci,
        qrCode = options.qrCode.copy(),
        dataMatrix = options.dataMatrix.copy(),
        aztec = options.aztec.copy(),
        pdf417 = options.pdf417.copy(),
        code128 = options.code128.copy(),
        code39 = options.code39.copy(),
    )

    /** The length and the first UTF-16 units of [s] in hex, for failure messages. */
    fun describe(s: String): String {
        val units = s.take(48).map { it.code.toString(16).padStart(4, '0') }.joinToString(" ")
        return "len=${s.length} units=[$units${if (s.length > 48) " …" else ""}]"
    }

    private val OPTION_VALIDATED_FORMATS = setOf(BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417)
    private val FIXED_LENGTHS = listOf(1, 2, 6, 7, 7, 8, 11, 11, 12, 12, 13, 14, 80, 81)
    private const val CODE39_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ -.\$/+%"
    private val CONTROLS = listOf('\u0000', '\u0001', '\t', '\n', '\r', '\u001D', '\u001E', '\u0004', '\u007F', ' ', 'A', '0')
}

