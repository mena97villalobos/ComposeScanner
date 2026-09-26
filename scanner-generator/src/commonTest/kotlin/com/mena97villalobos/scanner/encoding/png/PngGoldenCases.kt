// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

import androidx.compose.ui.graphics.Color
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encoding.raster.RasterGeometry
import com.mena97villalobos.scanner.encoding.raster.rasterGeometry
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.toPng

/**
 * The inputs of the byte-for-byte PNG goldens in [PngGoldens]. `PngGoldenDump` (a JVM host test)
 * regenerates `build/goldens/PngGoldens.kt` from them after the JVM checks have passed.
 */
object PngGoldenCases {

    /**
     * One golden: [matrix] exported with [moduleSizePx], [style] and [barHeight], or with the
     * zero-argument `toPng()` when [moduleSizePx] is `null`.
     */
    class Case(
        val name: String,
        val matrix: BarcodeMatrix,
        val moduleSizePx: Int?,
        val style: BarcodeStyle = BarcodeStyle.Default,
        val barHeight: Int? = null,
    ) {
        /** Runs the export under test. */
        fun render(): ByteArray = if (moduleSizePx == null) matrix.toPng() else matrix.toPng(moduleSizePx, style, barHeight)

        /** The pixel layout the export must have. */
        internal fun geometry(): RasterGeometry = rasterGeometry(matrix, moduleSizePx ?: 8, style.quietZone, barHeight)

        override fun toString(): String = name
    }

    /**
     * A dark grey at alpha 0x80 on an opaque light yellow: the dark modules are the opaque blend
     * (0xFF8D8980), so the file has no `tRNS`.
     */
    val translucentForegroundStyle: BarcodeStyle =
        BarcodeStyle(foreground = Color(0x801B1B1F), background = Color(0xFFFFF8E1), quietZone = 1)

    /**
     * The same grey on the light yellow at alpha 0x80: both palette entries are translucent, to
     * exercise `tRNS` with a non-trivial palette (the dark modules blend to 0xC067645F).
     */
    val translucentBackgroundStyle: BarcodeStyle =
        BarcodeStyle(foreground = Color(0x801B1B1F), background = Color(0x80FFF8E1), quietZone = 1)

    /** Black on a fully transparent background. */
    val transparentStyle: BarcodeStyle = BarcodeStyle(background = Color.Transparent)

    /** Every golden case. */
    val all: List<Case> = listOf(
        Case("tiny3x3Module1NoQuietZone", PngTestSymbols.tiny(), 1, BarcodeStyle(quietZone = 0)),
        Case("qrModule1", KnownSymbols.qrAbcdefH, 1),
        Case("qrModule3", KnownSymbols.qrAbcdefH, 3),
        Case("qrDefaults", KnownSymbols.qrAbcdefH, null),
        Case("ean13Module2", KnownSymbols.ean13, 2),
        Case("ean13Module1BarHeight10QuietZone3", KnownSymbols.ean13, 1, BarcodeStyle(quietZone = 3), barHeight = 10),
        Case("qrTransparentBackground", KnownSymbols.qrAbcdefH, 2, transparentStyle),
        Case("qrTranslucentForeground", KnownSymbols.qrAbcdefH, 2, translucentForegroundStyle),
        Case("qrTranslucentBackground", KnownSymbols.qrAbcdefH, 2, translucentBackgroundStyle),
        Case("pdf417Module2", PngTestSymbols.pdf417.matrix, 2),
        Case("aztecModule5NegativeQuietZone", PngTestSymbols.aztec.matrix, 5, BarcodeStyle(quietZone = -4)),
    )
}
