package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.QrErrorCorrection

/*
 * Helpers shared by the QR tests of every source set.
 */

/**
 * The function modules of a [version] symbol (finder, separator, timing and alignment patterns,
 * the dark module, and the format and version information areas), row-major: `true` where the
 * encoder never places data. Built with the encoder's own pattern placement, so it is only as
 * independent as that code; the host tests cross-check it against ZXing's decoder-side
 * `Version.buildFunctionPattern`.
 */
fun qrFunctionModules(version: Int): BooleanArray {
    val qrVersion = QrVersion.forNumber(version)
    val matrix = QrByteMatrix(qrVersion.dimensionForVersion, qrVersion.dimensionForVersion)
    QrMatrixBuilder.clearMatrix(matrix)
    QrMatrixBuilder.embedBasicPatterns(qrVersion, matrix)
    QrMatrixBuilder.embedTypeInfo(QrErrorCorrection.L, 0, matrix)
    QrMatrixBuilder.maybeEmbedVersionInfo(qrVersion, matrix)
    return BooleanArray(matrix.array.size) { matrix.array[it] != QrByteMatrix.EMPTY }
}

/** The version of a QR [matrix], from its size (4 · version + 17). */
val BarcodeMatrix.qrVersion: Int
    get() = (width - 17) / 4

/**
 * The mask a QR [matrix] was built with, read back from its top-left format information
 * (bits 14..0 at (8,0..5), (8,7), (8,8), (7,8), (5..0,8), XOR 0x5412).
 */
val BarcodeMatrix.qrMaskPattern: Int
    get() {
        val coordinates = listOf(
            8 to 0, 8 to 1, 8 to 2, 8 to 3, 8 to 4, 8 to 5, 8 to 7, 8 to 8,
            7 to 8, 5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8,
        )
        // coordinates[i] holds bit i counted from the least significant.
        var format = 0
        coordinates.forEachIndexed { i, (x, y) -> if (this[x, y]) format = format or (1 shl i) }
        return ((format xor 0x5412) shr 10) and 0x07
    }

/**
 * The codeword stream of a QR [matrix], read back the way a decoder reads it: every module outside
 * [qrFunctionModules] in ISO/IEC 18004 placement order (two-column strips from the bottom-right
 * corner, alternately upward and downward, right column first, the vertical timing column
 * skipped), unmasked with the Table 10 condition of [qrMaskPattern], packed eight bits per
 * codeword MSB first; the remainder bits are dropped. Written independently of
 * `QrMatrixBuilder.embedDataBits` and `QrMask`, so it checks the codewords the encoder really
 * placed, still interleaved.
 */
fun BarcodeMatrix.qrCodewords(): IntArray {
    val dimension = width
    val function = qrFunctionModules(qrVersion)
    val mask = qrMaskPattern
    val bits = ArrayList<Boolean>(dimension * dimension)
    var upward = true
    var right = dimension - 1
    while (right > 0) {
        if (right == 6) right = 5 // The vertical timing pattern is not part of any strip.
        for (step in 0 until dimension) {
            val y = if (upward) dimension - 1 - step else step
            for (x in right downTo right - 1) {
                if (!function[y * dimension + x]) bits += this[x, y] xor isoMaskCondition(mask, row = y, column = x)
            }
        }
        upward = !upward
        right -= 2
    }
    return IntArray(bits.size / 8) { codeword ->
        (0 until 8).fold(0) { value, bit -> (value shl 1) or (if (bits[codeword * 8 + bit]) 1 else 0) }
    }
}

/** ISO/IEC 18004 Table 10: `true` where data mask [mask] inverts the module at [row], [column]. */
private fun isoMaskCondition(mask: Int, row: Int, column: Int): Boolean = when (mask) {
    0 -> (row + column) % 2 == 0
    1 -> row % 2 == 0
    2 -> column % 3 == 0
    3 -> (row + column) % 3 == 0
    4 -> (row / 2 + column / 3) % 2 == 0
    5 -> (row * column) % 2 + (row * column) % 3 == 0
    6 -> ((row * column) % 2 + (row * column) % 3) % 2 == 0
    7 -> ((row + column) % 2 + (row * column) % 3) % 2 == 0
    else -> throw IllegalArgumentException("Invalid mask pattern: $mask")
}

/**
 * Splits the interleaved [codewords] of a [version] symbol at [ecLevel] into its blocks (ISO/IEC
 * 18004 8.6: data codewords column by column over the blocks, the longer blocks last, then the EC
 * codewords the same way). Returns each block's data and EC codewords, in block order.
 */
fun deinterleaveQrBlocks(codewords: IntArray, version: Int, ecLevel: QrErrorCorrection): List<Pair<IntArray, IntArray>> {
    val ecBlocks = QrVersion.forNumber(version).getECBlocksForLevel(ecLevel)
    val dataLengths = ecBlocks.ecBlocks.flatMap { group -> List(group.count) { group.dataCodewords } }
    val data = dataLengths.map { IntArray(it) }
    val ec = dataLengths.map { IntArray(ecBlocks.ecCodewordsPerBlock) }
    var next = 0
    for (i in 0 until dataLengths.max()) {
        for (block in data) if (i < block.size) block[i] = codewords[next++]
    }
    for (i in 0 until ecBlocks.ecCodewordsPerBlock) {
        for (block in ec) block[i] = codewords[next++]
    }
    check(next == codewords.size) { "read $next of ${codewords.size} codewords" }
    return data.zip(ec)
}

/**
 * A 64-bit FNV-1a digest of a matrix's size and modules, as 16 hex digits. Pure Kotlin integer
 * arithmetic, so it is identical on every platform; used to pin large symbols in the goldens
 * without storing thousands of modules.
 */
fun BarcodeMatrix.moduleDigest(): String {
    var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325, the FNV-1a 64-bit offset basis
    fun mix(value: Int) {
        hash = hash xor (value.toLong() and 0xFF)
        hash *= 0x100000001b3L
    }
    mix(width)
    mix(width shr 8)
    mix(height)
    mix(height shr 8)
    for (y in 0 until height) {
        var bits = 0
        var count = 0
        for (x in 0 until width) {
            bits = (bits shl 1) or (if (this[x, y]) 1 else 0)
            if (++count == 8) {
                mix(bits)
                bits = 0
                count = 0
            }
        }
        if (count > 0) mix(bits shl (8 - count))
    }
    return hash.toULong().toString(16).padStart(16, '0')
}
