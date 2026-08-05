package com.mena97villalobos.scanner

import android.annotation.SuppressLint
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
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
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

private const val MAX_TRACKED_BARCODES = 200

/** A detected value is re-reported at most once per second, so tooltips do not flicker. */
private const val DETECTION_THROTTLE_MS = 1_000L

@SuppressLint("UnsafeOptInUsageError")
@Composable
internal actual fun PlatformBarcodeScanner(
    modifier: Modifier,
    formats: List<BarcodeFormat>,
    onBarcodeDetected: (BarcodeResult) -> Unit,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit,
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val onBarcodeDetectedState = rememberUpdatedState(onBarcodeDetected)
    val onCameraUnavailableState = rememberUpdatedState(onCameraUnavailable)
    val hasCameraPermission = rememberCameraPermissionGranted()

    var failure by remember { mutableStateOf<Pair<CameraUnavailableReason, Throwable?>?>(null) }

    // Reported from an effect rather than inline so the callback fires once per state change
    // instead of on every recomposition.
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
        PreviewView(context).apply {
            // Made explicit because mapToPreviewSpace() reproduces exactly this scale type when
            // converting ML Kit bounding boxes into preview coordinates.
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val geometry = remember { PreviewGeometry() }
    val lastDetectedTimes = remember {
        object : LinkedHashMap<String, Long>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) =
                size > MAX_TRACKED_BARCODES
        }
    }

    // Keyed on formats so a changed filter rebuilds the capture pipeline. Previously the filter
    // was captured once inside AndroidView's factory and every later change was silently ignored.
    DisposableEffect(previewView, formats, lifecycleOwner) {
        var disposed = false
        val analysisExecutor = Executors.newSingleThreadExecutor()
        // formats is normalized upstream, so this list is never empty and never contains UNKNOWN.
        val mlKitFormats = formats.mapNotNull { it.toMlKitFormatOrNull() }
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(mlKitFormats.first(), *mlKitFormats.drop(1).toIntArray())
            .build()
        val scanner = BarcodeScanning.getClient(options)

        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
            val mediaImage = imageProxy.image
            if (mediaImage == null) {
                imageProxy.close()
                return@setAnalyzer
            }
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)
            // ML Kit dispatches these listeners on the main looper, so lastDetectedTimes and the
            // Compose state they feed are only ever touched from the main thread.
            scanner.process(inputImage)
                .addOnSuccessListener { barcodes ->
                    val now = System.currentTimeMillis()
                    barcodes.forEach { barcode ->
                        val value = barcode.rawValue ?: return@forEach
                        val last = lastDetectedTimes[value]
                        if (last != null && now - last <= DETECTION_THROTTLE_MS) return@forEach
                        lastDetectedTimes[value] = now

                        val bounds = barcode.boundingBox?.let { box ->
                            // ML Kit reports coordinates in the rotated display space.
                            val (frameW, frameH) =
                                if (rotationDegrees == 90 || rotationDegrees == 270) {
                                    imageProxy.height.toFloat() to imageProxy.width.toFloat()
                                } else {
                                    imageProxy.width.toFloat() to imageProxy.height.toFloat()
                                }
                            mapToPreviewSpace(
                                box = box,
                                rotatedFrameWidth = frameW,
                                rotatedFrameHeight = frameH,
                                viewWidth = geometry.viewWidth,
                                viewHeight = geometry.viewHeight
                            )
                        }
                        onBarcodeDetectedState.value(
                            BarcodeResult(
                                rawValue = value,
                                format = barcode.format.toBarcodeFormat(),
                                bounds = bounds
                            )
                        )
                    }
                }
                .addOnFailureListener { /* non-fatal: frame dropped; closed in the completion listener */ }
                .addOnCompleteListener { imageProxy.close() }
        }

        val layoutListener = previewView.trackGeometry(geometry)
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
                // Only this composable's use cases are bound and later released — never
                // unbindAll(), which is process-wide and would tear down the host application's
                // own CameraX use cases.
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, imageAnalysis)
                boundUseCases += preview
                boundUseCases += imageAnalysis
            } catch (t: Throwable) {
                // getInstance() fails with InitializationException and bindToLifecycle() with
                // IllegalArgumentException; both run on the main looper and would otherwise
                // propagate uncaught and crash the host application.
                failure = CameraUnavailableReason.INITIALIZATION_FAILED to t
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            previewView.removeOnLayoutChangeListener(layoutListener)
            imageAnalysis.clearAnalyzer()
            runCatching {
                if (boundUseCases.isNotEmpty()) {
                    provider?.unbind(*boundUseCases.toTypedArray())
                }
            }
            scanner.close()
            analysisExecutor.shutdown()
        }
    }

    val currentFailure = failure
    if (currentFailure != null) {
        cameraUnavailableContent(currentFailure.first)
    } else {
        AndroidView(factory = { previewView }, modifier = modifier)
    }
}

/**
 * Picks the back camera, falling back to the front camera on devices that only have one, and
 * returning `null` when the device exposes no camera at all.
 */
internal fun ProcessCameraProvider.preferredSelector(): CameraSelector? = when {
    hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
    hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
    else -> null
}

internal fun BarcodeFormat.toMlKitFormatOrNull(): Int? = when (this) {
    BarcodeFormat.EAN_13 -> Barcode.FORMAT_EAN_13
    BarcodeFormat.EAN_8 -> Barcode.FORMAT_EAN_8
    BarcodeFormat.UPC_A -> Barcode.FORMAT_UPC_A
    BarcodeFormat.UPC_E -> Barcode.FORMAT_UPC_E
    BarcodeFormat.CODE_128 -> Barcode.FORMAT_CODE_128
    BarcodeFormat.CODE_39 -> Barcode.FORMAT_CODE_39
    BarcodeFormat.CODE_93 -> Barcode.FORMAT_CODE_93
    BarcodeFormat.CODABAR -> Barcode.FORMAT_CODABAR
    BarcodeFormat.ITF -> Barcode.FORMAT_ITF
    BarcodeFormat.PDF_417 -> Barcode.FORMAT_PDF417
    BarcodeFormat.QR_CODE -> Barcode.FORMAT_QR_CODE
    BarcodeFormat.DATA_MATRIX -> Barcode.FORMAT_DATA_MATRIX
    BarcodeFormat.AZTEC -> Barcode.FORMAT_AZTEC
    BarcodeFormat.UNKNOWN -> null
}

internal fun Int.toBarcodeFormat(): BarcodeFormat = when (this) {
    Barcode.FORMAT_EAN_13 -> BarcodeFormat.EAN_13
    Barcode.FORMAT_EAN_8 -> BarcodeFormat.EAN_8
    Barcode.FORMAT_UPC_A -> BarcodeFormat.UPC_A
    Barcode.FORMAT_UPC_E -> BarcodeFormat.UPC_E
    Barcode.FORMAT_CODE_128 -> BarcodeFormat.CODE_128
    Barcode.FORMAT_CODE_39 -> BarcodeFormat.CODE_39
    Barcode.FORMAT_CODE_93 -> BarcodeFormat.CODE_93
    Barcode.FORMAT_CODABAR -> BarcodeFormat.CODABAR
    Barcode.FORMAT_ITF -> BarcodeFormat.ITF
    Barcode.FORMAT_PDF417 -> BarcodeFormat.PDF_417
    Barcode.FORMAT_QR_CODE -> BarcodeFormat.QR_CODE
    Barcode.FORMAT_DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
    Barcode.FORMAT_AZTEC -> BarcodeFormat.AZTEC
    else -> BarcodeFormat.UNKNOWN
}
