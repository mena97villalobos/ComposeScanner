# ComposeScanner

A Kotlin Multiplatform library for barcode and QR code scanning, targeting Android and iOS.

## Project Goal

The goal of this project is to incrementally build a **multiplatform scanner library** — supporting barcode scanning, QR code scanning, and other scanning capabilities — inside the `scanner` module, exposed as a unified KMP API.

The `composeApp` module is a demo application that integrates and exercises the `scanner` library on Android and iOS.

## Module Structure

```
ComposeScanner/
├── scanner/           # The KMP library (the primary deliverable)
│   └── src/
│       ├── commonMain/    # Shared API + expect declarations
│       ├── androidMain/   # Android implementations (actual/actual fun)
│       └── iosMain/       # iOS implementations (actual/actual fun)
├── composeApp/        # Demo app — Android + iOS
│   └── src/
│       ├── commonMain/    # Shared Compose UI
│       ├── androidMain/   # Android entry point (MainActivity)
│       └── iosMain/       # iOS entry point (MainViewController)
└── iosApp/            # Xcode project wrapping the KMP iOS framework
```

The iOS XCFramework produced by the `scanner` module is named **`scannerKit`**.

## Scanner API

### BarcodeScanner

```kotlin
@Composable
fun BarcodeScanner(
    modifier: Modifier = Modifier,
    formats: List<BarcodeFormat> = BarcodeFormat.all1D,
    onBarcodeDetected: (BarcodeResult) -> Unit
)
```

Opens the device camera and streams live frames. `onBarcodeDetected` is called at most once per
unique barcode value per second (debounced) to avoid flooding the caller with repeated callbacks.
On Android the composable requests `android.permission.CAMERA` at runtime on first render — no
extra host-app code required; if permission is denied a "Camera permission required" message
replaces the viewfinder.

### BarcodeResult

```kotlin
data class BarcodeResult(val rawValue: String, val format: BarcodeFormat)
```

### BarcodeFormat

| Value | Description | Android | iOS |
|-------|-------------|---------|-----|
| `EAN_13` | Global retail | ✅ | ✅ |
| `EAN_8` | Small retail | ✅ | ✅ |
| `UPC_A` | North-American retail | ✅ | ✅ * |
| `UPC_E` | Compact UPC | ✅ | ✅ |
| `CODE_128` | Shipping / industrial | ✅ | ✅ |
| `CODE_39` | Healthcare / automotive | ✅ | ✅ |
| `CODE_93` | Canadian Post | ✅ | ✅ |
| `ITF` | Outer packaging | ✅ | ✅ |
| `CODABAR` | Libraries / blood banks | ✅ | ✅ * |
| `PDF_417` | IDs / boarding passes | ✅ | ✅ |
| `UNKNOWN` | Unrecognised format | — | — |

`BarcodeFormat.all1D` is a convenience list of all formats except `UNKNOWN`.

**Platform notes**

- **iOS / UPC-A (\*):** AVFoundation delivers UPC-A as a 13-digit EAN-13 with a leading `0`.
  The `format` field will be `EAN_13` and `rawValue` will carry the extra leading zero.
- **iOS / Codabar (\*):** AVFoundation does not support Codabar natively. The library falls back to
  Apple's Vision framework (`VNDetectBarcodesRequest`) on a dedicated video data output, running at
  ~3 fps. Codabar detection works on iOS 15+.

### Usage example

```kotlin
BarcodeScanner(
    modifier = Modifier.fillMaxSize(),
    formats = listOf(BarcodeFormat.EAN_13, BarcodeFormat.CODE_128),
    onBarcodeDetected = { result ->
        println("Scanned ${result.format}: ${result.rawValue}")
    }
)
```

### Implementation details

| | Android | iOS |
|-|---------|-----|
| Camera | CameraX `androidx.camera:camera-camera2:1.5.1` | `AVCaptureSession` (AVFoundation) |
| Decoding | ML Kit `com.google.mlkit:barcode-scanning:17.3.0` | `AVCaptureMetadataOutput` |
| Source | `scanner/src/androidMain/…/BarcodeScanner.android.kt` | `scanner/src/iosMain/…/BarcodeScanner.ios.kt` |

---

## Platform Targets

| Platform | Min version |
|----------|-------------|
| Android  | API 24 (Android 7.0) |
| iOS      | iosX64, iosArm64, iosSimulatorArm64 |

## Build and Run

### Android

```shell
# Build the library
./gradlew :scanner:assembleDebug

# Build and run the demo app
./gradlew :composeApp:assembleDebug
```

### iOS

Open `/iosApp` in Xcode and run from there, or use the IDE run configuration.

## Contributing to the Scanner Library

See [CLAUDE.md](./CLAUDE.md) for AI-agent-specific instructions, and the guide below for any contributor.

### Adding a New Scanner Feature

1. **Define the public API in `commonMain`** — add an `expect` declaration or a common interface in `scanner/src/commonMain/kotlin/com/mena97villalobos/scanner/`.
2. **Implement for Android** — add the `actual` implementation in `scanner/src/androidMain/kotlin/com/mena97villalobos/scanner/`. Use CameraX + ML Kit (or ZXing) for camera/decoding work.
3. **Implement for iOS** — add the `actual` implementation in `scanner/src/iosMain/kotlin/com/mena97villalobos/scanner/`. Use AVFoundation for camera access and the Vision framework for decoding.
4. **Wire it into the demo app** — add a screen or button in `composeApp/src/commonMain/kotlin/com/mena97villalobos/composescanner/App.kt` that exercises the new feature.
5. **Write tests** — unit tests live in `scanner/src/commonTest/` (or `androidHostTest/`); device tests in `scanner/src/androidDeviceTest/`.

### Code Conventions

- All public scanner APIs live in package `com.mena97villalobos.scanner`.
- Use `expect`/`actual` for platform-specific implementations; keep the common interface as narrow as possible.
- Do not add dependencies to `commonMain` that are not available on all targets — platform-specific deps go in the appropriate source set.
- The demo app (`composeApp`) should always compile and run after any library change.

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html).