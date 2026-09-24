package com.mena97villalobos.composescanner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeResult
import com.mena97villalobos.scanner.BarcodeScanner
import com.mena97villalobos.scanner.CameraUnavailableReason

/**
 * The Scan tab: the live scanner until a barcode is tapped, then the result with **Scan Again** and
 * **Show as barcode**. [App] composes this only while the tab is selected, so switching to Generate
 * removes [BarcodeScanner] and releases the camera.
 *
 * @param onShowAsBarcode called with the selected result when the user wants to display it on the
 *   Generate tab, so one phone can show what another scans.
 * @param modifier applied to the scanner or to the result.
 */
@Composable
internal fun ScanScreen(onShowAsBarcode: (BarcodeResult) -> Unit, modifier: Modifier = Modifier) {
    var scannedResult by remember { mutableStateOf<BarcodeResult?>(null) }
    val result = scannedResult
    if (result == null) {
        BarcodeScanner(
            modifier = modifier.fillMaxSize(),
            cameraUnavailableContent = { reason -> CameraUnavailableMessage(reason) },
            onBarcodeSelected = { scannedResult = it },
        )
    } else {
        ScanResultDetails(
            result = result,
            onScanAgain = { scannedResult = null },
            onShowAsBarcode = { onShowAsBarcode(result) },
            modifier = modifier,
        )
    }
}

@Composable
private fun ScanResultDetails(
    result: BarcodeResult,
    onScanAgain: () -> Unit,
    onShowAsBarcode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = result.format.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = result.rawValue,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(32.dp))
        Button(onClick = onScanAgain) {
            Text("Scan Again")
        }
        Spacer(modifier = Modifier.height(8.dp))
        // BarcodeFormat.UNKNOWN is output-only and cannot be generated.
        OutlinedButton(onClick = onShowAsBarcode, enabled = result.format != BarcodeFormat.UNKNOWN) {
            Text("Show as barcode")
        }
    }
}

/** Replaces the library's unthemed placeholder, and points emulator and simulator users to the Generate tab. */
@Composable
private fun CameraUnavailableMessage(reason: CameraUnavailableReason) {
    val message = when (reason) {
        CameraUnavailableReason.PERMISSION_DENIED ->
            "Scanning needs camera access. If you declined it, allow it in Settings."
        CameraUnavailableReason.NO_CAMERA -> "This device has no camera."
        CameraUnavailableReason.INITIALIZATION_FAILED -> "The camera couldn't start."
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "The Generate tab works without a camera.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
