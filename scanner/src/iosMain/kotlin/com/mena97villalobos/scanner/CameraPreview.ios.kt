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
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureInput
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPresetHigh
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.CoreGraphics.CGRectZero
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun PlatformCameraPreview(
    modifier: Modifier,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit,
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit
) {
    val onCameraUnavailableState = rememberUpdatedState(onCameraUnavailable)
    val hasCameraPermission = rememberCameraPermissionGranted()

    var failureReason by remember { mutableStateOf<CameraUnavailableReason?>(null) }

    LaunchedEffect(hasCameraPermission, failureReason) {
        val reason = if (!hasCameraPermission) {
            CameraUnavailableReason.PERMISSION_DENIED
        } else {
            failureReason
        }
        if (reason != null) onCameraUnavailableState.value(reason, null)
    }

    if (!hasCameraPermission) {
        cameraUnavailableContent(CameraUnavailableReason.PERMISSION_DENIED)
        return
    }

    val container = remember { PreviewContainerView(CGRectZero.readValue()) }
    val session = remember { AVCaptureSession() }
    // startRunning() blocks, so configuration and start are kept off the main thread; the preview
    // layer is attached synchronously so the view has something to show immediately.
    val sessionQueue = remember { dispatch_queue_create("com.mena97villalobos.preview.session", null) }

    DisposableEffect(session) {
        val previewLayer = AVCaptureVideoPreviewLayer(session = session).apply {
            videoGravity = AVLayerVideoGravityResizeAspectFill
        }
        container.attachPreviewLayer(previewLayer)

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
            session.commitConfiguration()

            dispatch_async(dispatch_get_main_queue()) { container.setNeedsLayout() }
            session.startRunning()
        }

        onDispose {
            container.detachPreviewLayer()
            // Same serial queue as the start, so the two can never interleave. Without this the
            // camera stayed open for the rest of the app's lifetime.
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
