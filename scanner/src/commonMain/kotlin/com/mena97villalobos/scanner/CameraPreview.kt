package com.mena97villalobos.scanner

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/**
 * A plain live camera viewfinder with no scanning logic.
 *
 * Use this when you want to display a camera feed without barcode detection overlay.
 * For scanning, prefer [BarcodeScanner] instead.
 *
 * The component fills all available space by default. Pass explicit [width] and [height] to
 * constrain it to a fixed size, which is useful when embedding the preview in a larger layout.
 *
 * Camera permission is requested automatically on first composition.
 *
 * @param modifier Modifier applied to the preview container.
 * @param width Fixed width, or `null` to fill available width.
 * @param height Fixed height, or `null` to fill available height.
 */
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp? = null
) {
    val resolvedModifier = if (width != null && height != null) {
        modifier.size(width, height)
    } else {
        modifier.fillMaxSize()
    }
    PlatformCameraPreview(modifier = resolvedModifier)
}

@Composable
internal expect fun PlatformCameraPreview(modifier: Modifier)
