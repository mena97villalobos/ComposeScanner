// Original code: not derived from ZXing.
@file:OptIn(ExperimentalForeignApi::class)

package com.mena97villalobos.scanner.encoding.png

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextGetBytesPerRow
import platform.CoreGraphics.CGBitmapContextGetData
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceGetBaseColorSpace
import platform.CoreGraphics.CGColorSpaceGetModel
import platform.CoreGraphics.CGColorSpaceRef
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGDataProviderCopyData
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetAlphaInfo
import platform.CoreGraphics.CGImageGetBitmapInfo
import platform.CoreGraphics.CGImageGetBitsPerComponent
import platform.CoreGraphics.CGImageGetBitsPerPixel
import platform.CoreGraphics.CGImageGetBytesPerRow
import platform.CoreGraphics.CGImageGetColorSpace
import platform.CoreGraphics.CGImageGetDataProvider
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGBitmapByteOrderDefault
import platform.CoreGraphics.kCGBitmapByteOrderMask
import platform.CoreGraphics.kCGColorSpaceModelIndexed
import platform.CoreGraphics.kCGColorSpaceModelRGB
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceGetCount
import kotlin.test.fail

/**
 * A PNG decoded by Apple's ImageIO.
 *
 * @property width width in pixels.
 * @property height height in pixels.
 * @property argb every pixel as `0xAARRGGBB`, row-major; colour channels are premultiplied by
 *   alpha when [premultiplied] is `true`.
 * @property premultiplied whether the colour channels are premultiplied.
 * @property format how ImageIO laid out the decoded image, for failure messages and the report.
 */
class DecodedImage(val width: Int, val height: Int, val argb: IntArray, val premultiplied: Boolean, val format: String)

/** Decodes [png] with `CGImageSourceCreateWithData` into a [CGImageRef] the caller releases, or `null`. */
fun cgImageFromPng(png: ByteArray): CGImageRef? {
    val data = png.usePinned { pinned ->
        CFDataCreate(null, pinned.addressOf(0).reinterpret<UByteVar>(), png.size.toLong())
    } ?: return null
    try {
        val source = CGImageSourceCreateWithData(data, null) ?: return null
        try {
            if (CGImageSourceGetCount(source) != 1uL) return null
            return CGImageSourceCreateImageAtIndex(source, 0u, null)
        } finally {
            CFRelease(source)
        }
    } finally {
        CFRelease(data)
    }
}

/**
 * Decodes [png] with ImageIO and returns its pixels. The decoded bitmap is read as it is when it
 * is 8-bit RGB(A), so the values are exact; any other layout (ImageIO keeps an opaque indexed PNG
 * as 8-bit indexed), or every layout when [draw] is `true`, is drawn into an 8-bit premultiplied
 * RGBA context in the image's own colour space (no colour conversion).
 */
fun decodeWithImageIo(png: ByteArray, draw: Boolean = false): DecodedImage {
    val image = cgImageFromPng(png) ?: fail("CGImageSource could not decode the PNG")
    try {
        return (if (draw) null else readRaw(image)) ?: readByDrawing(image)
    } finally {
        CGImageRelease(image)
    }
}

private fun describe(image: CGImageRef?): String =
    "bitsPerComponent=${CGImageGetBitsPerComponent(image)} bitsPerPixel=${CGImageGetBitsPerPixel(image)} " +
        "alphaInfo=${CGImageGetAlphaInfo(image)} byteOrder=${CGImageGetBitmapInfo(image) and kCGBitmapByteOrderMask} " +
        "colorModel=${CGColorSpaceGetModel(CGImageGetColorSpace(image))}"

/** The pixels straight from the image's data provider, for 8-bit RGB(A) layouts; `null` for anything else. */
private fun readRaw(image: CGImageRef?): DecodedImage? {
    val width = CGImageGetWidth(image).toInt()
    val height = CGImageGetHeight(image).toInt()
    val bitsPerPixel = CGImageGetBitsPerPixel(image).toInt()
    val alphaInfo = CGImageGetAlphaInfo(image)
    val byteOrder = CGImageGetBitmapInfo(image) and kCGBitmapByteOrderMask
    if (CGColorSpaceGetModel(CGImageGetColorSpace(image)) != kCGColorSpaceModelRGB) return null
    if (CGImageGetBitsPerComponent(image) != 8uL || (bitsPerPixel != 32 && bitsPerPixel != 24)) return null
    val littleEndian = when (byteOrder) {
        kCGBitmapByteOrderDefault, kCGBitmapByteOrder32Big -> false
        kCGBitmapByteOrder32Little -> true
        else -> return null
    }
    val alphaFirst = when (alphaInfo) {
        CGImageAlphaInfo.kCGImageAlphaFirst, CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst,
        CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst,
        -> true
        CGImageAlphaInfo.kCGImageAlphaLast, CGImageAlphaInfo.kCGImageAlphaPremultipliedLast,
        CGImageAlphaInfo.kCGImageAlphaNoneSkipLast, CGImageAlphaInfo.kCGImageAlphaNone,
        -> false
        else -> return null
    }
    val hasAlpha = alphaInfo in setOf(
        CGImageAlphaInfo.kCGImageAlphaFirst, CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst,
        CGImageAlphaInfo.kCGImageAlphaLast, CGImageAlphaInfo.kCGImageAlphaPremultipliedLast,
    )
    if (bitsPerPixel == 24 && (alphaInfo != CGImageAlphaInfo.kCGImageAlphaNone || littleEndian)) return null
    val premultiplied = alphaInfo == CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst ||
        alphaInfo == CGImageAlphaInfo.kCGImageAlphaPremultipliedLast
    val bytesPerRow = CGImageGetBytesPerRow(image).toInt()
    val data = CGDataProviderCopyData(CGImageGetDataProvider(image)) ?: return null
    try {
        val bytes = CFDataGetBytePtr(data) ?: return null
        check(CFDataGetLength(data) >= bytesPerRow.toLong() * (height - 1) + width * bitsPerPixel / 8) { "short pixel data" }
        val argb = IntArray(width * height)
        val bytesPerPixel = bitsPerPixel / 8
        for (y in 0 until height) {
            for (x in 0 until width) {
                val offset = y * bytesPerRow + x * bytesPerPixel
                // Components in their logical (big-endian) order within the pixel.
                val c = IntArray(bytesPerPixel) { i ->
                    val index = if (littleEndian) offset + bytesPerPixel - 1 - i else offset + i
                    bytes[index].toInt()
                }
                val (a, r, g, b) = when {
                    bytesPerPixel == 3 -> listOf(255, c[0], c[1], c[2])
                    alphaFirst -> listOf(if (hasAlpha) c[0] else 255, c[1], c[2], c[3])
                    else -> listOf(if (hasAlpha) c[3] else 255, c[0], c[1], c[2])
                }
                argb[y * width + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return DecodedImage(width, height, argb, premultiplied, "raw ${describe(image)}")
    } finally {
        CFRelease(data)
    }
}

/** Draws the image into an 8-bit premultiplied RGBA context in its own colour space and reads that back. */
private fun readByDrawing(image: CGImageRef?): DecodedImage {
    val width = CGImageGetWidth(image).toInt()
    val height = CGImageGetHeight(image).toInt()
    val imageSpace = CGImageGetColorSpace(image)
    val model = CGColorSpaceGetModel(imageSpace)
    val space: CGColorSpaceRef? = when (model) {
        kCGColorSpaceModelRGB -> imageSpace
        kCGColorSpaceModelIndexed -> CGColorSpaceGetBaseColorSpace(imageSpace)
        else -> null
    }
    val ownedSpace = if (space == null) CGColorSpaceCreateWithName(kCGColorSpaceSRGB) else null
    val context = CGBitmapContextCreate(
        null, width.toULong(), height.toULong(), 8u, (width * 4).toULong(), space ?: ownedSpace,
        CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big,
    )
    if (ownedSpace != null) CGColorSpaceRelease(ownedSpace)
    if (context == null) fail("cannot create a bitmap context for ${describe(image)}")
    try {
        CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
        val bytesPerRow = CGBitmapContextGetBytesPerRow(context).toInt()
        val pixels = CGBitmapContextGetData(context)?.reinterpret<UByteVar>() ?: fail("no context data")
        val argb = IntArray(width * height) { i ->
            val offset = (i / width) * bytesPerRow + (i % width) * 4
            val r = pixels[offset].toInt()
            val g = pixels[offset + 1].toInt()
            val b = pixels[offset + 2].toInt()
            val a = pixels[offset + 3].toInt()
            (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return DecodedImage(width, height, argb, premultiplied = true, format = "drawn ${describe(image)}")
    } finally {
        CGContextRelease(context)
    }
}
