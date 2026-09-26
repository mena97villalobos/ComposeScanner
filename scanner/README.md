# scannerKit

A **Kotlin Multiplatform** library for Android and iOS, built on top of Compose Multiplatform, that **scans** barcodes and QR codes with the camera and **generates** them. The generator also runs on desktop and the web.

| Platform | Camera stack | Barcode engine (scanning) | Barcode generation |
|---|---|---|---|
| Android | CameraX 1.6.2 | ML Kit Barcode Scanning 17.3.0 | shared Kotlin code |
| iOS | AVFoundation | `AVCaptureMetadataOutput` + Vision (Codabar only) | shared Kotlin code |
| Desktop (`jvm`) | — | — | shared Kotlin code (`scanner-generator` only) |
| Web (`wasmJs`) | — | — | shared Kotlin code (`scanner-generator` only) |

Generation is pure Kotlin in `commonMain`, ported from the ZXing 3.5.4 encoders. Every platform runs the same code and produces the same symbol, module for module, and generation adds no runtime dependency. It lives in its own module and artifact, `scanner-generator`, with no camera dependency and no permission; `scanner` depends on it, so this README documents both.

- **Maven coordinates:** `com.mena97villalobos:scanner:2.0.0` (scanning, plus generation from the next major) and, from the next major, `com.mena97villalobos:scanner-generator` (generation only, no camera, no permission) — published to **GitHub Packages**, which requires an access token even though the repository is public. See [Installation](#installation).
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
- [Generating barcodes](#generating-barcodes)
- [API reference](#api-reference)
  - [BarcodeScanner](#barcodescanner-composable)
  - [CameraPreview](#camerapreview-composable)
  - [BarcodeResult](#barcoderesult)
  - [BarcodeFormat](#barcodeformat)
  - [BarcodeRect](#barcoderect)
  - [CameraUnavailableReason](#cameraunavailablereason)
  - [Generation API](#generation-api)
- [Supported formats](#supported-formats)
- [Input rules per format](#input-rules-per-format)
- [Character sets and ECI](#character-sets-and-eci)
- [Symbol sizes and quiet zones](#symbol-sizes-and-quiet-zones)
- [Scan-reliability guidance](#scan-reliability-guidance)
- [Showing a scanned barcode again](#showing-a-scanned-barcode-again)
- [Using the generator from Swift](#using-the-generator-from-swift)
- [Platform notes](#platform-notes)
- [Emulators and simulators](#emulators-and-simulators)
- [Third-party licensing and app size](#third-party-licensing-and-app-size)
- [Privacy](#privacy)
- [Limitations](#limitations)
- [Upgrading to the next major](#upgrading-to-the-next-major)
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

These are `scanner`'s requirements. `scanner-generator` alone asks for less; see [Requirements of `scanner-generator` alone](#requirements-of-scanner-generator-alone) below.

| | Value | Why |
|---|---|---|
| Android `minSdk` | **24** (Android 7.0) | declared in `scanner/build.gradle.kts` |
| Android `compileSdk` of the **consumer** | **37** or newer | the AAR declares `minCompileSdk=37`, and so do these dependencies: the Compose 1.12.1 artifacts `androidx.compose.ui:ui-android`, `ui-graphics-android`, `ui-text-android`, `androidx.compose.foundation:foundation-android`, `foundation-layout-android`, `androidx.compose.animation:animation-android`, `animation-core-android` and `androidx.compose.runtime:runtime-saveable-android`, plus `androidx.core:core:1.19.1` and `androidx.lifecycle:lifecycle-runtime-compose-android:2.11.0`; AGP fails the build below it. (Compose's `runtime-android`, `ui-unit-android`, `ui-geometry-android` and `ui-util-android` declare only 34.) |
| Android Gradle Plugin of the **consumer** | **9.1.0** or newer; **9.1.1** or newer recommended | `minAndroidGradlePluginVersion` of those same AndroidX artifacts is 9.1.0, but 9.1.1 is the first AGP that officially supports API level 37. AGP 9.1 needs Gradle 9.3.1 or newer |
| iOS deployment target | **14.0** for the framework to link; **15.0** for Codabar scanning | the published `scannerKit.framework` declares `MinimumOSVersion 14.0` (pinned in the build; Kotlin 2.4's own default is 15.0); Codabar uses `VNBarcodeSymbologyCodabar`, which Apple added in iOS 15. The pin covers the XCFramework only: a Gradle/KMP app links the klibs with its own Kotlin 2.4.20+ and gets iOS 15.0 unless it adds `freeCompilerArgs += "-Xoverride-konan-properties=minVersion.ios=14.0"` to its native binaries |
| Kotlin on **iOS** | **2.4.20** or newer | the klibs are produced by 2.4.20 and an older Kotlin/Native compiler cannot read them |
| Kotlin on **Android** | Kotlin Gradle plugin **2.3.0** or newer | the classes carry Kotlin 2.4 metadata, and a Kotlin compiler reads metadata at most one minor version ahead. AGP 9's built-in Kotlin defaults to KGP 2.2.10, so put a newer KGP on the build classpath: `classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:<version>")` in the root `buildscript { dependencies { } }` |
| Compose Multiplatform | **1.12.1** or newer | `runtime`, `ui` and `foundation` 1.12.1 are exposed as `api` dependencies |
| JDK (to build the library) | **17** | see [CONTRIBUTING.md](../CONTRIBUTING.md) |

The iOS demo app in this repository builds with a deployment target of 18.2, so 14.x/15.x are the framework's declared floor rather than a tested configuration. iOS targets published: `iosArm64` and `iosSimulatorArm64`. `iosX64` (the Intel simulator) was dropped in 2.0.0 — Compose Multiplatform 1.11 stopped publishing iosX64 artifacts, so the target can no longer be built. Apple silicon simulators use `iosSimulatorArm64`. The scanner has no desktop, web, or plain-JVM target.

**Generation has no extra requirements.** Drawing or exporting a barcode needs no camera, no permission and no `Info.plist` entry, and it works on every iOS version the framework supports: only Codabar *scanning* needs iOS 15.

### Requirements of `scanner-generator` alone

The generator keeps a lower consumer floor than the scanner on purpose, so an app or library that only draws barcodes is not forced onto the scanner's toolchain. A `scanner` consumer gets the generator's Compose resolved up to 1.12.1 and the table above applies.

| | Value | Why |
|---|---|---|
| Compose Multiplatform | **1.11.1** or newer | `runtime`, `ui` and `foundation` 1.11.1 are `api` dependencies; the generator uses nothing newer |
| Android `minSdk` | **24** | declared in `scanner-generator/build.gradle.kts` |
| Android `compileSdk` of the **consumer** | **35** or newer | the AAR declares `minCompileSdk=35`, and so do the Compose 1.11 AARs it pulls in (`ui-android`, `foundation-android` and others) and `androidx.core:core:1.16.0`. CI builds an app pinned to compileSdk 35 that depends on the generator alone, and fails if the generator or anything it pulls in asks for more; moving that pin is a deliberate floor change |
| Android Gradle Plugin of the **consumer** | **8.6** or newer, as far as AAR metadata goes | the generator's AAR declares no minimum; the highest `minAndroidGradlePluginVersion` in its graph is 8.6.0. CI builds that app with this repository's AGP 9, so an AGP 8 build is not tested |
| Kotlin on **Android** and **desktop** (`jvm`) | Kotlin Gradle plugin **2.3.0** or newer | the classes carry Kotlin 2.4 metadata, which a compiler reads at most one minor version ahead |
| Kotlin on **iOS** and the **web** (`wasmJs`) | **2.4.20** or newer | the klibs are produced by Kotlin 2.4.20 (ABI 2.4.0). Compose 1.11.1's own klibs need only 2.3.20, so the Compose floor does not imply this one |
| JVM (desktop) | **11** or newer | the `jvm` classes are Java 11 bytecode |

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

The following are `api` dependencies and therefore land on your compile classpath: `com.mena97villalobos:scanner-generator` (the generator, same version; from the next major), `org.jetbrains.compose.runtime:runtime`, `org.jetbrains.compose.ui:ui` and `org.jetbrains.compose.foundation:foundation` (1.12.1). `kotlinx-coroutines-core` 1.11.0 and the Kotlin stdlib are `implementation`/runtime dependencies.

#### Only drawing barcodes: `scanner-generator`

From the next major release, an app that draws or exports barcodes but never scans depends on the generator alone:

```kotlin
// build.gradle.kts
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("com.mena97villalobos:scanner-generator:<version>")
        }
    }
}
```

It holds everything under [Generating barcodes](#generating-barcodes) and [Generation API](#generation-api), plus `BarcodeFormat`, in the same package `com.mena97villalobos.scanner`, so switching between the two artifacts changes no import. Its only dependencies are the Kotlin stdlib and Compose `runtime`, `ui` and `foundation` 1.11.1 (`api`): **no CameraX, no ML Kit, no Play Services, and no manifest entries**, so your merged manifest gains no `CAMERA` permission and no camera feature, and ML Kit's terms do not apply. Its floor is lower than the scanner's (Compose Multiplatform 1.11.1, `compileSdk` 35; see [Requirements of `scanner-generator` alone](#requirements-of-scanner-generator-alone)). It targets Android, `iosArm64`, `iosSimulatorArm64`, desktop (`jvm`) and the web (`wasmJs`); Gradle resolves it to `scanner-generator-android`, `-iosarm64`, `-iossimulatorarm64`, `-jvm` or `-wasm-js`.

The two artifacts always share one version. `scanner` depends on `scanner-generator` at its own version, and `scanner-generator` constrains `scanner` to its version, so if a graph has both (your app scans, and a library it uses draws), Gradle lifts the older one to the newer. That matters across the 2.x boundary: `BarcodeFormat` was in `scanner` up to 2.0.0, so `scanner` 2.0.0 next to `scanner-generator` from the next major would otherwise put the class on the classpath twice. Expect `scanner` 2.x to become the generator's version, with its [requirements](#requirements), as soon as anything brings in `scanner-generator`. A Maven build does not read that constraint and must keep the two equal by hand.

Each release also dispatches a `library-released` event to [`mena97villalobos/ComposeLibsBom`](https://github.com/mena97villalobos/ComposeLibsBom); if you use that BOM, consult its own documentation for the platform coordinate.

### 3. Android setup

**You do not need to declare the camera permission.** The `scanner` artifact's own manifest declares it and the manifest merger folds it into your app (`scanner-generator` declares nothing, so a draw-only app skips this section):

```xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-feature android:name="android.hardware.camera" android:required="false" />
<uses-feature android:name="android.hardware.camera.autofocus" android:required="false" />
```

Know that this happens: **any app depending on `scanner` ships the `CAMERA` permission**, and Play Store listings will show it. The two `uses-feature` entries are declared `required="false"` deliberately — a bare `CAMERA` permission makes Play infer `android.hardware.camera` as *required*, which would hide every consumer from camera-less devices (Chromebooks, TVs, some tablets). If your app genuinely requires a camera, re-declare the feature in your own manifest with `android:required="true"`; the merger ORs the flag, so `true` wins.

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

From the next major release, `BarcodeFormat` and the generator's Swift API (`encodeBarcode`, `toPng`, `toSvg`, …) belong to `scanner-generator`, and `export` is not transitive. **A framework that exports `scanner` must export `scanner-generator` too**, with a matching `api(...)` dependency, even if Swift only scans: `export("com.mena97villalobos:scanner-generator:<version>")`. Without it the framework still contains `BarcodeFormat`, because `BarcodeResult.format` uses it, but under a module-prefixed Swift name (`Scanner_generatorBarcodeFormat`), so Swift that names `BarcodeFormat` stops compiling. The `scannerKit` XCFramework already exports both modules.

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
2. `unzip scannerKit.xcframework.zip` — you get `scannerKit.xcframework` (device arm64, simulator arm64) and nothing else. The `NOTICE` and `LICENSE` that must travel with it are inside that folder.
3. Drag `scannerKit.xcframework` into your Xcode target, or add it under **Target → General → Frameworks, Libraries, and Embedded Content**.
4. Set it to **Embed & Sign**.

There is **no Swift Package Manager manifest and no CocoaPods podspec** in this repository, so there is no `.package(url:)` or `pod` line to copy — manual embedding is the only non-Gradle path.

Note what this framework is good for. The scanner API consists of `@Composable` functions, which Swift cannot call, so for scanning the XCFramework is useful when Kotlin code of yours drives the UI (a KMP shared module, a `ComposeUIViewController`), not as a Swift-callable scanner SDK. The barcode **generator** is different: Swift can call `encodeBarcode` and export the result with `toPng()` or `toSvg()`. See [Using the generator from Swift](#using-the-generator-from-swift).

### Building against the module in this repository

Inside this repository (and only here), the demo app depends on the module directly:

```kotlin
// settings.gradle.kts
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
include(":scanner-generator")
include(":scanner")

// composeApp/build.gradle.kts
commonMain.dependencies {
    implementation(projects.scanner)   // typesafe accessor for project(":scanner"); brings :scanner-generator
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

## Generating barcodes

> **New in the next major release**, listed under `[Unreleased]` in [CHANGELOG.md](../CHANGELOG.md). Version 2.0.0 does not include generation.

The library also draws barcodes, in every format it scans: QR Code, Data Matrix, Aztec, PDF417, EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, Code 93, Codabar and ITF. Generation needs no camera, no permission and no `Info.plist` entry, and it works the same on the Android emulator and the iOS Simulator as on a phone.

There are two layers:

- **Data:** `encodeBarcode(...)` turns text or bytes into a `BarcodeMatrix`, an immutable grid of dark and light modules. It is pure, deterministic and thread-safe, and it **never throws**: bad input comes back as a typed `BarcodeEncodingError`. `toSvg()` and `toPng()` export a matrix without Compose.
- **Compose:** `BarcodeImage(...)` encodes and draws in one call and shows your own content if the input cannot be encoded. `BarcodeImage(matrix, ...)`, `rememberBarcodePainter` and `drawBarcode` draw a matrix you already have.

### Show a barcode

```kotlin
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeImage

@Composable
fun RepositoryQrCode() {
    BarcodeImage(
        "https://github.com/mena97villalobos/ComposeScanner",
        BarcodeFormat.QR_CODE,
        contentDescription = "QR code linking to the repository",
        modifier = Modifier.size(240.dp),
    )
}
```

The symbol is black on white with the format's recommended quiet zone, and every module is the same whole number of pixels. Those defaults are the scan-safe choice; see [Scan-reliability guidance](#scan-reliability-guidance) before changing them.

### Render invalid input yourself

User-entered values can be wrong: a bad check digit, a letter in an EAN, an odd number of ITF digits. `BarcodeImage` never crashes on them. It calls `onEncodingFailed` once per distinct error and draws `encodingFailedContent` in the symbol's place. The default content is an unlocalized English message meant only for development, so replace it before shipping.

```kotlin
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeImage

@Composable
fun LoyaltyCard(cardNumber: String) {
    BarcodeImage(
        contents = cardNumber,
        format = BarcodeFormat.EAN_13,
        contentDescription = "Loyalty card barcode",
        modifier = Modifier.fillMaxWidth().height(96.dp),
        onEncodingFailed = { error -> println("Barcode failed: ${error.message}") },  // log it however you log
        encodingFailedContent = { error -> Text(errorText(error)) },
    )
}

// Map the typed error to your own localized text. Keep an else branch: subtypes may be added.
fun errorText(error: BarcodeEncodingError): String = when (error) {
    is BarcodeEncodingError.InvalidCheckDigit -> "Check digit should be ${error.expected}"
    is BarcodeEncodingError.InvalidLength -> "Wrong number of digits"
    is BarcodeEncodingError.InvalidCharacter -> "Character ${error.index + 1} can't be used here"
    else -> "This value can't be shown as a ${error.format.name} barcode"
}
```

`Text` is Material 3, which you supply. The library itself depends only on Compose `runtime`, `ui` and `foundation`.

### Validate without drawing

```kotlin
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encodeBarcode

when (val result = encodeBarcode("5901234123458", BarcodeFormat.EAN_13)) {
    is BarcodeEncodingResult.Success -> println(result.matrix.encodedContents)
    is BarcodeEncodingResult.Failure -> when (val error = result.error) {
        is BarcodeEncodingError.InvalidCheckDigit -> println("Expected ${error.expected}")  // '7'
        else -> println(error.message)
    }
}
```

`getOrNull()` gives the matrix or `null`. `getOrThrow()` gives the matrix or throws `BarcodeEncodingException`, which carries the same `error`.

### Encode off the main thread

`BarcodeImage(contents, ...)` encodes synchronously during composition, so there is no placeholder frame and no flicker while the user types. It is memoised on `(contents, format, options)`, so recomposition does not re-encode. A very large payload, such as a QR code near version 40, a 144×144 Data Matrix or a PDF417 near its 928-codeword limit, can take milliseconds. Encode those on a background dispatcher and draw the matrix:

```kotlin
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeImage
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Pdf417Options
import com.mena97villalobos.scanner.encodeBarcode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun BoardingPass(payload: String) {
    val matrix by produceState<BarcodeMatrix?>(null, payload) {
        value = withContext(Dispatchers.Default) {
            encodeBarcode(
                payload,
                BarcodeFormat.PDF_417,
                BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 5, dataColumns = 6)),
            ).getOrNull()
        }
    }
    matrix?.let { BarcodeImage(it, contentDescription = "Boarding pass barcode", modifier = Modifier.fillMaxWidth()) }
}
```

The same works from a ViewModel: expose the `BarcodeMatrix` in your state and pass it to `BarcodeImage(matrix, ...)`.

### Scan, then show it again

```kotlin
BarcodeImage(result.rawValue, result.format, contentDescription = "Scanned ${result.format.name} code")
```

`result` is the `BarcodeResult` that `BarcodeScanner` delivered. This works for almost every value; the exceptions are in [Showing a scanned barcode again](#showing-a-scanned-barcode-again).

### Export to SVG or PNG

```kotlin
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.toImageBitmap
import com.mena97villalobos.scanner.toPng
import com.mena97villalobos.scanner.toSvg

val matrix = encodeBarcode("https://example.com", BarcodeFormat.QR_CODE).getOrNull()
if (matrix != null) {
    val svg: String = matrix.toSvg(moduleSize = 4)                    // vector, for print or the web
    val png: ByteArray = matrix.toPng(moduleSizePx = 10)              // share sheet, file, e-mail
    val bitmap = matrix.toImageBitmap(moduleSizePx = 8)               // Compose ImageBitmap (Kotlin only)
    val wideMargin = matrix.toSvg(moduleSize = 4, style = BarcodeStyle(quietZone = 6))
}
```

- `toSvg()` writes a standalone document with a viewBox in module units, `shape-rendering="crispEdges"`, one background `<rect>` (left out when the background is fully transparent) and one `<path>` for the dark modules. It is deterministic.
- `toPng()` writes a 1-bit indexed PNG in pure common code, so the bytes are identical on Android and iOS.
- `toImageBitmap()` draws through the same code as `BarcodeImage`, so its pixels match the composable.
- None of them throws. Out-of-range sizes are coerced: `moduleSize` to 1..1000, and `moduleSizePx` to 1..64 and then down until each side is at most 16,384 px.

### Show the human-readable text

The library does not draw the digits under an EAN or UPC barcode. `BarcodeMatrix.encodedContents` is the text the symbol carries, including a computed check digit, so print it yourself:

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.BarcodeImage
import com.mena97villalobos.scanner.BarcodeMatrix

@Composable
fun ProductBarcode(matrix: BarcodeMatrix) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BarcodeImage(matrix, contentDescription = "Product barcode", modifier = Modifier.fillMaxWidth().height(96.dp))
        BasicText(matrix.encodedContents.orEmpty())   // "5901234123457" for input "590123412345"
    }
}
```

### Accessibility

- `contentDescription` is required but nullable, as for Compose `Image`. Describe the barcode's **purpose** ("Boarding pass barcode"), not its payload. A non-null description gives the node `Role.Image`; `null` marks the barcode as decorative.
- The payload is **never** used as a default description, because it may be a Wi-Fi password, a one-time-password secret or a ticket token.
- `contentDescription` is not applied to the failure content. Whatever you draw in `encodingFailedContent` supplies its own semantics; a `Text` is read out as it is.
- Show the human-readable value yourself where it helps (see above), so people can type it in when a scan fails.

### Threading and state

- `encodeBarcode` is safe on any thread. The library has no mutable global state.
- `BarcodeImage` re-encodes only when `contents`, `format` or `options` change. The option classes compare by value, so a newly allocated but equal `BarcodeOptions` does not re-encode.
- `BarcodeMatrix` is immutable. Its `equals` compares format, size, quiet zone, encoded contents and modules, and a precomputed hash makes comparing two different matrices cheap, so it is safe to keep in Compose state.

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

Every entry except `UNKNOWN` can also be generated: `BarcodeFormat.allFormats` is exactly the set `encodeBarcode` accepts, and `UNKNOWN` gives `BarcodeEncodingError.UnsupportedFormat`.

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

### Generation API

New in the next major release (not in 2.0.0). Everything below is in `commonMain`, package `com.mena97villalobos.scanner`. The data layer (`encodeBarcode`, `BarcodeMatrix`, the options, `toSvg`, `toPng`) works outside composition, from any thread, and Swift can call it. The Compose layer (`BarcodeImage`, `rememberBarcodePainter`, `drawBarcode`, `toImageBitmap`) is Kotlin-only.

#### `encodeBarcode`

```kotlin
fun encodeBarcode(contents: String, format: BarcodeFormat): BarcodeEncodingResult
fun encodeBarcode(contents: String, format: BarcodeFormat, options: BarcodeOptions): BarcodeEncodingResult
fun encodeBarcode(bytes: ByteArray, format: BarcodeFormat): BarcodeEncodingResult
fun encodeBarcode(bytes: ByteArray, format: BarcodeFormat, options: BarcodeOptions): BarcodeEncodingResult
```

Encodes text or bytes as one symbol. Pure, deterministic and thread-safe; **never throws**. The overloads without `options` use `BarcodeOptions.Default`.

- Only `options.characterSet`, `options.emitEci` and the sub-options of the requested format (for example `options.qrCode` for `QR_CODE`) are read and validated. An out-of-range Aztec option cannot fail a QR request.
- The `ByteArray` overloads accept the 2-D formats only (`BarcodeFormat.all2D`). The bytes are copied and encoded as given, with no transcoding and no ECI, and `encodedContents` is `null`.
- `BarcodeFormat.allFormats` is exactly the set of formats that can be generated.

The checks run in this order, and the first failure is returned:

1. `format == UNKNOWN` → `UnsupportedFormat`, even for empty input.
2. `ByteArray` input with a linear format → `BinaryContentNotSupported`.
3. Empty contents or bytes → `EmptyContents`.
4. An invalid option for this format → `InvalidOption`.
5. More than 7,089 characters or 2,953 bytes → `ContentTooLong`, before any encoding. No symbol holds more.
6. An unpaired UTF-16 surrogate → `InvalidCharacter`.
7. The format's own rules ([Input rules per format](#input-rules-per-format)).

#### `BarcodeEncodingResult` and `BarcodeEncodingException`

```kotlin
sealed interface BarcodeEncodingResult {
    fun getOrNull(): BarcodeMatrix?
    @Throws(BarcodeEncodingException::class)
    fun getOrThrow(): BarcodeMatrix

    data class Success(val matrix: BarcodeMatrix) : BarcodeEncodingResult
    data class Failure(val error: BarcodeEncodingError) : BarcodeEncodingResult
}

class BarcodeEncodingException(val error: BarcodeEncodingError) : IllegalArgumentException
```

The constructors are internal: results come only from `encodeBarcode`. `BarcodeEncodingException` is thrown only by `getOrThrow()`, and its message is `error.message`.

#### `BarcodeEncodingError`

A sealed interface. Every subtype is a data class with `format` (the format that was requested) and `message`.

| Subtype | Extra properties | When |
|---|---|---|
| `EmptyContents` | none | The contents or bytes were empty. Rejected for every format. |
| `UnsupportedFormat` | none | The format was `BarcodeFormat.UNKNOWN`, which is output-only. |
| `BinaryContentNotSupported` | none | A `ByteArray` was passed for a linear format. |
| `InvalidCharacter` | `index`, `codePoint` | The character at UTF-16 `index` is outside the format's alphabet or the chosen character set, is in the wrong place (a Codabar start/stop character inside the data, a UPC-E number system other than 0 or 1, a character outside a forced Code 128 set), or is an unpaired surrogate. `codePoint` is the full code point, or the lone surrogate's code unit. |
| `InvalidLength` | `length` | The character count is not accepted: EAN-13 takes 12 or 13 digits, EAN-8 7 or 8, UPC-A 11 or 12, UPC-E 7 or 8; ITF and forced Code 128 set C need an even count. |
| `InvalidCheckDigit` | `expected`, `actual` (`Char`) | The supplied EAN/UPC check digit is wrong. Leave it out to have it computed. |
| `InvalidOption` | `option`, `reason` | An option of the requested format is out of range. `option` is a dotted path such as `"qrCode.minVersion"`; `reason` includes the accepted range. |
| `ContentTooLong` | none | The data does not fit the largest symbol the options allow, or a linear format's 80-character limit. |
| `Unexpected` | `cause` | An internal encoder defect, caught so your app does not crash. Please [report it](https://github.com/mena97villalobos/ComposeScanner/issues). |

- **`message` is developer-facing English and never contains the payload**, which may be a secret. It can name a single check digit. It is safe to log. `toString()` is not: the data-class `toString()` also prints properties taken from the contents, such as `InvalidCharacter.codePoint`. (`Unexpected.toString()` names only the exception class.)
- Show users your own localized text, chosen by subtype (see [Render invalid input yourself](#render-invalid-input-yourself)).
- Subtypes may be added in minor releases. Keep an `else` branch in `when` expressions over this type.

#### `BarcodeMatrix` and `QuietZone`

```kotlin
class BarcodeMatrix {
    val format: BarcodeFormat
    val width: Int                 // in modules
    val height: Int                // in modules; 1 for linear formats
    val quietZone: QuietZone       // recommended light margin, not included in width/height
    val encodedContents: String?   // what the symbol carries; null for ByteArray input
    val isLinear: Boolean          // true for the nine BarcodeFormat.all1D formats
    operator fun get(x: Int, y: Int): Boolean   // true = dark; origin top-left
}

data class QuietZone(val left: Int, val top: Int, val right: Int, val bottom: Int)
```

- Immutable, with internal constructors. `matrix[x, y]` throws `IndexOutOfBoundsException` outside `0 until width` × `0 until height`.
- **No quiet zone is included.** The renderers add `quietZone` (or `BarcodeStyle.quietZone`) around the symbol.
- Linear formats have `height == 1`; renderers stretch the bars vertically. PDF417 rows are already repeated `Pdf417Options.rowHeight` times, so every cell of every format is square.
- `encodedContents` is the text the symbol carries: the contents as given for the 2-D formats; with the computed check digit for EAN-13, EAN-8 and UPC-A; as 8 digits for UPC-E; with the start/stop characters included and normalised to `A`–`D` for Codabar; and with the mod-43 check character for Code 39 when `checkDigit` is on. It is `null` for `ByteArray` input.
- `equals` compares format, size, quiet zone, encoded contents and modules. `toString()` is `BarcodeMatrix(QR_CODE, 25x25)` and never includes the contents.

#### `BarcodeOptions` and `BarcodeCharacterSet`

```kotlin
class BarcodeOptions(
    val characterSet: BarcodeCharacterSet = BarcodeCharacterSet.UTF_8,
    val emitEci: Boolean = true,
    val qrCode: QrCodeOptions = QrCodeOptions.Default,
    val dataMatrix: DataMatrixOptions = DataMatrixOptions.Default,
    val aztec: AztecOptions = AztecOptions.Default,
    val pdf417: Pdf417Options = Pdf417Options.Default,
    val code128: Code128Options = Code128Options.Default,
    val code39: Code39Options = Code39Options.Default,
)

enum class BarcodeCharacterSet { UTF_8, ISO_8859_1 }
```

`characterSet` and `emitEci` apply to text in the 2-D formats; see [Character sets and ECI](#character-sets-and-eci). The linear formats ignore them.

All option classes (`BarcodeOptions`, the six per-format classes below, and `BarcodeStyle`) follow the same rules:

- They are immutable `@Immutable` classes (not data classes) with value `equals`/`hashCode`, a `copy(...)` and a `Default` companion value.
- **Constructors never throw.** An out-of-range option is reported by `encodeBarcode` as `InvalidOption`, and only when the requested format reads it. `BarcodeStyle` values are coerced when drawing instead.
- New parameters will be appended with defaults, so pass arguments by name.

```kotlin
val options = BarcodeOptions(
    qrCode = QrCodeOptions(errorCorrection = QrErrorCorrection.H),
    code39 = Code39Options(fullAscii = true),
)
val withRectangles = options.copy(dataMatrix = DataMatrixOptions(shape = DataMatrixShape.RECTANGLE))
```

#### Per-format options

| Option | Default | Valid values | Meaning |
|---|---|---|---|
| `QrCodeOptions.errorCorrection` | `QrErrorCorrection.M` | `L`, `M`, `Q`, `H` | Recovery capacity of about 7 %, 15 %, 25 % and 30 %. Use `H` under a logo. |
| `QrCodeOptions.minVersion`, `maxVersion` | `1`, `40` | 1 ≤ min ≤ max ≤ 40 | The smallest version in the range that fits is used. Version V is 4V + 17 modules wide. The mask is always chosen by the ISO/IEC 18004 penalty rules. |
| `DataMatrixOptions.shape` | `DataMatrixShape.SQUARE` | `SQUARE`, `RECTANGLE`, `ANY` | `SQUARE`: the 24 square sizes, 10×10 to 144×144. `RECTANGLE`: the 6 ISO rectangles, 8×18 to 16×48 (no DMRE). `ANY`: either shape — the first size, in ISO table order, that holds the data as encoded for `ANY`. That is usually the smallest symbol of either shape, but for rare inputs one size larger than `SQUARE` or `RECTANGLE` alone would give (the same as ZXing's `FORCE_NONE`). |
| `AztecOptions.errorCorrectionPercent` | `33` | 5..95 | ZXing's meaning: error-correction bits = data bits × percent / 100 + 11. 33 gives about 25 % of the symbol, close to ISO/IEC 24778's recommended 23 % + 3 codewords. |
| `AztecOptions.form` | `AztecForm.AUTO` | `AUTO`, `COMPACT`, `FULL_RANGE` | `AUTO` picks the smallest compact or full-range symbol. `COMPACT`: 1–4 layers, 15×15 to 27×27, at most 64 data words. `FULL_RANGE`: 1–32 layers, 19×19 to 151×151. |
| `AztecOptions.layers` | `0` | 0; 1..4 with `COMPACT`; 1..32 with `FULL_RANGE` | 0 picks the fewest layers that fit. A non-zero value with `AUTO` is invalid. |
| `Pdf417Options.errorCorrectionLevel` | `null` | `null` or 0..8 | Level L adds 2^(L+1) error-correction codewords. `null` uses the ISO/IEC 15438 recommended minimum for n data codewords (length descriptor included): n ≤ 40 → 2, n ≤ 160 → 3, n ≤ 320 → 4, otherwise 5. When that level does not fit in 928 codewords, the highest lower level that fits is used. It is never lowered to fit a fixed `dataColumns`: pass a lower level explicitly for that. |
| `Pdf417Options.dataColumns` | `null` | `null` or 1..30 | `null` picks an aspect ratio of about 3:1 over 3–90 rows. A column count the data cannot fit at the chosen (or automatic) error-correction level gives `ContentTooLong`. |
| `Pdf417Options.compact` | `false` | | Truncated PDF417: no right row indicator and a one-module stop pattern. Narrower, but not every reader supports it. |
| `Pdf417Options.rowHeight` | `3` | 3..10 | Module height of each row (ISO minimum 3), built into the matrix: `height` = rows × `rowHeight`. |
| `Code128Options.codeSet` | `Code128CodeSet.AUTO` | `AUTO`, `A`, `B`, `C` | `AUTO` switches between the code sets to keep the symbol short (ZXing's heuristic). `A` (ASCII 0–95), `B` (ASCII 32–127) or `C` (digit pairs, even count only) forces one set. |
| `Code39Options.fullAscii` | `false` | | Encode any ASCII 0–127 character with the Full ASCII pairs. When on, it applies to **every** character, so `$` becomes `/D`. The reader must be in Full ASCII mode. |
| `Code39Options.checkDigit` | `false` | | Append the mod-43 check character. It is part of `encodedContents`. |

EAN-13, EAN-8, UPC-A, UPC-E, Code 93, Codabar and ITF have no options; their fixed rules are in [Input rules per format](#input-rules-per-format).

#### `BarcodeStyle` and `BarcodeScaling`

```kotlin
class BarcodeStyle(
    val foreground: Color = Color.Black,   // dark modules
    val background: Color = Color.White,   // light modules and the quiet zone
    val quietZone: Int? = null,            // uniform quiet zone in modules; null = BarcodeMatrix.quietZone
    val scaling: BarcodeScaling = BarcodeScaling.WHOLE_PIXELS,
)

enum class BarcodeScaling { WHOLE_PIXELS, FILL }
```

- Colours are never taken from the Material theme: dark mode would invert the symbol, and many readers reject inverted symbols. Keep a dark `foreground` on a light `background`. A transparent `background` is fine only on a light backdrop.
- `quietZone` applies to all four sides of a 2-D symbol and to the left and right of a linear one. Negative values count as 0.
- `WHOLE_PIXELS` (the default) makes every module the same whole number of device pixels, the largest that fits the symbol and its quiet zone, and centres the symbol, which keeps the bar-width ratios of linear formats exact. The margin left over by the centring is not painted, so whatever is behind the composable shows there. Below one pixel per module it falls back to `FILL`.
- `FILL` fills the available space exactly, with module edges snapped to the pixel grid, so module widths vary by at most one pixel. The two axes scale independently, so a 2-D symbol in a non-square area gets non-square modules: give it a square area, for example with `Modifier.aspectRatio(1f)`.
- `toSvg()` ignores `scaling`, and `toPng()` always uses whole pixels.

#### `BarcodeImage` composables

```kotlin
@Composable
fun BarcodeImage(
    contents: String,
    format: BarcodeFormat,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    options: BarcodeOptions = BarcodeOptions.Default,
    style: BarcodeStyle = BarcodeStyle.Default,
    onEncodingFailed: (error: BarcodeEncodingError) -> Unit = {},
    encodingFailedContent: @Composable (error: BarcodeEncodingError) -> Unit = { /* default */ },
)

@Composable
fun BarcodeImage(
    matrix: BarcodeMatrix,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    style: BarcodeStyle = BarcodeStyle.Default,
)
```

| Parameter | Description |
|---|---|
| `contents`, `format`, `options` | What to encode; see `encodeBarcode`. Encoding runs synchronously in `remember(contents, format, options)`. |
| `matrix` | A symbol you already encoded, for example on `Dispatchers.Default`. This overload cannot fail. |
| `contentDescription` | The barcode's purpose, for accessibility services, or `null` if it is decorative. Non-null gives the node `Role.Image`. The payload is never used as a default. |
| `modifier` | Applied to the symbol, or to the failure content. Without a size, a 2-D symbol measures 4.dp per module and a linear one 2.dp per module wide by its nominal bar height, quiet zone included. When the space is smaller, a 2-D symbol shrinks keeping its aspect ratio, while a linear symbol is limited on each axis separately: `Modifier.height(96.dp)` shortens the bars but keeps the intrinsic width. |
| `style` | Colours, quiet zone and pixel scaling. |
| `onEncodingFailed` | Called on the main thread after composition, once per distinct error, when `contents` cannot be encoded. Default: no-op. |
| `encodingFailedContent` | Drawn instead of the symbol, in the same bounds, when `contents` cannot be encoded. Default: an unlocalized English message meant only as a development placeholder. |

The name `BarcodeImage` avoids a clash with ML Kit's `Barcode` class, which many Android apps import, and mirrors Compose's `Image`.

#### `rememberBarcodePainter` and `drawBarcode`

```kotlin
@Composable
fun rememberBarcodePainter(matrix: BarcodeMatrix, style: BarcodeStyle = BarcodeStyle.Default, moduleSize: Dp = Dp.Unspecified): Painter

fun DrawScope.drawBarcode(
    matrix: BarcodeMatrix,
    style: BarcodeStyle = BarcodeStyle.Default,
    topLeft: Offset = Offset.Zero,
    size: Size = Size(this.size.width - topLeft.x, this.size.height - topLeft.y),
)
```

- `rememberBarcodePainter` returns a `Painter` for `Image`, `Icon` or `Modifier.paint`. Its intrinsic size is the module count, quiet zone included, times `moduleSize`; `Dp.Unspecified` means 4.dp for 2-D and 2.dp for linear formats, at the nominal bar height. An explicit `moduleSize` is used exactly (1.5.dp gives fractional pixels); only the default is rounded to whole pixels.
- `drawBarcode` is the single rendering primitive behind `BarcodeImage`, the painter and `toImageBitmap`, so all of them produce the same pixels. It draws the symbol and its quiet zone into `size` at `topLeft`, in absolute coordinates, so it is never mirrored in a right-to-left layout. Linear symbols are stretched to the full height. It is hidden from Swift.

```kotlin
Image(rememberBarcodePainter(matrix), contentDescription = "Coupon", modifier = Modifier.fillMaxWidth())

Canvas(Modifier.size(200.dp)) {
    drawBarcode(matrix, BarcodeStyle(quietZone = 2))
}
```

#### `toSvg`, `toPng` and `toImageBitmap`

```kotlin
fun BarcodeMatrix.toSvg(): String
fun BarcodeMatrix.toSvg(moduleSize: Int = 1, style: BarcodeStyle = BarcodeStyle.Default, barHeight: Int? = null): String
fun BarcodeMatrix.toPng(): ByteArray
fun BarcodeMatrix.toPng(moduleSizePx: Int = 8, style: BarcodeStyle = BarcodeStyle.Default, barHeight: Int? = null): ByteArray
fun BarcodeMatrix.toImageBitmap(moduleSizePx: Int = 8, style: BarcodeStyle = BarcodeStyle.Default, barHeight: Int? = null): ImageBitmap
```

| Parameter | Description |
|---|---|
| `moduleSize` | SVG user units per module, coerced to 1..1000. |
| `moduleSizePx` | Pixels per module, coerced to 1..64, then reduced until each side of the image is at most 16,384 px. |
| `style` | Colours and quiet zone. A colour with alpha below 255 becomes `fill-opacity` in SVG and a `tRNS` entry in PNG. |
| `barHeight` | Bar height of a linear symbol in modules, or `null` for the format's nominal height ([table](#symbol-sizes-and-quiet-zones)). Ignored for 2-D formats. |

- In Kotlin, `toSvg()` and `toPng()` resolve to the zero-argument overloads: `toSvg()` is `toSvg(moduleSize = 1)` and `toPng()` is `toPng(moduleSizePx = 8)`, both in `BarcodeStyle.Default`. The zero-argument overloads exist because Swift does not see default arguments.
- `toPng()` writes a 1-bit indexed PNG (a two-entry `PLTE`) with fixed-Huffman DEFLATE. A translucent foreground is blended over the background, as the other renderers draw it, and `tRNS` is written only when the background is not opaque. It is pure common code and byte-for-byte deterministic.
- **Prefer opaque colours with `toPng()`.** Apple's ImageIO decodes a palette PNG whose colours are partially transparent as premultiplied but labels it straight, so iOS draws such a PNG too dark. Opaque colours are unaffected, including an opaque foreground on a fully transparent background.
- `toImageBitmap()` draws through `drawBarcode`, so its pixels match `BarcodeImage`. It is hidden from Swift, which uses `toPng()` instead.
- None of these functions throws.

---

## Supported formats

| Format | Scan: Android (ML Kit) | Scan: iOS | Generate (both platforms) |
|---|---|---|---|
| EAN-13 | yes | yes | yes |
| EAN-8 | yes | yes | yes |
| UPC-A | yes | yes, with a caveat — see [iOS UPC-A](#ios) | yes |
| UPC-E | yes | yes | yes |
| Code 128 | yes | yes | yes |
| Code 39 | yes | yes | yes |
| Code 93 | yes | yes | yes |
| Codabar | yes | yes, via the Vision framework | yes |
| ITF | yes | yes (requests both Interleaved 2-of-5 and ITF-14) | yes |
| PDF-417 | yes | yes | yes |
| QR Code | yes | yes | yes |
| Data Matrix | yes | yes | yes |
| Aztec | yes | yes | yes |

Generation runs the same Kotlin code on both platforms, so there is no per-platform difference to list.

---

## Input rules per format

These rules apply to the `String` overloads of `encodeBarcode` and to `BarcodeImage(contents, ...)`. For every format:

- **Empty contents are rejected** (`EmptyContents`).
- **"Digits" means the ASCII characters `0`–`9` only.** Other Unicode digits, such as the Arabic-Indic `٣`, give `InvalidCharacter`.
- **The variable-length linear formats (Code 128, Code 39, Code 93, Codabar and ITF) accept at most 80 data characters.** Code 39 and Code 93 count symbol characters after Full ASCII expansion, and ITF counts digits. Longer input gives `ContentTooLong`.
- **EAN-13, EAN-8, UPC-A and UPC-E have fixed lengths.** Any other length, however long, gives `InvalidLength`, never `ContentTooLong`.
- **Anything longer than 7,089 characters (or 2,953 bytes)** gives `ContentTooLong` before any encoding, because no symbol holds more.

| Format | Accepted input | Length and capacity | What the generator adds or checks |
|---|---|---|---|
| `QR_CODE` | Any text, or bytes | Version 40-L holds 7,089 digits, 4,296 alphanumeric characters (`0-9 A-Z space $ % * + - . / :`) or 2,953 bytes; version 40-H holds 1,273 bytes. Text with any non-ASCII character carries a UTF-8 ECI, whose 12-bit header leaves room for 2,952 bytes at 40-L. | One mode (numeric, alphanumeric or byte) is chosen for the whole payload. The smallest version in `minVersion..maxVersion` that fits is used, and the mask is chosen by the ISO penalty rules. Japanese text is encoded as UTF-8 bytes, because Kanji mode is not supported. |
| `DATA_MATRIX` | Any text, or bytes | 144×144 holds 3,116 digits, 2,335 upper-case letters or 1,556 bytes. | The encodation (ASCII, C40, Text, X12, EDIFACT or Base256) is chosen automatically with ZXing's look-ahead. A Macro 05 or 06 message (header `[)>␞05␝` or `[)>␞06␝`, trailer `␞␄`) is compressed: its header and trailer become one codeword, except when an ECI is written. |
| `AZTEC` | Any text, or bytes | Compact: 1–4 layers, 15×15 to 27×27, at most 64 data words. Full-range: 1–32 layers, 19×19 to 151×151. | The mode sequence (Upper, Lower, Mixed, Punct, Digit, Binary) is chosen by ZXing's optimal high-level encoder. |
| `PDF_417` | Any text, or bytes | At most 928 codewords, in 3–90 rows of 1–30 data columns. | Text, numeric (44 digits in 15 codewords) and byte compaction are chosen automatically, and the error-correction level comes from the ISO table unless you set one. |
| `EAN_13` | Digits | 12 (check digit computed) or 13 (check digit validated). | 95 modules. `"590123412345"` encodes as `5901234123457`. |
| `EAN_8` | Digits | 7 or 8. | 67 modules. `"9638507"` encodes as `96385074`. |
| `UPC_A` | Digits | 11 or 12. | Encoded as an EAN-13 with an implied leading `0`, which gives identical bars: 95 modules. `"03600029145"` encodes as `036000291452`. |
| `UPC_E` | Digits; the first (number system) must be `0` or `1` | 7 (check digit computed over the UPC-A expansion) or 8 (validated). | 51 modules. `encodedContents` has 8 digits: `"0123456"` encodes as `01234565`. |
| `CODE_128` | ASCII 0–127 | 1–80 characters. | Start code, code-set switches, the mod-103 check character and the stop pattern are added. With `AUTO`, runs of digits use set C. Characters above 127 are rejected, including `ñ` (U+00F1) and U+00F2–U+00F4, which ZXing silently turned into function codes. |
| `CODE_39` | `0-9 A-Z space - . $ / + %`; with `fullAscii`, any ASCII 0–127 | At most 80 symbol characters after Full ASCII expansion. | `*` start/stop characters are added, so `*` in the data is rejected. With `checkDigit`, the mod-43 check character is appended (`"CODE39"` → `CODE39W`). Width is 16n + 31 modules. |
| `CODE_93` | ASCII 0–127 | At most 80 symbol characters after expansion: characters outside `0-9 A-Z space - . $ / + %` take two. | The C and K check characters are always added (`"TEST93"` is written as `*TEST93+6*`). Width is 9(n + 4) + 1 modules. Readers need extended (full ASCII) Code 93 to restore characters outside the base set. |
| `CODABAR` | `0-9 - $ : / . +`, optionally with start/stop characters `A B C D` (or `T N * E`, any case) at **both** ends | 1–80 input characters. Start/stop characters count only when you supply them: up to 80 data characters without them (the added `A…A` does not count), or 78 between them. | Without start/stop characters, `A…A` is added (`"40156"` → `A40156A`). `T N * E` become `A B C D` (`"t123n"` → `A123B`). A start/stop character at only one end, or inside the data, gives `InvalidCharacter`. A start/stop pair with no data (`"AB"`) is encoded, as ZXing does, but readers ignore such a symbol. |
| `ITF` | Digits | An even number, 2–80. | No check digit is added or validated, because not every ITF is an ITF-14. No bearer bars. |

Examples of rejected input:

| Call | Result |
|---|---|
| `encodeBarcode("5901234123458", BarcodeFormat.EAN_13)` | `InvalidCheckDigit(expected = '7', actual = '8')` |
| `encodeBarcode("59012341234٣", BarcodeFormat.EAN_13)` | `InvalidCharacter(index = 11, codePoint = 0x663)` |
| `encodeBarcode("59012341234", BarcodeFormat.EAN_13)` | `InvalidLength(length = 11)` |
| `encodeBarcode("2123456", BarcodeFormat.UPC_E)` | `InvalidCharacter(index = 0, ...)`: the number system must be 0 or 1 |
| `encodeBarcode("España", BarcodeFormat.CODE_128)` | `InvalidCharacter(index = 4, codePoint = 0xF1)` |
| `encodeBarcode("abc", BarcodeFormat.CODE_39)` | `InvalidCharacter(index = 0, ...)`; with `Code39Options(fullAscii = true)` it encodes as `+A+B+C` |
| `encodeBarcode("A123", BarcodeFormat.CODABAR)` | `InvalidCharacter(index = 0, ...)`: a start character without a stop character |
| `encodeBarcode("123", BarcodeFormat.ITF)` | `InvalidLength(length = 3)` |

---

## Character sets and ECI

The **linear formats** accept only their own ASCII alphabets (see above) and ignore `characterSet` and `emitEci`.

The **2-D formats** encode bytes. Text becomes bytes like this:

| Input | Bytes | ECI designator written |
|---|---|---|
| `String`, `BarcodeCharacterSet.UTF_8` (default) | UTF-8 | 26, if any byte is above 0x7F and `emitEci` is on |
| `String`, `BarcodeCharacterSet.ISO_8859_1` | One byte per character. A character above U+00FF gives `InvalidCharacter` with its full code point. | 3, if any byte is above 0x7F and `emitEci` is on |
| `ByteArray` | As given | Never |

- **Plain ASCII never carries an ECI**, so an ASCII payload gives the same symbol under either character set and every reader handles it.
- An ECI tells the reader how to turn the bytes back into text. Without one, each reader guesses, and a wrong guess (Latin-1 or Shift_JIS, for example) garbles the text. That is why UTF-8 with ECI is the default.
- A string with an unpaired UTF-16 surrogate is rejected (`InvalidCharacter`) instead of being silently turned into `?` or U+FFFD.
- Both designators are verified end to end: ZXing (on the JVM) and Apple Vision (on the iOS simulator) decode ECI 26 in all four 2-D formats and ECI 3 in QR codes back to the original text.
- Mode choice looks at the byte values, not at the character set: QR numeric and alphanumeric modes, Data Matrix C40, Text, X12 and EDIFACT, and PDF417 text and numeric compaction are all chosen from the bytes.

How ECI 26 is written:

| Format | Written as |
|---|---|
| QR Code | mode indicator `0111` and the 8-bit designator `00011010`, before the byte segment |
| Data Matrix | codewords `241, 27`, first |
| Aztec | `FLG(2)` followed by the digits `2`, `6` |
| PDF417 | codewords `927, 26` |

**Reader support.** ECI decoding has been verified with ZXing and with Apple Vision in all four 2-D formats. ML Kit's and AVFoundation's handling of ECI has not been verified. If a reader you depend on shows garbled text or rejects the symbol, set `BarcodeOptions(emitEci = false)`; the reader then has to guess the encoding.

---

## Symbol sizes and quiet zones

The **quiet zone** is the light margin a reader needs around the symbol. `BarcodeMatrix.quietZone` holds the recommended value below, and every renderer adds it unless `BarcodeStyle.quietZone` overrides it. Linear symbols are one module high in the matrix and are drawn at the **nominal bar height**, unless you give `barHeight` to `toSvg`/`toPng`/`toImageBitmap` or a size to the composable.

| Format | Quiet zone left / top / right / bottom (modules) | Nominal bar height (modules) | Symbol size |
|---|---|---|---|
| QR Code | 4 / 4 / 4 / 4 | not applicable | (4V + 17)², V = version 1–40 |
| Data Matrix | 2 on every side (ISO minimum 1) | not applicable | 10×10 to 144×144 square; 8×18 to 16×48 rectangular |
| Aztec | 2 on every side (ISO minimum 0; it helps on dark app backgrounds) | not applicable | 15×15 to 27×27 compact; 19×19 to 151×151 full-range |
| PDF417 | 2 on every side | not applicable | width 17c + 69 (compact: 17c + 35) for c data columns; height rows × `rowHeight` |
| EAN-13 | 11 / 0 / 7 / 0 | 69 | 95 wide |
| EAN-8 | 7 / 0 / 7 / 0 | 55 | 67 wide |
| UPC-A | 9 / 0 / 9 / 0 | 69 | 95 wide |
| UPC-E | 9 / 0 / 7 / 0 | 69 | 51 wide |
| Code 128, Code 39, Code 93, Codabar, ITF | 10 / 0 / 10 / 0 | max(32, ⌈0.15 × width⌉) | depends on the data |

Code 39, Codabar and ITF use a **3:1** wide-to-narrow ratio. The Code 39 and ITF standards (ISO/IEC 16388 and 16390) require at least 2.2:1 when the narrow bar is under 0.5 mm, which is always the case on a phone screen. ZXing's writers use 2:1 for Code 39 and Codabar.

---

## Scan-reliability guidance

A generated symbol is correct by construction. Whether a camera reads it depends on how it is shown.

- **Dark on light, never inverted.** Keep a dark `foreground` on a light `background`. Do not take colours from your theme: in dark mode that inverts the symbol, and many readers reject light-on-dark symbols. In a dark theme, put the barcode on a white card (for example `Surface(color = Color.White)`). Brand colours are fine if the contrast stays strong.
- **Keep the quiet zone.** Do not set `BarcodeStyle.quietZone` below the recommended value, and keep text, borders and other graphics out of it.
- **Enough pixels per module.** Use at least 2 px per module, and 3 px or more for 2-D codes that phones will read. Keep `BarcodeScaling.WHOLE_PIXELS` (the default), especially for linear formats, where uneven bar widths change the bar-width ratios that readers measure.
- **Screen brightness.** Readers struggle with dim screens. Raise the screen brightness while a code is shown (for example at checkout or boarding), and restore it afterwards.
- **Give linear barcodes enough height.** The nominal bar heights in the table above are a good default; much shorter bars are harder to aim a camera at.
- **Prefer smaller payloads.** A short URL gives a smaller QR code with bigger modules, which reads from further away.
- **Logos on QR codes.** A logo destroys the modules under it, and only error correction recovers them. If you add one:
  - use `QrErrorCorrection.H` (about 30 % recovery);
  - keep the logo to at most 20 % of the symbol's area, centred;
  - never cover a finder pattern (the three large corner squares) or the quiet zone;
  - size the logo from the symbol, not from the composable: with `WHOLE_PIXELS` the symbol is drawn at the largest whole number of pixels per module that fits, so it can be noticeably smaller than its box, and a logo sized from the box can cover much more than 20 %;
  - test the result with the readers your users have.

```kotlin
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeImage
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.QrCodeOptions
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encodeBarcode

// Level H for the modules under the logo. Version 3 (29 modules) or larger keeps a logo of
// 0.4 of the symbol's side clear of the finder patterns and their separators.
private val LogoQrOptions =
    BarcodeOptions(qrCode = QrCodeOptions(errorCorrection = QrErrorCorrection.H, minVersion = 3))

@Composable
fun QrCodeWithLogo(url: String, logo: Painter) {
    // Encode first, so the logo can be sized from the symbol.
    val matrix = remember(url) {
        encodeBarcode(url, BarcodeFormat.QR_CODE, LogoQrOptions).getOrNull()
    } ?: return // Too long for a QR code: show your own fallback here.
    BoxWithConstraints(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
        BarcodeImage(matrix, contentDescription = "Link to our menu", modifier = Modifier.fillMaxSize())
        // The pixels per module WHOLE_PIXELS uses: the largest whole number that fits the symbol
        // and its quiet zone (0, and no logo, if the box is smaller than one pixel per module).
        val modules = matrix.width + matrix.quietZone.left + matrix.quietZone.right
        val modulePx = minOf(constraints.maxWidth, constraints.maxHeight) / modules
        // 0.4 of the symbol's side is 16 % of its area, under the 20 % limit.
        val logoPx = matrix.width * modulePx * 2 / 5
        val logoSize = with(LocalDensity.current) { logoPx.toDp() }
        Image(logo, contentDescription = null, modifier = Modifier.size(logoSize))
    }
}
```

---

## Showing a scanned barcode again

For a `BarcodeResult` from `BarcodeScanner`,

```kotlin
BarcodeImage(result.rawValue, result.format, contentDescription = "Scanned ${result.format.name} code")
```

produces a symbol that scans back to the same `rawValue` and `format`, so one phone can show what another scanned. The modules need not match the original: the original's QR version, mask or error-correction level, for example, cannot be recovered from a `BarcodeResult`. Known exceptions:

- **UPC-A on iOS.** When you asked the scanner for both `UPC_A` and `EAN_13`, iOS reports a UPC-A as `EAN_13` with 13 digits starting with `0` (see [iOS](#ios)). Regenerating that gives identical bars, because a UPC-A is an EAN-13 with a leading `0`, but the matrix is an `EAN_13` one: 13-digit `encodedContents` and EAN-13's quiet zone (11/7 instead of 9/9).
- **Codabar start/stop characters.** Readers differ in whether `rawValue` includes them. If it does not, the generator adds `A…A`, which may differ from the original's. If it does, `T N * E` come back as `A B C D`.
- **The Code 39 check character.** A reader that is not checking for the mod-43 character returns it as part of the data. Regenerating that value encodes it as data, and `Code39Options(checkDigit = true)` would then append a second one.
- **Code 39 Full ASCII.** A value with lower-case letters or other characters outside the base set needs `Code39Options(fullAscii = true)`.
- **Code 128 with characters above 127.** Code 128 can carry Latin-1 characters such as `é` through FNC4, but the generator does not write FNC4, so such a value gives `InvalidCharacter`.
- **Long linear values.** A Code 128 (or other linear) value longer than 80 characters gives `ContentTooLong`, even if the original symbol held it.
- **Non-ASCII text in 2-D formats.** It is regenerated as UTF-8 with an ECI designator (see [Character sets and ECI](#character-sets-and-eci)), whatever the original used. ECI handling in ML Kit and AVFoundation, the readers `BarcodeScanner` uses, has not been verified. If the other phone shows garbled text or does not read the symbol, try `BarcodeOptions(emitEci = false)`.
- **GS1 symbols** (GS1-128, GS1 DataMatrix, GS1 QR) are regenerated as plain symbols, because the generator does not write FNC1. A GS1-aware reader does not treat the result as GS1.
- **`BarcodeFormat.UNKNOWN`** cannot be generated (`UnsupportedFormat`).

---

## Using the generator from Swift

The data layer of the generator is plain Kotlin, so Swift sees it in the `scannerKit` XCFramework (which exports `scanner-generator`), or in your own KMP framework if it `export()`s `scanner-generator` (see [4. iOS setup](#4-ios-setup)). The composables are not exported, as for the scanner.

```swift
import scannerKit

let result = BarcodeEncodingKt.encodeBarcode(contents: "hello", format: .qrCode)
if let ok = result as? BarcodeEncodingResultSuccess {
    let dark = ok.matrix.get(x: 0, y: 0)
    let svg = ok.matrix.toSvg()
}
if let failure = result as? BarcodeEncodingResultFailure {
    print(failure.error.message)
}
do {
    let matrix = try result.getOrThrow()
} catch {
    // BarcodeEncodingException
}
```

| Kotlin | Swift |
|---|---|
| `encodeBarcode(contents, format)` and `encodeBarcode(contents, format, options)` | `BarcodeEncodingKt.encodeBarcode(contents:format:)` and `encodeBarcode(contents:format:options:)` |
| `encodeBarcode(bytes, format)` and `encodeBarcode(bytes, format, options)` | `BarcodeEncodingKt.encodeBarcode(bytes:format:)` and `encodeBarcode(bytes:format:options:)`, taking a `KotlinByteArray` |
| `BarcodeFormat.QR_CODE`, `CODE_128`, … | `.qrCode`, `.code128`, … |
| `BarcodeEncodingResult.Success` / `.Failure` | `BarcodeEncodingResultSuccess` / `BarcodeEncodingResultFailure` |
| `result.getOrThrow()` | `try result.getOrThrow()` |
| `BarcodeEncodingError.InvalidCharacter` and the other subtypes | `BarcodeEncodingErrorInvalidCharacter`, … (`InvalidCheckDigit.expected` and `actual` are `unichar`) |
| `matrix[x, y]` | `matrix.get(x:y:)` |
| `matrix.toSvg()`, `matrix.toPng()` | `matrix.toSvg()`, `matrix.toPng()` (a `KotlinByteArray`), and the full `toSvg(moduleSize:style:barHeight:)`, `toPng(moduleSizePx:style:barHeight:)` |
| `QrCodeOptions.Default` | `QrCodeOptions.companion.Default` |
| `qrOptions.copy(errorCorrection = …)` | `qrOptions.doCopy(errorCorrection:minVersion:maxVersion:)`, with every argument |
| `AztecForm.AUTO`, `Code128CodeSet.AUTO` | `.automatic` |
| `AztecForm.FULL_RANGE`, `QrErrorCorrection.H` | `.fullRange`, `.h` |
| `BarcodeCharacterSet.UTF_8`, `ISO_8859_1` | `.utf8`, `.iso88591` |
| `BarcodeScaling.WHOLE_PIXELS`, `FILL` | `.wholePixels`, `.fill` |

- **Swift does not see default arguments.** Pass every argument, start from `X.companion.Default` and change it with `doCopy(...)`, or use the zero-argument `toSvg()` and `toPng()`.
- **`drawBarcode` and `toImageBitmap` are hidden from Swift**, because their Compose and Skia types cannot be used there. Use `toPng()` for a bitmap or `toSvg()` for vectors.
- **`BarcodeStyle` colours are packed `UInt64` values** in Swift, because Compose's `Color` is a value class. An sRGB colour is its 32-bit ARGB value shifted left by 32 bits:

```swift
let style = BarcodeStyle.companion.Default.doCopy(
    foreground: UInt64(0xFF1B1B1F) << 32, background: UInt64(0xFFFFFFFF) << 32,
    quietZone: KotlinInt(int: 2), scaling: .wholePixels)
```

Turning the PNG into a `UIImage`, and a `Data` payload into a `KotlinByteArray`:

```swift
import UIKit
import scannerKit

func barcodeImage(_ text: String, format: BarcodeFormat) -> UIImage? {
    guard let matrix = BarcodeEncodingKt.encodeBarcode(contents: text, format: format).getOrNull() else { return nil }
    let png = matrix.toPng(moduleSizePx: 8, style: BarcodeStyle.companion.Default, barHeight: nil)
    var data = Data(count: Int(png.size))
    for i in 0..<Int(png.size) { data[i] = UInt8(bitPattern: png.get(index: Int32(i))) }
    return UIImage(data: data)
}

func kotlinBytes(_ data: Data) -> KotlinByteArray {
    let bytes = KotlinByteArray(size: Int32(data.count))
    for (i, b) in data.enumerated() { bytes.set(index: Int32(i), value: Int8(bitPattern: b)) }
    return bytes
}
```

---

## Platform notes

### Android

- **CameraX** (`androidx.camera:*:1.6.2`) drives the preview and analysis; **ML Kit** (`com.google.mlkit:barcode-scanning:17.3.0`) decodes.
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

**Barcode generation works everywhere**, including the Android emulator and the iOS Simulator, because no camera is involved: `encodeBarcode`, `BarcodeImage`, `toSvg` and `toPng` behave exactly as on a phone. The demo app's **Generate** tab runs in both. To check that a generated code scans, show it on one device and scan it with `BarcodeScanner` on a physical phone.

---

## Third-party licensing and app size

This library's own code is Apache-2.0 (see [LICENSE](../LICENSE)). Its dependencies are not all open source — the full breakdown is in [NOTICE](../NOTICE), and the parts that affect Android consumers are:

- **ML Kit is proprietary.** `com.google.mlkit:barcode-scanning` and the `com.google.android.gms:play-services-*` artifacts it drags in are **not** open source. They are governed by the [ML Kit Terms of Service](https://developers.google.com/ml-kit/terms) and the Google APIs Terms of Service. Apache-2.0 covers this project's code only; it cannot and does not relicense those components. Depending on the `scanner` Android artifact means accepting those terms; `scanner-generator` alone does not bring ML Kit or any of the libraries below.
- **The transitive graph is substantial.** Resolving `scanner-android` also brings in `play-services-mlkit-barcode-scanning`, `play-services-base`, `play-services-basement`, `play-services-tasks`, `firebase-components`, `firebase-encoders*`, `com.google.android.datatransport:*` and `com.google.android.odml:image`. Expect a few MB of APK growth from the barcode model and these libraries, and check `./gradlew :yourApp:dependencies` before assuming a conflict-free upgrade of your own Play Services versions.
- **OSS notices.** Apps shipping ML Kit and Play Services are expected to surface those SDKs' open-source notices in-app; the supported route is the [Play services OSS licences plugin](https://developers.google.com/android/guides/opensource).
- **iOS pays none of this.** The iOS implementation uses only Apple system frameworks (AVFoundation, Vision, CoreGraphics, UIKit) — no ML Kit, no Play Services, and no Apple code redistributed in the published artifacts.

### The barcode generator: ZXing-derived code

- **The generator contains code ported from [ZXing](https://github.com/zxing/zxing)** ("Zebra Crossing", Apache-2.0), tag `zxing-3.5.4` plus the Aztec reference-grid fix from zxing/zxing#2116. The port lives in `scanner-generator/src/commonMain/kotlin/com/mena97villalobos/scanner/encoding/` and is compiled into the `scanner-generator` artifacts, which every `scanner` consumer receives too, and into `scannerKit.xcframework`. Each ported file keeps ZXing's copyright header and says what was changed.
- **The Data Matrix and PDF417 encoders derive from Barcode4J.** `NOTICE` section 4 reproduces the Barcode4J notice that ZXing carries, as section 4(d) of the Apache License requires. The `NOTICE` and `LICENSE` travel inside the published generator: `META-INF/scanner-generator/NOTICE` and `LICENSE` in the desktop jar, in the Android AAR's `classes.jar` (so they reach your APK) and in every `-sources` jar, and inside `scannerKit.xcframework` in the release zip. If your app shows open-source notices, include this library's `NOTICE`.
- **No ZXing binary is shipped.** `com.google.zxing:core` is used only by the library's tests, as a decoding oracle; CI fails if it reaches the published Android POM or Gradle module metadata.
- **Trademark.** QR Code is a registered trademark of DENSO WAVE INCORPORATED.
- **Size.** The generator adds classes to the library (an estimated few hundred KB before shrinking; the PDF417 codeword table and the high-level encoders are most of it) but no dependency. R8 can strip it from an Android app that never calls it.

---

## Privacy

Camera frames are processed **entirely on-device**. The library performs no network I/O, transmits no image data, writes nothing to disk, and persists no decoded values. A decoded value goes to your `onBarcodeSelected` callback and nowhere else; everything that happens to it afterwards is your application's responsibility. See [SECURITY.md](../SECURITY.md) for the full threat model.

Barcode generation is pure computation: it does no I/O. `BarcodeEncodingError.message` and `BarcodeMatrix.toString()` never contain the payload, so they are safe to log; the data-class `toString()` of an error is not, because it prints properties such as `InvalidCharacter.codePoint`.

---

## Limitations

Known gaps, stated here rather than silently omitted. None of these features exist.

Scanning:

- **No continuous-detection callback.** Values leave the library only when the user taps a tooltip.
- **No torch/flash control**, and no exposure, zoom or focus controls.
- **No camera selection.** The back camera is chosen automatically, with a front-camera fallback; you cannot request one explicitly.
- **No pause/resume.** To stop scanning, remove the composable from composition.
- **No tooltip customization.** Size (`180.dp` wide), colours, corner radius and the single-line ellipsized value are fixed. The only slot you can style is `cameraUnavailableContent`.
- **`bounds` is a centre point only** — no size, no corner points, no rotation angle.
- **No still-image or gallery scanning.** Live camera only.
- **Android/iOS only.** The scanner has no desktop, web or plain-JVM target. The generator (`scanner-generator`) also targets desktop (`jvm`) and the web (`wasmJs`).

Generation:

- **No QR Kanji mode.** Japanese text is encoded as UTF-8 bytes, which is valid but takes about 1.85× the space.
- **No mixed-segment optimisation.** QR uses one mode for the whole payload, and Data Matrix uses ZXing's look-ahead rather than the optimal (`MinimalEncoder`) search.
- **No GS1 / FNC1** in any symbology (no GS1-128, GS1 DataMatrix or GS1 QR), and no Code 128 FNC4 for Latin-1 characters.
- **No EAN/UPC add-ons** (EAN-2, EAN-5).
- **No human-readable text** under linear barcodes. Draw `encodedContents` yourself.
- **No ITF bearer bars**, and no ITF-14 check-digit validation.
- **No DMRE** (Data Matrix rectangular extensions) and **no MicroPDF417**, Macro PDF417, Aztec runes or Structured Append.
- **UPC-E needs the 7- or 8-digit form.** A 12-digit UPC-A is not compressed to UPC-E for you.

Both:

- **No consumer ProGuard/R8 rules file** is shipped by this module. ML Kit and CameraX ship their own; if you hit an R8 issue, it is worth reporting.
- **Swift can call only the generator.** The scanner, `BarcodeImage` and every other `@Composable` function cannot be called from Swift; host them from Kotlin. Swift can call `encodeBarcode`, read the `BarcodeMatrix` and export it with `toPng()`/`toSvg()`.
- **No Swift Package Manager or CocoaPods distribution**, and no Maven Central artifact. GitHub Packages with a token is the only Gradle channel.
- **No instrumented test suite.** `scanner/src/androidDeviceTest/` is configured in the build but has no sources; camera behaviour is verified by hand on hardware.

---

## Upgrading to the next major

**The toolchain goes up; existing Kotlin code does not change.** No declaration was removed or
renamed, so Kotlin code written against 2.0.0 compiles unchanged. The release adds barcode
generation (see [Generating barcodes](#generating-barcodes)), which is purely additive. It ships in
the new `scanner-generator` artifact, which `scanner` depends on, so a scanner consumer needs no new
dependency line; `BarcodeFormat` moved there too, in the same package. What moves is the build an
app needs to consume the library, because the library now builds with Android Gradle Plugin 9,
Kotlin 2.4.20 and Compose Multiplatform 1.12.1.

Two changes reach beyond the toolchain:

- **Swift through your own framework.** If your KMP framework `export()`s `scanner`, add
  `export("com.mena97villalobos:scanner-generator:<version>")` and the matching `api(...)`
  dependency, or Swift that names `BarcodeFormat` stops compiling (see [4. iOS setup](#4-ios-setup)).
  Implicit members such as `result.format == .qrCode` keep compiling. `scannerKit` users change
  nothing.
- **Mixed versions resolve up.** If another library brings in `scanner-generator`, Gradle lifts
  your `scanner` to the same version, so plan the upgrade rather than discover it (see
  [Only drawing barcodes](#only-drawing-barcodes-scanner-generator)).

Android:

- **`compileSdk` 37.** The AAR and several of its AndroidX dependencies (listed in
  [Requirements](#requirements)) declare `minCompileSdk=37`, and AGP fails the build below it.
- **AGP 9.1.0 or newer**, 9.1.1+ recommended (the first to officially support API 37). AGP 9.1
  needs Gradle 9.3.1 or newer and JDK 17.
- **Kotlin Gradle plugin 2.3.0 or newer.** AGP 9's built-in Kotlin defaults to KGP 2.2.10, which
  cannot read the library's Kotlin 2.4 metadata. Put a newer KGP on the build classpath:

```kotlin
// Root build.gradle.kts
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20")
    }
}
```

iOS and shared code:

- **Kotlin 2.4.20 or newer.** The klibs are produced by 2.4.20, and an older Kotlin/Native
  compiler cannot read them.
- **Compose Multiplatform 1.12.1 or newer.** `runtime`, `ui` and `foundation` are `api`
  dependencies.
- **iOS 14.0 minimum, unchanged for the XCFramework.** `scannerKit.framework` still declares
  `MinimumOSVersion 14.0`; Codabar still needs iOS 15. Kotlin 2.4 raised its own default to
  iOS 15.0, so if your KMP app links the klibs into its own framework and must keep iOS 14,
  add the override JetBrains documents:

```kotlin
kotlin {
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.configureEach {
            freeCompilerArgs += "-Xoverride-konan-properties=minVersion.ios=14.0"
        }
    }
}
```

If your app already builds with `compileSdk` 37, AGP 9.1+, Kotlin 2.4.20 and Compose
Multiplatform 1.12.1, the upgrade is a version-number change and nothing else. The full list is
in [CHANGELOG.md](../CHANGELOG.md).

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
scanner-generator/src/            (artifact com.mena97villalobos:scanner-generator)
  commonMain/       The generator's public API: BarcodeFormat, encodeBarcode, BarcodeMatrix,
                    the options, BarcodeStyle, BarcodeImage, drawBarcode, toSvg, toPng
    …/scanner/encoding/   The generator's internals (all internal, no platform code):
                    Dispatch, TextBytes, OptionsValidation, SymbolDefaults,
                    common/ (BitArray, Galois fields, Reed-Solomon), qrcode/, datamatrix/,
                    aztec/, pdf417/, upcean/, linear/ (ported from ZXing 3.5.4),
                    render/, raster/, png/ (layout, SVG, rasteriser, PNG writer)
  commonTest/       Generator unit tests, ported ZXing tests and golden matrices, which run on
                    the Android host, the desktop JVM and iOS (and compile for wasmJs)
  androidHostTest/  ZXing parity and decoding-oracle tests
  iosTest/          Apple Vision decoding-oracle tests, BarcodeImage UI tests

scanner/src/                      (artifact com.mena97villalobos:scanner; api(scanner-generator))
  commonMain/       Public API: BarcodeScanner, CameraPreview, BarcodeResult, BarcodeRect,
                    CameraUnavailableReason, tooltip layout/collision logic,
                    internal expect declarations
  androidMain/      CameraX + ML Kit actuals, permission handling, preview-crop geometry
  iosMain/          AVFoundation + Vision actuals, permission handling, preview container view
  commonTest/       Shared unit tests (filter normalization, result semantics, tooltip placement)
  androidHostTest/  JVM-hosted tests (Android format mapping, FILL_CENTER geometry)
  iosTest/          iOS unit tests (AVFoundation format mapping, UPC-A disambiguation)
```

The public surface is entirely in `commonMain`. **Scanning** sits behind `internal expect`/`actual` (`PlatformBarcodeScanner`, `PlatformCameraPreview`), and platform code never leaks into the common API. **Generation** has no `expect`/`actual` at all: it is pure Kotlin in `commonMain`, so both platforms run the same code. `encodeBarcode` checks the input, turns text into bytes (`SymbolInput`, with an optional ECI) and hands it to one format encoder. Every encoder returns a `BarcodeMatrix` or throws an internal `EncodeFailure`, which becomes a `BarcodeEncodingResult.Failure`; any other exception becomes `Unexpected`, so the host app never crashes. The generator references no camera code, so it lives in its own module, `scanner-generator`, which `scanner` depends on with `api` and the `scannerKit` framework exports; nothing about the API changed when it moved. The decisions and the alternatives are recorded in [docs/adr/0001-pure-kotlin-barcode-generation.md](../docs/adr/0001-pure-kotlin-barcode-generation.md) and [docs/adr/0002-the-generator-is-its-own-artifact.md](../docs/adr/0002-the-generator-is-its-own-artifact.md).

The generator is tested against two independent decoders: ZXing 3.5.4 (a test-only dependency of `androidHostTest`, also used for bit-exact comparison with ZXing's writers) and Apple Vision (in `iosTest`, on a booted simulator). The deliberate differences from ZXing, such as the Data Matrix 144×144 fix, are listed with their tests in the [ADR](../docs/adr/0001-pure-kotlin-barcode-generation.md#deliberate-deviations-from-zxing); [CHANGELOG.md](../CHANGELOG.md) lists the ones you will notice.

Tests run as:

```shell
./gradlew :scanner-generator:testAndroidHostTest :scanner:testAndroidHostTest   # commonTest + androidHostTest
./gradlew :scanner-generator:jvmTest                                            # the generator's commonTest on the desktop JVM
./gradlew :scanner-generator:iosSimulatorArm64Test :scanner:iosSimulatorArm64Test   # commonTest + iosTest (macOS, Apple silicon)
./gradlew :scanner-generator:iosSimulatorArm64Test -Pscanner.iosSimulator=<UDID>   # same, on a booted simulator: Vision tests enforced
./gradlew :scanner-generator:lint :scanner:lint
```

`scanner/src/androidDeviceTest/` is wired up in `build.gradle.kts` but currently contains no sources.

For repository layout, contribution workflow, the Vision oracle and the release process, see [CONTRIBUTING.md](../CONTRIBUTING.md) and [.github/RELEASING.md](../.github/RELEASING.md).
