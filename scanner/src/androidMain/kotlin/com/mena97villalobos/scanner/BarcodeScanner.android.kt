package com.mena97villalobos.scanner

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

private const val MAX_TRACKED_BARCODES = 200

@SuppressLint("UnsafeOptInUsageError")
@Composable
internal actual fun PlatformBarcodeScanner(
    modifier: Modifier,
    formats: List<BarcodeFormat>,
    onBarcodeDetected: (BarcodeResult) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val onBarcodeDetectedState = rememberUpdatedState(onBarcodeDetected)
    val lastDetectedTimes = remember {
        object : java.util.LinkedHashMap<String, Long>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) =
                size > MAX_TRACKED_BARCODES
        }
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) launcher.launch(Manifest.permission.CAMERA)
    }

    if (hasCameraPermission) {
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val mlkitFormatList = formats.mapNotNull { it.toMlKitFormatOrNull() }
                val options = BarcodeScannerOptions.Builder()
                    .apply {
                        if (mlkitFormatList.isEmpty()) {
                            setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
                        } else {
                            setBarcodeFormats(
                                mlkitFormatList[0],
                                *mlkitFormatList.drop(1).toIntArray()
                            )
                        }
                    }
                    .build()
                val scanner = BarcodeScanning.getClient(options)

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null) {
                        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
                        val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)
                        scanner.process(inputImage)
                            .addOnSuccessListener { barcodes ->
                                val now = System.currentTimeMillis()
                                barcodes.forEach { barcode ->
                                    val value = barcode.rawValue ?: return@forEach
                                    val last = lastDetectedTimes[value]
                                    if (last == null || now - last > 1_000L) {
                                        lastDetectedTimes[value] = now
                                        val bounds = barcode.boundingBox?.let { box ->
                                            // ML Kit returns coordinates in the rotated display space.
                                            val (displayW, displayH) = if (rotationDegrees == 90 || rotationDegrees == 270)
                                                imageProxy.height.toFloat() to imageProxy.width.toFloat()
                                            else
                                                imageProxy.width.toFloat() to imageProxy.height.toFloat()
                                            BarcodeRect(
                                                centerX = box.centerX() / displayW,
                                                centerY = box.centerY() / displayH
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
                            }
                            .addOnFailureListener { /* non-fatal: frame dropped; imageProxy closed in addOnCompleteListener */ }
                            .addOnCompleteListener { imageProxy.close() }
                    } else {
                        imageProxy.close()
                    }
                }

                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    val provider = future.get()
                    val preview = Preview.Builder().build()
                        .also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis
                    )
                }, ContextCompat.getMainExecutor(ctx))

                previewView
            },
            modifier = modifier
        )
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            BasicText("Camera permission required")
        }
    }
}

private fun BarcodeFormat.toMlKitFormatOrNull(): Int? = when (this) {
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

private fun Int.toBarcodeFormat(): BarcodeFormat = when (this) {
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
