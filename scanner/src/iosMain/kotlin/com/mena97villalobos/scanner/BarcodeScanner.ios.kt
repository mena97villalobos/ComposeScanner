package com.mena97villalobos.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectBase
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPresetHigh
import platform.AVFoundation.AVCaptureVideoDataOutput
import platform.AVFoundation.AVCaptureVideoDataOutputSampleBufferDelegateProtocol
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeAztecCode
import platform.AVFoundation.AVMetadataObjectTypeCode128Code
import platform.AVFoundation.AVMetadataObjectTypeCode39Code
import platform.AVFoundation.AVMetadataObjectTypeCode93Code
import platform.AVFoundation.AVMetadataObjectTypeDataMatrixCode
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeEAN8Code
import platform.AVFoundation.AVMetadataObjectTypeITF14Code
import platform.AVFoundation.AVMetadataObjectTypeInterleaved2of5Code
import platform.AVFoundation.AVMetadataObjectTypePDF417Code
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.AVMetadataObjectTypeUPCECode
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectZero
import platform.CoreMedia.CMSampleBufferRef
import platform.UIKit.UIView
import platform.Vision.VNBarcodeObservation
import platform.Vision.VNBarcodeSymbologyCodabar
import platform.Vision.VNDetectBarcodesRequest
import platform.Vision.VNSequenceRequestHandler
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create

private const val MAX_TRACKED_BARCODES = 200

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun PlatformBarcodeScanner(
    modifier: Modifier,
    formats: List<BarcodeFormat>,
    onBarcodeDetected: (BarcodeResult) -> Unit
) {
    val onBarcodeDetectedState = rememberUpdatedState(onBarcodeDetected)
    // Held in Compose slot table — keeps ObjC delegates alive despite AVFoundation's weak refs.
    val delegate = remember {
        BarcodeMetadataDelegate(CGRectZero.readValue()).apply {
            onDetected = { result -> onBarcodeDetectedState.value(result) }
        }
    }
    val codabarDelegate = remember {
        BarcodeCodabarDelegate(CGRectZero.readValue()).apply {
            onDetected = { result -> onBarcodeDetectedState.value(result) }
        }
    }

    UIKitView(
        factory = {
            val container = UIView()
            val session = AVCaptureSession().apply {
                sessionPreset = AVCaptureSessionPresetHigh
            }
            val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
            if (device != null) {
                val input = AVCaptureDeviceInput.deviceInputWithDevice(device, null)
                if (input != null && session.canAddInput(input)) {
                    session.addInput(input)
                }
            }

            val metadataOutput = AVCaptureMetadataOutput()
            if (session.canAddOutput(metadataOutput)) {
                session.addOutput(metadataOutput)
                val avTypes = formats.toAVFoundationTypes()
                if (avTypes.isNotEmpty()) {
                    metadataOutput.metadataObjectTypes = avTypes
                }
                metadataOutput.setMetadataObjectsDelegate(delegate, dispatch_get_main_queue())
            }

            // Codabar is not supported by AVCaptureMetadataOutput — use Vision on video frames.
            if (BarcodeFormat.CODABAR in formats) {
                val videoDataOutput = AVCaptureVideoDataOutput().apply {
                    alwaysDiscardsLateVideoFrames = true
                }
                if (session.canAddOutput(videoDataOutput)) {
                    session.addOutput(videoDataOutput)
                    val codabarQueue = dispatch_queue_create("com.mena97villalobos.codabar.vision", null)
                    videoDataOutput.setSampleBufferDelegate(codabarDelegate, codabarQueue)
                }
            }

            val previewLayer = AVCaptureVideoPreviewLayer(session = session).apply {
                videoGravity = AVLayerVideoGravityResizeAspectFill
            }
            // Give the metadata delegate a reference so it can transform object coordinates
            // into layer (view) space and normalize them for the common overlay system.
            delegate.previewLayer = previewLayer
            container.layer.addSublayer(previewLayer)
            session.startRunning()
            container
        },
        update = { view ->
            val layer = view.layer.sublayers?.firstOrNull() as? AVCaptureVideoPreviewLayer
            layer?.setFrame(view.bounds)
        },
        modifier = modifier
    )
}

// Handles all AVFoundation-native 1D formats (everything except Codabar).
// Transforms each detected object into layer (view) coordinates via AVCaptureVideoPreviewLayer
// and normalises to [0,1] so the common overlay code can position tooltips correctly.
@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
private class BarcodeMetadataDelegate @ObjCObjectBase.OverrideInit constructor(
    frame: CValue<CGRect>
) : UIView(frame = frame), AVCaptureMetadataOutputObjectsDelegateProtocol {

    var onDetected: (BarcodeResult) -> Unit = {}
    var previewLayer: AVCaptureVideoPreviewLayer? = null
    private val lastDetectedMarks = HashMap<String, TimeMark>()

    private fun evictIfNeeded() {
        if (lastDetectedMarks.size < MAX_TRACKED_BARCODES) return
        val expired = lastDetectedMarks.entries
            .filter { it.value.elapsedNow() > 2.seconds }
            .map { it.key }
        expired.forEach { lastDetectedMarks.remove(it) }
        if (lastDetectedMarks.size >= MAX_TRACKED_BARCODES) lastDetectedMarks.clear()
    }

    override fun captureOutput(
        output: AVCaptureOutput,
        didOutputMetadataObjects: List<*>,
        fromConnection: AVCaptureConnection
    ) {
        val layer = previewLayer
        didOutputMetadataObjects
            .filterIsInstance<AVMetadataMachineReadableCodeObject>()
            .forEach { obj ->
                val value = obj.stringValue ?: return@forEach
                evictIfNeeded()
                val format = obj.type?.toBarcodeFormat() ?: BarcodeFormat.UNKNOWN
                val last = lastDetectedMarks[value]
                if (last == null || last.elapsedNow() > 1.seconds) {
                    lastDetectedMarks[value] = TimeSource.Monotonic.markNow()

                    // Transform from camera buffer space → layer (UIView) space, then normalise.
                    val bounds = if (layer != null) {
                        val transformed = layer.transformedMetadataObjectForMetadataObject(obj)
                            as? AVMetadataMachineReadableCodeObject
                        val rect = transformed?.bounds
                        val (layerW, layerH) = layer.bounds.useContents {
                            size.width to size.height
                        }
                        if (rect != null && layerW > 0.0 && layerH > 0.0) {
                            rect.useContents {
                                BarcodeRect(
                                    centerX = ((origin.x + size.width / 2) / layerW).toFloat(),
                                    centerY = ((origin.y + size.height / 2) / layerH).toFloat()
                                )
                            }
                        } else null
                    } else null

                    onDetected(BarcodeResult(rawValue = value, format = format, bounds = bounds))
                }
            }
    }
}

// Handles Codabar via the Vision framework (AVFoundation does not support it natively).
// Frame processing is throttled to ~3 fps to limit Vision CPU overhead.
// Results are dispatched to the main queue before calling onDetected so Compose state
// updates always happen on the correct thread.
@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
private class BarcodeCodabarDelegate @ObjCObjectBase.OverrideInit constructor(
    frame: CValue<CGRect>
) : UIView(frame = frame), AVCaptureVideoDataOutputSampleBufferDelegateProtocol {

    var onDetected: (BarcodeResult) -> Unit = {}
    private val lastDetectedMarks = HashMap<String, TimeMark>()
    private var lastProcessedMark: TimeMark? = null
    private val visionHandler = VNSequenceRequestHandler()

    private fun evictIfNeeded() {
        if (lastDetectedMarks.size < MAX_TRACKED_BARCODES) return
        val expired = lastDetectedMarks.entries
            .filter { it.value.elapsedNow() > 2.seconds }
            .map { it.key }
        expired.forEach { lastDetectedMarks.remove(it) }
        if (lastDetectedMarks.size >= MAX_TRACKED_BARCODES) lastDetectedMarks.clear()
    }

    override fun captureOutput(
        output: AVCaptureOutput,
        didOutputSampleBuffer: CMSampleBufferRef?,
        fromConnection: AVCaptureConnection
    ) {
        val lastProcessed = lastProcessedMark
        if (lastProcessed != null && lastProcessed.elapsedNow() < 0.33.seconds) return
        lastProcessedMark = TimeSource.Monotonic.markNow()
        evictIfNeeded()

        val sampleBuffer = didOutputSampleBuffer ?: return

        val request = VNDetectBarcodesRequest { vnRequest, _ ->
            val detections = vnRequest?.results
                ?.filterIsInstance<VNBarcodeObservation>()
                ?.mapNotNull { observation ->
                    val value = observation.payloadStringValue ?: return@mapNotNull null
                    val last = lastDetectedMarks[value]
                    if (last != null && last.elapsedNow() <= 1.seconds) return@mapNotNull null
                    lastDetectedMarks[value] = TimeSource.Monotonic.markNow()

                    // Vision uses bottom-left origin; flip Y to match UIKit top-left origin.
                    val bounds = observation.boundingBox.useContents {
                        BarcodeRect(
                            centerX = (origin.x + size.width / 2).toFloat(),
                            centerY = (1.0 - origin.y - size.height / 2).toFloat()
                        )
                    }
                    BarcodeResult(rawValue = value, format = BarcodeFormat.CODABAR, bounds = bounds)
                } ?: return@VNDetectBarcodesRequest

            if (detections.isEmpty()) return@VNDetectBarcodesRequest
            val callback = onDetected
            dispatch_async(dispatch_get_main_queue()) {
                detections.forEach { callback(it) }
            }
        }
        request.symbologies = listOf(VNBarcodeSymbologyCodabar)
        visionHandler.performRequests(listOf(request), onCMSampleBuffer = sampleBuffer, error = null)
    }
}

// UPC-A is delivered by AVFoundation as a 13-digit EAN-13 with a leading 0.
private fun List<BarcodeFormat>.toAVFoundationTypes(): List<String> = mapNotNull { format ->
    when (format) {
        BarcodeFormat.EAN_13 -> AVMetadataObjectTypeEAN13Code
        BarcodeFormat.EAN_8 -> AVMetadataObjectTypeEAN8Code
        BarcodeFormat.UPC_A -> AVMetadataObjectTypeEAN13Code
        BarcodeFormat.UPC_E -> AVMetadataObjectTypeUPCECode
        BarcodeFormat.CODE_128 -> AVMetadataObjectTypeCode128Code
        BarcodeFormat.CODE_39 -> AVMetadataObjectTypeCode39Code
        BarcodeFormat.CODE_93 -> AVMetadataObjectTypeCode93Code
        BarcodeFormat.ITF -> AVMetadataObjectTypeInterleaved2of5Code
        BarcodeFormat.PDF_417 -> AVMetadataObjectTypePDF417Code
        BarcodeFormat.QR_CODE -> AVMetadataObjectTypeQRCode
        BarcodeFormat.DATA_MATRIX -> AVMetadataObjectTypeDataMatrixCode
        BarcodeFormat.AZTEC -> AVMetadataObjectTypeAztecCode
        BarcodeFormat.CODABAR -> null  // handled by Vision in BarcodeCodabarDelegate
        BarcodeFormat.UNKNOWN -> null
    }
}.distinct()

private fun String.toBarcodeFormat(): BarcodeFormat = when (this) {
    AVMetadataObjectTypeEAN13Code -> BarcodeFormat.EAN_13
    AVMetadataObjectTypeEAN8Code -> BarcodeFormat.EAN_8
    AVMetadataObjectTypeUPCECode -> BarcodeFormat.UPC_E
    AVMetadataObjectTypeCode128Code -> BarcodeFormat.CODE_128
    AVMetadataObjectTypeCode39Code -> BarcodeFormat.CODE_39
    AVMetadataObjectTypeCode93Code -> BarcodeFormat.CODE_93
    AVMetadataObjectTypeInterleaved2of5Code, AVMetadataObjectTypeITF14Code -> BarcodeFormat.ITF
    AVMetadataObjectTypePDF417Code -> BarcodeFormat.PDF_417
    AVMetadataObjectTypeQRCode -> BarcodeFormat.QR_CODE
    AVMetadataObjectTypeDataMatrixCode -> BarcodeFormat.DATA_MATRIX
    AVMetadataObjectTypeAztecCode -> BarcodeFormat.AZTEC
    else -> BarcodeFormat.UNKNOWN
}