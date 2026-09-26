package com.mena97villalobos.scanner.encoding.upcean

import com.google.zxing.EncodeHintType
import com.google.zxing.oned.EAN13Reader
import com.google.zxing.oned.EAN13Writer
import com.google.zxing.oned.EAN8Writer
import com.google.zxing.oned.UPCAWriter
import com.google.zxing.oned.UPCEANReader
import com.google.zxing.oned.UPCEReader
import com.google.zxing.oned.UPCEWriter
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.withSeed
import java.lang.reflect.Method
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Bit-exact parity with ZXing 3.5.4's writers (spec F.3): every UPC-E input (number system 0 and 1
 * × all 10⁶ six-digit suffixes) within 15 s, and 10,000 seeded inputs each for EAN-13, EAN-8 and
 * UPC-A, with the check digit left out, supplied, and wrong. Also compares the ported tables,
 * check digit and UPC-E expansion with ZXing's own (package-private, read by reflection).
 */
class UpcEanZxingParityTest {

    /** ZXing's package-private `UPCEANReader.getStandardUPCEANChecksum(CharSequence)`. */
    private val zxingChecksum: Method = UPCEANReader::class.java
        .getDeclaredMethod("getStandardUPCEANChecksum", CharSequence::class.java)
        .apply { isAccessible = true }

    private fun zxingCheckDigit(digits: String): Int = zxingChecksum.invoke(null, digits) as Int

    private inline fun <reified T> zxingStatic(owner: Class<*>, name: String): T =
        owner.getDeclaredField(name).apply { isAccessible = true }.get(null) as T

    private fun assertSameModules(zxing: BooleanArray, ours: BarcodeMatrix, label: String) {
        if (zxing.size != ours.width) fail("$label: ZXing has ${zxing.size} modules, ours ${ours.width}")
        for (x in zxing.indices) {
            if (zxing[x] != ours[x, 0]) fail("$label: module $x differs from ZXing")
        }
    }

    @Test
    fun exhaustiveUpcEParityWithin15Seconds() {
        val writer = UPCEWriter()
        val chars = CharArray(7)
        val started = TimeSource.Monotonic.markNow()
        var count = 0
        for (numberSystem in 0..1) {
            chars[0] = '0' + numberSystem
            for (n in 0 until 1_000_000) {
                var v = n
                for (k in 6 downTo 1) {
                    chars[k] = '0' + v % 10
                    v /= 10
                }
                val input = chars.concatToString()
                val ours = encodeUpcE(input)
                assertSameModules(writer.encode(input), ours, input)
                val expansion = UPCEReader.convertUPCEtoUPCA(input)
                if (convertUpcEToUpcA(input) != expansion) fail("$input: expansion differs from ZXing")
                val full = input + ('0' + zxingCheckDigit(expansion))
                if (ours.encodedContents != full) fail("$input: encodedContents ${ours.encodedContents}, ZXing's check gives $full")
                count++
            }
        }
        val elapsed = started.elapsedNow()
        println("UPC-E exhaustive parity: $count inputs in $elapsed")
        assertEquals(2_000_000, count)
        assertTrue(elapsed <= 15.seconds, "the exhaustive UPC-E sweep took $elapsed (limit 15 s)")
    }

    @Test
    fun upcEWithASuppliedCheckDigitMatchesZxing() = withSeed(0x5EED_0E08) { inputs ->
        val writer = UPCEWriter()
        repeat(RANDOM_INPUTS) {
            val data = inputs.pick(listOf("0", "1")) + inputs.digits(6)
            val full = data + ('0' + zxingCheckDigit(UPCEReader.convertUPCEtoUPCA(data)))
            val ours = encodeUpcE(full)
            assertSameModules(writer.encode(full), ours, full)
            assertEquals(full, ours.encodedContents)
            val wrong = data + ('0' + (full.last() - '0' + inputs.int(1..9)) % 10)
            assertFailsWith<IllegalArgumentException>(wrong) { writer.encode(wrong) }
            val error = assertFailsWith<EncodeFailure>(wrong) { encodeUpcE(wrong) }.error
            assertEquals(BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.UPC_E, full.last(), wrong.last()), error)
        }
    }

    @Test
    fun ean13MatchesZxing() = withSeed(0x5EED_0D13) { inputs ->
        val writer = EAN13Writer()
        repeat(RANDOM_INPUTS) {
            val data = inputs.digits(12)
            val ours = encodeEan13(data)
            assertSameModules(writer.encode(data), ours, data)
            val full = data + ('0' + zxingCheckDigit(data))
            assertEquals(full, ours.encodedContents, data)
            // ZXing validates the check digit we computed; ours gives the identical symbol.
            assertSameModules(writer.encode(full), encodeEan13(full), full)
            assertEquals(ours, encodeEan13(full))
            val wrong = data + ('0' + (full.last() - '0' + inputs.int(1..9)) % 10)
            assertFailsWith<IllegalArgumentException>(wrong) { writer.encode(wrong) }
            val error = assertFailsWith<EncodeFailure>(wrong) { encodeEan13(wrong) }.error
            assertEquals(BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.EAN_13, full.last(), wrong.last()), error)
        }
    }

    @Test
    fun ean8MatchesZxing() = withSeed(0x5EED_0D08) { inputs ->
        val writer = EAN8Writer()
        repeat(RANDOM_INPUTS) {
            val data = inputs.digits(7)
            val ours = encodeEan8(data)
            assertSameModules(writer.encode(data), ours, data)
            val full = data + ('0' + zxingCheckDigit(data))
            assertEquals(full, ours.encodedContents, data)
            assertSameModules(writer.encode(full), encodeEan8(full), full)
            assertEquals(ours, encodeEan8(full))
            val wrong = data + ('0' + (full.last() - '0' + inputs.int(1..9)) % 10)
            assertFailsWith<IllegalArgumentException>(wrong) { writer.encode(wrong) }
            val error = assertFailsWith<EncodeFailure>(wrong) { encodeEan8(wrong) }.error
            assertEquals(BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.EAN_8, full.last(), wrong.last()), error)
        }
    }

    @Test
    fun upcAMatchesZxing() = withSeed(0x5EED_0D0A) { inputs ->
        val writer = UPCAWriter()
        val noMargin = mapOf(EncodeHintType.MARGIN to 0)
        fun zxing(contents: String) =
            writer.encode(contents, com.google.zxing.BarcodeFormat.UPC_A, 0, 0, noMargin)
        repeat(RANDOM_INPUTS) {
            val data = inputs.digits(11)
            val ours = encodeUpcA(data)
            ZxingOracle.assertSameModules(zxing(data), ours, data)
            val full = data + ('0' + zxingCheckDigit(data))
            assertEquals(full, ours.encodedContents, data)
            ZxingOracle.assertSameModules(zxing(full), encodeUpcA(full), full)
            assertEquals(ours, encodeUpcA(full))
            val wrong = data + ('0' + (full.last() - '0' + inputs.int(1..9)) % 10)
            assertFailsWith<IllegalArgumentException>(wrong) { zxing(wrong) }
            val error = assertFailsWith<EncodeFailure>(wrong) { encodeUpcA(wrong) }.error
            assertEquals(BarcodeEncodingError.InvalidCheckDigit(BarcodeFormat.UPC_A, full.last(), wrong.last()), error)
        }
    }

    @Test
    fun checkDigitMatchesZxingForEveryLength() = withSeed(0x5EED_0C4C) { inputs ->
        repeat(RANDOM_INPUTS) {
            val digits = inputs.digits(inputs.int(1..30))
            assertEquals(zxingCheckDigit(digits), gtinCheckDigit(digits), digits)
        }
    }

    @Test
    fun tablesMatchZxing() {
        val lAndG: Array<IntArray> = zxingStatic(UPCEANReader::class.java, "L_AND_G_PATTERNS")
        assertEquals(20, lAndG.size)
        for (i in 0 until 20) assertContentEquals(lAndG[i], lAndGPatternWidths(i), "L_AND_G_PATTERNS[$i]")

        val firstDigit: IntArray = zxingStatic(EAN13Reader::class.java, "FIRST_DIGIT_ENCODINGS")
        for (d in 0..9) assertEquals(firstDigit[d], ean13FirstDigitParities(d), "FIRST_DIGIT_ENCODINGS[$d]")

        val numSys: Array<IntArray> = zxingStatic(UPCEReader::class.java, "NUMSYS_AND_CHECK_DIGIT_PATTERNS")
        for (ns in 0..1) {
            for (check in 0..9) {
                assertEquals(numSys[ns][check], upcEParities(ns, check), "NUMSYS_AND_CHECK_DIGIT_PATTERNS[$ns][$check]")
            }
        }

        fun widthsOf(write: (BooleanArray, Int) -> Int, size: Int): IntArray {
            val row = BooleanArray(size)
            write(row, 0)
            // Run lengths, starting with the first module's colour.
            val runs = mutableListOf<Int>()
            var i = 0
            while (i < size) {
                var j = i
                while (j < size && row[j] == row[i]) j++
                runs += j - i
                i = j
            }
            return runs.toIntArray()
        }
        assertContentEquals(zxingStatic<IntArray>(UPCEANReader::class.java, "START_END_PATTERN"), widthsOf(::appendStartEndGuard, 3))
        assertContentEquals(zxingStatic<IntArray>(UPCEANReader::class.java, "MIDDLE_PATTERN"), widthsOf(::appendMiddleGuard, 5))
        assertContentEquals(zxingStatic<IntArray>(UPCEANReader::class.java, "END_PATTERN"), widthsOf(::appendUpcEEndGuard, 6))
    }

    private companion object {
        const val RANDOM_INPUTS = 10_000
    }
}
