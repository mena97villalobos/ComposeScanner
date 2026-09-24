// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

import androidx.compose.ui.graphics.Color
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.encoding.raster.MAX_RASTER_SIDE_PX
import com.mena97villalobos.scanner.encoding.raster.rasterGeometry
import com.mena97villalobos.scanner.encoding.raster.rasterize
import com.mena97villalobos.scanner.encoding.raster.referenceDark
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.withSeed
import com.mena97villalobos.scanner.toPng
import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import java.awt.image.IndexColorModel
import java.io.ByteArrayInputStream
import java.util.zip.Adler32
import java.util.zip.CRC32
import java.util.zip.Inflater
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The PNG export read back by the JDK: `javax.imageio` decodes every file and the pixels, alpha
 * included, equal the matrix; `java.util.zip` independently checks every chunk CRC, the zlib
 * stream and its Adler-32.
 */
class PngImageIoTest {

    /** A PNG export and the arguments that produced it. */
    private class Export(val matrix: BarcodeMatrix, val module: Int, val style: BarcodeStyle, val barHeight: Int?) {
        val png: ByteArray = matrix.toPng(module, style, barHeight)
        override fun toString(): String = "$matrix module=$module $style barHeight=$barHeight"
    }

    private fun read(png: ByteArray): BufferedImage =
        assertNotNull(ImageIO.read(ByteArrayInputStream(png)), "ImageIO found no PNG reader for the bytes")

    /** Decodes [export] with ImageIO and compares every pixel's ARGB with the matrix. */
    private fun assertImageIoPixels(export: Export) {
        val image = read(export.png)
        val geometry = rasterGeometry(export.matrix, export.module, export.style.quietZone, export.barHeight)
        assertEquals(geometry.widthPx to geometry.heightPx, image.width to image.height, "$export: size")
        val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
        val dark = darkArgb(export.style)
        val light = lightArgb(export.style)
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val expected = if (referenceDark(export.matrix, geometry, x, y)) dark else light
                val actual = pixels[y * image.width + x]
                if (actual != expected) {
                    throw AssertionError(
                        "$export: ImageIO pixel ($x, $y) is ${actual.toUInt().toString(16)}, expected ${expected.toUInt().toString(16)}",
                    )
                }
            }
        }
    }

    /** Checks [png]'s chunk CRCs with `java.util.zip.CRC32` and its IDAT with `Inflater` and `Adler32`. */
    private fun assertJavaZipAgrees(png: ByteArray, expectedScanlines: ByteArray, label: String) {
        var offset = 8
        val idat = java.io.ByteArrayOutputStream()
        while (offset < png.size) {
            val length = readIntBigEndian(png, offset)
            val crc = CRC32().apply { update(png, offset + 4, 4 + length) }
            assertEquals(crc.value.toInt(), readIntBigEndian(png, offset + 8 + length), "$label: CRC32 at $offset")
            val type = String(png, offset + 4, 4, Charsets.US_ASCII)
            if (type == "IDAT") idat.write(png, offset + 8, length)
            offset += 12 + length
        }
        val stream = idat.toByteArray()
        val inflater = Inflater()
        inflater.setInput(stream)
        val output = ByteArray(expectedScanlines.size + 1)
        val produced = inflater.inflate(output)
        assertTrue(inflater.finished(), "$label: zlib stream finished")
        assertEquals(0, inflater.remaining, "$label: bytes after the zlib stream")
        inflater.end()
        assertEquals(expectedScanlines.size, produced, "$label: inflated size")
        assertContentEquals(expectedScanlines, output.copyOf(produced), "$label: scanlines")
        val adler = Adler32().apply { update(expectedScanlines) }
        assertEquals(adler.value.toInt(), readIntBigEndian(stream, stream.size - 4), "$label: Adler-32")
    }

    /** The filtered scanlines of [export], built from the matrix without the writer. */
    private fun referenceScanlines(export: Export): ByteArray {
        val geometry = rasterGeometry(export.matrix, export.module, export.style.quietZone, export.barHeight)
        val rowBytes = (geometry.widthPx + 7) / 8
        val scanlines = ByteArray(geometry.heightPx * (rowBytes + 1))
        for (y in 0 until geometry.heightPx) {
            for (x in 0 until geometry.widthPx) {
                if (referenceDark(export.matrix, geometry, x, y)) {
                    val index = y * (rowBytes + 1) + 1 + x / 8
                    scanlines[index] = (scanlines[index].toInt() or (0x80 ushr (x % 8))).toByte()
                }
            }
        }
        return scanlines
    }

    @Test
    fun goldenCasesDecodeWithImageIo() {
        for (case in PngGoldenCases.all) {
            val export = Export(case.matrix, case.moduleSizePx ?: 8, case.style, case.barHeight)
            assertContentEquals(case.render(), export.png, "$case")
            assertImageIoPixels(export)
            assertJavaZipAgrees(export.png, referenceScanlines(export), case.name)
        }
    }

    @Test
    fun imageIoSeesATwoEntryPalette() {
        val opaque = read(KnownSymbols.qrAbcdefH.toPng(1))
        assertEquals(BufferedImage.TYPE_BYTE_BINARY, opaque.type)
        val opaqueModel = opaque.colorModel as IndexColorModel
        assertEquals(2, opaqueModel.mapSize)
        assertEquals(1, opaqueModel.pixelSize)
        assertEquals(0xFFFFFFFF.toInt(), opaqueModel.getRGB(0))
        assertEquals(0xFF000000.toInt(), opaqueModel.getRGB(1))
        assertTrue(!opaqueModel.hasAlpha(), "no tRNS, no alpha")

        val blended = read(KnownSymbols.qrAbcdefH.toPng(1, PngGoldenCases.translucentForegroundStyle))
        val blendedModel = blended.colorModel as IndexColorModel
        assertTrue(!blendedModel.hasAlpha(), "a translucent foreground on an opaque background is blended: no alpha")
        assertEquals(0xFFFFF8E1.toInt(), blendedModel.getRGB(0))
        assertEquals(0xFF8D8980.toInt(), blendedModel.getRGB(1))

        val translucent = read(KnownSymbols.qrAbcdefH.toPng(1, PngGoldenCases.translucentBackgroundStyle))
        val model = translucent.colorModel as IndexColorModel
        assertTrue(model.hasAlpha(), "tRNS gives the palette alpha")
        assertEquals(0x80FFF8E1.toInt(), model.getRGB(0))
        assertEquals(0xC067645F.toInt(), model.getRGB(1))
    }

    @Test
    fun seededMatricesAndStylesDecodeWithImageIo() {
        withSeed(0x5EED_1110L) { inputs ->
            repeat(150) {
                val linear = inputs.random.nextBoolean()
                val format = inputs.pick(if (linear) BarcodeFormat.all1D else BarcodeFormat.all2D)
                val width = inputs.int(1..if (linear) 150 else 50)
                val height = if (linear) 1 else inputs.int(1..50)
                val matrix = barcodeMatrixOf(format, width, height, BooleanArray(width * height) { inputs.random.nextBoolean() }, null)
                val style = BarcodeStyle(
                    foreground = Color(if (inputs.random.nextBoolean()) inputs.random.nextInt() else inputs.random.nextInt() or (0xFF shl 24)),
                    background = Color(if (inputs.random.nextBoolean()) inputs.random.nextInt() else inputs.random.nextInt() or (0xFF shl 24)),
                    quietZone = if (inputs.random.nextBoolean()) null else inputs.int(-3..8),
                )
                val export = Export(matrix, inputs.int(-1..6), style, if (inputs.random.nextBoolean()) null else inputs.int(-2..50))
                assertImageIoPixels(export)
                assertJavaZipAgrees(export.png, referenceScanlines(export), export.toString())
            }
        }
    }

    @Test
    fun theLargestImagesDecode() {
        // The largest PDF417 symbol at the largest module size: 10 000 → 64 → 18 px per module.
        val pdf = PngTestSymbols.pattern(17 * 30 + 69, 900)
        assertLargeImage(Export(pdf, 10_000, BarcodeStyle.Default, null), 583 * 18, 904 * 18)
        // A huge quiet zone: capped at 8181 modules a side for QR (16 383 px), 8187 for a 10 × 10
        // Data Matrix (exactly 16 384 px).
        assertLargeImage(Export(KnownSymbols.qrAbcdefH, 8, BarcodeStyle(quietZone = Int.MAX_VALUE), null), 16_383, 16_383)
        assertLargeImage(Export(PngTestSymbols.dataMatrix.matrix, 8, BarcodeStyle(quietZone = Int.MAX_VALUE), null), MAX_RASTER_SIDE_PX, MAX_RASTER_SIDE_PX)
        // A huge bar height.
        assertLargeImage(Export(KnownSymbols.ean13, 64, BarcodeStyle.Default, Int.MAX_VALUE), 113, MAX_RASTER_SIDE_PX)
    }

    /** Decodes a large export and compares ImageIO's packed 1-bit rows with the rasteriser, plus a grid of pixels with the matrix. */
    private fun assertLargeImage(export: Export, width: Int, height: Int) {
        val image = read(export.png)
        assertEquals(width to height, image.width to image.height, "$export: size")
        assertEquals(BufferedImage.TYPE_BYTE_BINARY, image.type)
        val data = (image.raster.dataBuffer as DataBufferByte).data
        val raster = rasterize(export.matrix, export.module, export.style, export.barHeight)
        val stride = raster.rowBytes
        for (y in 0 until height) {
            val row = raster.packedRow(y)
            for (i in 0 until stride) {
                if (data[y * stride + i] != row[i]) throw AssertionError("$export: byte $i of row $y")
            }
        }
        val geometry = raster.geometry
        for (y in 0 until height step 97) {
            for (x in 0 until width step 89) {
                val expected = if (referenceDark(export.matrix, geometry, x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                assertEquals(expected, image.getRGB(x, y), "$export: pixel ($x, $y)")
            }
        }
        println("PNG of $export: ${width}x$height px in ${export.png.size} bytes")
    }
}
