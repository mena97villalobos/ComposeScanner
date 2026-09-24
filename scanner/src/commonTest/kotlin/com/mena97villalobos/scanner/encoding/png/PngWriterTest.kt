// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeScaling
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encoding.barcodeMatrixOf
import com.mena97villalobos.scanner.encoding.raster.MAX_RASTER_SIDE_PX
import com.mena97villalobos.scanner.encoding.raster.rasterGeometry
import com.mena97villalobos.scanner.encoding.raster.rasterize
import com.mena97villalobos.scanner.encoding.raster.referenceDark
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.withSeed
import com.mena97villalobos.scanner.toPng
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Structure, colours, pixels, coercion and determinism of `toPng`, read back with the test-side decoder. */
class PngWriterTest {

    private val qr = KnownSymbols.qrAbcdefH

    /** Decodes [png] and asserts that every pixel is [style]'s dark or light colour as [matrix] says. */
    private fun assertPixels(png: ByteArray, matrix: BarcodeMatrix, module: Int, style: BarcodeStyle, barHeight: Int?, label: String) {
        val decoded = decodeTestPng(png)
        val geometry = rasterGeometry(matrix, module, style.quietZone, barHeight)
        assertEquals(geometry.widthPx to geometry.heightPx, decoded.width to decoded.height, "$label: size")
        val dark = darkArgb(style)
        val light = lightArgb(style)
        for (y in 0 until decoded.height) {
            for (x in 0 until decoded.width) {
                val expected = if (referenceDark(matrix, geometry, x, y)) dark else light
                if (decoded.argb(x, y) != expected) {
                    throw AssertionError("$label: pixel ($x, $y) is ${decoded.argb(x, y).toUInt().toString(16)}, expected ${expected.toUInt().toString(16)}")
                }
            }
        }
    }

    private fun ihdrSize(png: ByteArray): Pair<Int, Int> {
        val ihdr = readPngChunks(png).first()
        assertEquals("IHDR", ihdr.type)
        return readIntBigEndian(ihdr.data, 0) to readIntBigEndian(ihdr.data, 4)
    }

    @Test
    fun layoutOfAnOpaquePng() {
        val png = qr.toPng()
        val chunks = readPngChunks(png)
        assertEquals(listOf("IHDR", "PLTE", "IDAT", "IEND"), chunks.map { it.type })
        for (chunk in chunks) assertEquals(chunk.computedCrc, chunk.storedCrc, "CRC of ${chunk.type}")
        assertEquals("000000E8000000E80103000000", chunks[0].data.toHex(), "232 × 232, 1-bit indexed, no interlace")
        assertEquals("FFFFFF000000", chunks[1].data.toHex(), "background at index 0, foreground at index 1")
        assertEquals(0, chunks[3].data.size)
        assertEquals(0xAE426082.toInt(), chunks[3].storedCrc)
        assertTrue(png.copyOf(8).contentEquals(EXPECTED_PNG_SIGNATURE))
    }

    @Test
    fun transparentBackgroundWritesTrns() {
        val chunks = readPngChunks(qr.toPng(2, PngGoldenCases.transparentStyle))
        assertEquals(listOf("IHDR", "PLTE", "tRNS", "IDAT", "IEND"), chunks.map { it.type })
        assertEquals("000000000000", chunks[1].data.toHex(), "Color.Transparent is transparent black")
        assertEquals("00FF", chunks[2].data.toHex(), "one alpha per palette entry")
    }

    @Test
    fun translucentForegroundIsBlendedOverAnOpaqueBackground() {
        val chunks = readPngChunks(qr.toPng(2, PngGoldenCases.translucentForegroundStyle))
        // 0x801B1B1F over 0xFFFFF8E1: (0x1B·128·255 + 0xFF·255·127) / 255² = 140.55 → 0x8D, and so on.
        assertEquals("FFF8E18D8980", chunks.single { it.type == "PLTE" }.data.toHex())
        assertNull(chunks.firstOrNull { it.type == "tRNS" }, "an opaque background gives an opaque image")
    }

    @Test
    fun translucentBackgroundWritesTrns() {
        val chunks = readPngChunks(qr.toPng(2, PngGoldenCases.translucentBackgroundStyle))
        // Alpha 128 + 128·127/255 = 191.75 → 0xC0; red (0x1B·128·255 + 0xFF·128·127) / (191.75·255) = 102.8 → 0x67.
        assertEquals("FFF8E167645F", chunks.single { it.type == "PLTE" }.data.toHex())
        assertEquals("80C0", chunks.single { it.type == "tRNS" }.data.toHex())
    }

    @Test
    fun sourceOverKnownAnswers() {
        assertEquals(0xFF8D8980.toInt(), sourceOver(0x801B1B1F.toInt(), 0xFFFFF8E1.toInt()))
        assertEquals(0xC067645F.toInt(), sourceOver(0x801B1B1F.toInt(), 0x80FFF8E1.toInt()))
        assertEquals(0xFF123456.toInt(), sourceOver(0xFF123456.toInt(), 0x80ABCDEF.toInt()), "an opaque foreground is unchanged")
        assertEquals(0x40123456, sourceOver(0x40123456, 0x00ABCDEF), "so is any foreground over a transparent background")
        assertEquals(0x80ABCDEF.toInt(), sourceOver(0x00123456, 0x80ABCDEF.toInt()), "a transparent foreground gives the background")
        assertEquals(0x00ABCDEF, sourceOver(0x00123456, 0x00ABCDEF), "nothing over nothing")
        assertEquals(0xFF808080.toInt(), sourceOver(0x80FFFFFF.toInt(), 0xFF000000.toInt()), "128/255 of white over black: 128.0 → 0x80")
    }

    @Test
    fun sourceOverMatchesTheReference() {
        withSeed(0x5EED_0BE2L) { inputs ->
            for (foregroundAlpha in 0..255) {
                for (backgroundAlpha in 0..255) {
                    val foreground = (foregroundAlpha shl 24) or (inputs.random.nextInt() and 0xFFFFFF)
                    val background = (backgroundAlpha shl 24) or (inputs.random.nextInt() and 0xFFFFFF)
                    val expected = referenceSourceOver(foreground, background)
                    val actual = sourceOver(foreground, background)
                    if (actual != expected) {
                        throw AssertionError(
                            "${foreground.toUInt().toString(16)} over ${background.toUInt().toString(16)}: " +
                                "${actual.toUInt().toString(16)}, expected ${expected.toUInt().toString(16)}",
                        )
                    }
                }
            }
        }
    }

    /** The blend is Compose's own definition of drawing one colour over another, to within rounding. */
    @Test
    fun sourceOverMatchesComposeCompositeOver() {
        withSeed(0x5EED_0BE3L) { inputs ->
            repeat(5_000) {
                val foreground = inputs.random.nextInt()
                val background = inputs.random.nextInt()
                val ours = sourceOver(foreground, background)
                val compose = Color(foreground).compositeOver(Color(background)).toArgb()
                val label = "${foreground.toUInt().toString(16)} over ${background.toUInt().toString(16)}: " +
                    "${ours.toUInt().toString(16)} vs Compose ${compose.toUInt().toString(16)}"
                assertTrue(abs((ours ushr 24) - (compose ushr 24)) <= 1, label)
                if (compose ushr 24 != 0) {
                    for (shift in listOf(16, 8, 0)) {
                        assertTrue(abs(((ours shr shift) and 0xFF) - ((compose shr shift) and 0xFF)) <= 1, label)
                    }
                }
            }
        }
    }

    @Test
    fun opaqueColoursWriteNoTrns() {
        val style = BarcodeStyle(foreground = Color(0xFF0D47A1), background = Color(0xFFFFFDE7))
        val chunks = readPngChunks(qr.toPng(1, style))
        assertNull(chunks.firstOrNull { it.type == "tRNS" })
        assertEquals("FFFDE70D47A1", chunks.single { it.type == "PLTE" }.data.toHex())
    }

    @Test
    fun coloursInOtherColourSpacesAreWrittenAsSrgb() {
        val p3Red = Color(1f, 0f, 0f, 1f, ColorSpaces.DisplayP3)
        val png = decodeTestPng(qr.toPng(1, BarcodeStyle(foreground = p3Red)))
        val srgb = p3Red.toArgb()
        assertEquals(srgb, png.palette[1])
        assertEquals(0xFF, srgb ushr 24)
        assertTrue((srgb shr 16 and 0xFF) == 0xFF && (srgb shr 8 and 0xFF) < 0x20, "P3 red clips to sRGB red: ${srgb.toUInt().toString(16)}")
    }

    @Test
    fun pixelsMatchTheMatrix() {
        val cases = listOf(
            Triple(qr, 1, BarcodeStyle.Default),
            Triple(qr, 3, BarcodeStyle(quietZone = 0)),
            Triple(PngTestSymbols.tiny(), 7, BarcodeStyle(quietZone = 1)),
            Triple(PngTestSymbols.pattern(13, 5), 2, PngGoldenCases.translucentForegroundStyle),
            Triple(PngTestSymbols.pattern(13, 5), 3, PngGoldenCases.translucentBackgroundStyle),
            Triple(PngTestSymbols.aztec.matrix, 4, PngGoldenCases.transparentStyle),
            Triple(KnownSymbols.ean13, 1, BarcodeStyle.Default),
            Triple(PngTestSymbols.codabar.matrix, 2, BarcodeStyle(quietZone = 0, scaling = BarcodeScaling.FILL)),
        )
        for ((matrix, module, style) in cases) {
            for (barHeight in listOf(null, 3)) {
                val label = "$matrix module=$module style=$style barHeight=$barHeight"
                assertPixels(matrix.toPng(module, style, barHeight), matrix, module, style, barHeight, label)
            }
        }
    }

    @Test
    fun randomMatricesAndStylesRoundTrip() {
        withSeed(0x5EED_0B06L) { inputs ->
            repeat(40) {
                val linear = inputs.random.nextBoolean()
                val format = if (linear) inputs.pick(BarcodeFormat.all1D.toList()) else inputs.pick(BarcodeFormat.all2D.toList())
                val width = inputs.int(1..if (linear) 120 else 40)
                val height = if (linear) 1 else inputs.int(1..40)
                val matrix = barcodeMatrixOf(format, width, height, BooleanArray(width * height) { inputs.random.nextBoolean() }, null)
                val module = inputs.int(-1..5)
                val quietZone = if (inputs.random.nextBoolean()) null else inputs.int(-2..6)
                val barHeight = if (inputs.random.nextBoolean()) null else inputs.int(-1..40)
                val style = BarcodeStyle(
                    foreground = Color(inputs.random.nextInt()),
                    background = Color(inputs.random.nextInt()),
                    quietZone = quietZone,
                )
                assertPixels(matrix.toPng(module, style, barHeight), matrix, module, style, barHeight, "$matrix module=$module $style barHeight=$barHeight")
            }
        }
    }

    @Test
    fun idatHoldsTheRasterRowsWithFilterNone() {
        val raster = rasterize(PngTestSymbols.pdf417.matrix, 3, BarcodeStyle.Default, null)
        val png = decodeTestPng(PngTestSymbols.pdf417.matrix.toPng(3))
        val stride = raster.rowBytes + 1
        for (y in 0 until raster.height) {
            assertEquals(0, png.scanlines[y * stride].toInt(), "filter byte of row $y")
            assertContentEquals(raster.packedRow(y), png.scanlines.copyOfRange(y * stride + 1, (y + 1) * stride), "row $y")
        }
    }

    @Test
    fun exportIsDeterministic() {
        assertContentEquals(qr.toPng(), qr.toPng())
        assertContentEquals(qr.toPng(), qr.toPng(8, BarcodeStyle.Default, null), "toPng() is toPng(8)")
        val copy = barcodeMatrixOf(BarcodeFormat.QR_CODE, qr.width, qr.height, BooleanArray(qr.width * qr.height) { qr[it % qr.width, it / qr.width] }, "ABCDEF")
        assertContentEquals(qr.toPng(5, PngGoldenCases.translucentBackgroundStyle), copy.toPng(5, PngGoldenCases.translucentBackgroundStyle))
        assertContentEquals(
            qr.toPng(2, BarcodeStyle(scaling = BarcodeScaling.WHOLE_PIXELS)),
            qr.toPng(2, BarcodeStyle(scaling = BarcodeScaling.FILL)),
            "scaling does not apply",
        )
    }

    @Test
    fun moduleSizeZeroGivesOne() {
        assertContentEquals(qr.toPng(1), qr.toPng(0))
        assertContentEquals(qr.toPng(1), qr.toPng(-5))
        assertEquals(29 to 29, ihdrSize(qr.toPng(0)))
        assertEquals(64 * 29 to 64 * 29, ihdrSize(qr.toPng(10_000)))
    }

    @Test
    fun largeRequestsAreClampedSoEachSideFitsTheLimit() {
        // Linear, 1000 modules tall: 10 000 → 64 → 16 px per module (16 000 px tall).
        val tall = KnownSymbols.ean13.toPng(10_000, BarcodeStyle.Default, 1000)
        assertEquals((11 + 95 + 7) * 16 to 16_000, ihdrSize(tall))
        // A huge quiet zone is capped at (16 384 − 21) / 2 = 8181 modules a side: 16 383 px.
        assertEquals(16_383 to 16_383, ihdrSize(qr.toPng(8, BarcodeStyle(quietZone = Int.MAX_VALUE), null)))
        // 16 384 × 16 384, the largest image the export writes: a 10 × 10 symbol and 8187 modules a side.
        val huge = PngTestSymbols.dataMatrix.matrix.toPng(8, BarcodeStyle(quietZone = Int.MAX_VALUE), null)
        assertEquals(MAX_RASTER_SIDE_PX to MAX_RASTER_SIDE_PX, ihdrSize(huge))
        // 33.5 MB of scanlines, nearly all zero: fixed Huffman's best is 13 bits per 258 bytes (≈ 211 KB).
        assertTrue(huge.size < 220_000, "mostly empty rows compress to the fixed-Huffman limit: ${huge.size} bytes")
        for (chunk in readPngChunks(huge)) assertEquals(chunk.computedCrc, chunk.storedCrc, "CRC of ${chunk.type}")
    }

    /**
     * Large exports keep the exact bytes they had when the writer compressed the scanlines from one
     * array (WP8 commit 8846ed5, size and CRC-32 of the whole file), so streaming them through the
     * sliding buffer changed nothing, on either platform.
     */
    @Test
    fun largeExportsAreByteForByteUnchangedByStreaming() {
        fun assertFile(png: ByteArray, size: Int, crc: Int, label: String) {
            assertEquals(size, png.size, "$label: size")
            assertEquals(crc, crc32(png), "$label: CRC-32 of the file")
        }
        assertFile(PngTestSymbols.pattern(17 * 30 + 69, 900).toPng(10_000), 233_854, 0x59BDA69E, "largest PDF417 at 18 px")
        assertFile(KnownSymbols.ean13.toPng(64, BarcodeStyle.Default, Int.MAX_VALUE), 2004, 0xD1C8B8AF.toInt(), "EAN-13, 16 384 px tall")
        assertFile(qr.toPng(64), 3962, 0x8EB5B583.toInt(), "QR at 64 px")
    }

    @Test
    fun scanlineSourceSuppliesFilteredRowsInAnyReadSize() {
        val matrices = listOf(qr, KnownSymbols.ean13, PngTestSymbols.tiny(), PngTestSymbols.pdf417.matrix)
        withSeed(0x5EED_5CA7L) { inputs ->
            for (matrix in matrices) {
                val raster = rasterize(matrix, inputs.int(1..5), BarcodeStyle.Default, null)
                val stride = raster.rowBytes + 1
                val expected = ByteArray(raster.height * stride)
                for (y in 0 until raster.height) raster.packedRow(y).copyInto(expected, y * stride + 1)
                val source = ScanlineSource(raster)
                val actual = ByteArray(expected.size + 16)
                var size = 0
                while (true) {
                    val count = source.read(actual, size, inputs.int(1..stride + 7))
                    if (count == 0) break
                    size += count
                }
                assertEquals(expected.size, size, "$matrix: total")
                assertContentEquals(expected, actual.copyOf(size), "$matrix")
                assertEquals(0, source.read(actual, 0, 8), "$matrix: exhausted")
            }
        }
    }

    @Test
    fun extremeArgumentsNeverThrow() {
        val matrices = listOf(qr, KnownSymbols.ean13, PngTestSymbols.tiny())
        val styles = listOf(
            BarcodeStyle.Default,
            BarcodeStyle(foreground = Color.Unspecified, background = Color.Unspecified),
            BarcodeStyle(quietZone = Int.MIN_VALUE),
            BarcodeStyle(foreground = Color.Transparent, background = Color.Transparent, quietZone = 0),
        )
        for (matrix in matrices) {
            for (module in listOf(Int.MIN_VALUE, -1, 0, 65, Int.MAX_VALUE)) {
                for (style in styles) {
                    for (barHeight in listOf(Int.MIN_VALUE, 0, null, 5)) {
                        val png = matrix.toPng(module, style, barHeight)
                        val (width, height) = ihdrSize(png)
                        // Full decodes of the few multi-megabyte images would only slow the suite down.
                        if (width.toLong() * height <= 1_000_000) {
                            decodeTestPng(png)
                        } else {
                            for (chunk in readPngChunks(png)) assertEquals(chunk.computedCrc, chunk.storedCrc)
                        }
                    }
                }
            }
        }
        val tallest = KnownSymbols.ean13.toPng(Int.MAX_VALUE, BarcodeStyle(quietZone = Int.MAX_VALUE), Int.MAX_VALUE)
        assertEquals(8144 * 2 + 95 to MAX_RASTER_SIDE_PX, ihdrSize(tallest))
    }
}
