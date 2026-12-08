# 0002. The barcode generator is its own artifact, `scanner-generator`

- **Status:** accepted
- **Date:** 2026-09-25
- **Scope:** the build and the publications: the new `scanner-generator` module, `scanner`'s
  dependencies, the `scannerKit` XCFramework, CI and the release workflow. No declaration of the
  public API changes.
- **Answers** the open cost in [ADR 0001](0001-pure-kotlin-barcode-generation.md#consequences):
  "Generation-only apps inherit the scanner's footprint … Decide that before the next major
  release."

## Context

ADR 0001 put the generator into `scanner/src/commonMain`, so it shipped in
`com.mena97villalobos:scanner`. That artifact brings CameraX, ML Kit (proprietary, with its own
terms) and a manifest that declares `android.permission.CAMERA`. An app that only draws barcodes
inherited all of it, and Play shows the camera permission on its listing.

Such apps exist. TripPlanner draws boarding passes and tickets (QR, PDF417, Aztec and Data Matrix,
from the pass's own bytes) and never scans; its owner chose this generator as its barcode renderer.
Its ticket sheet is moving into ComposeDesignSystem, whose modules target Android, iOS **and
wasmJs**, and TripPlanner's own `:design-system` module has a `jvm()` target as its Compose UI test
host. A dependency that has only Android and iOS cannot be used from either. ComposeDesignSystem
also keeps a deliberate consumer floor (compileSdk 36, AGP 8.13, Compose Multiplatform 1.11) and
never forces its consumers up, so a dependency that demands more than that cannot be used from it
either.

The next major release, the first with generation, is still unreleased, so moving the generator
breaks no published coordinate of the generator itself. One type is older: `BarcodeFormat` shipped in
`com.mena97villalobos:scanner` up to 2.0.0 and moves with the generator, which has two costs, listed
under Consequences.

We checked before deciding:

1. **The generator references no scanner code.** Its public files and the `encoding/` package use
   nothing from `BarcodeScanner`, `CameraPreview`, `BarcodeResult`, `BarcodeRect`,
   `CameraUnavailableReason` or the platform source sets. The only type both halves use is
   `BarcodeFormat`, which appears in the scanner's own signatures.
2. **It needs only the Kotlin stdlib and Compose `runtime`, `ui` and `foundation`.** No
   coroutines, no `expect`/`actual`. It compiled for `jvm` and `wasmJs` unchanged. Its
   `commonTest` (524 tests, goldens included) passed on the desktop JVM, and once in headless
   Chrome on wasm (Karma, with `binaries.executable()`, which the Compose plugin requires for a
   browser test). Nothing it uses is newer than Compose Multiplatform 1.11: it compiles against
   1.11.1 on every target, and its tests pass there on the Android host, the JVM and the iOS
   simulator.
3. **A Kotlin/Native framework exports only its own module by default.** Without an `export`,
   `scannerKit` would lose `encodeBarcode`, `toSvg` and `toPng` from its Swift API. With
   `export(projects.scannerGenerator)` the `scannerKit.h` header is identical to the one built
   before the split.
4. **An Android library with no manifest file gets an empty one.** The generator's AAR manifest
   declares no permission and no feature, so the merger adds nothing to a consumer.

## Decision

**Move the generator into a new module, `scanner-generator/`, published as
`com.mena97villalobos:scanner-generator`.**

- **Name.** ADR 0001 already proposed `scanner-generator`, and the name keeps the coordinate in the
  `scanner-*` family that GitHub Packages lists together. It says what the artifact does. `barcode`
  was rejected because the scanner reads barcodes too, so it would not tell the two artifacts
  apart.
- **Package unchanged.** Every declaration keeps the package `com.mena97villalobos.scanner`, so no
  import changes when code moves between the two artifacts.
- **What moves:** `BarcodeFormat` and the whole generator: `BarcodeEncoding.kt`,
  `BarcodeEncodingError.kt`, `BarcodeMatrix.kt`, `BarcodeOptions.kt`, `FormatOptions.kt`,
  `BarcodeStyle.kt`, `BarcodeImage.kt`, `BarcodeDrawing.kt`, `BarcodeExport.kt`, `BarcodePng.kt`
  and `encoding/`. The tests move with them: the generator's `commonTest`, its ZXing oracle in
  `androidHostTest` and its Apple Vision oracle and UI tests in `iosTest`. `scanner` keeps its
  format-mapping, geometry, normalization and tooltip tests.
- **`scanner` depends on it with `api()`**, so a scanner consumer compiles against the generator
  as before. `scannerKit` **exports it**, so Swift sees the same API.
- **Targets:** Android, `iosArm64` and `iosSimulatorArm64`, like `scanner`, plus `jvm` and
  `wasmJs`. They cost no code. On wasm the gate compiles `commonTest` but does not run it:
  Compose's Skia runtime (`skiko.mjs`) loads only in a browser, not under Node, and no browser
  test runner is provisioned. ComposeDesignSystem made the same choice for its wasm target.
- **Its own consumer floor, lower than the scanner's.** The generator compiles against Compose
  Multiplatform **1.11.1** (`generator-composeMultiplatform` in the version catalog), the oldest
  release with every API it uses and ComposeDesignSystem's floor, while `scanner` stays on 1.12.1.
  Its AAR declares `minCompileSdk=35`, what the Compose 1.11 AARs beneath it declare, instead of
  the build's compileSdk 37, which AGP 9 would otherwise copy there. So a draw-only consumer needs
  compileSdk 35 and AGP 8.6, not compileSdk 37 and AGP 9.1. A scanner consumer resolves the
  generator's Compose up to 1.12.1, and `scannerKit` links it against 1.12.1.
- **A constraint ties `scanner` to the generator's version.** The generator's published metadata
  constrains `com.mena97villalobos:scanner` to its own version. The constraint adds no dependency,
  so a draw-only graph is unaffected; a graph that holds both gets `scanner` lifted to match (see
  Consequences for why).
- **Published like `scanner`:** same group, same version, same POM metadata, same GitHub Packages
  repository, same SNAPSHOT guard. That configuration moved from `scanner/build.gradle.kts` to the
  root build script, which applies it to every module that applies `maven-publish`. The release
  publishes both modules in one Gradle invocation, checks all ten packages for an existing version,
  and deploys one API reference for both. `NOTICE` and `LICENSE` ship inside the generator's jars,
  its `-sources` jars and the `scannerKit.xcframework` bundle in the release zip, because the ZXing
  port must carry ZXing's notice (section 4(d) of the Apache License).
- **Enforced.** `:generator-consumer` is an Android app, never published, that depends on
  `scanner-generator` alone and compiles against compileSdk 35, a literal in its own build script
  (the promise the documentation makes), not the catalog key that sets the AAR's floor. CI fails if
  AGP's AAR metadata check rejects it (anything in the generator's graph asking for a higher
  compileSdk, that key included), if its resolved runtime classpath holds CameraX, ML Kit or Play
  Services, if its merged manifest gains the camera permission or a camera feature, or if the
  generator's own AAR manifest declares any permission or feature. `scripts/check.sh rest` runs
  these checks in `ci.yml`'s full tier, and the release publishes only a commit on which that run
  passed.
- **The combination that ships is tested too.** CI runs the generator's JVM, Android host and iOS
  tests twice: against its 1.11.1 floor, and with `-Pscanner.generatorTestsOnScannerCompose`, which
  lifts only the test classpaths to the scanner's Compose, 1.12.1. `scanner` and the generator link
  their native binaries with `-Xpartial-linkage-loglevel=ERROR`, and CI's macOS job links the
  `scannerKit` framework, which exports every generator declaration, against 1.12.1.

## Alternatives rejected

| Alternative | Why it was rejected |
|---|---|
| **One artifact** (ADR 0001 as written) | A draw-only app merges `CAMERA`, accepts ML Kit's terms and downloads CameraX, for nothing. |
| **A new package**, for example `com.mena97villalobos.scanner.generator` | Breaks every import of the generator, the demo's included, for no benefit. |
| **`implementation()` instead of `api()`** in `scanner` | A scanner consumer could no longer compile against `encodeBarcode` or `BarcodeFormat`: a source break. |
| **Keep `BarcodeFormat` in `scanner`** | The generator needs it and cannot depend on `scanner`. A second, generator-only enum would split one concept in two. |
| **Android and iOS only** | ComposeDesignSystem targets wasmJs and TripPlanner's `:design-system` targets jvm; neither could use the generator. |
| **Share the scanner's floor** (Compose 1.12.1, `minCompileSdk=37`) | ComposeDesignSystem (compileSdk 36, Compose 1.11.1) could not add the generator without raising its own floor, and every one of its consumers with it. The generator uses nothing from Compose 1.12. |
| **A shared capability instead of the constraint** | `scanner` depends on the generator, so a capability both declare would put a conflict in every scanner graph. A BOM or platform would help only consumers who apply it. |
| **Only document the mixed-version break** | The constraint fixes it during resolution, for every Gradle consumer, at no cost to draw-only apps. |
| **Run the wasm tests in a browser in CI** | It works (see fact 2), but it needs `binaries.executable()` on a library, npm packages and Chrome on the runner. The goldens already run on three platforms. It can be enabled later with a few lines. |

## Consequences

**Good:**

- A draw-only app depends on `scanner-generator` alone. Its merged manifest gains nothing, and its
  dependency graph is the Kotlin stdlib and Compose.
- Scanner consumers' Kotlin code, Swift callers of `scannerKit` and the demo app need no change.
- The generator runs on desktop and the web.

**Costs and risks:**

- **Ten Maven packages per release instead of four.** Re-publishing a version means deleting all
  of them (`.github/RELEASING.md`). The `validate` job checks all ten for an existing version, so a
  re-run after a half-failed publish fails in seconds rather than at the publish step.
- **The two artifacts must stay at the same version.** They are released together from one tag.
  `scanner` depends on the generator at its own version, and the generator constrains `scanner` to
  its version, so Gradle moves the older of the two up to the newer. The constraint lives in the
  Gradle module metadata; a Maven build keeps the two equal by hand.
- **`BarcodeFormat` changes artifact.** Up to 2.0.0 it was in `scanner`; from 3.0.0 it is in
  `scanner-generator`. An app still on `scanner` 2.0.0 that gets `scanner-generator` 3.x through a
  library would have the class twice (Android fails `checkDebugDuplicateClasses`). The constraint
  turns that into an upgrade: Gradle resolves `scanner` 2.0.0 to 3.x, which brings 3.x's toolchain
  requirements. An app that pins `scanner` 2.x with `strictly` gets a resolution error instead of
  the duplicate class.
- **Swift: `export` is not transitive, and this breaks a released name.** A KMP app whose own
  framework `export()`s `scanner` must now also `export()` `scanner-generator`, with an `api`
  dependency, even if it only scans. Without it, Kotlin/Native still emits `BarcodeFormat` (it is in
  `BarcodeResult.format`), but under a module prefix (`Scanner_generatorBarcodeFormat`), so Swift
  that names `BarcodeFormat` stops compiling. Implicit members such as `result.format == .qrCode` still
  compile. The same export also gives Swift the generator's API. `scannerKit` exports both, so its
  Swift API is unchanged. This is a breaking change for Swift, allowed because this is a major
  release, and the CHANGELOG lists it.
- **Two Compose versions meet in scanner consumers.** The generator's klibs and classes are compiled
  against Compose 1.11.1 and run against 1.12.1 in `scanner`, `scannerKit` and the demo. That relies
  on Compose staying backward binary compatible across minor releases, the policy Jetpack Compose
  follows on Android. Nothing reports a break by default: Kotlin/Native's partial linkage cannot be
  switched off and is silent unless asked, so a call to a symbol that went missing links without a
  word and throws `IrLinkageError` when it runs, and on the JVM it is a `NoSuchMethodError`. Hence
  the `-Xpartial-linkage-loglevel=ERROR` link and the second test run on 1.12.1 (see Decision). What
  they still miss: a break in generator code that no test reaches, on Android or the JVM, and
  behaviour that differs between the two versions without failing an assertion.
- **The wasm gate is compile-only.** A wasm-specific behaviour difference would not fail CI. The
  one run in headless Chrome passed, and the encoders' only floating point is the Data Matrix
  look-ahead's IEEE single precision (ADR 0001), which wasm implements natively.
- **The API reference is aggregated.** The site has one module per artifact, `scanner-generator`
  and `scanner` (formerly a single module titled `scannerKit`), so its page paths change.
