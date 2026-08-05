# ComposeScanner

A Kotlin Multiplatform barcode and QR code scanner for Android and iOS, built on Compose
Multiplatform. One `@Composable` gives you a live viewfinder, on-device decoding, and camera
permission handling on both platforms.

The library module is `scanner`, published as `com.mena97villalobos:scanner` and as the
`scannerKit` XCFramework on iOS. `composeApp` and `iosApp` are the demo application.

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

<!-- TODO(screenshot): add a capture of the viewfinder with two overlapping tooltips resolved,
     e.g. docs/images/scanner-tooltips.png, and reference it here. -->

## Platform support

| Platform | Requirements | Camera | Decoding |
|---|---|---|---|
| Android | `minSdk` 24, compiled against SDK 36 | CameraX `androidx.camera:*:1.5.1` | ML Kit `com.google.mlkit:barcode-scanning:17.3.0` |
| iOS | `iosArm64`, `iosSimulatorArm64`, `iosX64` | AVFoundation `AVCaptureSession` | `AVCaptureMetadataOutput`, plus Vision for Codabar |

Built with Kotlin 2.3.20 and Compose Multiplatform 1.10.3. The Gradle build sets no explicit iOS
deployment target, so the produced `scannerKit.framework` declares the Kotlin/Native default of
**iOS 14.0**; Codabar additionally needs iOS 15, where `VNBarcodeSymbologyCodabar` was introduced.
The bundled demo Xcode project targets iOS 18.2, so 14.x/15.x are the declared floor rather than a
tested configuration.

**Cameras and simulators.** The iOS Simulator has no camera: the scanner reports
`CameraUnavailableReason.NO_CAMERA` and renders `cameraUnavailableContent` instead of a
viewfinder. Android emulators can emulate a camera, but pointing one at a real barcode is not
practical — verifying scanning behaviour needs a physical device on both platforms.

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
implementation("com.mena97villalobos:scanner:1.1.0")
```

`com.mena97villalobos:scanner` is the root Kotlin Multiplatform module — the one you depend on.
Gradle resolves it to the platform modules (`scanner-android`, `scanner-iosarm64`,
`scanner-iossimulatorarm64`, `scanner-iosx64`), which you may see in dependency reports but
should not reference directly.

### iOS

If your iOS app is a Compose Multiplatform / KMP app, nothing extra is needed: the dependency
above already covers iOS. Only if Swift code has to reference the library's types do you need to
export it from your own framework:

```kotlin
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            export("com.mena97villalobos:scanner:1.1.0")
        }
    }
    sourceSets.commonMain.dependencies {
        api("com.mena97villalobos:scanner:1.1.0")
    }
}
```

For a non-Gradle iOS project, every [GitHub Release](https://github.com/mena97villalobos/ComposeScanner/releases)
attaches `scannerKit.xcframework.zip`. Download it, unzip it, and drag `scannerKit.xcframework`
into your Xcode target as an embedded framework (*Embed & Sign*). There is no Swift Package
Manager manifest and no CocoaPods podspec in this repository.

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

## Permissions

**Android.** The library's manifest declares `android.permission.CAMERA` and the manifest merger
adds it to every consuming app — you do not declare it yourself, but you should know it is
merged in. It also declares `android.hardware.camera` and `android.hardware.camera.autofocus`
with `android:required="false"`, so depending on this library does not hide your app from
camera-less devices on Google Play; re-declare them as `required="true"` in your own manifest if
your app genuinely needs a camera. The permission is requested automatically on first
composition and the grant is re-checked on every `ON_RESUME`. The host must be a
`ComponentActivity` — the request uses the Activity Result API.

**iOS.** Add `NSCameraUsageDescription` to your `Info.plist`. Without it the OS terminates the
app when access is requested. Permission is requested automatically on first composition and
re-checked whenever the app becomes active.

## Supported formats

| Format | Android | iOS |
|---|---|---|
| `EAN_13` | ML Kit | AVFoundation |
| `EAN_8` | ML Kit | AVFoundation |
| `UPC_A` | ML Kit | AVFoundation ¹ |
| `UPC_E` | ML Kit | AVFoundation |
| `CODE_128` | ML Kit | AVFoundation |
| `CODE_39` | ML Kit | AVFoundation |
| `CODE_93` | ML Kit | AVFoundation |
| `CODABAR` | ML Kit | Vision ² |
| `ITF` | ML Kit | AVFoundation ³ |
| `PDF_417` | ML Kit | AVFoundation |
| `QR_CODE` | ML Kit | AVFoundation |
| `DATA_MATRIX` | ML Kit | AVFoundation |
| `AZTEC` | ML Kit | AVFoundation |

`BarcodeFormat.UNKNOWN` is returned when a platform reports a symbology the library does not map;
it is never a valid filter value.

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
- Android and iOS only. There are no desktop, web, or JVM targets.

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
| Release history | [CHANGELOG.md](CHANGELOG.md) |
| Release process | [.github/RELEASING.md](.github/RELEASING.md) |

## Building from source

```shell
./gradlew :scanner:build                  # build and test the library
./gradlew :composeApp:assembleDebug       # build the Android demo app
./gradlew :scanner:iosSimulatorArm64Test  # iOS unit tests (macOS on Apple silicon)
```

Tests live in `scanner/src/commonTest` (shared), `scanner/src/androidHostTest` (JVM-hosted
Android), and `scanner/src/iosTest` (iOS). An `androidDeviceTest` source set is configured for
instrumented tests but currently holds none.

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

The Android implementation depends on Google ML Kit and Play Services, which are **proprietary,
not open source**. Applications shipping the Android artifact inherit the
[ML Kit Terms of Service](https://developers.google.com/ml-kit/terms) in addition to this
project's Apache-2.0 licence, and are expected to surface the Play Services open-source notices
in-app. The iOS implementation uses neither. See [NOTICE](NOTICE) for the full third-party
breakdown.
