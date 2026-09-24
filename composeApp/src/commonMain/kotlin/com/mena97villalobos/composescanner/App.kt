package com.mena97villalobos.composescanner

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mena97villalobos.scanner.BarcodeImage
import com.mena97villalobos.scanner.BarcodeScanner

/** The demo's top-level tabs, in display order. */
internal enum class DemoTab(val title: String) {
    Scan("Scan"),
    Generate("Generate"),
}

/**
 * The demo app shared by Android and iOS: a **Scan** tab that exercises [BarcodeScanner] and a
 * **Generate** tab that exercises [BarcodeImage] and `encodeBarcode`.
 *
 * Only the selected tab is composed, so leaving the Scan tab releases the camera. The Generate
 * tab's state lives here, which keeps it across tab switches and lets "Show as barcode" on a scan
 * result fill it in.
 */
@Composable
fun App() {
    var selectedTab by rememberSaveable { mutableStateOf(DemoTab.Scan) }
    val generator = rememberSaveable(saver = GeneratorState.Saver) { GeneratorState() }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize()) {
                // The surface runs under the status bar (edge-to-edge on Android, ignoresSafeArea on
                // iOS); the tabs themselves sit below the system bars and the notch.
                Surface(color = MaterialTheme.colorScheme.surface) {
                    PrimaryTabRow(
                        selectedTabIndex = selectedTab.ordinal,
                        modifier = Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                        ),
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        DemoTab.entries.forEach { tab ->
                            Tab(
                                selected = tab == selectedTab,
                                onClick = { selectedTab = tab },
                                text = { Text(tab.title) },
                            )
                        }
                    }
                }
                val tabContent = Modifier.weight(1f).fillMaxWidth()
                when (selectedTab) {
                    DemoTab.Scan -> ScanScreen(
                        onShowAsBarcode = { result ->
                            generator.prefill(result.rawValue, result.format)
                            selectedTab = DemoTab.Generate
                        },
                        modifier = tabContent,
                    )
                    DemoTab.Generate -> GenerateScreen(state = generator, modifier = tabContent)
                }
            }
        }
    }
}
