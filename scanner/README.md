# scannerKit

A **Kotlin Multiplatform** barcode and QR-code scanning library for Android and iOS, built on top of Compose Multiplatform.

| Platform | Camera stack | Barcode engine |
|---|---|---|
| Android | CameraX 1.5.1 | ML Kit Barcode Scanning 17.3.0 |
| iOS | AVFoundation | `AVCaptureMetadataOutput` + Vision (Codabar only) |

- **Maven coordinate:** `com.mena97villalobos:scanner:2.0.0` — published to **GitHub Packages**, which requires an access token even though the repository is public. See [Installation](#installation).
- **iOS XCFramework:** `scannerKit`, attached to every GitHub Release as `scannerKit.xcframework.zip`.
- **API reference:** <https://mena97villalobos.github.io/ComposeScanner/>
- **Step-by-step integration guide:** [ComposeScanner wiki](https://github.com/mena97villalobos/ComposeScanner/wiki) → [Getting Started](https://github.com/mena97villalobos/ComposeScanner/wiki/Getting-Started)

---

## Contents

- [How the scanner behaves](#how-the-scanner-behaves)
- [Requirements](#requirements)
- [Installation](#installation)
  - [1. Add the GitHub Packages repository](#1-add-the-github-packages-repository)
  - [2. Add the dependency](#2-add-the-dependency)
  - [3. Android setup](#3-android-setup)
  - [4. iOS setup](#4-ios-setup)
  - [Consuming the XCFramework without Gradle](#consuming-the-xcframework-without-gradle)
  - [Building against the module in this repository](#building-against-the-module-in-this-repository)
- [Quick start](#quick-start)
- [API reference](#api-reference)
  - [BarcodeScanner](#barcodescanner-composable)
  - [CameraPreview](#camerapreview-composable)
  - [BarcodeResult](#barcoderesult)
  - [BarcodeFormat](#barcodeformat)
  - [BarcodeRect](#barcoderect)
  - [CameraUnavailableReason](#cameraunavailablereason)
- [Supported formats](#supported-formats)
- [Platform notes](#platform-notes)
- [Emulators and simulators](#emulators-and-simulators)
- [Third-party licensing and app size](#third-party-licensing-and-app-size)
- [Privacy](#privacy)
- [Limitations](#limitations)
- [Upgrading to 2.0.0](#upgrading-to-200)
- [Upgrading to 1.1.0](#upgrading-to-110)
- [Architecture overview](#architecture-overview)

---

## How the scanner behaves

`BarcodeScanner` is a viewfinder with a built-in selection UI, not a detection stream.

1. It renders a live camera preview filling the `Modifier` you give it.
2. It draws a floating tooltip over **every** barcode currently visible in the frame, showing the format name and the decoded value. Overlapping tooltips are pushed apart so each stays readable.
3. When the user **taps** a tooltip, `onBarcodeSelected` fires with that `BarcodeResult` and all tooltips are cleared.
4. A tooltip disappears roughly **2 seconds** after its barcode stops being seen.

**There is no continuous "every detection" callback in the public API.** Selection is by tap, and `onBarcodeSelected` is the only way a decoded value leaves the library. If you need every frame's detections, this library does not currently expose them.

The camera keeps running after a selection — nothing pauses on its own. Remove the composable from composition (e.g. flip a `showScanner` flag) when you are done; disposal releases the camera on both platforms.

---

## Requirements

| | Value | Why |
|---|---|---|
| Android `minSdk` | **24** (Android 7.0) | declared in `scanner/build.gradle.kts` |
| Android `compileSdk` of the **consumer** | **36** or newer | not this AAR itself (`minCompileSdk=1`) but its AndroidX dependencies: `androidx.core:core:1.18.0` and `androidx.activity:activity-compose:1.13.0` both declare `minCompileSdk=36`, and AGP fails the build below it |
| Android Gradle Plugin of the **consumer** | **8.9.1** or newer | `minAndroidGradlePluginVersion` of those same AndroidX artifacts |
| iOS deployment target | **14.0** for the framework to link; **15.0** for Codabar | the published `scannerKit.framework` declares `MinimumOSVersion 14.0`; Codabar uses `VNBarcodeSymbologyCodabar`, which Apple added in iOS 15 |
| Kotlin | **2.3.21** or newer | the klibs are produced by 2.3.21 and an older Kotlin/Native compiler cannot read them |
| Compose Multiplatform | **1.11.1** or newer | `runtime`, `ui` and `foundation` 1.11.1 are exposed as `api` dependencies |
| JDK (to build the library) | **17** | see [CONTRIBUTING.md](../CONTRIBUTING.md) |

The iOS demo app in this repository builds with a deployment target of 18.2, so 14.x/15.x are the framework's declared floor rather than a tested configuration. iOS targets published: `iosArm64` and `iosSimulatorArm64`. `iosX64` (the Intel simulator) was dropped in 2.0.0 — Compose Multiplatform 1.11 stopped publishing iosX64 artifacts, so the target can no longer be built. Apple silicon simulators use `iosSimulatorArm64`. There is no desktop, web, or plain-JVM target.

---

## Installation

### 1. Add the GitHub Packages repository

The library is published to `https://maven.pkg.github.com/mena97villalobos/ComposeScanner`.

> **GitHub Packages requires authentication even for public repositories.** An anonymous Gradle build cannot resolve `com.mena97villalobos:scanner`. Every consumer — including CI — needs a GitHub personal access token with the **`read:packages`** scope. This is a real cost of consuming this library today; Maven Central is the intended future home but is **not** set up yet (no Sonatype account, no GPG key — see [`.github/RELEASING.md`](../.github/RELEASING.md)).

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven {
            name = "ComposeScannerGitHubPackages"
            url = uri("https://maven.pkg.github.com/mena97villalobos/ComposeScanner")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull
                    ?: System.getenv("GITHUB_ACTOR")
                password = providers.gradleProperty("gpr.token").orNull
                    ?: System.getenv("GITHUB_TOKEN")
            }
            // Optional but recommended: never send credentials for unrelated modules.
            content { includeGroup("com.mena97villalobos") }
        }
    }
}
```

Keep the token out of version control. Put it in `~/.gradle/gradle.properties`:

```properties
gpr.user=your-github-username
gpr.token=ghp_yourTokenWithReadPackagesScope
```

…or export `GITHUB_ACTOR` / `GITHUB_TOKEN` in the environment, which is what GitHub Actions provides for free:

```yaml
- run: ./gradlew build
  env:
    GITHUB_ACTOR: ${{ github.actor }}
    GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}
```

If your build declares repositories in `build.gradle.kts` instead of `settings.gradle.kts`, the same `maven { … }` block goes inside that project's `repositories { }`.

### 2. Add the dependency

Kotlin Multiplatform consumer — declare it once in `commonMain`:

```kotlin
// build.gradle.kts (your shared module)
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("com.mena97villalobos:scanner:2.0.0")
        }
    }
}
```

Android-only consumer:

```kotlin
// build.gradle.kts (your app module)
dependencies {
    implementation("com.mena97villalobos:scanner:2.0.0")
}
```

Both use the same coordinate. `com.mena97villalobos:scanner` is the root Kotlin Multiplatform module; Gradle Module Metadata resolves it to the platform module your target needs — `scanner-android`, `scanner-iosarm64` or `scanner-iossimulatorarm64`. Those names show up in dependency reports and in the GitHub Packages listing; depend on the root coordinate, not on them.

The following are `api` dependencies and therefore land on your compile classpath: `org.jetbrains.compose.runtime:runtime`, `org.jetbrains.compose.ui:ui` and `org.jetbrains.compose.foundation:foundation` (1.11.1). `kotlinx-coroutines-core` 1.9.0 and the Kotlin stdlib are `implementation`/runtime dependencies.

Each release also dispatches a `library-released` event to [`mena97villalobos/ComposeLibsBom`](https://github.com/mena97villalobos/ComposeLibsBom); if you use that BOM, consult its own documentation for the platform coordinate.

### 3. Android setup

**You do not need to declare the camera permission.** The library's own manifest declares it and the manifest merger folds it into your app:

```xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-feature android:name="android.hardware.camera" android:required="false" />
<uses-feature android:name="android.hardware.camera.autofocus" android:required="false" />
```

Know that this happens: **any app depending on this library ships the `CAMERA` permission**, and Play Store listings will show it. The two `uses-feature` entries are declared `required="false"` deliberately — a bare `CAMERA` permission makes Play infer `android.hardware.camera` as *required*, which would hide every consumer from camera-less devices (Chromebooks, TVs, some tablets). If your app genuinely requires a camera, re-declare the feature in your own manifest with `android:required="true"`; the merger ORs the flag, so `true` wins.

At runtime the library requests `CAMERA` itself on first composition and re-reads the grant on every `ON_RESUME`, so a user who grants it in system Settings and comes back sees the viewfinder immediately. **The hosting activity must be a `ComponentActivity`** (the standard Compose host) because the request goes through the Activity Result API.

### 4. iOS setup

Add a camera usage description to the **app's** `Info.plist`. iOS terminates the process on the access request if it is missing — this is a crash, not a denial:

```xml
<key>NSCameraUsageDescription</key>
<string>Camera access is required to scan barcodes.</string>
```

For a normal KMP app, your shared module depends on the library and the iOS framework is produced from that shared module:

```kotlin
// build.gradle.kts (your shared module)
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "shared"
            isStatic = true
            // Only needed if Swift/Obj-C must see scannerKit's own declarations.
            // Calling the composables from Kotlin does not require it.
            export("com.mena97villalobos:scanner:2.0.0")
        }
    }
    sourceSets {
        // api(), not implementation(): export() requires an `api` dependency.
        commonMain.dependencies {
            api("com.mena97villalobos:scanner:2.0.0")
        }
    }
}
```

The scanner UI is hosted from Kotlin and embedded in SwiftUI/UIKit like any Compose Multiplatform screen:

```kotlin
// iosMain
fun MainViewController() = ComposeUIViewController { ScannerScreen() }
```

```swift
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
```

### Consuming the XCFramework without Gradle

Every GitHub Release attaches `scannerKit.xcframework.zip`:

1. Download it from <https://github.com/mena97villalobos/ComposeScanner/releases>.
2. `unzip scannerKit.xcframework.zip` — you get `scannerKit.xcframework` (device arm64, simulator arm64, simulator x86_64).
3. Drag `scannerKit.xcframework` into your Xcode target, or add it under **Target → General → Frameworks, Libraries, and Embedded Content**.
4. Set it to **Embed & Sign**.

There is **no Swift Package Manager manifest and no CocoaPods podspec** in this repository, so there is no `.package(url:)` or `pod` line to copy — manual embedding is the only non-Gradle path.

Note what this framework is good for: the public API consists of `@Composable` functions, which Swift cannot call. The XCFramework is useful when Kotlin code of yours drives the UI (a KMP shared module, a `ComposeUIViewController`), not as a Swift-callable scanner SDK.

### Building against the module in this repository

Inside this repository (and only here), the demo app depends on the module directly:

```kotlin
// settings.gradle.kts
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
include(":scanner")

// composeApp/build.gradle.kts
commonMain.dependencies {
    implementation(projects.scanner)   // typesafe accessor for project(":scanner")
}
```

No repository or token is involved on this path — it is a project dependency, not a published artifact.

---

## Quick start

### Scan any barcode, stop after the first selection

`Text` and `Button` below come from Material 3, which you supply — the library depends only on Compose `runtime`, `ui` and `foundation`.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mena97villalobos.scanner.BarcodeResult
import com.mena97villalobos.scanner.BarcodeScanner

@Composable
fun ScannerScreen() {
    var result by remember { mutableStateOf<BarcodeResult?>(null) }
    var scanning by remember { mutableStateOf(true) }

    if (scanning) {
        BarcodeScanner(
            modifier = Modifier.fillMaxSize(),
            onBarcodeSelected = { scanned ->
                result = scanned
                scanning = false      // removes the scanner and releases the camera
            }
        )
    } else {
        val scanned = result
        if (scanned != null) {
            Text("${scanned.format}: ${scanned.rawValue}")
        }
        Button(onClick = { scanning = true; result = null }) {
            Text("Scan again")
        }
    }
}
```

### Scan QR codes only

```kotlin
import com.mena97villalobos.scanner.BarcodeFormat

BarcodeScanner(
    modifier = Modifier.fillMaxSize(),
    formats = listOf(BarcodeFormat.QR_CODE),
    onBarcodeSelected = { result -> /* … */ }
)
```

`BarcodeFormat.all1D` and `BarcodeFormat.all2D` are ready-made subsets.

### Handle a camera that cannot be shown

The default `cameraUnavailableContent` is an unlocalized English string meant for development only, so override it before shipping.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mena97villalobos.scanner.BarcodeScanner
import com.mena97villalobos.scanner.CameraUnavailableReason

BarcodeScanner(
    modifier = Modifier.fillMaxSize(),
    onCameraUnavailable = { reason, cause ->
        println("Camera unavailable: $reason (${cause?.message})")   // log it however you log
    },
    cameraUnavailableContent = { reason ->
        val message = when (reason) {
            CameraUnavailableReason.PERMISSION_DENIED -> "Allow camera access in Settings to scan."
            CameraUnavailableReason.NO_CAMERA -> "This device has no camera."
            CameraUnavailableReason.INITIALIZATION_FAILED -> "The camera could not be started."
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(message)   // your own localized, themed UI belongs here
        }
    },
    onBarcodeSelected = { result -> /* … */ }
)
```

### Plain camera preview (no scanning)

```kotlin
import com.mena97villalobos.scanner.CameraPreview

CameraPreview(modifier = Modifier.fillMaxSize())
```

---

## API reference

Everything public lives in package `com.mena97villalobos.scanner`. Generated KDoc: <https://mena97villalobos.github.io/ComposeScanner/>.

### `BarcodeScanner` composable

```kotlin
@Composable
fun BarcodeScanner(
    modifier: Modifier = Modifier,
    formats: List<BarcodeFormat> = BarcodeFormat.allFormats,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit = { _, _ -> },
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit = { /* default */ },
    onBarcodeSelected: (BarcodeResult) -> Unit
)
```

| Parameter | Description |
|---|---|
| `modifier` | Applied to the scanner container. Usually `Modifier.fillMaxSize()`. |
| `formats` | Symbologies to detect. Defaults to `BarcodeFormat.allFormats`. Narrowing it can improve detection speed. Changing it **rebuilds the capture pipeline**, so a new filter takes effect immediately. |
| `onCameraUnavailable` | Called on the main thread when the viewfinder cannot be shown. Receives the reason and, where the platform provides one, the underlying `Throwable`. Default: no-op. |
| `cameraUnavailableContent` | Rendered **instead of** the viewfinder when the camera is unavailable. Default: an unlocalized English message meant only as a development placeholder — override it in production. |
| `onBarcodeSelected` | Called on the main thread when the user taps a tooltip. Required, and the trailing lambda. |

Format-filter normalization, applied before either platform sees the list:

- `BarcodeFormat.UNKNOWN` is dropped — it is an output-only value that no platform accepts as a filter.
- Duplicates are removed.
- An **empty** result falls back to `BarcodeFormat.allFormats`. Passing `emptyList()` therefore means "scan everything", identically on both platforms. (Before 1.1.0 an empty list meant "scan everything" on Android and "scan nothing" on iOS.)

Tooltip behaviour:

- One tooltip per visible barcode, keyed on the decoded value; a value re-detected within one second is ignored. Two barcodes carrying the *same* payload therefore collapse into a single tooltip.
- Expiry is swept twice a second; a tooltip is removed once its barcode has not been seen for ~2 s.
- Tooltips are `180.dp` wide with the value on a single ellipsized line, positioned above the barcode centre and clamped to the container with an `8.dp` margin.
- If the container cannot hold one tooltip plus its margins — narrower than ~196 dp, or too short (~62 dp at the default font scale, more at larger font scales) — the viewfinder renders **without** tooltips instead of crashing. This was an `IllegalArgumentException` before 1.1.0.

Lifecycle: on disposal the Android use cases are unbound and the iOS capture session is stopped and torn down, so the platform camera indicator turns off.

### `CameraPreview` composable

```kotlin
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp? = null,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit = { _, _ -> },
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit = { /* default */ }
)
```

A live viewfinder with no scanning logic — for a custom camera UI. Prefer `BarcodeScanner` for scanning.

| Parameter | Description |
|---|---|
| `modifier` | Applied to the preview container. |
| `width` | Fixed width, or `null` to fill the available width. |
| `height` | Fixed height, or `null` to fill the available height. |
| `onCameraUnavailable` | Same contract as `BarcodeScanner`. |
| `cameraUnavailableContent` | Same contract as `BarcodeScanner`. |

`width` and `height` are resolved independently: passing only one fixes that axis while the other keeps filling. Permission handling and disposal behave exactly as in `BarcodeScanner`.

### `BarcodeResult`

```kotlin
data class BarcodeResult(
    val rawValue: String,
    val format: BarcodeFormat,
    val bounds: BarcodeRect? = null
)
```

| Property | Description |
|---|---|
| `rawValue` | Decoded string payload (URL, product code, text, …). |
| `format` | Detected symbology; `UNKNOWN` if the platform reported something unmapped. |
| `bounds` | Normalized **centre** of the barcode in preview space, or `null` when the platform did not supply usable geometry (for example before the preview view has been laid out). |

### `BarcodeFormat`

```kotlin
BarcodeFormat.all1D       // EAN_13, EAN_8, UPC_A, UPC_E, CODE_128, CODE_39, CODE_93, CODABAR, ITF
BarcodeFormat.all2D       // PDF_417, QR_CODE, DATA_MATRIX, AZTEC
BarcodeFormat.allFormats  // all1D + all2D — the default; excludes UNKNOWN
```

Entries: `EAN_13`, `EAN_8`, `UPC_A`, `UPC_E`, `CODE_128`, `CODE_39`, `CODE_93`, `CODABAR`, `ITF`, `PDF_417`, `QR_CODE`, `DATA_MATRIX`, `AZTEC`, `UNKNOWN`.

`UNKNOWN` is only ever an output: it is returned when a platform reports a symbology this library does not map. Passing it as a filter is harmless — it is stripped — but pointless.

### `BarcodeRect`

```kotlin
data class BarcodeRect(
    val centerX: Float,  // 0 = left edge, 1 = right edge
    val centerY: Float   // 0 = top edge,  1 = bottom edge
)
```

Normalized centre position in `[0, 1]` preview space, in the coordinate space of the composable's own bounds. Both platforms normalize into this space — including the Android `FILL_CENTER` crop and the iOS `resizeAspectFill` crop — so you can position your own overlay by multiplying by the container size. There is no width/height and no corner points.

### `CameraUnavailableReason`

New in 1.1.0. Passed to both `onCameraUnavailable` and `cameraUnavailableContent`.

| Value | When |
|---|---|
| `PERMISSION_DENIED` | Camera permission is not granted (not yet answered, or denied). Both platforms request it automatically and re-check when the app returns to the foreground, so this state can clear itself without any action from you. |
| `NO_CAMERA` | The device exposes no usable capture device. The **iOS Simulator always reports this**; on Android it means neither a back nor a front camera is available. |
| `INITIALIZATION_FAILED` | The camera stack failed to start. On Android this covers CameraX initialization and use-case binding failures, and the originating `Throwable` is passed as `cause`. On iOS the capture session refused the camera input and `cause` is `null`, because AVFoundation reports the failure without an exception. |

`cause` is non-null only for Android `INITIALIZATION_FAILED`.

---

## Supported formats

| Format | Android (ML Kit) | iOS |
|---|---|---|
| EAN-13 | yes | yes |
| EAN-8 | yes | yes |
| UPC-A | yes | yes, with a caveat — see [iOS UPC-A](#ios) |
| UPC-E | yes | yes |
| Code 128 | yes | yes |
| Code 39 | yes | yes |
| Code 93 | yes | yes |
| Codabar | yes | yes, via the Vision framework |
| ITF | yes | yes (requests both Interleaved 2-of-5 and ITF-14) |
| PDF-417 | yes | yes |
| QR Code | yes | yes |
| Data Matrix | yes | yes |
| Aztec | yes | yes |

---

## Platform notes

### Android

- **CameraX** (`androidx.camera:*:1.5.1`) drives the preview and analysis; **ML Kit** (`com.google.mlkit:barcode-scanning:17.3.0`) decodes.
- The back camera is preferred; the front camera is used on devices that only have one; if neither exists, `NO_CAMERA` is reported.
- Analysis uses `STRATEGY_KEEP_ONLY_LATEST`, so frames are dropped rather than queued under load.
- Each unique decoded value is reported at most once per second, and at most 200 recently-seen values are tracked (LRU).
- The preview is a `PreviewView` with `FILL_CENTER`. Bounding boxes are mapped through the same crop before normalization; skipping that step put tooltips off-target by up to ~19% of the view width whenever the analysis and view aspect ratios differed.
- Camera permission is requested on first composition and re-read on every `ON_RESUME`. **The host must be a `ComponentActivity`.**
- On disposal only the use cases this composable bound are unbound. The library never calls `ProcessCameraProvider.unbindAll()` — that is process-wide and used to tear down the host application's own CameraX use cases.
- The ML Kit client is closed on disposal.

### iOS

- `AVCaptureSession` at `AVCaptureSessionPresetHigh`, previewed through an `AVCaptureVideoPreviewLayer` with `AVLayerVideoGravityResizeAspectFill`.
- Configuration, `startRunning()` and teardown all run on a private serial dispatch queue. `startRunning()` is a blocking call and used to freeze the UI thread for the whole camera warm-up.
- Requested metadata types are intersected with `availableMetadataObjectTypes` **after** the input is attached. Assigning a type the session does not offer throws `NSInvalidArgumentException` — the Simulator crash fixed in 1.1.0.
- **Codabar is not supported by `AVCaptureMetadataOutput`.** It is detected with the **Vision** framework (`VNDetectBarcodesRequest`, symbology `VNBarcodeSymbologyCodabar`) on a separate video-data output, throttled to ~3 fps to bound CPU cost. Vision reports bottom-left-origin boxes normalized to the full buffer, so they are converted through the preview layer to match every other format's coordinate space.
- **UPC-A.** AVFoundation has no UPC-A metadata type: it reports a UPC-A code as a 13-digit EAN-13 with a leading zero, and the library requests UPC-A *as* EAN-13. Disambiguation at 1.1.0: if you requested `UPC_A` and did **not** request `EAN_13`, a 13-digit all-numeric payload starting with `0` is reported as `UPC_A` with the leading zero stripped (the canonical 12-digit form). If you requested **both**, the payload is genuinely ambiguous and stays `EAN_13` with all 13 digits. Android has a native UPC-A type and is unaffected.
- Because the default `formats` includes `CODABAR`, the default configuration always adds that second video-data output and runs Vision on every third frame. If you do not need Codabar, leaving it out of `formats` removes the output entirely and saves the CPU.
- Device rotation is handled: the preview layer's frame is reset on every layout pass and the capture connections' `videoOrientation` is updated, including the Vision video-data connection.
- Camera authorization is requested on first composition and re-read on `UIApplicationDidBecomeActive`. `NSCameraUsageDescription` is mandatory — without it iOS terminates the app at the request.
- On disposal the session is stopped and its inputs and outputs are removed, so the privacy indicator turns off.

---

## Emulators and simulators

**The scanner cannot be exercised on a simulator.** This is the single most common surprise for both users and contributors.

- **iOS Simulator:** no camera at all. `AVCaptureDevice.defaultDeviceWithMediaType` returns nil, `CameraUnavailableReason.NO_CAMERA` is reported and your `cameraUnavailableContent` renders. This is correct behaviour, not a bug.
- **Android emulator:** can emulate a camera, so the viewfinder may appear — but the synthetic scene will not produce a decodable barcode, so nothing is ever detected.

Use a physical Android phone or iPhone plus something to scan (a printed barcode, or one displayed on a second screen) before concluding anything about camera behaviour.

---

## Third-party licensing and app size

This library's own code is Apache-2.0 (see [LICENSE](../LICENSE)). Its dependencies are not all open source — the full breakdown is in [NOTICE](../NOTICE), and the parts that affect Android consumers are:

- **ML Kit is proprietary.** `com.google.mlkit:barcode-scanning` and the `com.google.android.gms:play-services-*` artifacts it drags in are **not** open source. They are governed by the [ML Kit Terms of Service](https://developers.google.com/ml-kit/terms) and the Google APIs Terms of Service. Apache-2.0 covers this project's code only; it cannot and does not relicense those components. Depending on the Android artifact means accepting those terms.
- **The transitive graph is substantial.** Resolving `scanner-android` also brings in `play-services-mlkit-barcode-scanning`, `play-services-base`, `play-services-basement`, `play-services-tasks`, `firebase-components`, `firebase-encoders*`, `com.google.android.datatransport:*` and `com.google.android.odml:image`. Expect a few MB of APK growth from the barcode model and these libraries, and check `./gradlew :yourApp:dependencies` before assuming a conflict-free upgrade of your own Play Services versions.
- **OSS notices.** Apps shipping ML Kit and Play Services are expected to surface those SDKs' open-source notices in-app; the supported route is the [Play services OSS licences plugin](https://developers.google.com/android/guides/opensource).
- **iOS pays none of this.** The iOS implementation uses only Apple system frameworks (AVFoundation, Vision, CoreGraphics, UIKit) — no ML Kit, no Play Services, and no Apple code redistributed in the published artifacts.

---

## Privacy

Camera frames are processed **entirely on-device**. The library performs no network I/O, transmits no image data, writes nothing to disk, and persists no decoded values. A decoded value goes to your `onBarcodeSelected` callback and nowhere else; everything that happens to it afterwards is your application's responsibility. See [SECURITY.md](../SECURITY.md) for the full threat model.

---

## Limitations

Known gaps in 2.0.0, stated here rather than silently omitted. None of these features exist:

- **No continuous-detection callback.** Values leave the library only when the user taps a tooltip.
- **No torch/flash control**, and no exposure, zoom or focus controls.
- **No camera selection.** The back camera is chosen automatically, with a front-camera fallback; you cannot request one explicitly.
- **No pause/resume.** To stop scanning, remove the composable from composition.
- **No tooltip customization.** Size (`180.dp` wide), colours, corner radius and the single-line ellipsized value are fixed. The only slot you can style is `cameraUnavailableContent`.
- **`bounds` is a centre point only** — no size, no corner points, no rotation angle.
- **No still-image or gallery scanning.** Live camera only.
- **No consumer ProGuard/R8 rules file** is shipped by this module. ML Kit and CameraX ship their own; if you hit an R8 issue, it is worth reporting.
- **Swift cannot call the API directly** — the public surface is `@Composable` functions.
- **No Swift Package Manager or CocoaPods distribution**, and no Maven Central artifact. GitHub Packages with a token is the only Gradle channel.
- **Android/iOS only.** No desktop, web, or plain-JVM targets.
- **No instrumented test suite.** `scanner/src/androidDeviceTest/` is configured in the build but has no sources; camera behaviour is verified by hand on hardware.

---

## Upgrading to 2.0.0

**`iosX64` is gone.** The Intel-simulator target and its `scanner-iosx64` artifact are no longer
published. Compose Multiplatform 1.11 stopped shipping `iosX64` artifacts, so the target can no
longer be built at all — this is an upstream removal, not a choice.

The Kotlin API is **unchanged**; no declaration was added, removed or renamed. If you build for
`iosArm64` and `iosSimulatorArm64` — every Apple silicon Mac and every physical device — the
upgrade is a version-number change and nothing else.

If you still declare `iosX64`, remove it:

```kotlin
kotlin {
    // Before
    listOf(iosArm64(), iosSimulatorArm64(), iosX64()).forEach { … }
    // After
    listOf(iosArm64(), iosSimulatorArm64()).forEach { … }
}
```

Keeping `iosX64` fails at dependency resolution, not at compile time: Gradle reports that
`com.mena97villalobos:scanner` has no variant matching `iosX64`. Staying on 1.1.x is the only way
to keep that target.

Also in 2.0.0: Compose Multiplatform 1.11.1, Kotlin 2.3.21, and Dokka 2.2.0 (which is
configuration-cache compatible, so building the docs no longer needs `--no-configuration-cache`).

---

## Upgrading to 1.1.0

`BarcodeScanner` gained two parameters — `onCameraUnavailable` and `cameraUnavailableContent` — **before** the trailing `onBarcodeSelected` lambda. Both have defaults.

Named arguments and trailing-lambda syntax are unaffected:

```kotlin
// Compiles unchanged on 1.0.x and 1.1.0
BarcodeScanner(modifier = Modifier.fillMaxSize()) { result -> handle(result) }
BarcodeScanner(
    modifier = Modifier.fillMaxSize(),
    formats = BarcodeFormat.all2D,
    onBarcodeSelected = { result -> handle(result) }
)
```

Only a fully positional three-argument call needs updating:

```kotlin
// 1.0.x call site — no longer compiles: the third positional argument is now
// onCameraUnavailable, not onBarcodeSelected
BarcodeScanner(Modifier.fillMaxSize(), BarcodeFormat.all2D, { result -> handle(result) })

// 1.1.0
BarcodeScanner(Modifier.fillMaxSize(), BarcodeFormat.all2D) { result -> handle(result) }
```

Behavioural changes worth knowing about when you upgrade: `formats` now takes effect when it changes (it was captured once and ignored thereafter); an empty `formats` list now means "all formats" on iOS too; and the camera is genuinely released on disposal on both platforms. The full list is in [CHANGELOG.md](../CHANGELOG.md).

---

## Architecture overview

```
scanner/src/
  commonMain/       Public API: BarcodeScanner, CameraPreview, BarcodeResult,
                    BarcodeFormat, BarcodeRect, CameraUnavailableReason,
                    tooltip layout/collision logic, internal expect declarations
  androidMain/      CameraX + ML Kit actuals, permission handling, preview-crop geometry
  iosMain/          AVFoundation + Vision actuals, permission handling, preview container view
  commonTest/       Shared unit tests (format subsets, filter normalization,
                    result semantics, tooltip placement)
  androidHostTest/  JVM-hosted tests (Android format mapping, FILL_CENTER geometry)
  iosTest/          iOS unit tests (AVFoundation format mapping, UPC-A disambiguation)
```

The public surface is entirely in `commonMain`. Platform code sits behind `internal expect`/`actual` (`PlatformBarcodeScanner`, `PlatformCameraPreview`) and never leaks into the common API.

Tests run as:

```shell
./gradlew :scanner:testAndroidHostTest      # commonTest + androidHostTest
./gradlew :scanner:iosSimulatorArm64Test    # commonTest + iosTest (macOS, Apple silicon)
./gradlew :scanner:lint
```

`scanner/src/androidDeviceTest/` is wired up in `build.gradle.kts` but currently contains no sources.

For repository layout, contribution workflow and the release process, see [CONTRIBUTING.md](../CONTRIBUTING.md) and [.github/RELEASING.md](../.github/RELEASING.md).
