package com.mena97villalobos.scanner.encoding.datamatrix

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.datamatrix.DataMatrixWriter
import com.google.zxing.datamatrix.encoder.DefaultPlacement
import com.google.zxing.datamatrix.encoder.ErrorCorrection
import com.google.zxing.datamatrix.encoder.HighLevelEncoder
import com.google.zxing.datamatrix.encoder.SymbolInfo
import com.google.zxing.datamatrix.encoder.SymbolShapeHint
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.DataMatrixShape
import com.mena97villalobos.scanner.testing.ZxingOracle
import java.lang.reflect.Method

/**
 * ZXing 3.5.4's Data Matrix writer as the parity reference, step by step, so that the 144×144
 * symbol can be compared after applying the EC rotation (spec B.3 #1) to ZXing's codewords.
 */
internal object DataMatrixZxingReference {

    /** What ZXing did with one input. */
    sealed interface Outcome {
        /** ZXing encoded it: [codewords] are its high-level output, [matrix] the symbol (144×144 rotated). */
        class Encoded(val codewords: IntArray, val symbolInfo: SymbolInfo, val matrix: BitMatrix) : Outcome

        /**
         * ZXing found no symbol big enough ("Can't find a symbol arrangement"), or its Base 256
         * encoder threw IllegalStateException "Message length not in valid ranges": a run of 1,556
         * bytes right after the latch with more data to follow, which needs 1,559 codewords and
         * so never fits either.
         */
        data object TooLong : Outcome

        /** ZXing threw "Illegal character" from its X12 or EDIFACT encoder (fixed by the look-ahead veto). */
        data object IllegalCharacter : Outcome
    }

    /** The ZXing shape hint for each public shape: SQUARE ↔ FORCE_SQUARE, RECTANGLE ↔ FORCE_RECTANGLE, ANY ↔ FORCE_NONE. */
    fun hint(shape: DataMatrixShape): SymbolShapeHint = when (shape) {
        DataMatrixShape.SQUARE -> SymbolShapeHint.FORCE_SQUARE
        DataMatrixShape.RECTANGLE -> SymbolShapeHint.FORCE_RECTANGLE
        DataMatrixShape.ANY -> SymbolShapeHint.FORCE_NONE
    }

    /**
     * Encodes [latin1] (chars U+0000..U+00FF) with ZXing's non-minimal encoder:
     * `HighLevelEncoder` → `SymbolInfo.lookup` → `ErrorCorrection.encodeECC200` → (144×144: rotate
     * the EC part by two blocks unless [rotate144] is `false`) → `DefaultPlacement` →
     * `DataMatrixWriter.encodeLowLevel` (private, called by reflection).
     */
    fun encode(latin1: String, shape: DataMatrixShape, rotate144: Boolean = true): Outcome {
        val hint = hint(shape)
        val encoded = try {
            HighLevelEncoder.encodeHighLevel(latin1, hint, null, null)
        } catch (e: IllegalArgumentException) {
            val message = e.message.orEmpty()
            return when {
                message.startsWith("Can't find a symbol arrangement") -> Outcome.TooLong
                message.startsWith("Illegal character") -> Outcome.IllegalCharacter
                else -> throw e
            }
        } catch (e: IllegalStateException) {
            if (e.message.orEmpty().startsWith("Message length not in valid ranges")) return Outcome.TooLong
            throw e
        }
        val symbolInfo = SymbolInfo.lookup(encoded.length, hint, null, null, true)
        var codewords = ErrorCorrection.encodeECC200(encoded, symbolInfo)
        if (rotate144 && symbolInfo.symbolWidth == 144) codewords = rotate144(codewords, symbolInfo.dataCapacity)
        val placement = DefaultPlacement(codewords, symbolInfo.symbolDataWidth, symbolInfo.symbolDataHeight)
        placement.place()
        val matrix = encodeLowLevel.invoke(null, placement, symbolInfo, 0, 0) as BitMatrix
        return Outcome.Encoded(IntArray(encoded.length) { encoded[it].code }, symbolInfo, matrix)
    }

    /** `DataMatrixWriter().encode(latin1, DATA_MATRIX, 0, 0, {DATA_MATRIX_SHAPE})`, the public writer. */
    fun writerEncode(latin1: String, shape: DataMatrixShape): BitMatrix =
        DataMatrixWriter().encode(latin1, BarcodeFormat.DATA_MATRIX, 0, 0, mapOf(EncodeHintType.DATA_MATRIX_SHAPE to hint(shape)))

    /** Moves EC codeword i of block b from `d + 10i + b` (ZXing 3.5.4) to `d + 10i + (b + 2) mod 10`. */
    fun rotate144(codewords: String, dataCapacity: Int): String {
        val source = codewords.toCharArray()
        val rotated = source.copyOf()
        for (i in 0 until 62) {
            for (b in 0 until 10) rotated[dataCapacity + 10 * i + (b + 2) % 10] = source[dataCapacity + 10 * i + b]
        }
        return String(rotated)
    }

    /** [symbol] as a [BitMatrix], one pixel per module, no margin. */
    fun toBitMatrix(symbol: DmSymbol): BitMatrix {
        val width = symbol.symbolInfo.symbolWidth
        val bits = BitMatrix(width, symbol.symbolInfo.symbolHeight)
        for (y in 0 until bits.height) for (x in 0 until width) if (symbol.modules[y * width + x]) bits.set(x, y)
        return bits
    }

    /**
     * Decodes [matrix] through ZXing's real detector (`MultiFormatReader`, no `PURE_BARCODE`,
     * `TRY_HARDER`) at 4 px per module, the scale `ZxingOracle`'s detector path also uses (at 3 px
     * ZXing's Data Matrix detector misses about 1 % of valid symbols). Unlike that path it has no
     * size limit, so it also covers symbols above `ZxingOracle.DETECTOR_PATH_MAX_MODULES`.
     */
    fun decodeWithDetector(matrix: BarcodeMatrix): Result {
        val raster = ZxingOracle.rasterize(matrix, 4)
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(raster.width, raster.height, raster.argb)))
        val hints = mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.DATA_MATRIX),
            DecodeHintType.TRY_HARDER to true,
        )
        return MultiFormatReader().decode(bitmap, hints)
    }

    private val encodeLowLevel: Method by lazy {
        DataMatrixWriter::class.java.getDeclaredMethod(
            "encodeLowLevel", DefaultPlacement::class.java, SymbolInfo::class.java,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }
    }
}
