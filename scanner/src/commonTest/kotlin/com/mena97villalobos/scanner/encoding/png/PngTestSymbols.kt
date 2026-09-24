// Original code: not derived from ZXing. The module data below is the output of ZXing 3.5.4's
// writers (listed per symbol); PngZxingChainTest re-creates each one with ZXing on the JVM and
// asserts that it is bit-exact.
package com.mena97villalobos.scanner.encoding.png

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.parseRowHex
import com.mena97villalobos.scanner.testing.parseZxingOneD

/**
 * One hand-made symbol per generatable format, independent of this library's encoders (which are
 * separate work packages), for the PNG decode chains: PNG → ImageIO → ZXing on the JVM and
 * PNG → CGImageSource → Vision on iOS.
 */
object PngTestSymbols {

    /**
     * A symbol and what a reader returns for it.
     *
     * @property matrix the symbol.
     * @property text the text ZXing returns (Codabar with its start/stop characters); Vision
     *   returns the same except for UPC-A, which it reads as EAN-13 (`"0" + text`).
     */
    class Symbol(val matrix: BarcodeMatrix, val text: String) {
        override fun toString(): String = matrix.format.name
    }

    /** `DataMatrixWriter().encode("PNG", DATA_MATRIX, 0, 0)` rows, 10 × 10. */
    val DATA_MATRIX_ROWS: List<String> = listOf("AA8", "A24", "9F8", "FEC", "B08", "C84", "DF8", "88C", "E48", "FFC")

    /** `AztecWriter().encode("PNG", AZTEC, 0, 0)` rows, compact 1 layer, 15 × 15. */
    val AZTEC_ROWS: List<String> = listOf(
        "0432", "98FC", "3028", "BFFC", "D012", "F7D6", "5458", "1556",
        "545C", "D7DE", "F014", "5FFA", "C184", "106A", "BD16",
    )

    /**
     * `PDF417Writer().encode("PNG", PDF_417, 0, 0, {MARGIN: 0})` rows, 103 × 28: 7 rows of 2 data
     * columns, each row 4 modules tall.
     */
    val PDF_417_ROWS: List<String> = listOf(
        "FF547D5F351810422F5787F452", "FF547D463E9B9D340F5207F452", "FF54757E3E9C98F92D47C7F452",
        "FF546BCFB099D460CAF3C7F452", "FF546B84343CDC462F5CE7F452", "FF547AF437C2907A2F5E17F452",
        "FF5474EFB8A390866D3BC7F452",
    ).flatMap { row -> List(4) { row } }

    /** `Code128Writer().encode("PNG-128")`. */
    const val CODE_128_BITS: String =
        "1101001000011101110110101110001101101000100010011011100100111001101100111001011101001100110111011101100011101011"

    /** `Code39Writer().encode("PNG39")`, at ZXing's 2:1 wide-to-narrow ratio. */
    const val CODE_39_BITS_2_TO_1: String =
        "100101101101010110110100101010110100110101010011011011011001010101011001011010100101101101"

    /** `Code93Writer().encode("PNG93")`. */
    const val CODE_93_BITS: String = "1010111101000101101010001101011010001000010101010000101001010001110101001010111101"

    /** `CodaBarWriter().encode("A40156B")`, at ZXing's 2:1 wide-to-narrow ratio. */
    const val CODABAR_BITS_2_TO_1: String = "10110010010101101001010101001101010110010110101001010010101101001001011"

    /** `ITFWriter().encode("00012345678905")` (3:1). */
    const val ITF_BITS: String =
        "10101010111000111000101000101110111010001000111000101011101000101110001011101011101110100010001110100010" +
            "1110001010001011100011101011101"

    /** `EAN8Writer().encode("96385074")`. */
    const val EAN_8_BITS: String = "1010001011010111101111010110111010101001110111001010001001011100101"

    /** `EAN13Writer().encode("0036000291452")`: the bars of UPC-A `036000291452`. */
    const val UPC_A_BITS: String =
        "10100011010111101010111100011010001101000110101010110110011101001100110101110010011101101100101"

    /** `UPCEWriter().encode("01234565")`. */
    const val UPC_E_BITS: String = "101011001100100110111101001110101110010101111010101"

    /**
     * Turns a 2:1 Code 39 or Codabar symbol into the 3:1 one this library ships (spec B.3 #5): in
     * those symbologies every bar and space is 1 (narrow) or 2 (wide) modules, so each run of 2
     * becomes 3.
     */
    fun widenToThreeToOne(bits: String): String = buildString {
        var i = 0
        while (i < bits.length) {
            var run = 1
            while (i + run < bits.length && bits[i + run] == bits[i]) run++
            val width = when (run) {
                1 -> 1
                2 -> 3
                else -> throw IllegalArgumentException("run of $run at $i is neither narrow nor wide")
            }
            repeat(width) { append(bits[i]) }
            i += run
        }
    }

    private fun linear(bits: String, format: BarcodeFormat, text: String): Symbol =
        Symbol(parseZxingOneD(bits, format, encodedContents = text), text)

    /** The QR code of [KnownSymbols.qrAbcdefH]. */
    val qrCode: Symbol = Symbol(KnownSymbols.qrAbcdefH, KnownSymbols.QR_ABCDEF_TEXT)

    /** Data Matrix "PNG". */
    val dataMatrix: Symbol = Symbol(parseRowHex(DATA_MATRIX_ROWS, 10, BarcodeFormat.DATA_MATRIX, "PNG"), "PNG")

    /** Aztec "PNG". */
    val aztec: Symbol = Symbol(parseRowHex(AZTEC_ROWS, 15, BarcodeFormat.AZTEC, "PNG"), "PNG")

    /** PDF417 "PNG". */
    val pdf417: Symbol = Symbol(parseRowHex(PDF_417_ROWS, 103, BarcodeFormat.PDF_417, "PNG"), "PNG")

    /** Code 128 "PNG-128". */
    val code128: Symbol = linear(CODE_128_BITS, BarcodeFormat.CODE_128, "PNG-128")

    /** Code 39 "PNG39" at 3:1. */
    val code39: Symbol = linear(widenToThreeToOne(CODE_39_BITS_2_TO_1), BarcodeFormat.CODE_39, "PNG39")

    /** Code 93 "PNG93". */
    val code93: Symbol = linear(CODE_93_BITS, BarcodeFormat.CODE_93, "PNG93")

    /** Codabar "A40156B" at 3:1. */
    val codabar: Symbol = linear(widenToThreeToOne(CODABAR_BITS_2_TO_1), BarcodeFormat.CODABAR, "A40156B")

    /** ITF "00012345678905". */
    val itf: Symbol = linear(ITF_BITS, BarcodeFormat.ITF, "00012345678905")

    /** EAN-13 "5901234123457", from [KnownSymbols.ean13]. */
    val ean13: Symbol = Symbol(KnownSymbols.ean13, KnownSymbols.EAN_13_TEXT)

    /** EAN-8 "96385074". */
    val ean8: Symbol = linear(EAN_8_BITS, BarcodeFormat.EAN_8, "96385074")

    /** UPC-A "036000291452". */
    val upcA: Symbol = linear(UPC_A_BITS, BarcodeFormat.UPC_A, "036000291452")

    /** UPC-E "01234565". */
    val upcE: Symbol = linear(UPC_E_BITS, BarcodeFormat.UPC_E, "01234565")

    /** Every symbol, one per format of [BarcodeFormat.allFormats]. */
    val all: List<Symbol> = listOf(qrCode, dataMatrix, aztec, pdf417, code128, code39, code93, codabar, itf, ean13, ean8, upcA, upcE)

    /** A 3 × 3 2-D matrix with an asymmetric pattern (`X.X` / `.X.` / `XX.`), for layout tests. */
    fun tiny(): BarcodeMatrix = barcodeMatrixOf(
        BarcodeFormat.DATA_MATRIX, 3, 3,
        booleanArrayOf(true, false, true, false, true, false, true, true, false), null,
    )

    /** A non-square 2-D matrix of [width] × [height] whose module (x, y) is dark when (x·7 + y·3) % 5 < 2. */
    fun pattern(width: Int, height: Int, format: BarcodeFormat = BarcodeFormat.PDF_417): BarcodeMatrix =
        barcodeMatrixOf(format, width, height, BooleanArray(width * height) { i -> ((i % width) * 7 + (i / width) * 3) % 5 < 2 }, null)
}
