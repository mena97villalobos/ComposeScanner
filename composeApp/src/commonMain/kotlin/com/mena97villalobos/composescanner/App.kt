package com.mena97villalobos.composescanner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.BarcodeResult
import com.mena97villalobos.scanner.BarcodeScanner

@Composable
fun App() {
    var scannedResult by remember { mutableStateOf<BarcodeResult?>(null) }
    var showScanner by remember { mutableStateOf(true) }

    MaterialTheme {
        if (showScanner) {
            BarcodeScanner(
                modifier = Modifier.fillMaxSize(),
                onBarcodeSelected = { result ->
                    scannedResult = result
                    showScanner = false
                }
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val result = scannedResult
                if (result != null) {
                    Text(
                        text = result.format.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = result.rawValue,
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
                Spacer(modifier = Modifier.height(32.dp))
                Button(onClick = { showScanner = true; scannedResult = null }) {
                    Text("Scan Again")
                }
            }
        }
    }
}