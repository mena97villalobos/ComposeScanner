package com.mena97villalobos.scanner

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectBase
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureVideoOrientation
import platform.AVFoundation.AVCaptureVideoOrientationLandscapeLeft
import platform.AVFoundation.AVCaptureVideoOrientationLandscapeRight
import platform.AVFoundation.AVCaptureVideoOrientationPortrait
import platform.AVFoundation.AVCaptureVideoOrientationPortraitUpsideDown
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.CoreGraphics.CGRect
import platform.QuartzCore.CATransaction
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceOrientation
import platform.UIKit.UIView

/**
 * Host view for an [AVCaptureVideoPreviewLayer] that keeps the layer's geometry and the capture
 * connections' orientation correct across rotations and resizes.
 *
 * Two iOS behaviours make this necessary, and neither is handled by simply adding a sublayer:
 * - A `CALayer` added with `addSublayer` does **not** autoresize with its superlayer on iOS
 *   (`autoresizingMask` is macOS-only), so its frame must be reset on every layout pass.
 *   Compose's `UIKitView(update = …)` callback is a *recomposition* hook, not a layout hook — a
 *   rotation that changes only the view's size never triggers it, leaving a stale frame.
 * - `AVCaptureVideoPreviewLayer` does not track device orientation on its own; the video
 *   connection's orientation has to be set explicitly or the image renders sideways.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class PreviewContainerView @ObjCObjectBase.OverrideInit constructor(
    frame: CValue<CGRect>
) : UIView(frame = frame) {

    private var previewLayer: AVCaptureVideoPreviewLayer? = null

    /**
     * Connection of the video-data output used for Codabar/Vision decoding, if any. Its
     * orientation is kept in step with the preview so Vision analyses the same upright image the
     * user sees — otherwise Codabar bounding boxes land in a different coordinate space from
     * every other format's.
     */
    var videoDataConnection: AVCaptureConnection? = null

    fun attachPreviewLayer(layer: AVCaptureVideoPreviewLayer) {
        previewLayer?.removeFromSuperlayer()
        previewLayer = layer
        this.layer.addSublayer(layer)
        setNeedsLayout()
    }

    fun detachPreviewLayer() {
        previewLayer?.removeFromSuperlayer()
        previewLayer = null
        videoDataConnection = null
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        val layer = previewLayer ?: return

        // Disable the implicit CALayer animation so the preview resizes instantly with the view
        // rather than sliding into place a beat behind it.
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        layer.setFrame(bounds)
        CATransaction.commit()

        val orientation = currentVideoOrientation()
        layer.connection?.applyOrientation(orientation)
        videoDataConnection?.applyOrientation(orientation)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun AVCaptureConnection.applyOrientation(orientation: AVCaptureVideoOrientation) {
    if (isVideoOrientationSupported()) videoOrientation = orientation
}

/**
 * Maps the physical device orientation onto the capture orientation.
 *
 * Landscape is deliberately inverted: `UIDeviceOrientationLandscapeLeft` means the device's *top*
 * points left, which puts the camera in `AVCaptureVideoOrientationLandscapeRight`. Face-up,
 * face-down and unknown orientations carry no useful rotation, so they fall back to portrait.
 */
private fun currentVideoOrientation(): AVCaptureVideoOrientation =
    when (UIDevice.currentDevice.orientation) {
        UIDeviceOrientation.UIDeviceOrientationLandscapeLeft -> AVCaptureVideoOrientationLandscapeRight
        UIDeviceOrientation.UIDeviceOrientationLandscapeRight -> AVCaptureVideoOrientationLandscapeLeft
        UIDeviceOrientation.UIDeviceOrientationPortraitUpsideDown -> AVCaptureVideoOrientationPortraitUpsideDown
        else -> AVCaptureVideoOrientationPortrait
    }
