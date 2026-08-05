package com.mena97villalobos.scanner

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/**
 * A plain live camera viewfinder with no scanning logic.
 *
 * Use this when you want to display a camera feed without barcode detection overlay.
 * For scanning, prefer [BarcodeScanner] instead.
 *
 * The component fills all available space by default. [width] and [height] are honoured
 * independently: pass either one to fix that axis while the other keeps filling its available
 * space, or both to constrain the preview to a fixed size. This is useful when embedding the
 * preview in a larger layout.
 *
 * Camera permission is requested automatically on first composition and the current grant is
 * re-checked whenever the host application returns to the foreground. The capture session is
 * released when the composable leaves composition, so the camera indicator turns off and no
 * battery is consumed on a preview nobody is looking at.
 *
 * @param modifier Modifier applied to the preview container.
 * @param width Fixed width, or `null` to fill available width.
 * @param height Fixed height, or `null` to fill available height.
 * @param onCameraUnavailable Called on the main thread when the preview cannot be shown. Receives
 *   the [CameraUnavailableReason] and, where the platform provides one, the underlying cause.
 * @param cameraUnavailableContent Rendered in place of the preview when the camera is unavailable.
 *   Override this to supply localized, themed UI; the default is an unlocalized English message
 *   intended only as a development placeholder.
 */
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp? = null,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit = { _, _ -> },
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit = {
        DefaultCameraUnavailableContent(it)
    }
) {
    // Each axis is resolved on its own; previously supplying only one of the two was silently
    // ignored and the preview filled the whole available space.
    val resolvedModifier = modifier
        .let { if (width != null) it.width(width) else it.fillMaxWidth() }
        .let { if (height != null) it.height(height) else it.fillMaxHeight() }

    PlatformCameraPreview(
        modifier = resolvedModifier,
        onCameraUnavailable = onCameraUnavailable,
        cameraUnavailableContent = cameraUnavailableContent
    )
}

@Composable
internal expect fun PlatformCameraPreview(
    modifier: Modifier,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit,
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit
)
