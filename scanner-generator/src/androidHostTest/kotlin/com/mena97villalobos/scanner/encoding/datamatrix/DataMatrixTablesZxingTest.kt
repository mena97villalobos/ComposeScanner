package com.mena97villalobos.scanner.encoding.datamatrix

import com.google.zxing.datamatrix.encoder.ErrorCorrection
import com.google.zxing.datamatrix.encoder.SymbolInfo
import com.mena97villalobos.scanner.testing.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The derived and ported tables against ZXing 3.5.4 itself, read by reflection: the Reed-Solomon
 * generators (spec F.3: "the derived generators for all 16 EC sizes equal ZXing
 * ErrorCorrection.FACTORS"), the 30-entry symbol table, and the EC codewords of every size.
 */
class DataMatrixTablesZxingTest {

    @Test
    fun derivedGeneratorsEqualZxingFactors() {
        val factorSets = staticField<IntArray>(ErrorCorrection::class.java, "FACTOR_SETS")
        val factors = staticField<Array<IntArray>>(ErrorCorrection::class.java, "FACTORS")
        assertEquals(16, factorSets.size)
        assertEquals(listOf(5, 7, 10, 11, 12, 14, 18, 20, 24, 28, 36, 42, 48, 56, 62, 68), factorSets.toList())
        factorSets.forEachIndexed { i, ecCount ->
            assertEquals(factors[i].toList(), DmErrorCorrection.factors(ecCount).toList(), "generator of $ecCount EC codewords")
        }
        // Every EC block size of the symbol table is one of ZXing's 16.
        val used = DM_PROD_SYMBOLS.map { it.errorLengthForInterleavedBlock(1) }.toSet()
        assertEquals(factorSets.toSet(), used)
    }

    @Test
    fun symbolTableEqualsZxing() {
        val theirs = staticField<Array<SymbolInfo>>(SymbolInfo::class.java, "PROD_SYMBOLS")
        assertEquals(theirs.size, DM_PROD_SYMBOLS.size)
        theirs.zip(DM_PROD_SYMBOLS).forEach { (z, ours) ->
            assertEquals(z.toString(), ours.toString())
            assertEquals(z.codewordCount, ours.codewordCount, z.toString())
            assertEquals(z.interleavedBlockCount, ours.interleavedBlockCount, z.toString())
            for (b in 1..z.interleavedBlockCount) {
                assertEquals(z.getDataLengthForInterleavedBlock(b), ours.dataLengthForInterleavedBlock(b), "$z block $b")
                assertEquals(z.getErrorLengthForInterleavedBlock(b), ours.errorLengthForInterleavedBlock(b), "$z block $b")
            }
        }
    }

    @Test
    fun ecCodewordsEqualZxingForEverySize() {
        val theirs = staticField<Array<SymbolInfo>>(SymbolInfo::class.java, "PROD_SYMBOLS")
        withSeed(0xDEC_C200) { inputs ->
            theirs.zip(DM_PROD_SYMBOLS).forEach { (z, ours) ->
                repeat(5) {
                    val data = IntArray(ours.dataCapacity) { inputs.random.nextInt(256) }
                    val zxing = ErrorCorrection.encodeECC200(String(CharArray(data.size) { data[it].toChar() }), z)
                    val expected = if (ours is DmSymbolInfo144) {
                        DataMatrixZxingReference.rotate144(zxing, ours.dataCapacity)
                    } else {
                        zxing
                    }
                    assertEquals(expected.map { it.code }, DmErrorCorrection.encodeEcc200(data, ours).toList(), z.toString())
                    assertEquals(
                        zxing.map { it.code },
                        DmErrorCorrection.encodeEcc200(data, ours, rotate144 = false).toList(),
                        "$z without the 144×144 rotation",
                    )
                }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> staticField(type: Class<*>, name: String): T =
        type.getDeclaredField(name).apply { isAccessible = true }.get(null) as T
}
