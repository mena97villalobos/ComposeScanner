// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.png

import com.mena97villalobos.scanner.encoding.raster.Raster

/** The 8-byte PNG file signature (ISO/IEC 15948 §5.2). */
private val PNG_SIGNATURE: ByteArray = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

/** IHDR bit depth: one bit per pixel. */
internal const val PNG_BIT_DEPTH: Int = 1

/** IHDR colour type 3: indexed colour, with the palette in PLTE. */
internal const val PNG_COLOR_TYPE_INDEXED: Int = 3

/** Palette index of the light modules and the quiet zone (a clear bit in the [Raster]). */
internal const val PNG_BACKGROUND_INDEX: Int = 0

/** Palette index of the dark modules (a set bit in the [Raster]). */
internal const val PNG_FOREGROUND_INDEX: Int = 1

/**
 * Encodes [raster] as a PNG file (ISO/IEC 15948): signature, `IHDR` (1-bit indexed colour, no
 * interlace), `PLTE` with [backgroundArgb] at index 0 and [foregroundArgb] drawn over it
 * ([sourceOver]) at index 1, `tRNS` with the two alphas when either is below 255 (which happens
 * exactly when the background is not opaque), one `IDAT` holding the [zlibCompress]ed scanlines
 * (each with filter type 0, None), and `IEND`. Every chunk ends with its [crc32].
 *
 * The scanlines are streamed from the raster into the compressor ([ScanlineSource]), so the
 * uncompressed image, up to 33.5 MB at 16 384 × 16 384 px, is never held in memory.
 *
 * No other chunk is written (no gamma, colour-space or time chunk), so the output depends only on
 * the arguments: the same raster and colours give the same bytes on every platform.
 *
 * @param foregroundArgb the sRGB colour of dark modules as `0xAARRGGBB`, as the style gives it.
 * @param backgroundArgb the sRGB colour of light modules and the quiet zone as `0xAARRGGBB`.
 * @return the bytes of the PNG file.
 */
internal fun encodePng(raster: Raster, foregroundArgb: Int, backgroundArgb: Int): ByteArray {
    val stride = raster.rowBytes + 1
    // The row repeats that come from whole-pixel modules are left to the compressor's
    // repeat-distance candidate.
    val scanlineBytes = raster.height.toLong() * stride
    val idat = zlibCompress(
        ScanlineSource(raster),
        repeatDistance = stride,
        initialCapacity = minOf(scanlineBytes / 16 + 64, MAX_INITIAL_IDAT_CAPACITY.toLong()).toInt(),
    )

    val ihdr = ByteArray(13)
    ihdr.putIntBigEndian(0, raster.width)
    ihdr.putIntBigEndian(4, raster.height)
    ihdr[8] = PNG_BIT_DEPTH.toByte()
    ihdr[9] = PNG_COLOR_TYPE_INDEXED.toByte()
    // Bytes 10..12 stay 0: compression method 0 (zlib), filter method 0, interlace method 0 (none).

    val darkArgb = sourceOver(foregroundArgb, backgroundArgb)
    val plte = ByteArray(6)
    plte.putRgb(PNG_BACKGROUND_INDEX * 3, backgroundArgb)
    plte.putRgb(PNG_FOREGROUND_INDEX * 3, darkArgb)

    val backgroundAlpha = backgroundArgb ushr 24
    val darkAlpha = darkArgb ushr 24
    val trns = if (backgroundAlpha < 255 || darkAlpha < 255) {
        byteArrayOf(backgroundAlpha.toByte(), darkAlpha.toByte())
    } else {
        null
    }

    val chunks = buildList {
        add("IHDR" to ihdr)
        add("PLTE" to plte)
        if (trns != null) add("tRNS" to trns)
        add("IDAT" to idat)
        add("IEND" to ByteArray(0))
    }
    val output = ByteArray(PNG_SIGNATURE.size + chunks.sumOf { (_, data) -> CHUNK_OVERHEAD + data.size })
    PNG_SIGNATURE.copyInto(output)
    var offset = PNG_SIGNATURE.size
    for ((type, data) in chunks) offset = output.putChunk(offset, type, data)
    return output
}

/** Starting size of the compressed-data buffer at most (it grows as needed): the largest images compress to about 230 KB. */
private const val MAX_INITIAL_IDAT_CAPACITY = 256 * 1024

/**
 * The colour of a dark module: [foregroundArgb] drawn over [backgroundArgb] with source-over
 * blending, as `drawBarcode` paints the background and then the foreground (so `toImageBitmap` and
 * `toSvg` show the same colour). Straight (not premultiplied) 8-bit sRGB, each channel rounded to
 * the nearest value, half up. An opaque foreground is returned unchanged, and so is any foreground
 * over a fully transparent background; a fully transparent foreground gives the background.
 *
 * With αf and αb the alphas as fractions: α = αf + αb(1 − αf) and each channel is
 * (cf·αf + cb·αb(1 − αf)) / α. Computed here in integers scaled by 255², so it is exact and the
 * same on every platform.
 */
internal fun sourceOver(foregroundArgb: Int, backgroundArgb: Int): Int {
    val foregroundAlpha = foregroundArgb ushr 24
    val backgroundAlpha = backgroundArgb ushr 24
    val foregroundWeight = foregroundAlpha * 255
    val backgroundWeight = backgroundAlpha * (255 - foregroundAlpha)
    val total = foregroundWeight + backgroundWeight // the result's alpha × 255²
    if (total == 0) return backgroundArgb
    val alpha = (total + 127) / 255
    var argb = alpha shl 24
    for (shift in intArrayOf(16, 8, 0)) {
        val weighted = ((foregroundArgb ushr shift) and 0xFF) * foregroundWeight +
            ((backgroundArgb ushr shift) and 0xFF) * backgroundWeight
        argb = argb or (((2 * weighted + total) / (2 * total)) shl shift)
    }
    return argb
}

/**
 * The PNG scanlines of [raster] as a [ByteSource], produced row by row as the compressor reads
 * them: each scanline is the filter-type byte 0 (None) followed by the row's packed bytes.
 */
internal class ScanlineSource(private val raster: Raster) : ByteSource {
    private val stride = raster.rowBytes + 1
    private var row = 0
    private var column = 0 // position in the current scanline; 0 is the filter-type byte

    override fun read(destination: ByteArray, offset: Int, length: Int): Int {
        var copied = 0
        while (copied < length && row < raster.height) {
            if (column == 0) {
                destination[offset + copied] = 0
                copied++
                column = 1
            } else {
                val count = minOf(length - copied, stride - column)
                raster.copyRowInto(row, destination, offset + copied, column - 1, column - 1 + count)
                copied += count
                column += count
            }
            if (column == stride) {
                column = 0
                row++
            }
        }
        return copied
    }
}

/** Length, type and CRC fields around each chunk's data. */
private const val CHUNK_OVERHEAD = 12

/** Writes one chunk at [offset] (length, 4-letter [type], [data], CRC-32 of type and data) and returns the offset after it. */
private fun ByteArray.putChunk(offset: Int, type: String, data: ByteArray): Int {
    putIntBigEndian(offset, data.size)
    val typeStart = offset + 4
    for (i in 0 until 4) this[typeStart + i] = type[i].code.toByte()
    data.copyInto(this, typeStart + 4)
    val crcStart = typeStart + 4 + data.size
    putIntBigEndian(crcStart, crc32(this, typeStart, 4 + data.size))
    return crcStart + 4
}

private fun ByteArray.putIntBigEndian(offset: Int, value: Int) {
    this[offset] = (value ushr 24).toByte()
    this[offset + 1] = (value ushr 16).toByte()
    this[offset + 2] = (value ushr 8).toByte()
    this[offset + 3] = value.toByte()
}

private fun ByteArray.putRgb(offset: Int, argb: Int) {
    this[offset] = (argb ushr 16).toByte()
    this[offset + 1] = (argb ushr 8).toByte()
    this[offset + 2] = argb.toByte()
}
