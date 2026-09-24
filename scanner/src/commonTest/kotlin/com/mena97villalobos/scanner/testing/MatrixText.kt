package com.mena97villalobos.scanner.testing

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf

/*
 * Text forms of a BarcodeMatrix for goldens and failure messages, and parsers for the golden
 * formats of ZXing's own tests, so ported test cases can keep their expected strings verbatim.
 */

/** The row-major modules of this matrix. */
fun BarcodeMatrix.modules(): BooleanArray =
    BooleanArray(width * height) { i -> this[i % width, i / width] }

/**
 * One line per row, [dark] for a dark module and [light] for a light one, rows joined with `\n`
 * (no trailing newline).
 */
fun BarcodeMatrix.toAsciiArt(dark: Char = 'X', light: Char = ' '): String =
    (0 until height).joinToString("\n") { y ->
        buildString(width) { for (x in 0 until width) append(if (this@toAsciiArt[x, y]) dark else light) }
    }

/**
 * Parses [art] (one line per row, [dark] = dark module, [light] = light module) into a matrix of
 * [format]. Blank leading and trailing lines are dropped and short lines are padded with [light],
 * so editors that trim trailing spaces do not break goldens.
 */
fun parseAsciiArt(
    art: String,
    format: BarcodeFormat,
    dark: Char = 'X',
    light: Char = ' ',
    encodedContents: String? = null,
): BarcodeMatrix {
    val lines = art.lines().dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
    require(lines.isNotEmpty()) { "no rows" }
    val width = lines.maxOf { it.length }
    val modules = BooleanArray(width * lines.size)
    lines.forEachIndexed { y, line ->
        line.forEachIndexed { x, c ->
            modules[y * width + x] = when (c) {
                dark -> true
                light -> false
                else -> throw IllegalArgumentException("unexpected '$c' at ($x, $y)")
            }
        }
    }
    return barcodeMatrixOf(format, width, lines.size, modules, encodedContents)
}

/**
 * Each row as upper-case hex, 4 modules per digit, most significant first; the last digit of a
 * row is padded with light modules. A compact golden form for large symbols.
 */
fun BarcodeMatrix.toRowHex(): List<String> = (0 until height).map { y ->
    buildString {
        var x = 0
        while (x < width) {
            var nibble = 0
            for (b in 0 until 4) {
                nibble = nibble shl 1
                if (x + b < width && this@toRowHex[x + b, y]) nibble = nibble or 1
            }
            append("0123456789ABCDEF"[nibble])
            x += 4
        }
    }
}

/** The inverse of [toRowHex]. */
fun parseRowHex(rows: List<String>, width: Int, format: BarcodeFormat, encodedContents: String? = null): BarcodeMatrix {
    val modules = BooleanArray(width * rows.size)
    rows.forEachIndexed { y, row ->
        require(row.length == (width + 3) / 4) { "row $y has ${row.length} digits, expected ${(width + 3) / 4}" }
        for (x in 0 until width) {
            val nibble = row[x / 4].digitToInt(16)
            modules[y * width + x] = (nibble shr (3 - x % 4)) and 1 == 1
        }
    }
    return barcodeMatrixOf(format, width, rows.size, modules, encodedContents)
}

/**
 * Parses the matrix of ZXing's QR `ByteMatrix.toString()` (" 1 0 1…" rows), or of a whole
 * `QRCode.toString()` (the header lines are skipped), as used by ZXing's `EncoderTestCase`.
 *
 * Only fully set matrices are supported: every cell must be 0 or 1. A tri-state golden with empty
 * (-1) cells, printed as two spaces (for example `MatrixUtilTestCase`'s partially built matrices),
 * cannot become a [BarcodeMatrix] and is rejected; compare those as strings against the port's own
 * `ByteMatrix.toString()`. Leading and trailing whitespace on each row is ignored, so the golden
 * may be indented or trimmed.
 */
fun parseZxingQrMatrix(text: String, encodedContents: String? = null): BarcodeMatrix {
    val rows = text.lines()
        .filter { line -> line.isNotBlank() && line.all { it == ' ' || it == '0' || it == '1' } }
        .mapIndexed { y, line ->
            val cells = line.trim().split(' ')
            require(cells.all { it == "0" || it == "1" }) {
                "row $y has an empty (-1) cell; tri-state ByteMatrix goldens must be compared as strings"
            }
            cells.map { it == "1" }
        }
    require(rows.isNotEmpty()) { "no matrix rows" }
    val width = rows.first().size
    require(rows.all { it.size == width }) { "ragged matrix" }
    return barcodeMatrixOf(BarcodeFormat.QR_CODE, width, rows.size, rows.flatten().toBooleanArray(), encodedContents)
}

/**
 * Parses ZXing's `BitMatrix.toString()` form (two characters per module: [set] for a dark module,
 * [unset] for a light one; one line per row), as used by ZXing's Aztec `EncoderTest`.
 */
fun parseZxingBitMatrix(
    text: String,
    format: BarcodeFormat,
    set: String = "X ",
    unset: String = "  ",
    encodedContents: String? = null,
): BarcodeMatrix {
    require(set.length == unset.length) { "set and unset must have the same width" }
    val cell = set.length
    val lines = text.lines().dropLastWhile { it.isEmpty() }
    val width = lines.first().length / cell
    val modules = BooleanArray(width * lines.size)
    lines.forEachIndexed { y, line ->
        require(line.length == width * cell) { "row $y has ${line.length} chars, expected ${width * cell}" }
        for (x in 0 until width) {
            modules[y * width + x] = when (line.substring(x * cell, x * cell + cell)) {
                set -> true
                unset -> false
                else -> throw IllegalArgumentException("unexpected cell at ($x, $y)")
            }
        }
    }
    return barcodeMatrixOf(format, width, lines.size, modules, encodedContents)
}

/**
 * Parses a ZXing one-dimensional golden (`"0101…"`, as produced by `BitMatrixTestCase.matrixToString`)
 * into a height-1 matrix. With [trimQuietZone] the leading and trailing light modules (ZXing's
 * margins) are dropped; every linear symbol starts and ends with a bar.
 */
fun parseZxingOneD(
    bits: String,
    format: BarcodeFormat,
    trimQuietZone: Boolean = true,
    encodedContents: String? = null,
): BarcodeMatrix {
    require(bits.all { it == '0' || it == '1' }) { "only 0 and 1 are allowed" }
    val symbol = if (trimQuietZone) bits.trim('0') else bits
    val modules = BooleanArray(symbol.length) { symbol[it] == '1' }
    return barcodeMatrixOf(format, symbol.length, 1, modules, encodedContents)
}
