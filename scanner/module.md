# Module scannerKit

A **Kotlin Multiplatform** barcode and QR-code scanning library for Android and iOS, built on
Compose Multiplatform.

| Platform | Camera stack | Barcode engine |
|---|---|---|
| Android (minSdk 24) | CameraX 1.5.1 | ML Kit Barcode Scanning 17.3.0 |
| iOS (framework floor 14.0) | AVFoundation | `AVCaptureMetadataOutput`, plus Vision for Codabar |

## What the library does

`BarcodeScanner` renders a live viewfinder and draws a floating tooltip over every barcode
currently visible, showing its format and decoded value. Overlapping tooltips are pushed apart.
Tapping a tooltip fires `onBarcodeSelected` with that result and clears the tooltips; a tooltip
disappears about two seconds after its barcode leaves the frame.

Selection is by tap: **there is no continuous "every detection" callback in the public API.**
The camera keeps running until the composable leaves composition, at which point it is released
on both platforms.

```kotlin
var scanning by remember { mutableStateOf(true) }

if (scanning) {
    BarcodeScanner(
        modifier = Modifier.fillMaxSize(),
        formats = BarcodeFormat.all2D,           // optional; defaults to allFormats
        onBarcodeSelected = { result ->
            println("${result.format}: ${result.rawValue}")
            scanning = false
        }
    )
}
```

`CameraPreview` is the same viewfinder without any detection, for building a custom camera UI.

## Getting the library

```kotlin
implementation("com.mena97villalobos:scanner:1.1.0")
```

The artifact is published to **GitHub Packages**
(`https://maven.pkg.github.com/mena97villalobos/ComposeScanner`), which requires authentication
even for public repositories: every consumer needs a GitHub personal access token with the
`read:packages` scope, configured in a repository block and kept out of version control. Maven
Central is the intended future home but is not set up yet. The iOS XCFramework, `scannerKit`, is
attached to each GitHub Release as `scannerKit.xcframework.zip` for non-Gradle consumers.

The exact repository/credentials snippet is in the
[library README](https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/README.md#installation).

## Platform requirements

- **Android** — the library's manifest already declares `android.permission.CAMERA` and merges it
  into every consuming app, so you do not declare it yourself. Permission is requested at first
  composition and re-checked on `ON_RESUME`; the host must be a `ComponentActivity`. Consumers must
  compile against `compileSdk` 36 or newer.
- **iOS** — the app must declare `NSCameraUsageDescription` in its `Info.plist`; iOS terminates the
  process on the access request if it is missing. Codabar requires iOS 15 or newer.
- **Simulators** — the iOS Simulator has no camera and reports
  `CameraUnavailableReason.NO_CAMERA`. Android emulators can show a preview but never produce a
  decodable barcode. Camera behaviour must be verified on a physical device.

Camera frames are processed entirely on-device: the library performs no network I/O and transmits
no image data.

## Further reading

- [Library README](https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/README.md)
  — installation, API reference, platform notes, limitations
- [Wiki](https://github.com/mena97villalobos/ComposeScanner/wiki) — step-by-step integration guides
- [Changelog](https://github.com/mena97villalobos/ComposeScanner/blob/main/CHANGELOG.md)
- [Third-party licensing](https://github.com/mena97villalobos/ComposeScanner/blob/main/NOTICE) —
  the Android implementation depends on proprietary Google ML Kit and Play Services components

# Package com.mena97villalobos.scanner

Public API for the scannerKit library. All composables, data types, and enums live here; platform
implementations sit behind internal `expect`/`actual` declarations and are not part of the public
surface.

Entry points:

- [BarcodeScanner] — live camera viewfinder with tap-to-select barcode tooltips
- [CameraPreview] — plain camera viewfinder with no scanning logic
- [BarcodeResult] — decoded payload, format and position of a selected barcode
- [BarcodeFormat] — supported symbologies, plus the `all1D` / `all2D` / `allFormats` subsets
- [BarcodeRect] — normalized `[0, 1]` barcode centre within the camera preview
- [CameraUnavailableReason] — why a viewfinder could not be shown, reported through the
  `onCameraUnavailable` callback and the `cameraUnavailableContent` slot of both composables

Notes that apply across the API:

- The `formats` filter is normalized before it reaches either platform: [BarcodeFormat.UNKNOWN] is
  dropped (it is an output-only value), duplicates are removed, and an empty list falls back to
  [BarcodeFormat.allFormats] rather than disabling detection. Changing `formats` rebuilds the
  capture pipeline, so a new filter takes effect immediately.
- `onBarcodeSelected` and `onCameraUnavailable` are invoked on the main thread.
- On iOS a UPC-A barcode is delivered by AVFoundation as a 13-digit EAN-13 with a leading zero. If
  [BarcodeFormat.UPC_A] was requested and [BarcodeFormat.EAN_13] was not, such a payload is reported
  as [BarcodeFormat.UPC_A] with the leading zero stripped; if both were requested it is ambiguous
  and stays [BarcodeFormat.EAN_13].
