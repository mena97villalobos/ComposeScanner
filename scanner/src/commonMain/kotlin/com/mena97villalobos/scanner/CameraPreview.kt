package com.mena97villalobos.scanner

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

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
