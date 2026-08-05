package com.mena97villalobos.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Tracks whether the app is authorized to use the camera, requesting access on first composition.
 *
 * iOS previously had no permission handling at all: the capture session was configured
 * unconditionally, so a denied or undetermined authorization produced a black viewfinder with no
 * explanation — while the public KDoc promised the Android behaviour on both platforms.
 *
 * The authorization status is re-read whenever the app becomes active, so a user who grants access
 * in Settings and returns sees the viewfinder without restarting the app.
 *
 * Requires `NSCameraUsageDescription` in the host app's `Info.plist`; iOS terminates the process
 * on the access request if it is missing.
 *
 * @return `true` while camera access is authorized.
 */
@Composable
internal fun rememberCameraPermissionGranted(): Boolean {
    var granted by remember { mutableStateOf(isCameraAuthorized()) }

    LaunchedEffect(Unit) {
        if (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) ==
            AVAuthorizationStatusNotDetermined
        ) {
            AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { result ->
                // The completion handler runs on an arbitrary queue; Compose state must only be
                // written from the main thread.
                dispatch_async(dispatch_get_main_queue()) { granted = result }
            }
        }
    }

    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(
            UIApplicationDidBecomeActiveNotification,
            null,
            NSOperationQueue.mainQueue
        ) { _ -> granted = isCameraAuthorized() }
        onDispose { center.removeObserver(observer) }
    }

    return granted
}

private fun isCameraAuthorized(): Boolean =
    AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized
