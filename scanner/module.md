# Module scannerKit

A **Kotlin Multiplatform** library for Android and iOS, built on Compose Multiplatform, that
scans barcodes and QR codes with the camera and generates them.

| Platform | Camera stack | Barcode engine (scanning) | Barcode generation |
|---|---|---|---|
| Android (minSdk 24) | CameraX 1.6.2 | ML Kit Barcode Scanning 17.3.0 | shared Kotlin code |
| iOS (framework floor 14.0) | AVFoundation | `AVCaptureMetadataOutput`, plus Vision for Codabar | shared Kotlin code |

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

## Generating barcodes

`BarcodeImage` draws a barcode in any of the 13 formats the scanner reads, and `encodeBarcode`
returns the symbol as a `BarcodeMatrix` that `toSvg()` and `toPng()` export. The encoders are pure
Kotlin in `commonMain`, ported from ZXing 3.5.4, so both platforms produce the same symbol, module
for module. Nothing throws: input that cannot be encoded comes back as a typed
`BarcodeEncodingError`, and `BarcodeImage` draws your `encodingFailedContent` in its place.

```kotlin
BarcodeImage(
    "https://github.com/mena97villalobos/ComposeScanner",
    BarcodeFormat.QR_CODE,
    contentDescription = "QR code linking to the repository",
    modifier = Modifier.size(240.dp),
)

when (val result = encodeBarcode("5901234123458", BarcodeFormat.EAN_13)) {
    is BarcodeEncodingResult.Success -> result.matrix.toPng()
    is BarcodeEncodingResult.Failure -> result.error   // InvalidCheckDigit(expected = '7', actual = '8')
}
```

Generation needs no camera and no permission, so it also works on the Android emulator and the
iOS Simulator. Swift can call `encodeBarcode`, `BarcodeMatrix.get(x:y:)`, `toSvg()` and `toPng()`;
the composables, `drawBarcode` and `toImageBitmap` are Kotlin-only. The per-format input rules,
character sets and ECI, scan-reliability guidance and the Swift names are in the
[library README](https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/README.md#generating-barcodes).

## Getting the library

```kotlin
implementation("com.mena97villalobos:scanner:2.0.0")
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
  compile against `compileSdk` 37 or newer, with Android Gradle Plugin 9.1.0 or newer and the
  Kotlin Gradle plugin 2.3.0 or newer (AGP 9's built-in Kotlin defaults to 2.2.10, which cannot
  read the library's Kotlin 2.4 metadata).
- **iOS** — the app must declare `NSCameraUsageDescription` in its `Info.plist`; iOS terminates the
  process on the access request if it is missing. Kotlin 2.4.20 or newer is needed to read the
  klibs. Codabar requires iOS 15 or newer.
- **Simulators** — the iOS Simulator has no camera and reports
  `CameraUnavailableReason.NO_CAMERA`. Android emulators can show a preview but never produce a
  decodable barcode. Camera behaviour must be verified on a physical device.

Camera frames are processed entirely on-device: the library performs no network I/O and transmits
no image data. Barcode generation does no I/O at all.

## Further reading

- [Library README](https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/README.md)
  — installation, API reference, platform notes, limitations
- [Wiki](https://github.com/mena97villalobos/ComposeScanner/wiki) — step-by-step integration guides
- [Changelog](https://github.com/mena97villalobos/ComposeScanner/blob/main/CHANGELOG.md)
- [Third-party licensing](https://github.com/mena97villalobos/ComposeScanner/blob/main/NOTICE) —
  the Android implementation depends on proprietary Google ML Kit and Play Services components, and
  the barcode generator contains code ported from ZXing (Apache-2.0). QR Code is a registered
  trademark of DENSO WAVE INCORPORATED.
- [Design decision](https://github.com/mena97villalobos/ComposeScanner/blob/main/docs/adr/0001-pure-kotlin-barcode-generation.md)
  — why generation is a Kotlin port of ZXing

# Package com.mena97villalobos.scanner

Public API for the scannerKit library. All composables, data types, and enums live here. The
scanner's platform implementations sit behind internal `expect`/`actual` declarations and are not
part of the public surface; the barcode generator is pure common code with no platform
implementation at all.

Scanning entry points:

- [BarcodeScanner] — live camera viewfinder with tap-to-select barcode tooltips
- [CameraPreview] — plain camera viewfinder with no scanning logic
- [BarcodeResult] — decoded payload, format and position of a selected barcode
- [BarcodeFormat] — supported symbologies, plus the `all1D` / `all2D` / `allFormats` subsets
- [BarcodeRect] — normalized `[0, 1]` barcode centre within the camera preview
- [CameraUnavailableReason] — why a viewfinder could not be shown, reported through the
  `onCameraUnavailable` callback and the `cameraUnavailableContent` slot of both composables

Generation entry points:

- [encodeBarcode] — encodes text or bytes as a [BarcodeMatrix]; returns a [BarcodeEncodingResult]
  and never throws
- [BarcodeEncodingError] — why a value could not be encoded, one subtype per reason; its `message`
  never contains the payload
- [BarcodeMatrix] and [QuietZone] — the immutable grid of modules and its recommended margin
- [BarcodeOptions] — character set, ECI and the per-format options: [QrCodeOptions],
  [DataMatrixOptions], [AztecOptions], [Pdf417Options], [Code128Options] and [Code39Options]
- [BarcodeImage] — encodes and draws a barcode, or draws an already-encoded [BarcodeMatrix]
- [BarcodeStyle] — colours, quiet zone and [BarcodeScaling] for every renderer
- [rememberBarcodePainter] and [drawBarcode] — a `Painter` and the `DrawScope` primitive
- [toSvg], [toPng] and [toImageBitmap] — export a [BarcodeMatrix] without composition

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
- [BarcodeFormat.allFormats] is also exactly the set of formats [encodeBarcode] can generate;
  [BarcodeFormat.UNKNOWN] gives [BarcodeEncodingError.UnsupportedFormat].
- Every generation option class is immutable, compares by value, has a `copy(...)` and a `Default`,
  and never throws from its constructor: an out-of-range option is reported by [encodeBarcode] as
  [BarcodeEncodingError.InvalidOption], and only when the requested format reads it.
