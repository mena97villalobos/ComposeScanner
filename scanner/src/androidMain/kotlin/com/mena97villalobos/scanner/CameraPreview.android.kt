package com.mena97villalobos.scanner

import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
internal actual fun PlatformCameraPreview(
    modifier: Modifier,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit,
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val onCameraUnavailableState = rememberUpdatedState(onCameraUnavailable)
    val hasCameraPermission = rememberCameraPermissionGranted()

    var failure by remember { mutableStateOf<Pair<CameraUnavailableReason, Throwable?>?>(null) }

    LaunchedEffect(hasCameraPermission, failure) {
        val current = failure
        when {
            !hasCameraPermission ->
                onCameraUnavailableState.value(CameraUnavailableReason.PERMISSION_DENIED, null)
            current != null -> onCameraUnavailableState.value(current.first, current.second)
        }
    }

    if (!hasCameraPermission) {
        cameraUnavailableContent(CameraUnavailableReason.PERMISSION_DENIED)
        return
    }

    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }

    DisposableEffect(previewView, lifecycleOwner) {
        var disposed = false
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        val boundUseCases = mutableListOf<UseCase>()

        future.addListener({
            if (disposed) return@addListener
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                val selector = cameraProvider.preferredSelector()
                if (selector == null) {
                    failure = CameraUnavailableReason.NO_CAMERA to null
                    return@addListener
                }
                val preview = Preview.Builder().build()
                    .also { it.setSurfaceProvider(previewView.surfaceProvider) }
                // Bind only this preview and release only this preview — never unbindAll(), which
                // is process-wide and would close the host application's own CameraX use cases.
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
                boundUseCases += preview
            } catch (t: Throwable) {
                // Runs on the main looper; without this catch an initialization or binding
                // failure would propagate uncaught and crash the host application.
                failure = CameraUnavailableReason.INITIALIZATION_FAILED to t
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            runCatching {
                if (boundUseCases.isNotEmpty()) {
                    provider?.unbind(*boundUseCases.toTypedArray())
                }
            }
        }
    }

    val currentFailure = failure
    if (currentFailure != null) {
        cameraUnavailableContent(currentFailure.first)
    } else {
        AndroidView(factory = { previewView }, modifier = modifier)
    }
}
