package com.mena97villalobos.scanner.encoding.common

import com.google.zxing.common.reedsolomon.ReedSolomonEncoder
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import com.google.zxing.common.BitArray as ZxingBitArray
import com.google.zxing.common.reedsolomon.GenericGF as ZxingGF

/** Cross-checks the ported common/ code against ZXing 3.5.4 itself on seeded random inputs. */
class CommonZxingParityTest {

    private val fields = listOf(
        Fields.QR_256 to ZxingGF.QR_CODE_FIELD_256,
        Fields.DM_256 to ZxingGF.DATA_MATRIX_FIELD_256,
        Fields.AZTEC_6 to ZxingGF.AZTEC_DATA_6,
        Fields.AZTEC_10 to ZxingGF.AZTEC_DATA_10,
        Fields.AZTEC_12 to ZxingGF.AZTEC_DATA_12,
        Fields.AZTEC_PARAM to ZxingGF.AZTEC_PARAM,
    )

    @Test
    fun reedSolomonMatchesZxing() {
        withSeed(0x0005_EED5) { inputs ->
            for ((ours, theirs) in fields) {
                val encoder = ReedSolomonEncoder(theirs)
                repeat(200) {
                    val total = inputs.int(2..minOf(theirs.size - 1, 300))
                    val ecCount = inputs.int(1 until total)
                    val data = IntArray(total - ecCount) { inputs.random.nextInt(theirs.size) }
                    val message = data.copyOf(total)
                    encoder.encode(message, ecCount)
                    assertContentEquals(
                        message.copyOfRange(total - ecCount, total),
                        reedSolomonEncode(ours, data, ecCount),
                        "$ours data=${data.size} ec=$ecCount",
                    )
                }
            }
        }
    }

    @Test
    fun bitArrayMatchesZxing() {
        withSeed(0x0B17_A77A) { inputs ->
            repeat(200) {
                val ours = BitArray()
                val theirs = ZxingBitArray()
                repeat(inputs.int(0..60)) {
                    if (inputs.random.nextBoolean()) {
                        val bit = inputs.random.nextBoolean()
                        ours.appendBit(bit)
                        theirs.appendBit(bit)
                    } else {
                        val numBits = inputs.int(0..32)
                        val value = inputs.random.nextInt()
                        ours.appendBits(value, numBits)
                        theirs.appendBits(value, numBits)
                    }
                }
                assertEquals(theirs.size, ours.size)
                assertEquals(theirs.sizeInBytes, ours.sizeInBytes)
                assertEquals(theirs.toString(), ours.toString())
                val a = ByteArray(theirs.sizeInBytes)
                val b = ByteArray(ours.sizeInBytes)
                val bytes = theirs.size / 8
                theirs.toBytes(0, a, 0, bytes)
                ours.toBytes(0, b, 0, bytes)
                assertContentEquals(a, b)
            }
        }
    }
}
