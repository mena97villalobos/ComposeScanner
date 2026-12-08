# Contributing to ComposeScanner

Thanks for taking the time to contribute. ComposeScanner is a Kotlin Multiplatform
barcode/QR scanning and generation library for Android and iOS, published as `scannerKit`: the
`scanner` artifact, and the `scanner-generator` artifact that holds the generator and that `scanner`
depends on.

This guide describes how the repository is laid out, how to build and test it, and
what a reviewable pull request looks like.

By contributing you agree that your contributions are licensed under the
[Apache License 2.0](LICENSE), and you accept the
[Code of Conduct](CODE_OF_CONDUCT.md).

---

## ⚠️ Read this first: the camera needs a physical device

**The scanner does not work in the Android emulator or the iOS Simulator.**

This is the single most common surprise for new contributors. Both simulated
environments either expose no camera at all or expose a synthetic one that never
produces a decodable barcode frame, so the viewfinder will stay blank, show the
permission-denied state, or simply never surface a tooltip to tap.

To exercise any camera behaviour you need a **real Android phone** or a **real
iPhone**, plus something to scan (a printed barcode, or a barcode rendered on a
second screen).

You can still do a lot without a device — everything compiles, unit tests run, and
lint runs on CI with no hardware. But before you claim a camera bug is fixed, run
it on hardware.

**Barcode generation is the exception.** It needs no camera, so the demo's
**Generate** tab works in the emulator and the Simulator, and the generator's tests
decode every symbol with ZXing (on the JVM) and Apple Vision (on a booted iOS
simulator). To check that a generated code really scans, show it on one device and
scan it with the demo on a physical phone.

Related: iOS builds run only on macOS with Xcode. Android builds run anywhere.

---

## Prerequisites

| Tool | Version | Needed for |
|------|---------|------------|
| JDK | **17** (Temurin recommended) | everything |
| Android SDK | **compileSdk 37**, minSdk 24 | Android + library builds |
| Gradle | **9.7.1** — use the bundled `./gradlew` wrapper, do not install Gradle | everything |
| Xcode | recent stable, with an iOS SDK and Simulator runtime installed | iOS work only |

Kotlin 2.4.20 and AGP 9.4.1 are resolved by the build; you do not install them. Opening the
project in Android Studio needs a version that supports AGP 9.4 (Quail 4 or newer).

Point `JAVA_HOME` at a JDK 17 installation. Newer JDKs are not supported by this
build and will fail in ways that look unrelated.

The Android SDK location is picked up from `local.properties` (git-ignored) or the
`ANDROID_HOME` environment variable. `local.properties` is generated for you when
you open the project in Android Studio.

---

## Module map

```
ComposeScanner/
├── scanner-generator/ ← THE LIBRARY, generation half: encodeBarcode, BarcodeImage, the encoders.
├── scanner/           ← THE LIBRARY, scanning half: camera, ML Kit, AVFoundation/Vision.
├── composeApp/        ← Demo app UI, shared by Android and iOS. Exercises the library; not shipped.
├── androidApp/        ← Android entry point of the demo app (MainActivity, manifest, icons).
├── generator-consumer/← CI fixture: an empty app on the generator's floor. Never published.
└── iosApp/            ← Xcode wrapper project for the iOS demo app.
```

- **`scanner-generator/`** — the barcode generator: `encodeBarcode`, `BarcodeMatrix`,
  `BarcodeFormat`, `BarcodeImage`, `BarcodeStyle`, the exporters and the internal `encoding/`
  package. Published as `com.mena97villalobos:scanner-generator`, for Android, iOS, desktop (`jvm`)
  and the web (`wasmJs`). It has **no camera dependency and no Android manifest**, so an app that
  only draws barcodes does not inherit the `CAMERA` permission, ML Kit or CameraX; CI checks both.
  Never add a platform camera or scanning dependency here. Its consumer floor is lower than the
  scanner's (Compose Multiplatform 1.11.1, `compileSdk` 35) and comes from the `generator-*` entries
  of the version catalog; keep its Compose dependencies on those.
- **`scanner/`** — all scanner logic lives here. Published as `com.mena97villalobos:scanner`. It
  depends on `scanner-generator` with `api()`, and its `scannerKit` XCFramework `export()`s it, so
  scanner consumers and Swift callers get the generator as if it lived here. Public API changes
  happen in these two modules and nowhere else; they are what gets published.
- **`composeApp/`** — the demo. It shows how a consumer uses the library. It must
  always build and run after a library change; if your change breaks the demo, the
  change is not finished. It is a Kotlin Multiplatform library holding the shared
  `App()` composable and the iOS entry point, and it builds the `ComposeApp`
  framework that `iosApp` embeds.
- **`androidApp/`** — the Android application that hosts `App()`. It is separate
  from `composeApp` because AGP 9 does not allow the Android application plugin and
  the Kotlin Multiplatform plugin in the same module.
- **`generator-consumer/`** — an Android app with no sources that depends on `scanner-generator`
  alone and compiles against the generator's `compileSdk` floor. It exists for CI: its AAR metadata
  check, runtime classpath and merged manifest are what a draw-only app gets. It is not published
  and not a demo.
- **`iosApp/`** — the Xcode project that hosts the iOS demo. Open
  `iosApp/iosApp.xcodeproj` to run on an iPhone.

The iOS XCFramework is named **`scannerKit`**. Do not rename it — consumers import
it by that name.

### Source-set layout (`scanner/src/`)

```
commonMain/         public API, expect declarations, platform-agnostic logic
androidMain/        Android actuals (CameraX, ML Kit)
iosMain/            iOS actuals (AVFoundation, Vision)
commonTest/         shared unit tests (run on every target)
androidHostTest/    JVM-hosted Android unit tests
iosTest/            iOS unit tests, run on the simulator
androidDeviceTest/  on-device instrumented tests (configured in the build; no sources yet)
```

### Source-set layout (`scanner-generator/src/`)

```
commonMain/         the generator: public API and the internal encoding/ package; no expect/actual
commonTest/         shared unit tests and goldens (run on the Android host, JVM and iOS; compiled for wasmJs)
androidHostTest/    ZXing parity and decoding oracle (com.google.zxing:core is test-only)
iosTest/            Apple Vision decoding oracle and BarcodeImage UI tests, run on the simulator
```

### The `expect`/`actual` rule

Platform differences are expressed with `expect`/`actual`, and:

> **Platform-specific dependencies belong only in the matching source set.
> Never in `commonMain`.**

Concretely: CameraX and ML Kit may only be referenced from `androidMain`.
AVFoundation and Vision may only be referenced from `iosMain`. If you find
yourself wanting a platform type in `commonMain`, that is a signal the common
interface is leaking implementation detail — narrow the API instead.

Keep the common interface **minimal**. Every symbol added to `commonMain` is public
surface area on two platforms forever.

**Barcode generation does not use `expect`/`actual`.** It is pure Kotlin in
`scanner-generator/src/commonMain` (the internal package `com.mena97villalobos.scanner.encoding`),
ported from the ZXing encoders, so every platform runs the same code and produces the same
symbol. Keep it that way: no platform code, no `java.*`, and no runtime dependency.
See [Working on the barcode generator](#working-on-the-barcode-generator) and
[docs/adr/0001-pure-kotlin-barcode-generation.md](docs/adr/0001-pure-kotlin-barcode-generation.md);
why it is its own artifact is in
[docs/adr/0002-the-generator-is-its-own-artifact.md](docs/adr/0002-the-generator-is-its-own-artifact.md).

All public types and functions of both modules live in package
`com.mena97villalobos.scanner`.

Android `minSdk` is **24** — do not use APIs above that level in `androidMain`
without an explicit version guard.

---

## Building and testing

Run these from the repository root.

```shell
./gradlew :scanner-generator:build :scanner:build   # build + test the library
./gradlew :androidApp:assembleDebug                 # build the demo app (Android)
./gradlew :scanner-generator:iosSimulatorArm64Test :scanner:iosSimulatorArm64Test   # iOS unit tests (macOS + Apple silicon)
```

More targeted tasks:

```shell
./gradlew :scanner-generator:lint :scanner:lint     # Android Lint on the library
./gradlew :scanner-generator:testAndroidHostTest :scanner:testAndroidHostTest  # JVM-hosted Android unit tests
./gradlew :scanner-generator:jvmTest :scanner-generator:compileTestKotlinWasmJs  # the generator on desktop and the web
./gradlew :scanner-generator:iosSimulatorArm64Test :scanner:iosSimulatorArm64Test  # iOS unit tests (requires macOS)
./gradlew :dokkaGeneratePublicationHtml             # generate the API reference of both modules
```

To compile the iOS Kotlin sources without a Mac — useful for catching type errors
in `commonMain`/`iosMain` on any machine:

```shell
./gradlew :scanner-generator:compileKotlinIosArm64 :scanner-generator:compileKotlinIosSimulatorArm64 \
          :scanner:compileKotlinIosArm64 :scanner:compileKotlinIosSimulatorArm64
```

### What CI runs on your PR

CI runs `scripts/check.sh`, and you can run the same script before you push:

```shell
scripts/check.sh gate    # lint and the unit tests: before every push
scripts/check.sh full    # the gate, then the rest: before a PR leaves draft
scripts/check.sh ios     # macOS only: the iOS simulator tests and the scannerKit link
```

`.github/workflows/ci.yml` has two jobs. A Linux `check` job runs the **gate** on every pull
request that is not a draft:

1. `./gradlew :scanner-generator:lint :scanner:lint`
2. `./gradlew :scanner-generator:testAndroidHostTest :scanner:testAndroidHostTest
   :scanner-generator:jvmTest` (this is where the shared `commonTest` suites actually execute,
   along with the generator's ZXing tests; the generator's `commonTest` also runs on the desktop
   JVM)

On every push to `main`, on a manual run, and on a pull request that changes the build
(`gradle/**`, `*.gradle.kts`, `gradle.properties`, `gradlew*`, `scripts/check.sh`), `.github/**`
or comes from a `renovate/*` branch, the same job goes on with **the rest** (`scripts/check.sh rest`):

3. `./gradlew :scanner-generator:compileKotlinWasmJs :scanner-generator:compileTestKotlinWasmJs`:
   the generator compiles for wasm (Compose's Skia runtime loads only in a browser, and no browser
   test runner is provisioned)
4. `./gradlew :scanner-generator:jvmTest :scanner-generator:testAndroidHostTest
   -Pscanner.generatorTestsOnScannerCompose`: the generator's tests again on the scanner's Compose
   (1.12.1), which scanner consumers and `scannerKit` run it on. The property lifts the test
   classpaths only.
5. **ZXing stays test-only:** generates both modules' Android POM and Gradle module metadata, then
   fails if `com.google.zxing` appears in `<module>/build/publications/android/pom-default.xml` or
   `module.json`. ZXing is only the generator's test oracle and must never reach consumers.
6. **The generator's consumer floor:** `./gradlew :generator-consumer:checkDebugAarMetadata` fails
   if anything in the generator's dependency graph asks for a higher `compileSdk` than the
   promised floor, 35 (a literal in `generator-consumer/build.gradle.kts`, not the catalog key).
7. **The generator stays camera-free:** fails if `generator-consumer`'s resolved
   `debugRuntimeClasspath` holds CameraX, ML Kit or Play Services, if its merged manifest has the
   camera permission or a camera feature, or if `scanner-generator`'s own AAR manifest declares
   any `uses-permission` or `uses-feature`. A draw-only app must never inherit them.
8. `./gradlew :scanner-generator:compileKotlinIosArm64 … :scanner:compileTestKotlinIosSimulatorArm64`
   (main and test sources of both modules)
9. `./gradlew :androidApp:assembleDebug`

…and a macOS `ios` job (`scripts/check.sh ios`), because linking and running the iOS tests needs
an Apple toolchain. It runs after `check` passes, on every push to `main` and manual run, and on a
pull request that changes `scanner/src`, `scanner-generator/src`, `iosApp/` or the build. It:

1. **boots an iOS simulator** (the first iPhone on the newest iOS runtime),
2. runs `./gradlew :scanner-generator:iosSimulatorArm64Test :scanner:iosSimulatorArm64Test
   -Pscanner.iosSimulator=<its UDID>`, so the Apple Vision round-trip tests of the generator run
   for real and fail the build when Vision cannot decode a symbol,
3. runs the generator's iOS tests again with `-Pscanner.generatorTestsOnScannerCompose`, and
4. links the `scannerKit` framework (`:scanner:linkDebugFrameworkIosSimulatorArm64`). Native
   binaries link with `-Xpartial-linkage-loglevel=ERROR`, so a generator or Compose symbol missing
   at link time fails the job instead of throwing `IrLinkageError` in an app.

Changes to Markdown files and `docs/` start no run. The release publishes only a commit on which
`main`'s full run passed, both jobs included; it does not run the checks again
(`.github/RELEASING.md`, `.github/RUNNERS.md`).

Run those locally before you push and CI will rarely surprise you. Note that CI
cannot exercise a real camera or run instrumented tests — the burden of verifying
real camera behaviour is on you and the reviewer.

### Running the Vision oracle locally

The generator's iOS tests decode every symbol with Apple Vision. **Vision returns no
results in KGP's default simulator mode** (`simctl spawn --standalone`), so without
extra setup those tests only log and pass. The probe test prints:

```
Vision oracle unavailable (standalone simulator); Vision round-trip tests are no-ops
```

To run them for real, boot a simulator and pass it to the build:

```shell
xcrun simctl list devices available                  # pick an iPhone and copy its UDID
xcrun simctl boot <UDID>
xcrun simctl bootstatus <UDID> -b                    # waits until it has finished booting
./gradlew :scanner-generator:iosSimulatorArm64Test -Pscanner.iosSimulator=<UDID>
```

- `-Pscanner.iosSimulator` takes the UDID or the name of a simulator that is
  **already booted**. It runs the tests on that device instead of a standalone
  process and makes the Vision tests mandatory: a symbol Vision cannot decode fails
  the build, as in CI.
- **The test binary is copied to the system temp directory first.** A booted
  simulator starts the test through its own `launchd`, which macOS does not allow to
  read the TCC-protected folders (Desktop, Documents, Downloads). With the checkout
  in one of them, the run would hang forever opening the binary. The task
  `:scanner-generator:stageIosSimulatorArm64TestBinary` therefore copies `test.kexe`, its dSYM
  and the Compose resources to `$TMPDIR/scannerKit-generator-iosSimulatorArm64Test-<hash>`, one
  folder per checkout, and the tests run from there. (The Vision tests are all in
  `scanner-generator`; `scanner`'s own iOS tests need no booted simulator and ignore the property.)
  It holds about 62 MB, is reused on the next run, and can be deleted at any time.
- The oracle uses Vision request revision 2 with the CPU as compute device, the
  only combination that decodes all 13 formats on the simulator (revision 1 has no
  Codabar; revisions 3 and 4 return nothing there).
- Leave the simulator booted between runs; booting takes the longest.

### Running the demo on a physical device

**Android**

1. Enable Developer Options and USB debugging on the phone, and plug it in.
2. `./gradlew :androidApp:installDebug` (or press Run in Android Studio with the
   device selected).
3. Grant the camera permission when prompted. The library requests
   `android.permission.CAMERA` itself on first render.

**iOS**

1. `open iosApp/iosApp.xcodeproj`.
2. Set your signing team. `iosApp/Configuration/Config.xcconfig` has an empty
   `TEAM_ID=`; fill it in **locally** and do not commit your value.
3. Select your connected iPhone as the run destination and run.
4. Accept the camera permission prompt.

Again: the Simulator will build and launch, but it has no usable camera.

---

## Documentation is part of the change

Documentation is not optional in the `scanner` and `scanner-generator` modules. A PR that adds
or changes API without docs will be sent back.

- **Public API (`commonMain`)** — KDoc is **required** on every `public` and
  `internal expect` declaration: classes, data classes, enums (including any enum
  constant whose meaning is not self-evident), companion-object properties, and
  composable functions. Use `@param`, `@property` and `@return` where they apply.
  Add a short usage snippet when the behaviour is non-trivial.
- **Internal/private helpers** — one line of KDoc whenever the name alone does not
  convey the *why*: workarounds, throttling/debounce decisions, coordinate-space
  transforms.
- **Platform implementations (`androidMain`, `iosMain`)** — document any
  platform-specific constraint or quirk a future contributor would otherwise have
  to rediscover. For example: "Codabar is not supported by
  `AVCaptureMetadataOutput` — Vision is used instead."
- **`scanner/README.md`** — the reference for both modules. Update the relevant section in the
  same PR whenever you add a public type, composable, or supported format. Add a new section if the
  feature warrants one.

If you change the supported-format matrix, update the table in both
`README.md` and `scanner/README.md` so they do not drift.

---

## Tests

- Platform-agnostic scanner logic → `scanner/src/commonTest/`; generator logic →
  `scanner-generator/src/commonTest/`.
- Android-specific logic that runs on the JVM → `scanner/src/androidHostTest/`.
- iOS-specific logic (format mapping, UPC-A disambiguation) → `scanner/src/iosTest/`.
- Anything needing a real Android device/camera → `scanner/src/androidDeviceTest/`
  (configured in the build, but no instrumented tests are checked in yet).
- The barcode generator: see [its test layers](#working-on-the-barcode-generator).

Bug fixes should come with a regression test whenever the bug is reachable without
a camera. Much of this library's difficulty lives in geometry and lifecycle code —
coordinate-space conversion, crop handling, unbinding on dispose — and that code
*is* testable without hardware. Please test it.

For camera-dependent behaviour that genuinely cannot be automated, describe your
manual verification in the PR: which device, which OS version, which barcode
formats you scanned.

---

## Working on the barcode generator

The generator lives in `scanner-generator/src/commonMain/kotlin/com/mena97villalobos/scanner/`:
the public API (`BarcodeEncoding.kt`, `BarcodeEncodingError.kt`, `BarcodeMatrix.kt`,
`BarcodeOptions.kt`, `FormatOptions.kt`, `BarcodeStyle.kt`, `BarcodeImage.kt`,
`BarcodeDrawing.kt`, `BarcodeExport.kt`, `BarcodePng.kt`, and `BarcodeFormat.kt`, which the scanner
shares) and the internal package
`encoding/`, with one directory per symbology family (`qrcode/`, `datamatrix/`,
`aztec/`, `pdf417/`, `upcean/`, `linear/`) plus `common/`, `render/`, `raster/` and
`png/`.

**Porting rules.**

- The encoders are ported from ZXing tag `zxing-3.5.4` (commit `f651b0a0`), plus the
  Aztec reference-grid fix from master (`0cf4f20da5`). Port faithfully, so ZXing's
  own tests keep working as known answers. Deviate only on purpose, with a named
  test. All 14 current deviations (Data Matrix 144×144 interleave, Aztec grid, Code 128
  without FNC escapes, 3:1 ratios, opt-in Code 39 Full ASCII, PDF417 limits, ECI
  and others) are listed, with their tests, in the
  [ADR](docs/adr/0001-pure-kotlin-barcode-generation.md#deliberate-deviations-from-zxing).
  A new deviation adds a row there and a test.
- No `java.*`, no platform code, no shared mutable state, and no `!!` on paths that
  depend on the input. Codewords are `IntArray`s.
- No floating point in an encoder except where ZXing's own algorithm needs it: the
  Data Matrix look-ahead keeps ZXing's `Float` character counts, because rounding them
  differently would change the codewords. Never use it to choose a symbol's size or
  shape; PDF417's aspect-ratio choice, for example, is exact integer arithmetic.
- Every encoder reports bad input by throwing the internal `EncodeFailure` with a
  typed `BarcodeEncodingError` carrying its own format; `encodeBarcode` turns any
  other exception into `Unexpected`. Error messages must never contain the payload.
- **File headers.** A file ported from ZXing keeps the upstream copyright and Apache
  header verbatim and adds a line of the form
  `Modifications Copyright 2026 Bryan Mena: ported to Kotlin Multiplatform from zxing/zxing core/src/main/java/com/google/zxing/<path> at tag zxing-3.5.4 (f651b0a0). Changes: <one line>.`
  Every other file under `encoding/` starts with
  `// Original code: not derived from ZXing.` A test checks this, and `NOTICE`
  section 4 depends on it.
- Document derivations, packed tables and deviations with a one-line KDoc, as the
  rest of the module does.

**Test layers.** A change to an encoder should be covered on all four (`…` stands
for `kotlin/com/mena97villalobos/scanner`, under `scanner-generator/src/`):

1. **Unit vectors and ported ZXing test cases** in `commonTest/…/encoding/<format>/`.
2. **Golden matrices** in `commonTest/…/encoding/<format>/<Format>Goldens.kt`. Like
   everything in `commonTest`, they run on the Android host, the desktop JVM **and** the iOS
   simulator, which is how the platforms are kept identical (wasm compiles them; see *What CI runs*). Generate them on the JVM
   (the `<Format>GoldenDump` host test writes `build/goldens/<Format>Goldens.kt`),
   and only after the encoder matches ZXing bit for bit.
3. **ZXing parity and decoding** in `androidHostTest/…/encoding/<format>/`: bit-exact
   comparison with ZXing's writers, and decoding with ZXing's readers, on seeded
   random inputs. The helpers are in `androidHostTest/…/testing/ZxingOracle.kt`;
   `com.google.zxing:core` is a dependency of this source set only.
4. **Apple Vision decoding** in `iosTest/…/encoding/<format>/`, through
   `iosTest/…/testing/VisionOracle.kt`. Start each test with
   `if (!VisionOracle.availableOrSkip()) return`, and run them on a booted simulator
   (see [Running the Vision oracle locally](#running-the-vision-oracle-locally)).

Random inputs go through `withSeed(seed) { … }` in `commonTest/…/testing/`, which puts
the seed in every failure message so a failure can be reproduced.

## Code style

- `kotlin.code.style=official` is set in `gradle.properties`; Android Studio and
  IntelliJ pick this up automatically.
- `.editorconfig` in the repo root is the source of truth for indentation, line
  endings and line length. Most editors honour it with no configuration.
- 4-space indent for Kotlin, Gradle and XML; 2-space for YAML, JSON and Markdown.
  LF line endings, UTF-8, final newline.
- Target 120 columns for Kotlin.
- Match the surrounding code. Do not reformat files you are not otherwise
  changing — unrelated reformatting makes a diff unreviewable and will be asked
  for removal.

---

## Commits and pull requests

**Commits**

- Write imperative, present-tense subjects: `Unbind camera use cases on dispose`,
  not `Unbound...` or `fixes stuff`.
- Keep the subject under ~72 characters. Use the body to explain *why*, not *what*
  — the diff already says what.
- Keep commits focused. A refactor and a bug fix belong in separate commits.

**Pull requests**

- Branch off `main` and open the PR against `main`.
- One logical change per PR.
- The PR description should state: what problem it solves, how you verified it
  (including device and OS version for camera changes), and any public API change.
- Call out breaking API changes explicitly — this library is consumed via
  GitHub Packages and versioned with semver, so breaking changes need a major
  bump and a `CHANGELOG.md` entry.
- Add a `CHANGELOG.md` entry under an `Unreleased` heading for anything a consumer
  would notice. Purely internal refactors do not need one.
- CI must be green: the Linux `check` job, and the macOS `ios` job when it runs. Run
  `scripts/check.sh full` (and `scripts/check.sh ios` on a Mac) before the PR leaves draft.

**Reporting bugs**

Open an issue with: the library version, platform (Android/iOS) and OS version,
the device model, the barcode format involved, and a minimal reproduction. For
camera bugs, state whether you reproduced on a physical device — reports from the
emulator or Simulator cannot be acted on.

**Security issues do not go in the issue tracker.** See [SECURITY.md](SECURITY.md).

---

## A note on the AI-agent files

The repository contains instruction files for various AI coding assistants:
`CLAUDE.md`, `AGENTS.md`, `GEMINI.md`, `.cursorrules`, `.windsurfrules`, and the
`.claude/`, `.cursor/` and `docs/agents/` directories.

**These are optional tooling. You do not need them, or any AI assistant, to
contribute.** They exist so that contributors who do use such tools get the same
project conventions this document describes. Ignore them entirely if you prefer.

If you change a project convention, please keep these files roughly in sync so the
two sources of truth do not contradict each other — but a PR is never rejected for
leaving them alone.

Your own local agent configuration (`.claude/settings.local.json`) is git-ignored;
please keep it out of your PRs.
