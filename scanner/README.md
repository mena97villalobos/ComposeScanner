# scannerKit

A **Kotlin Multiplatform** barcode and QR-code scanning library for Android and iOS, built on top of Compose Multiplatform.

| Platform | Camera stack | Barcode engine |
|---|---|---|
| Android | CameraX | ML Kit Barcode Scanning |
| iOS | AVFoundation | AVCaptureMetadataOutput + Vision |

---

## Contents

- [Requirements](#requirements)
- [Installation](#installation)
- [Quick start](#quick-start)
- [API reference](#api-reference)
  - [BarcodeScanner](#barcodescanner-composable)
  - [CameraPreview](#camerapreview-composable)
  - [BarcodeResult](#barcoderesult)
  - [BarcodeFormat](#barcodeformat)
  - [BarcodeRect](#barcoderect)
- [Supported formats](#supported-formats)
- [Platform notes](#platform-notes)
- [Architecture overview](#architecture-overview)

---

## Requirements

| | Minimum |
|---|---|
| Android `minSdk` | 24 (Android 7.0) |
| iOS | 16 |
| Kotlin | 2.x |
| Compose Multiplatform | 1.7+ |

---

## Installation

### Android

Add the `CAMERA` permission to your `AndroidManifest.xml`:

```xml
<uses-permission android:name="android.permission.CAMERA" />
```

The library requests the permission at runtime automatically on first composition — you do not need to call `ActivityResultLauncher` yourself.

### iOS

Add a camera usage description to your `Info.plist`:

```xml
<key>NSCameraUsageDescription</key>
<string>Camera is used to scan barcodes.</string>
```

### Gradle (Android consumers / KMP consumers)

The scanner module is distributed as an XCFramework named **`scannerKit`** for iOS and as a standard Gradle module for Android/KMP projects in the same repository.

```kotlin
// settings.gradle.kts
include(":scanner")

// app/build.gradle.kts
dependencies {
    implementation(project(":scanner"))
}
```

---

## Quick start

### Scan any barcode (all formats)

```kotlin
import com.mena97villalobos.scanner.BarcodeScanner
import com.mena97villalobos.scanner.BarcodeResult

@Composable
fun ScannerScreen() {
    var result by remember { mutableStateOf<BarcodeResult?>(null) }
    var scanning by remember { mutableStateOf(true) }

    if (scanning) {
        BarcodeScanner(
            modifier = Modifier.fillMaxSize(),
            onBarcodeSelected = { scanned ->
                result = scanned
                scanning = false
            }
        )
    } else {
        Text("${result?.format}: ${result?.rawValue}")
        Button(onClick = { scanning = true; result = null }) {
            Text("Scan again")
        }
    }
}
```

### Scan QR codes only

```kotlin
BarcodeScanner(
    modifier = Modifier.fillMaxSize(),
    formats = listOf(BarcodeFormat.QR_CODE),
    onBarcodeSelected = { result -> /* … */ }
)
```

### Plain camera preview (no scanning)

```kotlin
CameraPreview(modifier = Modifier.fillMaxSize())
```

---

## API reference

### `BarcodeScanner` composable

```kotlin
@Composable
fun BarcodeScanner(
    modifier: Modifier = Modifier,
    formats: List<BarcodeFormat> = BarcodeFormat.allFormats,
    onBarcodeSelected: (BarcodeResult) -> Unit
)
```

Displays a live camera viewfinder. Floating tooltips appear over every barcode visible in the frame showing the format label and decoded value. Tapping a tooltip fires `onBarcodeSelected` and clears all tooltips.

| Parameter | Description |
|---|---|
| `modifier` | Applied to the scanner container. Usually `Modifier.fillMaxSize()`. |
| `formats` | Symbologies to detect. Narrowing this can improve speed. Defaults to all formats. |
| `onBarcodeSelected` | Called on the main thread when the user taps a tooltip. |

**Behaviour details:**
- Multiple barcodes in frame each get their own tooltip.
- Tooltips auto-dismiss ~2 s after the barcode leaves the frame.
- Camera permission is requested automatically; a text fallback is shown if denied.

---

### `CameraPreview` composable

```kotlin
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp? = null
)
```

Plain camera viewfinder with no scanning logic. Use this when you need a camera feed without barcode detection (e.g. a custom scanning UI built on top). Prefer `BarcodeScanner` for the typical scanning use-case.

| Parameter | Description |
|---|---|
| `modifier` | Applied to the preview container. |
| `width` | Fixed width. `null` fills available width. |
| `height` | Fixed height. `null` fills available height. |

---

### `BarcodeResult`

```kotlin
data class BarcodeResult(
    val rawValue: String,
    val format: BarcodeFormat,
    val bounds: BarcodeRect? = null
)
```

A single detected barcode.

| Property | Description |
|---|---|
| `rawValue` | Decoded string payload (URL, product code, text, etc.). |
| `format` | The detected symbology. |
| `bounds` | Normalized position of the barcode in the preview, or `null` if unavailable. |

---

### `BarcodeFormat`

Enum of all supported symbologies.

```kotlin
BarcodeFormat.allFormats  // every format
BarcodeFormat.all1D       // EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, Code 93, Codabar, ITF
BarcodeFormat.all2D       // QR Code, Data Matrix, Aztec, PDF-417
```

Individual values: `EAN_13`, `EAN_8`, `UPC_A`, `UPC_E`, `CODE_128`, `CODE_39`, `CODE_93`, `CODABAR`, `ITF`, `QR_CODE`, `DATA_MATRIX`, `AZTEC`, `PDF_417`, `UNKNOWN`.

`UNKNOWN` is returned when the platform reports an unmapped format — do not pass it as a filter.

---

### `BarcodeRect`

```kotlin
data class BarcodeRect(
    val centerX: Float,  // 0 = left edge, 1 = right edge
    val centerY: Float   // 0 = top edge,  1 = bottom edge
)
```

Normalized barcode centre position in preview space (`[0, 1]` on both axes). Useful for positioning custom overlays. Both Android and iOS normalize to this coordinate space before returning a result.

---

## Supported formats

| Format | Android | iOS |
|---|---|---|
| EAN-13 | ✓ | ✓ |
| EAN-8 | ✓ | ✓ |
| UPC-A | ✓ | ✓ (reported as EAN-13) |
| UPC-E | ✓ | ✓ |
| Code 128 | ✓ | ✓ |
| Code 39 | ✓ | ✓ |
| Code 93 | ✓ | ✓ |
| Codabar | ✓ | ✓ (via Vision framework) |
| ITF | ✓ | ✓ |
| QR Code | ✓ | ✓ |
| Data Matrix | ✓ | ✓ |
| Aztec | ✓ | ✓ |
| PDF-417 | ✓ | ✓ |

---

## Platform notes

### Android

- Uses **CameraX** for camera management and **ML Kit** for decoding.
- The back camera is used by default.
- Barcodes are throttled to one detection event per unique value per second to avoid flooding the callback.

### iOS

- Uses **AVCaptureMetadataOutput** for all formats except Codabar.
- **Codabar** is detected via the **Vision** framework on video frames throttled to ~3 fps to limit CPU usage.
- UPC-A barcodes are reported by AVFoundation as 13-digit EAN-13 codes with a leading `0`; the library maps them back to `BarcodeFormat.UPC_A` is not currently remapped — they arrive as `EAN_13`.
- The iOS XCFramework is named **`scannerKit`**.

---

## Architecture overview

```
scanner/src/
  commonMain/   ← Public API: BarcodeScanner, CameraPreview, BarcodeResult,
                  BarcodeFormat, BarcodeRect + expect declarations
  androidMain/  ← CameraX + ML Kit implementation
  iosMain/      ← AVFoundation + Vision implementation
  commonTest/       ← Shared unit tests
  androidHostTest/  ← JVM-hosted Android unit tests
  androidDeviceTest/← On-device instrumented tests
```

The public surface is entirely in `commonMain`. Platform code is hidden behind `internal expect/actual` and never leaks into the common API.
