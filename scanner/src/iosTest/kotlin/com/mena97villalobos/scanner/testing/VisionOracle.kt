package com.mena97villalobos.scanner.testing

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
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
import platform.Vision.VNBarcodeSymbologyAztec
import platform.Vision.VNBarcodeSymbologyCodabar
import platform.Vision.VNBarcodeSymbologyCode128
import platform.Vision.VNBarcodeSymbologyCode39
import platform.Vision.VNBarcodeSymbologyCode39Checksum
import platform.Vision.VNBarcodeSymbologyCode39FullASCII
import platform.Vision.VNBarcodeSymbologyCode39FullASCIIChecksum
import platform.Vision.VNBarcodeSymbologyCode93
import platform.Vision.VNBarcodeSymbologyCode93i
import platform.Vision.VNBarcodeSymbologyDataMatrix
import platform.Vision.VNBarcodeSymbologyEAN13
import platform.Vision.VNBarcodeSymbologyEAN8
import platform.Vision.VNBarcodeSymbologyI2of5
import platform.Vision.VNBarcodeSymbologyITF14
import platform.Vision.VNBarcodeSymbologyPDF417
import platform.Vision.VNBarcodeSymbologyQR
import platform.Vision.VNBarcodeSymbologyUPCE
import platform.Vision.VNComputeStageMain
import platform.Vision.VNDetectBarcodesRequest
import platform.Vision.VNDetectBarcodesRequestRevision1
import platform.Vision.VNDetectBarcodesRequestRevision2
import platform.Vision.VNImageRequestHandler
import platform.Vision.setComputeDevice
import platform.Vision.supportedComputeStageDevicesAndReturnError
import platform.posix.getenv
import kotlin.test.fail

/**
 * Apple Vision as the independent decoding oracle of the generator's iOS tests.
 *
 * Findings this is built on (spec §0 #3, re-checked on the iOS 26.5 simulator):
 * - Under KGP's default `simctl spawn --standalone`, every Vision request returns an empty result
 *   with no error. Vision only works on a **booted** simulator, which the build opts into with
 *   `-Pscanner.iosSimulator=<UDID>` (that also sets `SCANNER_REQUIRE_VISION=1`).
 * - `VNDetectBarcodesRequestRevision2` with the main compute stage on the CPU decodes all 13
 *   formats; on the default device it throws on Aztec, and revisions 3 and 4 return nothing.
 *   Revision 1 has no Codabar.
 *
 * Every Vision test starts with `if (!VisionOracle.availableOrSkip()) return`.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object VisionOracle {

    /** Default pixels per module of the rasterised image. */
    const val PIXELS_PER_MODULE: Int = 4

    /** Bar height of rasterised linear symbols, in modules. */
    const val LINEAR_BAR_HEIGHT: Int = 60

    /** The line [VisionOracleProbeTest] prints when Vision is unavailable and not required. */
    const val UNAVAILABLE_MESSAGE: String =
        "Vision oracle unavailable (standalone simulator); Vision round-trip tests are no-ops"

    /**
     * How to decode.
     *
     * @property pixelsPerModule module size of the rasterised image.
     * @property code39FullAscii read Code 39 in Full ASCII mode.
     * @property code39CheckDigit expect (and strip) the Code 39 mod-43 check character.
     * @property code93Extended read Code 93 in extended (full ASCII) mode.
     */
    data class Options(
        val pixelsPerModule: Int = PIXELS_PER_MODULE,
        val code39FullAscii: Boolean = false,
        val code39CheckDigit: Boolean = false,
        val code93Extended: Boolean = false,
    )

    /**
     * What one decode attempt did, for diagnostics.
     *
     * @property payloads the distinct `payloadStringValue`s Vision returned.
     * @property revision the request revision that produced them.
     * @property computeDevice how the main compute stage was pinned: `"MLCPUComputeDevice"`,
     *   `"usesCPUOnly"`, or `"default"`.
     * @property error Vision's error, if the request failed.
     */
    data class Attempt(val payloads: List<String>, val revision: ULong, val computeDevice: String, val error: String?)

    /** `true` when the environment variable `SCANNER_REQUIRE_VISION` is `"1"`. */
    val isRequired: Boolean
        get() = getenv("SCANNER_REQUIRE_VISION")?.toKString() == "1"

    /** Whether Vision decodes the known QR code in this process. Probed once. */
    val isAvailable: Boolean by lazy {
        decode(KnownSymbols.qrAbcdefH) == listOf(KnownSymbols.QR_ABCDEF_TEXT)
    }

    /**
     * Returns `true` if Vision works here. Otherwise fails the test when [isRequired], or prints
     * [UNAVAILABLE_MESSAGE] and returns `false` so the caller can return early.
     */
    fun availableOrSkip(): Boolean {
        if (isAvailable) return true
        if (isRequired) {
            fail("SCANNER_REQUIRE_VISION=1 but Vision decoded nothing: ${probeDiagnostics()}")
        }
        println(UNAVAILABLE_MESSAGE)
        return false
    }

    /** One line describing what the probe saw, for failure messages. */
    fun probeDiagnostics(): String {
        val attempt = attempt(KnownSymbols.qrAbcdefH, Options(), VNDetectBarcodesRequestRevision2)
        return "revision=${attempt.revision} computeDevice=${attempt.computeDevice} " +
            "payloads=${attempt.payloads} error=${attempt.error}"
    }

    /**
     * Decodes [matrix] with the Vision symbology for its format and returns the distinct payloads
     * (empty if nothing decoded). Revision 2 on the CPU first; if revision 2 reports an error,
     * revision 1 is tried for every format except Codabar, which revision 1 lacks.
     */
    fun decode(matrix: BarcodeMatrix, options: Options = Options()): List<String> {
        val first = attempt(matrix, options, VNDetectBarcodesRequestRevision2)
        if (first.error == null || matrix.format == BarcodeFormat.CODABAR) return first.payloads
        return attempt(matrix, options, VNDetectBarcodesRequestRevision1).payloads
    }

    /**
     * Asserts that Vision decodes [matrix] to exactly [text]. UPC-A is read by Vision as EAN-13, so
     * `"0" + text` is expected for it.
     */
    fun assertDecodes(matrix: BarcodeMatrix, text: String, options: Options = Options()) {
        val expected = if (matrix.format == BarcodeFormat.UPC_A) "0$text" else text
        val payloads = decode(matrix, options)
        if (payloads != listOf(expected)) {
            fail("Vision decoded $matrix as $payloads, expected one payload of ${expected.length} chars")
        }
    }

    /** The Vision symbologies requested for [matrix]. */
    fun symbologies(matrix: BarcodeMatrix, options: Options): List<String?> = when (matrix.format) {
        BarcodeFormat.QR_CODE -> listOf(VNBarcodeSymbologyQR)
        BarcodeFormat.AZTEC -> listOf(VNBarcodeSymbologyAztec)
        BarcodeFormat.DATA_MATRIX -> listOf(VNBarcodeSymbologyDataMatrix)
        BarcodeFormat.PDF_417 -> listOf(VNBarcodeSymbologyPDF417)
        BarcodeFormat.CODE_128 -> listOf(VNBarcodeSymbologyCode128)
        BarcodeFormat.CODE_39 -> listOf(
            when {
                options.code39FullAscii && options.code39CheckDigit -> VNBarcodeSymbologyCode39FullASCIIChecksum
                options.code39FullAscii -> VNBarcodeSymbologyCode39FullASCII
                options.code39CheckDigit -> VNBarcodeSymbologyCode39Checksum
                else -> VNBarcodeSymbologyCode39
            },
        )
        BarcodeFormat.CODE_93 -> listOf(if (options.code93Extended) VNBarcodeSymbologyCode93i else VNBarcodeSymbologyCode93)
        BarcodeFormat.CODABAR -> listOf(VNBarcodeSymbologyCodabar)
        BarcodeFormat.ITF ->
            if (matrix.encodedContents?.length == 14) {
                listOf(VNBarcodeSymbologyI2of5, VNBarcodeSymbologyITF14)
            } else {
                listOf(VNBarcodeSymbologyI2of5)
            }
        BarcodeFormat.EAN_13, BarcodeFormat.UPC_A -> listOf(VNBarcodeSymbologyEAN13)
        BarcodeFormat.EAN_8 -> listOf(VNBarcodeSymbologyEAN8)
        BarcodeFormat.UPC_E -> listOf(VNBarcodeSymbologyUPCE)
        BarcodeFormat.UNKNOWN -> fail("UNKNOWN cannot be decoded")
    }

    /** One Vision request at [revision], with the main compute stage pinned to the CPU. */
    fun attempt(matrix: BarcodeMatrix, options: Options, revision: ULong): Attempt {
        val image = cgImage(matrix, options.pixelsPerModule) ?: return Attempt(emptyList(), revision, "none", "no CGImage")
        try {
            val request = VNDetectBarcodesRequest()
            request.revision = revision
            request.symbologies = symbologies(matrix, options)
            val computeDevice = pinToCpu(request)
            val handler = VNImageRequestHandler(image, emptyMap<Any?, Any?>())
            return memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                val ok = handler.performRequests(listOf(request), error.ptr)
                val payloads = request.results.orEmpty()
                    .filterIsInstance<VNBarcodeObservation>()
                    .mapNotNull { it.payloadStringValue }
                    .distinct()
                val message = if (ok) null else (error.value?.localizedDescription ?: "unknown error")
                Attempt(payloads, revision, computeDevice, message)
            }
        } finally {
            CGImageRelease(image)
        }
    }

    /** Pins the main compute stage of [request] to the CPU device, or falls back to usesCPUOnly. */
    @Suppress("DEPRECATION")
    private fun pinToCpu(request: VNDetectBarcodesRequest): String {
        val cpu = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val devices = request.supportedComputeStageDevicesAndReturnError(error.ptr)
            (devices?.get(VNComputeStageMain) as? List<*>)?.firstOrNull { it is MLCPUComputeDevice } as? MLCPUComputeDevice
        }
        return if (cpu != null) {
            request.setComputeDevice(cpu, VNComputeStageMain)
            "MLCPUComputeDevice"
        } else {
            request.usesCPUOnly = true
            "usesCPUOnly"
        }
    }

    /**
     * Rasterises [matrix] into an 8-bit DeviceGray image: black on white, a quiet zone of max(the
     * matrix's value, 4 for 2-D or 10 for linear formats) on every side, linear symbols
     * [LINEAR_BAR_HEIGHT] modules tall. The caller releases the image.
     */
    fun cgImage(matrix: BarcodeMatrix, pixelsPerModule: Int = PIXELS_PER_MODULE): CGImageRef? {
        val minimum = if (matrix.isLinear) 10 else 4
        val qz = matrix.quietZone
        val left = maxOf(qz.left, minimum)
        val right = maxOf(qz.right, minimum)
        val top = maxOf(qz.top, minimum)
        val bottom = maxOf(qz.bottom, minimum)
        val symbolRows = if (matrix.isLinear) LINEAR_BAR_HEIGHT else matrix.height
        val width = (left + matrix.width + right) * pixelsPerModule
        val height = (top + symbolRows + bottom) * pixelsPerModule

        val colorSpace = CGColorSpaceCreateDeviceGray()
        // null data: CoreGraphics owns the buffer, so the image never outlives memory we free.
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
                val my = y / pixelsPerModule - top
                for (x in 0 until width) {
                    val mx = x / pixelsPerModule - left
                    val dark = my in 0 until symbolRows && mx in 0 until matrix.width &&
                        matrix[mx, if (matrix.isLinear) 0 else my]
                    pixels[y * bytesPerRow + x] = if (dark) 0u else 255u
                }
            }
            return CGBitmapContextCreateImage(context)
        } finally {
            CGContextRelease(context)
        }
    }
}
