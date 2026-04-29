package com.mena97villalobos.scanner

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPresetHigh
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.UIKit.UIView

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun PlatformCameraPreview(modifier: Modifier) {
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
            val previewLayer = AVCaptureVideoPreviewLayer(session = session).apply {
                videoGravity = AVLayerVideoGravityResizeAspectFill
            }
            container.layer.addSublayer(previewLayer)
            session.startRunning()
            container
        },
        update = { view ->
            val layer = view.layer.sublayers
                ?.firstOrNull() as? AVCaptureVideoPreviewLayer
            layer?.setFrame(view.bounds)
        },
        modifier = modifier
    )
}
