// Original code: not derived from ZXing.
@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.mena97villalobos.scanner.encoding.png

import androidx.compose.ui.graphics.Color
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.testing.VisionOracle
import com.mena97villalobos.scanner.toPng
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreGraphics.CGImageRelease
import platform.CoreML.MLCPUComputeDevice
import platform.Foundation.NSError
import platform.Vision.VNBarcodeObservation
import platform.Vision.VNComputeStageMain
import platform.Vision.VNDetectBarcodesRequest
import platform.Vision.VNDetectBarcodesRequestRevision1
import platform.Vision.VNDetectBarcodesRequestRevision2
import platform.Vision.VNImageRequestHandler
import platform.Vision.setComputeDevice
import platform.Vision.supportedComputeStageDevicesAndReturnError
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The full export chain on iOS: `toPng` → `CGImageSourceCreateWithData` → Apple Vision, for one
 * symbol per format ([PngTestSymbols]). Vision only works on a booted simulator
 * (`-Pscanner.iosSimulator=<UDID>`); elsewhere the test is a no-op, as every Vision test is.
 */
class PngVisionChainTest {

    /**
     * Decodes [png] with Vision for [symbol]'s format: revision 2 on the CPU, as [VisionOracle]
     * does, falling back to revision 1 (except for Codabar, which revision 1 lacks) on an error.
     */
    private fun visionPayloads(png: ByteArray, symbol: PngTestSymbols.Symbol): List<String> {
        val image = assertNotNull(cgImageFromPng(png), "CGImageSource could not decode the ${symbol.matrix.format} PNG")
        try {
            val symbologies = VisionOracle.symbologies(symbol.matrix, VisionOracle.Options())
            val first = attempt(image, symbologies, VNDetectBarcodesRequestRevision2)
            if (first.second == null || symbol.matrix.format == BarcodeFormat.CODABAR) return first.first
            return attempt(image, symbologies, VNDetectBarcodesRequestRevision1).first
        } finally {
            CGImageRelease(image)
        }
    }

    @Suppress("DEPRECATION")
    private fun attempt(image: platform.CoreGraphics.CGImageRef, symbologies: List<String?>, revision: ULong): Pair<List<String>, String?> {
        val request = VNDetectBarcodesRequest()
        request.revision = revision
        request.symbologies = symbologies
        val cpu = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val devices = request.supportedComputeStageDevicesAndReturnError(error.ptr)
            (devices?.get(VNComputeStageMain) as? List<*>)?.firstOrNull { it is MLCPUComputeDevice } as? MLCPUComputeDevice
        }
        if (cpu != null) request.setComputeDevice(cpu, VNComputeStageMain) else request.usesCPUOnly = true
        val handler = VNImageRequestHandler(image, emptyMap<Any?, Any?>())
        return memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val ok = handler.performRequests(listOf(request), error.ptr)
            val payloads = request.results.orEmpty()
                .filterIsInstance<VNBarcodeObservation>()
                .mapNotNull { it.payloadStringValue }
                .distinct()
            payloads to if (ok) null else (error.value?.localizedDescription ?: "unknown error")
        }
    }

    private fun expectedPayload(symbol: PngTestSymbols.Symbol): String =
        if (symbol.matrix.format == BarcodeFormat.UPC_A) "0${symbol.text}" else symbol.text

    @Test
    fun everyFormatDecodesThroughPngCgImageSourceAndVision() {
        if (!VisionOracle.availableOrSkip()) return
        val failures = mutableListOf<String>()
        val seen = mutableListOf<String>()
        for (symbol in PngTestSymbols.all) {
            val payloads = visionPayloads(symbol.matrix.toPng(4), symbol)
            seen += "$symbol=$payloads"
            if (payloads != listOf(expectedPayload(symbol))) failures += "$symbol: $payloads"
        }
        println("PngVisionChainTest: Vision read $seen")
        assertTrue(failures.isEmpty(), "Vision did not read these PNGs as expected: $failures")
    }

    @Test
    fun styledPngsDecodeWithVision() {
        if (!VisionOracle.availableOrSkip()) return
        val style = BarcodeStyle(foreground = Color(0xFF0D1B4C), background = Color(0xFFFFF4C4))
        val failures = mutableListOf<String>()
        for (symbol in PngTestSymbols.all) {
            val payloads = visionPayloads(symbol.matrix.toPng(6, style, null), symbol)
            if (payloads != listOf(expectedPayload(symbol))) failures += "$symbol: $payloads"
        }
        assertTrue(failures.isEmpty(), "Vision did not read these styled PNGs as expected: $failures")
    }
}
