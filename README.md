# ComposeScanner

A Kotlin Multiplatform barcode and QR code scanner and generator for Android and iOS, built on
Compose Multiplatform. One `@Composable` gives you a live viewfinder, on-device decoding, and
camera permission handling on both platforms. Another draws any of the 13 supported formats, and
the same symbol can be exported as SVG or PNG.

The library is two modules. `scanner-generator`, published as
`com.mena97villalobos:scanner-generator`, draws and exports barcodes and has no camera dependency
and no permission. `scanner`, published as `com.mena97villalobos:scanner`, adds the camera scanner
and depends on the generator, so it offers both. On iOS both ship as the `scannerKit` XCFramework.
`composeApp`, `androidApp` and `iosApp` are the demo application.

## What it does

`BarcodeScanner` renders a live camera viewfinder and draws a floating tooltip over **every**
barcode currently visible in the frame, showing the format and the decoded value. Overlapping
tooltips are pushed apart so each stays readable. Tooltips expire about two seconds after a
barcode leaves the frame.

**Selection is by tap.** Tapping a tooltip invokes `onBarcodeSelected` with that
`BarcodeResult` and clears all tooltips. There is deliberately no continuous "every detection"
callback in the public API — if you need one, the scanner is not currently the right tool. After
a selection, hiding the scanner is the caller's job (flip a state flag); the camera is released
as soon as the composable leaves composition.

Camera frames are processed entirely on-device. The library performs no network I/O and
transmits no image data.

`CameraPreview` is also available: the same viewfinder with no scanning, no overlay, and an
optional fixed `width`/`height`.

**Generation.** `BarcodeImage` draws a barcode in any format the scanner reads: QR Code, Data
Matrix, Aztec, PDF417, EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, Code 93, Codabar and ITF.
`encodeBarcode` gives you the symbol as a `BarcodeMatrix`, and `toSvg()` and `toPng()` export it;
Swift can call all three. Generation is pure Kotlin, ported from the ZXing encoders, so Android
and iOS produce the same symbol, module for module. It never throws: input that cannot be encoded,
such as a wrong EAN check digit, comes back as a typed error, and `BarcodeImage` shows your own
content in its place. Text in the 2-D formats is UTF-8, marked with an ECI designator when it is
not plain ASCII. Generation needs no camera, so it also works on emulators and simulators. It ships
in its own artifact, `scanner-generator`, so an app that only draws barcodes does not inherit the
scanner's `CAMERA` permission, ML Kit or CameraX, and that artifact also targets desktop (JVM) and
the web (wasmJs). It is new in the next major release (see `[Unreleased]` in
[CHANGELOG.md](CHANGELOG.md)); 2.0.0 does not include it.

<!-- TODO(screenshot): add a capture of the viewfinder with two overlapping tooltips resolved,
     e.g. docs/images/scanner-tooltips.png, and reference it here. -->

## Platform support

| Platform | Requirements | Camera | Decoding |
|---|---|---|---|
| Android | `minSdk` 24, compiled against SDK 37 | CameraX `androidx.camera:*:1.6.2` | ML Kit `com.google.mlkit:barcode-scanning:17.3.0` |
| iOS | `iosArm64`, `iosSimulatorArm64` | AVFoundation `AVCaptureSession` | `AVCaptureMetadataOutput`, plus Vision for Codabar |
| Desktop (JVM), web (wasmJs) | `scanner-generator` only | — | — (generation only) |

Built with Kotlin 2.4.20 and Compose Multiplatform 1.12.1. `scanner-generator` is compiled against
Compose Multiplatform 1.11.1 instead, so a draw-only app needs less than the table above (see
[its requirements](scanner/README.md#requirements-of-scanner-generator-alone)). Kotlin 2.4 raised
the Kotlin/Native default deployment target to iOS 15.0; the build pins it back so the produced
`scannerKit.framework` keeps declaring **iOS 14.0**. Codabar additionally needs iOS 15, where `VNBarcodeSymbologyCodabar`
was introduced.
The bundled demo Xcode project targets iOS 18.2, so 14.x/15.x are the declared floor rather than a
tested configuration.

**Cameras and simulators.** The iOS Simulator has no camera: the scanner reports
`CameraUnavailableReason.NO_CAMERA` and renders `cameraUnavailableContent` instead of a
viewfinder. Android emulators can emulate a camera, but pointing one at a real barcode is not
practical — verifying scanning behaviour needs a physical device on both platforms. Barcode
generation needs no camera and works the same on emulators and simulators.

## Installation

The library is published to **GitHub Packages**, which requires authentication *even for public
repositories*. Every consumer needs a GitHub personal access token with the `read:packages`
scope; an anonymous Gradle build cannot resolve the artifact. This is a real friction point and
the main reason Maven Central is the intended future home — it is **not** set up yet.

Add the repository in `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://maven.pkg.github.com/mena97villalobos/ComposeScanner")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull
                    ?: System.getenv("GITHUB_ACTOR")
                password = providers.gradleProperty("gpr.token").orNull
                    ?: System.getenv("GITHUB_TOKEN")
            }
        }
    }
}
```

Keep the token out of version control — put it in `~/.gradle/gradle.properties`:

```properties
gpr.user=your-github-username
gpr.token=ghp_yourTokenWithReadPackagesScope
```

Then depend on the library from `commonMain` (or from an Android-only module):

```kotlin
implementation("com.mena97villalobos:scanner:2.0.0")
```

`com.mena97villalobos:scanner` is the root Kotlin Multiplatform module — the one you depend on.
Gradle resolves it to the platform modules (`scanner-android`, `scanner-iosarm64`,
`scanner-iossimulatorarm64`), which you may see in dependency reports but
should not reference directly.

**Only drawing barcodes?** From the next major release (the first with generation), depend on the
generator alone:

```kotlin
implementation("com.mena97villalobos:scanner-generator:<version>")
```

It carries `encodeBarcode`, `BarcodeImage`, `BarcodeMatrix`, `BarcodeStyle`, `toSvg`, `toPng` and
the rest of the generator, in the same package `com.mena97villalobos.scanner`, with only the Kotlin
standard library and Compose `runtime`, `ui` and `foundation` as dependencies: no CameraX, no ML Kit,
and no `CAMERA` permission in your merged manifest. It targets Android, `iosArm64`,
`iosSimulatorArm64`, desktop (`jvm`) and the web (`wasmJs`); Gradle resolves it to
`scanner-generator-android`, `-iosarm64`, `-iossimulatorarm64`, `-jvm` or `-wasm-js`. It asks less
of your build than `scanner` does: Compose Multiplatform 1.11.1 or newer and, on Android,
`compileSdk` 35 or newer (`scanner` needs 1.12.1 and `compileSdk` 37).
`com.mena97villalobos:scanner` depends on it with `api`, so a scanner consumer has the generator
already and needs no second line. If you have both, Gradle keeps them at one version: the generator
lifts an older `scanner` to its own version.

### iOS

If your iOS app is a Compose Multiplatform / KMP app, nothing extra is needed: the dependency
above already covers iOS. Only if Swift code has to reference the library's types do you need to
export it from your own framework:

```kotlin
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            export("com.mena97villalobos:scanner:2.0.0")
        }
    }
    sourceSets.commonMain.dependencies {
        api("com.mena97villalobos:scanner:2.0.0")
    }
}
```

From the next major release, `BarcodeFormat` and the generator's Swift API (`encodeBarcode`,
`toPng`, `toSvg`) come from `scanner-generator`, and `export` is not transitive. A framework that
exports `scanner` must also `export("com.mena97villalobos:scanner-generator:<version>")`, with a
matching `api` dependency, **even if it only scans**: without it Swift sees `BarcodeFormat` (from
`BarcodeResult.format`) under a module-prefixed name, and Swift that names the type stops
compiling. The `scannerKit` XCFramework already exports both.

For a non-Gradle iOS project, every [GitHub Release](https://github.com/mena97villalobos/ComposeScanner/releases)
attaches `scannerKit.xcframework.zip`. Download it, unzip it (you get `scannerKit.xcframework`
alone, with the `NOTICE` and `LICENSE` inside it), and drag `scannerKit.xcframework` into your
Xcode target as an embedded framework (*Embed & Sign*). There is no Swift Package Manager manifest
and no CocoaPods podspec in this repository.

The full integration guide, including troubleshooting, lives in the
[wiki](https://github.com/mena97villalobos/ComposeScanner/wiki).

## Quick start

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mena97villalobos.scanner.BarcodeResult
import com.mena97villalobos.scanner.BarcodeScanner

@Composable
fun ScanScreen() {
    var scanning by remember { mutableStateOf(true) }
    var scanned by remember { mutableStateOf<BarcodeResult?>(null) }

    if (scanning) {
        BarcodeScanner(
            modifier = Modifier.fillMaxSize(),
            onBarcodeSelected = { result ->
                scanned = result
                scanning = false
            }
        )
    } else {
        val result = scanned
        if (result != null) {
            BasicText("${result.format.name}: ${result.rawValue}")
        }
    }
}
```

Restricting the symbologies, and handling an unavailable camera:

```kotlin
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.CameraUnavailableReason

BarcodeScanner(
    modifier = Modifier.fillMaxSize(),
    formats = listOf(BarcodeFormat.QR_CODE, BarcodeFormat.EAN_13),
    onCameraUnavailable = { reason, cause ->
        if (reason == CameraUnavailableReason.PERMISSION_DENIED) promptForSettings()
    },
    cameraUnavailableContent = { reason -> MyLocalizedCameraError(reason) },
    onBarcodeSelected = { result -> handle(result) }
)
```

`formats` defaults to `BarcodeFormat.allFormats`; `BarcodeFormat.all1D` and `BarcodeFormat.all2D`
are also provided. `BarcodeFormat.UNKNOWN` is an output-only value — it is ignored if passed as a
filter, and an empty list falls back to every supported format. Changing `formats` rebuilds the
capture pipeline, so a new filter takes effect immediately.

Each `BarcodeResult` carries `rawValue`, `format`, and `bounds` — a `BarcodeRect?` holding the
barcode's centre normalised to `[0, 1]` in preview space, or `null` when the platform reported no
bounding information.

Generating a barcode:

```kotlin
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeImage
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.toPng

BarcodeImage(
    "https://github.com/mena97villalobos/ComposeScanner",
    BarcodeFormat.QR_CODE,
    contentDescription = "QR code linking to the repository",
    modifier = Modifier.size(240.dp),
)

// Without Compose: validate, then export. The check digit 7 is computed.
val png: ByteArray? = encodeBarcode("590123412345", BarcodeFormat.EAN_13).getOrNull()?.toPng()
```

`BarcodeImage` also takes `options` (QR error-correction level, Data Matrix shape, PDF417
columns, Code 39 Full ASCII and more), a `style`, an `onEncodingFailed` callback and an
`encodingFailedContent` slot. The per-format input rules, the Swift API and guidance on making
codes that scan reliably are in the [library README](scanner/README.md#generating-barcodes).

## Permissions

**Android.** The `scanner` artifact's manifest declares `android.permission.CAMERA` and the
manifest merger adds it to every consuming app — you do not declare it yourself, but you should know
it is merged in. It also declares `android.hardware.camera` and `android.hardware.camera.autofocus`
with `android:required="false"`, so depending on this library does not hide your app from
camera-less devices on Google Play; re-declare them as `required="true"` in your own manifest if
your app genuinely needs a camera. The permission is requested automatically on first
composition and the grant is re-checked on every `ON_RESUME`. The host must be a
`ComponentActivity` — the request uses the Activity Result API.

`scanner-generator` has no manifest entries at all, so an app that depends only on it merges no
permission and no feature, and needs none of this.

**iOS.** Add `NSCameraUsageDescription` to your `Info.plist`. Without it the OS terminates the
app when access is requested. Permission is requested automatically on first composition and
re-checked whenever the app becomes active.

## Supported formats

| Format | Scan: Android | Scan: iOS | Generate |
|---|---|---|---|
| `EAN_13` | ML Kit | AVFoundation | yes |
| `EAN_8` | ML Kit | AVFoundation | yes |
| `UPC_A` | ML Kit | AVFoundation ¹ | yes |
| `UPC_E` | ML Kit | AVFoundation | yes |
| `CODE_128` | ML Kit | AVFoundation | yes |
| `CODE_39` | ML Kit | AVFoundation | yes |
| `CODE_93` | ML Kit | AVFoundation | yes |
| `CODABAR` | ML Kit | Vision ² | yes |
| `ITF` | ML Kit | AVFoundation ³ | yes |
| `PDF_417` | ML Kit | AVFoundation | yes |
| `QR_CODE` | ML Kit | AVFoundation | yes |
| `DATA_MATRIX` | ML Kit | AVFoundation | yes |
| `AZTEC` | ML Kit | AVFoundation | yes |

`BarcodeFormat.UNKNOWN` is returned when a platform reports a symbology the library does not map;
it is never a valid filter value and cannot be generated. Generation is the same Kotlin code on
both platforms, so its column does not differ between Android and iOS.

1. **iOS UPC-A.** AVFoundation has no UPC-A metadata type — it reports UPC-A as a 13-digit EAN-13
   with a leading zero. The library recovers it: if you requested `UPC_A` and did **not** request
   `EAN_13`, a 13-digit all-numeric payload beginning with `0` is reported as `UPC_A` with the
   leading zero stripped, i.e. the canonical 12-digit form. If you requested **both** formats the
   payload is genuinely ambiguous, so it is left as `EAN_13` with all 13 digits.
2. **iOS Codabar.** `AVCaptureMetadataOutput` does not support Codabar. When `CODABAR` is among
   the requested formats the library adds a video-data output and decodes it with the Vision
   framework (`VNDetectBarcodesRequest`), throttled to roughly 3 fps to bound its CPU cost.
3. **iOS ITF.** `ITF` requests both the Interleaved 2-of-5 and ITF-14 metadata types, so 14-digit
   shipping codes are detected as `ITF` too.

## Limitations

- No continuous-detection callback. Selection is by tapping a tooltip; see *What it does* above.
- No torch/flash control, no camera selection (Android prefers the back camera and falls back to
  the front), and no pause/resume API.
- The tooltip's appearance is fixed and not themeable. Only `cameraUnavailableContent` is a
  caller-supplied slot.
- No scanning of still images or gallery photos — camera frames only.
- The overlay is skipped entirely in containers too small to hold one tooltip plus its margins
  (roughly 196 dp wide); the viewfinder still renders.
- Published only to GitHub Packages, so consumers need an authenticated Gradle build. No Maven
  Central, no Swift Package Manager, no CocoaPods.
- No consumer ProGuard/R8 rules file is shipped; ML Kit and CameraX supply their own.
- The scanner is Android and iOS only. The generator (`scanner-generator`) also targets desktop
  (JVM) and the web (wasmJs).
- Swift can call the generator (`encodeBarcode`, `toPng`, `toSvg`) but not the scanner or any
  other `@Composable` function; host those from Kotlin.
- The generator has no QR Kanji mode, no GS1/FNC1, no EAN/UPC add-ons, no human-readable text
  under the bars, no ITF bearer bars, and no DMRE or MicroPDF417.

## What's new in 1.1.0

1.1.0 is primarily a correctness release: the Android camera use cases are now unbound on
dispose (the camera used to stay open for the host Activity's lifetime), the library no longer
calls the process-wide `ProcessCameraProvider.unbindAll()` that tore down the host app's own
CameraX use cases, the iOS capture session is stopped on dispose and started off the main
thread, iOS camera-permission handling was added, and several crashes were fixed — an
`NSInvalidArgumentException` when the iOS session had no camera input, and an
`IllegalArgumentException` in narrow containers. Tooltip positions are now correct for
PreviewView's `FILL_CENTER` crop on Android and for Codabar's coordinate space on iOS, the
`formats` parameter takes effect when changed, and the ML Kit client is closed.

One signature change worth noting: `BarcodeScanner` gained `onCameraUnavailable` and
`cameraUnavailableContent` *before* its trailing `onBarcodeSelected` lambda. Named arguments and
trailing-lambda syntax are unaffected; only a fully positional three-argument call needs
updating.

See the [CHANGELOG](CHANGELOG.md) for the complete list.

## Documentation

| | |
|---|---|
| API reference (Dokka, deployed on each release) | <https://mena97villalobos.github.io/ComposeScanner/> |
| Integration guide, platform notes, troubleshooting | [Wiki](https://github.com/mena97villalobos/ComposeScanner/wiki) |
| Library module reference | [scanner/README.md](scanner/README.md) |
| Why generation is a Kotlin port of ZXing | [docs/adr/0001-pure-kotlin-barcode-generation.md](docs/adr/0001-pure-kotlin-barcode-generation.md) |
| Why the generator is its own artifact | [docs/adr/0002-the-generator-is-its-own-artifact.md](docs/adr/0002-the-generator-is-its-own-artifact.md) |
| Release history | [CHANGELOG.md](CHANGELOG.md) |
| Release process | [.github/RELEASING.md](.github/RELEASING.md) |

## Building from source

```shell
./gradlew :scanner-generator:build :scanner:build   # build and test the library
./gradlew :androidApp:assembleDebug                 # build the Android demo app
./gradlew :scanner-generator:iosSimulatorArm64Test :scanner:iosSimulatorArm64Test  # iOS unit tests (macOS on Apple silicon)
```

Tests live in `<module>/src/commonTest` (shared), `<module>/src/androidHostTest` (JVM-hosted
Android), and `<module>/src/iosTest` (iOS), for both `scanner-generator` and `scanner`; the
generator's `commonTest` also runs on the desktop JVM (`jvmTest`). An `androidDeviceTest` source set
is configured in `scanner` for instrumented tests but currently holds none. The generator's tests
decode every symbol with ZXing on the JVM and with Apple Vision on iOS; the Vision tests need a booted simulator, passed as
`-Pscanner.iosSimulator=<UDID>` (see [CONTRIBUTING.md](CONTRIBUTING.md)).

For the iOS demo, open `iosApp/iosApp.xcodeproj` in Xcode, set your signing team in
`iosApp/Configuration/Config.xcconfig`, and run on a physical device — the Simulator has no
camera.

## Contributing

Contributions are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md), which covers the module
layout, the `expect`/`actual` rule, the documentation requirements for the `scanner` module, and
what CI runs on a pull request. Participation is governed by the
[Code of Conduct](CODE_OF_CONDUCT.md).

To report a security issue, follow [SECURITY.md](SECURITY.md) rather than opening a public issue.

## Licence

Apache License 2.0 — see [LICENSE](LICENSE) and [NOTICE](NOTICE).

The Android implementation of the scanner depends on Google ML Kit and Play Services, which are
**proprietary, not open source**. Applications shipping the `scanner` Android artifact inherit the
[ML Kit Terms of Service](https://developers.google.com/ml-kit/terms) in addition to this
project's Apache-2.0 licence, and are expected to surface the Play Services open-source notices
in-app. The iOS implementation uses neither, and neither does `scanner-generator`, so a draw-only
app does not inherit them. See [NOTICE](NOTICE) for the full third-party breakdown.

The barcode generator contains code ported from [ZXing](https://github.com/zxing/zxing)
(Apache-2.0), whose Data Matrix and PDF417 encoders derive from Barcode4J. It is compiled into the
`scanner-generator` artifacts, which every `scanner` consumer receives too, and into the
XCFramework; `NOTICE` section 4 carries the required notices. ZXing itself is used only by the tests and is not distributed. QR Code is a registered
trademark of DENSO WAVE INCORPORATED.
