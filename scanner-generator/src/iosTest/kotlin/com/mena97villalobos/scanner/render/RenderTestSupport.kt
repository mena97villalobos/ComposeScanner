// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.render

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encoding.nominalBarHeight
import com.mena97villalobos.scanner.testing.VisionOracle
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGBitmapContextGetBytesPerRow
import platform.CoreGraphics.CGBitmapContextGetData
import platform.CoreGraphics.CGColorSpaceCreateDeviceGray
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreML.MLCPUComputeDevice
import platform.Foundation.NSError
import platform.Vision.VNBarcodeObservation
import platform.Vision.VNComputeStageMain
import platform.Vision.VNDetectBarcodesRequest
import platform.Vision.VNDetectBarcodesRequestRevision2
import platform.Vision.VNImageRequestHandler
import platform.Vision.setComputeDevice
import platform.Vision.supportedComputeStageDevicesAndReturnError
import kotlin.test.assertEquals
import kotlin.test.fail

/** The pixels of this bitmap as unpremultiplied sRGB ARGB ints, row-major. */
internal fun ImageBitmap.argb(): IntArray = IntArray(width * height).also { readPixels(it) }

/** The ARGB int of [color] as the renderer should store it for an opaque colour. */
internal fun argbOf(color: Color): Int = color.toArgb()

/** A transparent pixel. */
internal const val TRANSPARENT: Int = 0

/**
 * Draws [block] into a new, cleared [width] × [height] bitmap through [CanvasDrawScope], the same
 * way toImageBitmap does, but with any size and layout direction.
 */
internal fun renderToBitmap(
    width: Int,
    height: Int,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    block: DrawScope.() -> Unit,
): ImageBitmap {
    val bitmap = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), layoutDirection, Canvas(bitmap), Size(width.toFloat(), height.toFloat())) {
        drawRect(Color.Transparent, blendMode = BlendMode.Clear)
        block()
    }
    return bitmap
}

/**
 * The expected export of [matrix] at [module] px per module, computed here independently of the
 * library's layout code: the quiet zone (the style's, negatives as 0, left/right only for linear
 * symbols; otherwise the matrix's) around the modules, a linear symbol [barHeight] (or its nominal
 * height) modules tall. Dark pixels are the foreground, light ones the background (0 when the
 * background is transparent). Only valid for opaque colours.
 */
internal fun referenceRaster(matrix: BarcodeMatrix, module: Int, style: BarcodeStyle, barHeight: Int? = null): Pair<Int, IntArray> {
    val uniform = style.quietZone?.coerceAtLeast(0)
    val left = uniform ?: matrix.quietZone.left
    val right = uniform ?: matrix.quietZone.right
    val top = if (matrix.isLinear) 0 else uniform ?: matrix.quietZone.top
    val bottom = if (matrix.isLinear) 0 else uniform ?: matrix.quietZone.bottom
    val rows = if (matrix.isLinear) barHeight ?: nominalBarHeight(matrix.format, matrix.width) else matrix.height
    val width = (left + matrix.width + right) * module
    val height = (top + rows + bottom) * module
    val dark = argbOf(style.foreground)
    val light = if (style.background.alpha == 0f) TRANSPARENT else argbOf(style.background)
    val pixels = IntArray(width * height) { i ->
        val mx = (i % width) / module - left
        val my = (i / width) / module - top
        val isDark = mx in 0 until matrix.width && my in 0 until rows && matrix[mx, if (matrix.isLinear) 0 else my]
        if (isDark) dark else light
    }
    return width to pixels
}

/** Asserts two pixel buffers are identical, naming the first differing pixel. */
internal fun assertSamePixels(expected: IntArray, actual: IntArray, width: Int, label: String) {
    assertEquals(expected.size, actual.size, "$label: pixel count")
    val first = expected.indices.firstOrNull { expected[it] != actual[it] } ?: return
    val mismatches = expected.indices.count { expected[it] != actual[it] }
    fail(
        "$label: $mismatches pixels differ; first at (${first % width}, ${first / width}): " +
            "expected ${expected[first].toUInt().toString(16)}, got ${actual[first].toUInt().toString(16)}",
    )
}

/**
 * Apple Vision on a rendered bitmap (rather than on a matrix, which is what [VisionOracle] takes):
 * the pixels composited onto white as 8-bit grey, decoded with the same request [VisionOracle]
 * uses (revision 2, main compute stage on the CPU, the symbology of [matrix]'s format).
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal object RenderedImageVision {

    /** The distinct payloads Vision reads from [bitmap], a rendering of [matrix]. */
    fun decode(bitmap: ImageBitmap, matrix: BarcodeMatrix): List<String> {
        val image = grayImage(bitmap) ?: return emptyList()
        try {
            val request = VNDetectBarcodesRequest()
            request.revision = VNDetectBarcodesRequestRevision2
            request.symbologies = VisionOracle.symbologies(matrix, VisionOracle.Options())
            pinToCpu(request)
            val handler = VNImageRequestHandler(image, emptyMap<Any?, Any?>())
            return memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                handler.performRequests(listOf(request), error.ptr)
                request.results.orEmpty()
                    .filterIsInstance<VNBarcodeObservation>()
                    .mapNotNull { it.payloadStringValue }
                    .distinct()
            }
        } finally {
            CGImageRelease(image)
        }
    }

    /** Asserts Vision reads exactly [text] from [bitmap]. */
    fun assertDecodes(bitmap: ImageBitmap, matrix: BarcodeMatrix, text: String, label: String) {
        val payloads = decode(bitmap, matrix)
        if (payloads != listOf(text)) fail("$label: Vision read $payloads from a ${bitmap.width}x${bitmap.height} rendering")
    }

    @Suppress("DEPRECATION")
    private fun pinToCpu(request: VNDetectBarcodesRequest) {
        val cpu = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val devices = request.supportedComputeStageDevicesAndReturnError(error.ptr)
            (devices?.get(VNComputeStageMain) as? List<*>)?.firstOrNull { it is MLCPUComputeDevice } as? MLCPUComputeDevice
        }
        if (cpu != null) request.setComputeDevice(cpu, VNComputeStageMain) else request.usesCPUOnly = true
    }

    /** [bitmap] composited onto white, as an 8-bit DeviceGray image. The caller releases it. */
    private fun grayImage(bitmap: ImageBitmap): CGImageRef? {
        val width = bitmap.width
        val height = bitmap.height
        val argb = bitmap.argb()
        val colorSpace = CGColorSpaceCreateDeviceGray()
        val context = CGBitmapContextCreate(
            null, width.toULong(), height.toULong(), 8u, width.toULong(), colorSpace,
            CGImageAlphaInfo.kCGImageAlphaNone.value,
        )
        CGColorSpaceRelease(colorSpace)
        if (context == null) return null
        try {
            val bytesPerRow = CGBitmapContextGetBytesPerRow(context).toInt()
            val pixels = CGBitmapContextGetData(context)?.reinterpret<UByteVar>() ?: return null
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val p = argb[y * width + x]
                    val a = (p ushr 24) and 0xFF
                    val luma = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
                    pixels[y * bytesPerRow + x] = ((luma * a + 255 * (255 - a)) / 255).toUByte()
                }
            }
            return CGBitmapContextCreateImage(context)
        } finally {
            CGContextRelease(context)
        }
    }
}
