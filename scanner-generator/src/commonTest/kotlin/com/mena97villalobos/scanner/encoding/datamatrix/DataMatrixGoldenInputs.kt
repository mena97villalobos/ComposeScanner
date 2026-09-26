package com.mena97villalobos.scanner.encoding.datamatrix

import com.mena97villalobos.scanner.DataMatrixOptions
import com.mena97villalobos.scanner.DataMatrixShape
import com.mena97villalobos.scanner.encoding.ECI_UTF_8
import com.mena97villalobos.scanner.encoding.SymbolInput

/**
 * The input of one golden symbol.
 *
 * @property label names the golden in [DM_GOLDENS] and in failure messages.
 * @property bytesHex the payload bytes, upper-case hex.
 * @property eci the ECI designator, or `null`.
 * @property shape the shape option.
 */
internal class DmGoldenInput(val label: String, val bytesHex: String, val eci: Int?, val shape: DataMatrixShape) {

    /** The payload as the encoder receives it. */
    fun symbolInput(): SymbolInput = SymbolInput(bytesHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), eci)

    /** The options for [shape]. */
    fun options(): DataMatrixOptions = DataMatrixOptions(shape)
}

/**
 * An expected symbol: [rows] in the `toRowHex` form of a [width] × [height] matrix.
 *
 * @property label the [DmGoldenInput.label] it belongs to.
 */
internal class DmGoldenSymbol(val label: String, val width: Int, val height: Int, val rows: List<String>)

/** [text] as Latin-1 bytes in hex (every char must be U+0000..U+00FF). */
private fun latin1Hex(text: String): String = text.map { it.code.toString(16).padStart(2, '0').uppercase() }.joinToString("")

/** [text] as UTF-8 bytes in hex. */
private fun utf8Hex(text: String): String =
    text.encodeToByteArray().joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }

/**
 * Ten small symbols, one per encodation and shape feature: the ISO Annex R example, ASCII with a
 * Text segment, C40, X12, EDIFACT, Base 256, a rectangle, ANY picking a rectangle, UTF-8 with
 * ECI 26, and a Macro 05 message. Their expected modules are [DM_GOLDENS].
 */
internal val DM_GOLDEN_INPUTS: List<DmGoldenInput> = listOf(
    DmGoldenInput("annexR-123456", latin1Hex("123456"), null, DataMatrixShape.SQUARE),
    DmGoldenInput("ascii-text-hello-world", latin1Hex("Hello World!"), null, DataMatrixShape.SQUARE),
    DmGoldenInput("c40-aimaimaim", latin1Hex("AIMAIMAIM"), null, DataMatrixShape.SQUARE),
    DmGoldenInput("x12", latin1Hex("ABC>ABC123>AB"), null, DataMatrixShape.SQUARE),
    DmGoldenInput("edifact", latin1Hex(".A.C1.3.X.X2.."), null, DataMatrixShape.SQUARE),
    DmGoldenInput("base256", latin1Hex("«äöüé»"), null, DataMatrixShape.SQUARE),
    DmGoldenInput("rectangle-hello", latin1Hex("Hello"), null, DataMatrixShape.RECTANGLE),
    DmGoldenInput("any-digits", latin1Hex("123456789012345678"), null, DataMatrixShape.ANY),
    DmGoldenInput("eci-utf8", utf8Hex("héllo 日本"), ECI_UTF_8, DataMatrixShape.SQUARE),
    DmGoldenInput("macro05", latin1Hex("[)>\u001E05\u001D5555\u001C6666\u001E\u0004"), null, DataMatrixShape.SQUARE),
)
