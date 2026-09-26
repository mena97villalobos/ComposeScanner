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
host. A dependency that has only Android and iOS cannot be used from either.

The next major release, the first with generation, is still unreleased, so no published coordinate
breaks if the generator moves now.

We checked before deciding:

1. **The generator references no scanner code.** Its public files and the `encoding/` package use
   nothing from `BarcodeScanner`, `CameraPreview`, `BarcodeResult`, `BarcodeRect`,
   `CameraUnavailableReason` or the platform source sets. The only type both halves use is
   `BarcodeFormat`, which appears in the scanner's own signatures.
2. **It needs only the Kotlin stdlib and Compose `runtime`, `ui` and `foundation`.** No
   coroutines, no `expect`/`actual`. It compiled for `jvm` and `wasmJs` unchanged. Its
   `commonTest` (524 tests, goldens included) passed on the desktop JVM, and once in headless
   Chrome on wasm (Karma, with `binaries.executable()`, which the Compose plugin requires for a
   browser test).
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
- **Published like `scanner`:** same group, same version, same POM metadata, same GitHub Packages
  repository, same SNAPSHOT guard. That configuration moved from `scanner/build.gradle.kts` to the
  root build script, which applies it to every module that applies `maven-publish`. The release
  publishes both modules in one Gradle invocation, checks both for an existing version, and
  deploys one API reference for both.
- **Enforced.** A CI step fails if `scanner-generator`'s Android POM or module metadata names
  CameraX or ML Kit, or if its AAR's manifest declares a permission or a feature.

## Alternatives rejected

| Alternative | Why it was rejected |
|---|---|
| **One artifact** (ADR 0001 as written) | A draw-only app merges `CAMERA`, accepts ML Kit's terms and downloads CameraX, for nothing. |
| **A new package**, for example `com.mena97villalobos.scanner.generator` | Breaks every import of the generator, the demo's included, for no benefit. |
| **`implementation()` instead of `api()`** in `scanner` | A scanner consumer could no longer compile against `encodeBarcode` or `BarcodeFormat`: a source break. |
| **Keep `BarcodeFormat` in `scanner`** | The generator needs it and cannot depend on `scanner`. A second, generator-only enum would split one concept in two. |
| **Android and iOS only** | ComposeDesignSystem targets wasmJs and TripPlanner's `:design-system` targets jvm; neither could use the generator. |
| **Run the wasm tests in a browser in CI** | It works (see fact 2), but it needs `binaries.executable()` on a library, npm packages and Chrome on the runner. The goldens already run on three platforms. It can be enabled later with a few lines. |

## Consequences

**Good:**

- A draw-only app depends on `scanner-generator` alone. Its merged manifest gains nothing, and its
  dependency graph is the Kotlin stdlib and Compose.
- Scanner consumers, Swift callers of `scannerKit` and the demo app need no change.
- The generator runs on desktop and the web.

**Costs and risks:**

- **Ten Maven packages per release instead of four.** Re-publishing a version means deleting all
  of them (`.github/RELEASING.md`).
- **The two artifacts must stay at the same version.** They are released together from one tag,
  and `scanner`'s POM names the generator at its own version. An app that also declares
  `scanner-generator` at another version gets Gradle's conflict resolution, the newer one.
- **`export` is not transitive.** A KMP app that exports `scanner` from its own framework and wants
  the generator in Swift must also export `scanner-generator`. Nothing released relied on it,
  because generation is new in this major.
- **The wasm gate is compile-only.** A wasm-specific behaviour difference would not fail CI. The
  one run in headless Chrome passed, and the encoders' only floating point is the Data Matrix
  look-ahead's IEEE single precision (ADR 0001), which wasm implements natively.
- **The API reference is aggregated.** The site has one module per artifact, `scanner-generator`
  and `scanner` (formerly a single module titled `scannerKit`), so its page paths change.
