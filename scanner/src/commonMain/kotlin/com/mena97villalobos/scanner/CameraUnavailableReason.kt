package com.mena97villalobos.scanner

/**
 * Why a camera viewfinder could not be shown.
 *
 * Both [BarcodeScanner] and [CameraPreview] report this through their `onCameraUnavailable`
 * callback and pass it to their `cameraUnavailableContent` slot, so a host application can
 * react programmatically (analytics, navigation, deep-linking into system settings) and render
 * its own localized, themed fallback UI instead of the library's plain default.
 *
 * ```kotlin
 * BarcodeScanner(
 *     onCameraUnavailable = { reason, cause ->
 *         if (reason == CameraUnavailableReason.PERMISSION_DENIED) analytics.log("camera_denied")
 *     },
 *     cameraUnavailableContent = { reason ->
 *         when (reason) {
 *             CameraUnavailableReason.PERMISSION_DENIED -> OpenSettingsPrompt()
 *             CameraUnavailableReason.NO_CAMERA -> Text(stringResource(R.string.no_camera))
 *             CameraUnavailableReason.INITIALIZATION_FAILED -> Text(stringResource(R.string.camera_error))
 *         }
 *     },
 *     onBarcodeSelected = { … }
 * )
 * ```
 */
enum class CameraUnavailableReason {
    /**
     * The user has not granted camera permission, or has denied it.
     *
     * Both platforms request permission automatically on first composition and re-check the
     * current grant whenever the host returns to the foreground, so a user who grants access in
     * system settings and comes back sees the viewfinder without any action from the caller.
     */
    PERMISSION_DENIED,

    /** The device reported no usable capture device (for example the iOS Simulator). */
    NO_CAMERA,

    /**
     * The camera stack failed to start.
     *
     * On Android this covers `CameraX` initialization and use-case binding failures; the
     * originating [Throwable] is passed alongside this reason. On iOS the capture session
     * failed to accept the camera input, and the cause is `null` because AVFoundation reports
     * the failure without an exception.
     */
    INITIALIZATION_FAILED
}
