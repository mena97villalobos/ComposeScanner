package com.mena97villalobos.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectBase
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureInput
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
import platform.CoreGraphics.CGRectMake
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
    onBarcodeDetected: (BarcodeResult) -> Unit,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit,
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit
) {
    val onBarcodeDetectedState = rememberUpdatedState(onBarcodeDetected)
    val onCameraUnavailableState = rememberUpdatedState(onCameraUnavailable)
    val hasCameraPermission = rememberCameraPermissionGranted()

    var failureReason by remember { mutableStateOf<CameraUnavailableReason?>(null) }

    LaunchedEffect(hasCameraPermission, failureReason) {
        val reason = if (!hasCameraPermission) {
            CameraUnavailableReason.PERMISSION_DENIED
        } else {
            failureReason
        }
        // AVFoundation reports these failures as nil returns rather than exceptions, so there is
        // never an underlying Throwable to hand back on this platform.
        if (reason != null) onCameraUnavailableState.value(reason, null)
    }

    if (!hasCameraPermission) {
        cameraUnavailableContent(CameraUnavailableReason.PERMISSION_DENIED)
        return
    }

    // Held in the Compose slot table — AVFoundation holds delegates weakly, so nothing else keeps
    // these ObjC objects alive.
    val metadataDelegate = remember { BarcodeMetadataDelegate(CGRectZero.readValue()) }
    val codabarDelegate = remember { BarcodeCodabarDelegate(CGRectZero.readValue()) }
    val container = remember { PreviewContainerView(CGRectZero.readValue()) }
    val session = remember { AVCaptureSession() }
    // All configuration and start/stop runs here. AVCaptureSession.startRunning() is documented as
    // a blocking call, and running it inline in the UIKitView factory froze the UI thread for the
    // entire camera warm-up.
    val sessionQueue = remember {
        dispatch_queue_create("com.mena97villalobos.scanner.session", null)
    }

    metadataDelegate.onDetected = { result -> onBarcodeDetectedState.value(result) }
    codabarDelegate.onDetected = { result -> onBarcodeDetectedState.value(result) }
    metadataDelegate.requestedFormats = formats

    // Keyed on formats so a changed filter reconfigures the session instead of being ignored:
    // metadataObjectTypes and the Codabar/Vision output used to be set only inside the run-once
    // UIKitView factory.
    DisposableEffect(session, formats) {
        val previewLayer = AVCaptureVideoPreviewLayer(session = session).apply {
            videoGravity = AVLayerVideoGravityResizeAspectFill
        }
        container.attachPreviewLayer(previewLayer)
        metadataDelegate.previewLayer = previewLayer
        codabarDelegate.previewLayer = previewLayer

        val wantsCodabar = BarcodeFormat.CODABAR in formats

        dispatch_async(sessionQueue) {
            session.beginConfiguration()
            session.sessionPreset = AVCaptureSessionPresetHigh

            val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
            val input = device?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, null) }
            if (input == null || !session.canAddInput(input)) {
                session.commitConfiguration()
                val reason = if (device == null) {
                    CameraUnavailableReason.NO_CAMERA
                } else {
                    CameraUnavailableReason.INITIALIZATION_FAILED
                }
                dispatch_async(dispatch_get_main_queue()) { failureReason = reason }
                return@dispatch_async
            }
            session.addInput(input)

            val metadataOutput = AVCaptureMetadataOutput()
            val metadataAdded = session.canAddOutput(metadataOutput)
            if (metadataAdded) {
                session.addOutput(metadataOutput)
                metadataOutput.setMetadataObjectsDelegate(metadataDelegate, dispatch_get_main_queue())
            }

            // Codabar is not supported by AVCaptureMetadataOutput — Vision reads video frames.
            var videoDataOutput: AVCaptureVideoDataOutput? = null
            if (wantsCodabar) {
                val output = AVCaptureVideoDataOutput().apply { alwaysDiscardsLateVideoFrames = true }
                if (session.canAddOutput(output)) {
                    session.addOutput(output)
                    val codabarQueue = dispatch_queue_create(
                        "com.mena97villalobos.scanner.codabar",
                        null
                    )
                    output.setSampleBufferDelegate(codabarDelegate, codabarQueue)
                    videoDataOutput = output
                }
            }

            session.commitConfiguration()

            // Must run after the input is attached: availableMetadataObjectTypes is derived from
            // the session's inputs, and assigning a type the session does not offer throws
            // NSInvalidArgumentException — exactly what happened on the Simulator, which has no
            // camera and therefore offers nothing.
            if (metadataAdded) {
                val available = metadataOutput.availableMetadataObjectTypes
                    .filterIsInstance<String>()
                    .toSet()
                val requested = formats.toAVFoundationTypes().filter { it in available }
                if (requested.isNotEmpty()) metadataOutput.metadataObjectTypes = requested
            }

            val connection = videoDataOutput?.connectionWithMediaType(AVMediaTypeVideo)
            dispatch_async(dispatch_get_main_queue()) {
                container.videoDataConnection = connection
                // Applies the current device orientation to both connections.
                container.setNeedsLayout()
            }

            session.startRunning()
        }

        onDispose {
            container.detachPreviewLayer()
            metadataDelegate.previewLayer = null
            codabarDelegate.previewLayer = null
            // Stop and tear down on the same serial queue so start and stop can never interleave.
            // Without this the camera kept streaming — and the privacy indicator stayed lit —
            // for the rest of the app's lifetime once the scanner left composition.
            dispatch_async(sessionQueue) {
                if (session.running) session.stopRunning()
                session.beginConfiguration()
                session.inputs.filterIsInstance<AVCaptureInput>().forEach { session.removeInput(it) }
                session.outputs.filterIsInstance<AVCaptureOutput>().forEach { session.removeOutput(it) }
                session.commitConfiguration()
            }
        }
    }

    val reason = failureReason
    if (reason != null) {
        cameraUnavailableContent(reason)
    } else {
        UIKitView(factory = { container }, modifier = modifier)
    }
}

/**
 * Handles every AVFoundation-native format (that is, all but Codabar).
 *
 * Detected objects are transformed into layer (view) coordinates via the preview layer and
 * normalised to `[0, 1]` so the shared overlay code can position tooltips correctly.
 *
 * Extends [UIView] purely to satisfy Kotlin/Native's ObjC interop requirement that a delegate be
 * an ObjC class; it is never added to the view hierarchy.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class BarcodeMetadataDelegate @ObjCObjectBase.OverrideInit constructor(
    frame: CValue<CGRect>
) : UIView(frame = frame), AVCaptureMetadataOutputObjectsDelegateProtocol {

    var onDetected: (BarcodeResult) -> Unit = {}
    var previewLayer: AVCaptureVideoPreviewLayer? = null

    /** Needed to disambiguate UPC-A, which AVFoundation reports as EAN-13. */
    var requestedFormats: List<BarcodeFormat> = BarcodeFormat.allFormats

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
                val rawValue = obj.stringValue ?: return@forEach
                evictIfNeeded()
                val last = lastDetectedMarks[rawValue]
                if (last != null && last.elapsedNow() <= 1.seconds) return@forEach
                lastDetectedMarks[rawValue] = TimeSource.Monotonic.markNow()

                val (format, value) = resolveFormat(obj.type, rawValue, requestedFormats)

                // Transform from camera buffer space → layer (UIView) space, then normalise.
                val bounds = if (layer != null) {
                    val transformed = layer.transformedMetadataObjectForMetadataObject(obj)
                        as? AVMetadataMachineReadableCodeObject
                    transformed?.bounds?.normalizedIn(layer)
                } else {
                    null
                }

                onDetected(BarcodeResult(rawValue = value, format = format, bounds = bounds))
            }
    }
}

/**
 * Handles Codabar via the Vision framework, which AVFoundation does not support natively.
 *
 * Frame processing is throttled to ~3 fps to limit Vision's CPU cost, and results are dispatched
 * to the main queue before [onDetected] so Compose state is only ever written from the main
 * thread. Bounding boxes are converted through the preview layer rather than used raw: Vision
 * reports a bottom-left-origin box normalised to the *full* buffer, while the viewfinder crops
 * that buffer with `resizeAspectFill`, so passing it straight through placed Codabar tooltips in
 * a different coordinate space from every other format's.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class BarcodeCodabarDelegate @ObjCObjectBase.OverrideInit constructor(
    frame: CValue<CGRect>
) : UIView(frame = frame), AVCaptureVideoDataOutputSampleBufferDelegateProtocol {

    var onDetected: (BarcodeResult) -> Unit = {}
    var previewLayer: AVCaptureVideoPreviewLayer? = null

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
        val layer = previewLayer

        val request = VNDetectBarcodesRequest { vnRequest, _ ->
            val detections = vnRequest?.results
                ?.filterIsInstance<VNBarcodeObservation>()
                ?.mapNotNull { observation ->
                    val value = observation.payloadStringValue ?: return@mapNotNull null
                    val last = lastDetectedMarks[value]
                    if (last != null && last.elapsedNow() <= 1.seconds) return@mapNotNull null
                    lastDetectedMarks[value] = TimeSource.Monotonic.markNow()

                    val bounds = layer?.let { observation.boundingBox.visionBoundsIn(it) }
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

/** Normalises a rect already expressed in [layer] coordinates to `[0, 1]` preview space. */
@OptIn(ExperimentalForeignApi::class)
private fun CValue<CGRect>.normalizedIn(layer: AVCaptureVideoPreviewLayer): BarcodeRect? {
    val (layerW, layerH) = layer.bounds.useContents { size.width to size.height }
    if (layerW <= 0.0 || layerH <= 0.0) return null
    return useContents {
        BarcodeRect(
            centerX = ((origin.x + size.width / 2) / layerW).toFloat(),
            centerY = ((origin.y + size.height / 2) / layerH).toFloat()
        )
    }
}

/**
 * Converts a Vision bounding box into normalized preview space.
 *
 * Vision uses a bottom-left origin normalised to the whole input buffer; metadata-output rects use
 * a top-left origin in the same normalised space. Flipping Y bridges the two, after which
 * `rectForMetadataOutputRectOfInterest` (Swift's `layerRectConverted(fromMetadataOutputRect:)`)
 * applies the preview layer's `resizeAspectFill` crop and orientation so the result lines up with
 * what the user actually sees.
 */
@OptIn(ExperimentalForeignApi::class)
private fun CValue<CGRect>.visionBoundsIn(layer: AVCaptureVideoPreviewLayer): BarcodeRect? {
    val metadataRect = useContents {
        CGRectMake(origin.x, 1.0 - origin.y - size.height, size.width, size.height)
    }
    return layer.rectForMetadataOutputRectOfInterest(metadataRect).normalizedIn(layer)
}

/**
 * Resolves the reported symbology, disambiguating UPC-A.
 *
 * AVFoundation has no UPC-A type: it delivers UPC-A as a 13-digit EAN-13 with a leading zero. When
 * the caller asked for UPC-A and did *not* ask for EAN-13, such a payload is unambiguously UPC-A,
 * so it is reported as [BarcodeFormat.UPC_A] with the leading zero stripped — the canonical
 * 12-digit UPC-A form. When both formats were requested the payload is genuinely ambiguous and is
 * left as EAN-13.
 */
internal fun resolveFormat(
    type: String?,
    rawValue: String,
    requestedFormats: List<BarcodeFormat>
): Pair<BarcodeFormat, String> {
    val format = type?.toBarcodeFormat() ?: BarcodeFormat.UNKNOWN
    val upcAWithoutEan13 = BarcodeFormat.UPC_A in requestedFormats &&
        BarcodeFormat.EAN_13 !in requestedFormats
    val looksLikeUpcA = rawValue.length == 13 &&
        rawValue[0] == '0' &&
        rawValue.all { it.isDigit() }

    return if (format == BarcodeFormat.EAN_13 && upcAWithoutEan13 && looksLikeUpcA) {
        BarcodeFormat.UPC_A to rawValue.substring(1)
    } else {
        format to rawValue
    }
}

/**
 * Maps the requested formats onto AVFoundation metadata object types.
 *
 * UPC-A has no native type and is requested as EAN-13 (see [resolveFormat]). ITF requests both
 * Interleaved 2-of-5 and ITF-14 so 14-digit shipping codes are detected too; without the ITF-14
 * type the corresponding branch in [toBarcodeFormat] was unreachable dead code.
 */
internal fun List<BarcodeFormat>.toAVFoundationTypes(): List<String> = flatMap { format ->
    // listOfNotNull: the AVMetadataObjectType constants are nullable in Kotlin/Native because the
    // ObjC declarations are not annotated nonnull.
    when (format) {
        BarcodeFormat.EAN_13 -> listOfNotNull(AVMetadataObjectTypeEAN13Code)
        BarcodeFormat.EAN_8 -> listOfNotNull(AVMetadataObjectTypeEAN8Code)
        BarcodeFormat.UPC_A -> listOfNotNull(AVMetadataObjectTypeEAN13Code)
        BarcodeFormat.UPC_E -> listOfNotNull(AVMetadataObjectTypeUPCECode)
        BarcodeFormat.CODE_128 -> listOfNotNull(AVMetadataObjectTypeCode128Code)
        BarcodeFormat.CODE_39 -> listOfNotNull(AVMetadataObjectTypeCode39Code)
        BarcodeFormat.CODE_93 -> listOfNotNull(AVMetadataObjectTypeCode93Code)
        BarcodeFormat.ITF -> listOfNotNull(
            AVMetadataObjectTypeInterleaved2of5Code,
            AVMetadataObjectTypeITF14Code
        )
        BarcodeFormat.PDF_417 -> listOfNotNull(AVMetadataObjectTypePDF417Code)
        BarcodeFormat.QR_CODE -> listOfNotNull(AVMetadataObjectTypeQRCode)
        BarcodeFormat.DATA_MATRIX -> listOfNotNull(AVMetadataObjectTypeDataMatrixCode)
        BarcodeFormat.AZTEC -> listOfNotNull(AVMetadataObjectTypeAztecCode)
        // Handled by Vision in BarcodeCodabarDelegate.
        BarcodeFormat.CODABAR -> emptyList()
        BarcodeFormat.UNKNOWN -> emptyList()
    }
}.distinct()

internal fun String.toBarcodeFormat(): BarcodeFormat = when (this) {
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
