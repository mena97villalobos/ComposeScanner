package com.mena97villalobos.scanner

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun BarcodeScanner(
    modifier: Modifier = Modifier,
    formats: List<BarcodeFormat> = BarcodeFormat.all1D,
    onBarcodeDetected: (BarcodeResult) -> Unit
) {
    PlatformBarcodeScanner(
        modifier = modifier,
        formats = formats,
        onBarcodeDetected = onBarcodeDetected
    )
}

@Composable
internal expect fun PlatformBarcodeScanner(
    modifier: Modifier,
    formats: List<BarcodeFormat>,
    onBarcodeDetected: (BarcodeResult) -> Unit
)
