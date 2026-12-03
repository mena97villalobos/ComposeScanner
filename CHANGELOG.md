# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Removed

- Releases no longer notify the `ComposeLibsBom` repository, which no longer exists, so the
  `BOM_REPO_TOKEN` secret is gone too.

## [3.0.0] - 2026-09-26

Adds barcode and QR code generation, moves the build to Android Gradle Plugin 9 and updates
every dependency to its newest stable release. The existing Kotlin API is unchanged: no public
declaration was removed or renamed, and generation only adds new ones. The toolchain an app needs
to consume `scanner` goes up, though, and a KMP app whose own framework exports `scanner` to Swift
must now export `scanner-generator` too, so this is a major version. Both are listed under
"Changed: what apps using the library now need".

### Added

- **Barcode and QR code generation** for all 13 formats the scanner reads: QR Code, Data
  Matrix, Aztec, PDF417, EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, Code 93, Codabar and
  ITF. The encoders are a Kotlin port of ZXing 3.5.4 in `commonMain`, so the same input gives
  the same symbol, module for module, on Android and iOS, and no runtime dependency is added.
  Generation works on the Android emulator and the iOS Simulator, because no camera is
  involved. See "Generating barcodes" in `scanner/README.md`.
  - `encodeBarcode(contents, format)` and `encodeBarcode(bytes, format)`, each also with a
    `BarcodeOptions` parameter, return a `BarcodeEncodingResult`: `Success(matrix)` or
    `Failure(error)`. They never throw. `getOrNull()` and `getOrThrow()` unwrap the result;
    `getOrThrow()` throws `BarcodeEncodingException`.
  - `BarcodeEncodingError` says why nothing was encoded: `EmptyContents`, `UnsupportedFormat`,
    `BinaryContentNotSupported`, `InvalidCharacter`, `InvalidLength`, `InvalidCheckDigit`,
    `InvalidOption`, `ContentTooLong` or `Unexpected`. Its `message` never contains the payload.
  - `BarcodeMatrix` is the immutable grid of modules, with its recommended `QuietZone` and
    `encodedContents` (the text the symbol carries, including computed check digits).
  - `BarcodeOptions` holds `characterSet` (`BarcodeCharacterSet`), `emitEci` and the per-format
    options: `QrCodeOptions` (`QrErrorCorrection`, version bounds), `DataMatrixOptions`
    (`DataMatrixShape`), `AztecOptions` (`AztecForm`, error-correction percentage, layers),
    `Pdf417Options` (error-correction level, columns, compact, row height), `Code128Options`
    (`Code128CodeSet`) and `Code39Options` (Full ASCII, mod-43 check character).
  - Compose: `BarcodeImage(contents, format, contentDescription, …)`, with an
    `onEncodingFailed` callback and an `encodingFailedContent` slot for input that cannot be
    encoded; `BarcodeImage(matrix, …)` for a matrix encoded off the main thread;
    `rememberBarcodePainter`; and `DrawScope.drawBarcode`. `BarcodeStyle` and `BarcodeScaling`
    set colours, quiet zone and pixel snapping.
  - Export: `BarcodeMatrix.toSvg()`, `BarcodeMatrix.toPng()` (pure common code, byte-identical on
    every platform) and `BarcodeMatrix.toImageBitmap()`.
  - Text in the 2-D formats is UTF-8 by default. An ECI designator is written only when the
    bytes are not plain ASCII. ISO-8859-1 is available, and `emitEci = false` serves readers
    that reject ECI.
  - Swift can call `encodeBarcode`, read the `BarcodeMatrix` and export it with `toSvg()` and
    `toPng()`. `drawBarcode` and `toImageBitmap` are Kotlin-only, and `AztecForm.AUTO` and
    `Code128CodeSet.AUTO` are `.automatic` in Swift.
  - Generation ships in its own artifact, `scanner-generator` (see the next entry). `scanner`
    depends on it, so a scanner consumer gets generation with no new dependency line.
- **`com.mena97villalobos:scanner-generator`, a new artifact holding the generator**, for apps
  that draw barcodes but never scan. An Android app that depends on it alone merges no `CAMERA`
  permission and no camera feature, and gets no ML Kit, Play Services or CameraX: its only
  dependencies are the Kotlin stdlib and Compose `runtime`, `ui` and `foundation` 1.11.1
  (`api`). See `docs/adr/0002-the-generator-is-its-own-artifact.md`.
  - **Its consumer floor is lower than `scanner`'s**, on purpose, so that libraries with an older
    floor (ComposeDesignSystem: compileSdk 36, Compose Multiplatform 1.11.1) can draw barcodes
    without raising it: Compose Multiplatform **1.11.1** or newer and, on Android, `minSdk` 24,
    `compileSdk` **35** or newer and, as far as AAR metadata goes, AGP **8.6** or newer. Its AAR
    declares `minCompileSdk=35` and no AGP minimum; the Compose 1.11 AARs beneath it declare
    `minCompileSdk=35` and `minAndroidGradlePluginVersion=8.6.0`. CI proves the compileSdk floor
    with an app at compileSdk 35 (built with this repository's AGP 9). Kotlin: Kotlin Gradle
    plugin 2.3.0 or newer on Android and desktop (`jvm`), whose classes carry Kotlin 2.4
    metadata; Kotlin 2.4.20 or newer on iOS and the web (`wasmJs`), whose klibs are produced by
    Kotlin 2.4.20 (Compose 1.11.1's own wasm klibs need only 2.3.20, so the Compose floor does
    not imply this one). A `scanner` consumer resolves the generator's Compose up to 1.12.1.
  - It holds the whole generator (`encodeBarcode`, `BarcodeEncodingResult`, `BarcodeEncodingError`,
    `BarcodeMatrix`, `BarcodeOptions` and the per-format options, `BarcodeStyle`, `BarcodeImage`,
    `rememberBarcodePainter`, `drawBarcode`, `toSvg`, `toPng`, `toImageBitmap`) and
    `BarcodeFormat`, which the scanner shares. The package is still `com.mena97villalobos.scanner`,
    so no import changes.
  - `scanner` depends on it with `api`, at the same version, so code that uses the generator
    through `com.mena97villalobos:scanner` compiles unchanged. The `scannerKit` XCFramework
    exports it, so its Swift API is unchanged too. A KMP app that `export()`s `scanner` from its
    own framework must also `export()` `scanner-generator`, because `export` is not transitive
    and `BarcodeFormat` now lives there (see "Changed: what apps using the library now need").
  - Its Gradle module metadata constrains `com.mena97villalobos:scanner` to its own version. The
    constraint adds no dependency; in a graph that already holds `scanner` it lifts an older one
    to match, so `BarcodeFormat` is never on the classpath twice.
  - `NOTICE` and `LICENSE` ship inside its artifacts, as `META-INF/scanner-generator/NOTICE` and
    `META-INF/scanner-generator/LICENSE` in the desktop jar, in the Android AAR's `classes.jar`
    and in the `-sources` jar of every target, and inside the `scannerKit.xcframework` bundle of
    the release's `scannerKit.xcframework.zip`, which still unzips to that one folder: the ZXing
    port must carry ZXing's notice (section 4(d) of the Apache License).
  - Targets: Android (`minSdk` 24), `iosArm64` and `iosSimulatorArm64`, like `scanner`, plus
    desktop (`jvm`) and the web (`wasmJs`), which the scanner does not have. The published
    modules are `scanner-generator`, `-android`, `-iosarm64`, `-iossimulatorarm64`, `-jvm` and
    `-wasm-js`, with the same group, version, POM metadata and GitHub Packages repository as
    `scanner`.
- **Deliberate differences from ZXing 3.5.4**, each covered by a test:
  - Data Matrix 144×144 uses the rotated error-correction interleave that decoders expect.
    ZXing's own 144×144 symbols do not decode.
  - Aztec symbols always have the complete reference grid (the fix from ZXing's master branch).
  - Code 128 rejects characters above 127 instead of silently turning `ñ` into FNC1.
  - Code 39 and Codabar use a 3:1 wide-to-narrow ratio (ZXing uses 2:1). Code 39 Full ASCII is
    opt-in and applies to every character.
  - PDF417 allows 3–90 rows and 1–30 columns, picks the error-correction level from the ISO
    table, and builds the row height into the matrix. Symbols never exceed ISO's 928 codewords,
    and compact symbols have the ISO width (ZXing pads them to the full width).
  - Data Matrix encodes inputs on which ZXing's X12/EDIFACT look-ahead throws "Illegal
    character", and reports a too-long Base 256 run as `ContentTooLong` instead of crashing.
  - The 2-D formats write an ECI designator for non-ASCII text instead of replacing characters
    outside Latin-1 with `?`.
- The demo app has a **Generate** tab next to **Scan**. It covers every format and its options,
  offers sample values, previews the symbol live, and shows its size as SVG and PNG. **Show as
  barcode** on a scan result displays the scanned value as a barcode.
- `NOTICE` section 4 lists the ZXing-derived source code, and reproduces the Barcode4J notice it
  carries.
- `docs/adr/0001-pure-kotlin-barcode-generation.md` records why generation is a Kotlin port rather
  than platform APIs or another library.
- CI:
  - Every gate (`pr.yml`, `main.yml` and the release's `build` and `publish` jobs) lints, tests
    and compiles both library modules. The generator's `commonTest` also runs on the desktop JVM
    and compiles for wasm (it is not run there: Compose's Skia runtime loads only in a browser,
    and no browser test runner is provisioned).
  - `:generator-consumer`, a new unpublished module, is an Android app that depends on
    `scanner-generator` alone and compiles against compileSdk 35, a literal in its build script
    rather than the catalog key it guards. A new "Generator consumer floor" step fails if AGP's
    AAR metadata check rejects it, that is, if anything in the generator's graph asks for a higher
    compileSdk. A new "Generator stays camera-free" step fails if its resolved runtime classpath
    holds CameraX, ML Kit or Play Services, if its merged manifest gains the camera permission or
    a camera feature, or if the generator's own AAR manifest declares a permission or a feature.
    The release's `build` job runs both, and "ZXing stays test-only", before anything is
    published.
  - The generator's JVM, Android host and iOS tests also run on the scanner's Compose 1.12.1, the
    version every scanner consumer and `scannerKit` run it on (`-Pscanner.generatorTestsOnScannerCompose`
    lifts the test classpaths only). `scanner` and the generator link their native binaries with
    `-Xpartial-linkage-loglevel=ERROR`, so a symbol missing from a klib fails the link instead of
    throwing `IrLinkageError` at run time, and the macOS `test-ios` job links the `scannerKit`
    framework.
  - The release publishes both modules in one Gradle invocation and deploys one API reference for
    both (Dokka, aggregated at the root project; the scanner's module is now titled `scanner` in
    it rather than `scannerKit`). Its duplicate-version guard checks all ten published packages
    instead of each module's root and Android packages only, and merges every page of the
    Packages API before testing, so a hit on one page can no longer be hidden by a miss on the
    next. The XCFramework zip's only top-level entry is `scannerKit.xcframework`, and the release
    fails if it has any other.
  - The Linux `check` job fails if `com.google.zxing` reaches either module's published Android
    POM or Gradle module metadata. ZXing is only the tests' decoding oracle.
  - The macOS `test-ios` job, and the release workflow's iOS tests, boot an iOS simulator and
    run with `-Pscanner.iosSimulator`, so the Apple Vision round-trip tests are enforced rather
    than skipped.

### Changed: what apps using the library now need

- **Swift, through your own KMP framework: export `scanner-generator` too.** `BarcodeFormat`
  moved to `scanner-generator` (same package), and `export` is not transitive. A framework that
  `export()`s only `scanner` still contains the type, because `BarcodeResult.format` uses it, but
  Swift sees it under a module prefix (`Scanner_generatorBarcodeFormat`), so Swift that names
  `BarcodeFormat` (a type annotation, `BarcodeFormat.qrCode`, `BarcodeFormat.companion`) stops
  compiling. Implicit members such as `result.format == .qrCode` still compile. Add
  `export("com.mena97villalobos:scanner-generator:<version>")` next to the `scanner` export,
  with a matching `api(...)` dependency, even if the app only scans. The `scannerKit`
  XCFramework already exports both, so its users change nothing.
- **Keep `scanner` and `scanner-generator` at one version.** `BarcodeFormat` was in `scanner` up
  to 2.0.0 and is in `scanner-generator` from this release. If an app on `scanner` 2.0.0 or older
  gets `scanner-generator` from another library, Gradle now resolves `scanner` up to the
  generator's version (the generator's metadata constrains it), and with it the requirements
  below; without that, Android would fail with a duplicate `BarcodeFormat` class. Upgrade
  `scanner` deliberately when you add anything that uses the generator. A `strictly` 2.x pin on
  `scanner` fails resolution instead, and a Maven build must align the two by hand.

The Android, Kotlin and Compose requirements below are `scanner`'s. `scanner-generator` alone asks
for less: see its entry under Added.

- **Android: `compileSdk` 37 or newer, and AGP 9.1.0 or newer (9.1.1+ recommended).** Before,
  this was `compileSdk` 36 and AGP 8.9.1. The library's dependencies impose it, and so does
  the AAR itself:
  - Compose Multiplatform 1.12.1 resolves on Android to `androidx.compose.*` 1.12.1. Of
    those, `ui-android`, `ui-graphics-android`, `ui-text-android`, `foundation-android`,
    `foundation-layout-android`, `animation-android`, `animation-core-android` and
    `runtime-saveable-android` carry the requirement. (`runtime-android`, `ui-unit-android`,
    `ui-geometry-android` and `ui-util-android` declare only `minCompileSdk=34`.)
  - `androidx.core:core` 1.19.1.
  - `androidx.lifecycle:lifecycle-runtime-compose-android` 2.11.0.

  Each of these declares `minCompileSdk=37` and `minAndroidGradlePluginVersion=9.1.0` in its
  AAR metadata, and AGP fails the build below that. The `scanner-android` AAR itself now
  declares `minCompileSdk=37`, because AGP 9 writes the library's own `compileSdk` there by
  default (it used to write `1`). AGP 9.1.1 is the first release that officially supports
  API 37. AGP 9.1 in turn needs Gradle 9.3.1 or newer and JDK 17.
- **Android: Kotlin Gradle plugin 2.3.0 or newer.** The `scanner-android` classes carry
  Kotlin 2.4 metadata, and a Kotlin compiler reads metadata at most one minor version ahead
  of itself. Before, Kotlin 2.2 was enough. AGP 9's built-in Kotlin defaults to KGP 2.2.10
  (a runtime dependency of AGP 9.1 through 9.4), which fails with "compiled with an
  incompatible version of Kotlin". Put KGP 2.3.0 or newer on the build classpath, for
  example `classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:<version>")` in the root
  `buildscript { dependencies { } }`, as the AGP 9.0 release notes describe.
- **iOS: Kotlin 2.4.20 or newer.** The iOS klibs are produced by Kotlin 2.4.20, and an older
  Kotlin/Native compiler cannot read them. Before, this was 2.3.21.
- **Compose Multiplatform 1.12.1 or newer.** `runtime`, `ui` and `foundation` 1.12.1 are
  `api` dependencies of `scanner` (`scanner-generator` alone: 1.11.1).
- **iOS deployment target.** The `scannerKit` XCFramework still declares
  `MinimumOSVersion 14.0`: Kotlin 2.4 raised the Kotlin/Native default to iOS 15.0, and the
  build pins the scanner's own binaries back to 14.0. That pin does not reach Gradle/KMP
  consumers, who link the klibs into their own framework with their own Kotlin (2.4.20 or
  newer, see above) and so get iOS 15.0 by default. To keep 14.0, add the flag JetBrains
  documents to your native binaries:
  `freeCompilerArgs += "-Xoverride-konan-properties=minVersion.ios=14.0"`.
- **Published metadata.** Nothing here changes the Kotlin API, but a tool that inspects the
  artifacts will see it:
  - `scanner-android` classes are Java 11 bytecode. 2.0.0 shipped Java 8 bytecode.
  - The Gradle module metadata of the Android variants now declares
    `org.jetbrains.kotlin.platform.type=androidJvm` instead of `jvm`. This is the standard
    Android value, which Android consumers request.
  - The `scanner-android` POM names the platform artifacts (`runtime-android`, `ui-android`,
    `foundation-android`, `lifecycle-runtime-compose-android`) rather than the root
    coordinates, as the iOS POMs already did. Gradle consumers resolve through the module
    metadata and are unaffected.
- **Larger Android runtime classpath.** CameraX 1.6 adds new transitive runtime
  dependencies: `camera-camera2-pipe`, `camera.viewfinder:viewfinder-core`, Dagger, Guava and,
  through `camera-video` (pulled in by `camera-view`), `androidx.media3`. R8 shrinks what an
  app does not use.

### Changed

- Android Gradle Plugin 8.11.2 -> 9.4.1, and Gradle 8.14.3 -> 9.7.1. The wrapper now pins
  the distribution's SHA-256.
- Kotlin 2.3.21 -> 2.4.20.
- Compose Multiplatform 1.11.1 -> 1.12.1 for `scanner` and the demo. `scanner-generator` is
  compiled against 1.11.1, its consumer floor (`generator-composeMultiplatform` in the version
  catalog).
- `compileSdk` 36 -> 37. The demo app's `targetSdk` goes from 36 to 37.
- `androidx.lifecycle` (JetBrains) 2.10.0 -> 2.11.0, `androidx.core` 1.18.0 -> 1.19.1 and
  CameraX 1.5.1 -> 1.6.2.
- `androidx.test:runner` 1.5.2 -> 1.7.0 and `androidx.test:core` 1.5.0 -> 1.7.0. These are
  used only by the `androidDeviceTest` source set.
- Compose Material 3 1.10.0-alpha05 -> 1.12.0-alpha03. This is used by the demo app only;
  the library still does not depend on Material 3.
- Unchanged, because they were already the latest stable release: `activity-compose` 1.13.0,
  `kotlinx-coroutines` 1.11.0, ML Kit barcode scanning 17.3.0, Dokka 2.2.0 and
  `androidx.test.ext:junit` 1.3.0.
- **The demo app is now two modules.** AGP 9 does not allow `com.android.application` and
  `org.jetbrains.kotlin.multiplatform` in the same module.
  - `composeApp` is now a Kotlin Multiplatform library (`com.android.kotlin.multiplatform.library`).
    It holds the shared `App()` and still builds the `ComposeApp` iOS framework, so the Xcode
    project is unchanged.
  - The new `androidApp` module holds `MainActivity`, the manifest, the launcher icons and the
    APK's version.

  Build the Android demo with `./gradlew :androidApp:assembleDebug`. The APK is now
  `androidApp/build/outputs/apk/debug/androidApp-debug.apk`.
- Build script changes for AGP 9 and Gradle 9.6+:
  - The scanner's `kotlin { androidLibrary { } }` block is now `android { }`. It reads
    `compileSdk` and `minSdk` from the version catalog instead of hard-coding them, and pins
    `jvmTarget` to 11. Without the pin, AGP 9 takes the bytecode level from the JDK that
    runs the build.
  - `javadocJar` is registered without a Kotlin DSL delegated property.
  - The `android.useAndroidX` and `android.nonTransitiveRClass` flags are removed, because both
    are AGP 9 defaults.
  - Unused version-catalog entries are removed: the `com.android.library` plugin alias and
    the `kotlin-testJunit`, `junit`, `androidx-espresso-core`, `androidx-appcompat` and
    `compose-components-resources` library aliases, and the `junit`, `androidx-espresso`
    and `androidx-appcompat` version keys only they used.
  - `kotlin-stdlib` now takes the catalog's `kotlin` version, so the separate
    `kotlinStdlib` key, which had to be kept equal by hand, is gone.
- The group, version, shared POM metadata, GitHub Packages repository, `-javadoc` jar and
  SNAPSHOT guard of the published modules moved from `scanner/build.gradle.kts` to the root build
  script, which applies them to every module that publishes. The `scanner` POMs are unchanged
  except for the new dependency on `scanner-generator`.
- GitHub Actions: `setup-java` v6, `setup-android` v4.0.4 and `action-gh-release` v3.0.3.
  `setup-android` v4.0.1 installed the SDK `tools` package by default, and Google no longer
  serves that package.

### Notes

The only pre-release dependency is still Material 3, which only the demo app uses.
1.12.0-alpha03 is the release that goes with Compose Multiplatform 1.12. 1.13.0-alpha01 was
not taken, because it depends on Compose 1.13.0-alpha01.

Dependabot is disabled for this repository and `.github/dependabot.yml` is gone; dependencies
and GitHub Actions are updated by hand. Material 3 moves together with Compose Multiplatform,
and the Gradle wrapper together with AGP.

## [2.0.0] - 2026-08-05

Drops the `iosX64` (Intel simulator) target. The Kotlin API is unchanged — no public
declaration was added, removed or renamed — but a published artifact disappears, so
this is a major version.

### Removed

- **`iosX64` target and the `scanner-iosx64` artifact.** Compose Multiplatform 1.11
  stopped publishing `iosX64` artifacts (`runtime-iosx64`, `ui-iosx64` and
  `foundation-iosx64` are absent from Maven Central for 1.11.1, while `-iosarm64`
  resolves), so the target can no longer be built against the current Compose. This is
  an upstream removal rather than a project decision. The published set is now the root
  `scanner` module plus `scanner-android`, `scanner-iosarm64` and
  `scanner-iossimulatorarm64`; the `scannerKit` XCFramework contains `iosArm64` and
  `iosSimulatorArm64`.

  Consumers building for Apple silicon simulators (`iosSimulatorArm64`) and physical
  devices (`iosArm64`) are unaffected. A build that still declares `iosX64` fails at
  dependency resolution with no matching variant; remove the target, or stay on 1.1.x.

### Changed

- Compose Multiplatform 1.10.3 -> 1.11.1.
- Kotlin 2.3.20 -> 2.3.21, realigning the `kotlin` and `kotlinStdlib` version-catalog
  entries, which had drifted apart.
- Dokka 1.9.20 -> 2.2.0, including the migration to the `dokka { }` extension and
  `dokkaGeneratePublicationHtml`. Dokka 2.x is configuration-cache compatible, so the
  `--no-configuration-cache` workaround is gone from the release workflow and from the
  contributor docs.
- GitHub Actions bumps: `setup-java` v5, `setup-android` v4.0.1, `cache` v6,
  `action-gh-release` v3.0.2.

### Notes

Three dependency updates were deliberately held, each blocked by the Android Gradle
Plugin rather than by anything in this project:

- Gradle 9.6.1 — AGP 8.11.2 uses `org.gradle.api.problems.internal.InternalProblems`,
  removed in Gradle 9.6.0.
- `androidx.lifecycle` 2.11.0 — requires `compileSdk` 37 and AGP 9.1.0+.
- `compose.material3` 1.12.0-alpha03 (demo app only) — requires `compileSdk` 37.

They move together with the AGP major upgrade.

## [1.1.0] - 2026-08-05

First release of the library as a public, open-source project. This is primarily a
correctness release: it fixes every known camera-lifecycle and crash bug, and adds
the legal and packaging metadata the project was missing.

### Fixed

- **Android camera use cases were never unbound.** The camera stayed open after the
  scanner left composition, holding the device camera and draining battery until
  the host process died.
- **The library called `ProcessCameraProvider.unbindAll()`**, tearing down the host
  application's own CameraX use cases along with its own. Only the use cases this
  library created are unbound now.
- **iOS `NSInvalidArgumentException` crash** when the capture session had no camera
  input — reproducible in the Simulator and whenever camera permission was denied.
- **`IllegalArgumentException` crash** when the scanner was composed in a container
  too small to hold a tooltip — narrower than ~196.dp, or shorter than ~62.dp at the
  default font scale (the height threshold scales with the user's font-size setting).
  The tooltip overlay is now skipped in containers that small instead of crashing.
- **The iOS capture session was never stopped**, leaving the camera running after
  the scanner was disposed.
- **`AVCaptureSession.startRunning()` blocked the main thread** on iOS, stalling the
  UI while the session started.
- **Missing iOS camera-permission handling.** Permission is now requested and its
  denial handled, matching the existing Android behaviour.
- **Codabar tooltip positions were computed in the wrong coordinate space on iOS**,
  placing tooltips away from the detected barcode.
- **Android tooltip positions ignored PreviewView's `FILL_CENTER` crop**, so
  tooltips drifted from the barcode whenever the preview was cropped.
- **The `formats` parameter was ignored after first composition.** Changing the
  requested formats had no effect until the scanner was recreated.
- **The ML Kit client was never closed**, leaking its native resources.

### Added

- First test suite for the `scanner` module.
- `LICENSE` — Apache License 2.0. Prior releases shipped with no licence and were
  therefore not legally usable.
- Full POM metadata on the published artifacts (name, description, URL, licence,
  developer, SCM).
- `NOTICE`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`, this changelog
  and an `.editorconfig`, in preparation for the repository going public.

### Changed

- Camera lifecycle handling on both platforms is now scoped to the composable:
  resources acquired on composition are released on disposal.

### Documentation

- Documented the platform-specific constraints behind the fixes above, including
  the iOS coordinate-space conversions and the Android preview-crop handling.
- Documented third-party licensing, notably that the Android implementation depends
  on proprietary Google ML Kit and Play Services components — see `NOTICE`.

## [1.0.1] - 2026-04-30

### Added

- Compose Multiplatform BOM alignment for the published artifacts.
- Release automation now notifies the `ComposeLibsBom` repository when a version is
  published, so the BOM can pick up the new version immediately.

## [1.0.0] - 2026-04-30

Initial release.

### Added

- `BarcodeScanner` composable — live camera scanning for Android and iOS from a
  single Kotlin Multiplatform API, published as the `scannerKit` XCFramework on iOS.
- 1D barcode format support, with scanner tags drawn over the camera preview.
- QR code support.
- Tooltip collision handling for overlapping scanner tags.
- API documentation, generated with Dokka and deployed to GitHub Pages.
- CI for pull requests, and a release workflow publishing to GitHub Packages.

[Unreleased]: https://github.com/mena97villalobos/ComposeScanner/compare/v3.0.0...HEAD
[3.0.0]: https://github.com/mena97villalobos/ComposeScanner/compare/v2.0.0...v3.0.0
[2.0.0]: https://github.com/mena97villalobos/ComposeScanner/compare/v1.1.0...v2.0.0
[1.1.0]: https://github.com/mena97villalobos/ComposeScanner/compare/v1.0.1...v1.1.0
[1.0.1]: https://github.com/mena97villalobos/ComposeScanner/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/mena97villalobos/ComposeScanner/releases/tag/v1.0.0
