package com.mena97villalobos.scanner.encoding.datamatrix

import com.google.zxing.ChecksumException
import com.google.zxing.datamatrix.decoder.Decoder
import com.mena97villalobos.scanner.BarcodeCharacterSet
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.DataMatrixShape
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.textToSymbolInput
import com.mena97villalobos.scanner.testing.ZxingOracle
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The 144×144 regression (spec B.3 #1, F.3), on the ZXing side: with the rotated EC interleave the
 * largest symbol decodes; without it (ZXing 3.5.4's own arrangement, reproduced through the
 * `rotate144 = false` hook) ZXing's decoder fails its Reed-Solomon check. The Vision side is
 * `DataMatrixVisionTest` in iosTest.
 */
class DataMatrix144Test {

    private val dm = BarcodeFormat.DATA_MATRIX
    private val latin1NoEci = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1, emitEci = false)

    @Test
    fun maximumDigitsDecode() {
        withSeed(0x144_0001) { inputs ->
            val digits = inputs.digits(3116)
            val matrix = encodeBarcode(digits, dm).assertSuccess()
            assertEquals(144 to 144, matrix.width to matrix.height)
            assertEquals(digits, ZxingOracle.decode(matrix).text)
            assertEquals(digits, Decoder().decode(ZxingOracle.toBitMatrix(matrix)).text)
        }
    }

    @Test
    fun maximumBytesDecode() {
        val text = "é".repeat(1556)
        val matrix = encodeBarcode(text, dm, latin1NoEci).assertSuccess()
        assertEquals(144 to 144, matrix.width to matrix.height)
        assertEquals(text, ZxingOracle.decode(matrix, ZxingOracle.DecodeOptions(characterSet = "ISO-8859-1")).text)
        assertEquals(text, Decoder().decode(ZxingOracle.toBitMatrix(matrix)).text)
    }

    @Test
    fun maximumC40AndEciDecode() {
        val upper = "A".repeat(2335)
        assertEquals(upper, ZxingOracle.decode(encodeBarcode(upper, dm).assertSuccess()).text)
        // UTF-8 with ECI 26 in the largest symbol: 2 ECI codewords, then Base 256.
        val unicode = "é日".repeat(300)
        val matrix = encodeBarcode(unicode, dm).assertSuccess()
        assertEquals(144, matrix.width)
        assertEquals(unicode, ZxingOracle.decode(matrix).text)
    }

    /** Negative control: the unrotated arrangement is what ZXing 3.5.4 writes, and it does not decode. */
    @Test
    fun unrotatedInterleaveFailsTheChecksum() {
        withSeed(0x144_0002) { inputs ->
            val digits = inputs.digits(3116)
            val inputsToCheck = listOf(
                digits to textToSymbolInput(digits, dm, BarcodeOptions()),
                "é".repeat(1556) to textToSymbolInput("é".repeat(1556), dm, latin1NoEci),
            )
            for ((text, input) in inputsToCheck) {
                val unrotated = encodeDmSymbol(input, DataMatrixShape.SQUARE, rotate144 = false)
                assertEquals(144, unrotated.symbolInfo.symbolWidth)
                val bits = DataMatrixZxingReference.toBitMatrix(unrotated)
                assertFailsWith<ChecksumException>("unrotated ${text.length} chars") { Decoder().decode(bits) }

                // ... and it is exactly ZXing 3.5.4's own writer output.
                assertEquals(DataMatrixZxingReference.writerEncode(text, DataMatrixShape.SQUARE), bits)

                // The rotated symbol differs only in where the EC codewords sit, and decodes.
                val rotated = encodeDmSymbol(input, DataMatrixShape.SQUARE)
                assertEquals(unrotated.dataCodewords.toList(), rotated.dataCodewords.toList())
                assertEquals(text, Decoder().decode(DataMatrixZxingReference.toBitMatrix(rotated)).text)
            }
        }
    }

    /** Below 144×144 the hook changes nothing: every other size interleaves evenly. */
    @Test
    fun hookIsInertForOtherSizes() {
        withSeed(0x144_0003) { inputs ->
            for (info in DM_PROD_SYMBOLS.dropLast(1)) {
                val input = SymbolInput(inputs.digits(2 * info.dataCapacity).encodeToByteArray(), null)
                val shape = if (info.rectangular) DataMatrixShape.RECTANGLE else DataMatrixShape.SQUARE
                val a = encodeDmSymbol(input, shape)
                val b = encodeDmSymbol(input, shape, rotate144 = false)
                assertEquals(a.modules.toList(), b.modules.toList(), info.toString())
            }
        }
    }
}
