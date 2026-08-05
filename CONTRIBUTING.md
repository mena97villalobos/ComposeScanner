# Contributing to ComposeScanner

Thanks for taking the time to contribute. ComposeScanner is a Kotlin Multiplatform
barcode/QR scanning library for Android and iOS, published as `scannerKit`.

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

Related: iOS builds run only on macOS with Xcode. Android builds run anywhere.

---

## Prerequisites

| Tool | Version | Needed for |
|------|---------|------------|
| JDK | **17** (Temurin recommended) | everything |
| Android SDK | **compileSdk 36**, minSdk 24 | Android + library builds |
| Gradle | **8.14.3** — use the bundled `./gradlew` wrapper, do not install Gradle | everything |
| Xcode | recent stable, with an iOS SDK and Simulator runtime installed | iOS work only |

Kotlin 2.3.20 and AGP 8.11.2 are resolved by the build; you do not install them.

Point `JAVA_HOME` at a JDK 17 installation. Newer JDKs are not supported by this
build and will fail in ways that look unrelated.

The Android SDK location is picked up from `local.properties` (git-ignored) or the
`ANDROID_HOME` environment variable. `local.properties` is generated for you when
you open the project in Android Studio.

---

## Module map

```
ComposeScanner/
├── scanner/      ← THE LIBRARY. This is the deliverable.
├── composeApp/   ← Demo app (Android + iOS). Exercises the library; not shipped.
└── iosApp/       ← Xcode wrapper project for the iOS demo app.
```

- **`scanner/`** — all scanner logic lives here. Public API changes happen here and
  nowhere else. This module is what gets published.
- **`composeApp/`** — the demo. It shows how a consumer uses the library. It must
  always build and run after a library change; if your change breaks the demo, the
  change is not finished.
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

All public scanner types and functions live in package
`com.mena97villalobos.scanner`.

Android `minSdk` is **24** — do not use APIs above that level in `androidMain`
without an explicit version guard.

---

## Building and testing

Run these from the repository root.

```shell
./gradlew :scanner:build              # build + test the library
./gradlew :composeApp:assembleDebug   # build the demo app (Android)
./gradlew :scanner:iosSimulatorArm64Test   # run iOS unit tests (macOS + Apple silicon)
```

More targeted tasks:

```shell
./gradlew :scanner:lint                 # Android Lint on the library
./gradlew :scanner:testAndroidHostTest  # JVM-hosted Android unit tests
./gradlew :scanner:iosSimulatorArm64Test  # iOS unit tests (requires macOS)
# Dokka 1.9.x is not configuration-cache compatible, hence the flag:
./gradlew :scanner:dokkaHtml --no-configuration-cache   # generate the API reference
```

To compile the iOS Kotlin sources without a Mac — useful for catching type errors
in `commonMain`/`iosMain` on any machine:

```shell
./gradlew :scanner:compileKotlinIosArm64 \
          :scanner:compileKotlinIosSimulatorArm64 \
          :scanner:compileKotlinIosX64
```

### What CI runs on your PR

`.github/workflows/pr.yml` has two jobs. A Linux `check` job:

1. `./gradlew :scanner:lint`
2. `./gradlew :scanner:testAndroidHostTest` (this is where the shared `commonTest`
   suite actually executes)
3. `./gradlew :scanner:compileKotlinIosArm64 :scanner:compileKotlinIosSimulatorArm64 :scanner:compileKotlinIosX64 :scanner:compileTestKotlinIosSimulatorArm64`
4. `./gradlew :composeApp:assembleDebug`

…and a macOS `test-ios` job that runs `./gradlew :scanner:iosSimulatorArm64Test`,
because linking and running the iOS tests needs an Apple toolchain.

Run those locally before you push and CI will rarely surprise you. Note that CI
cannot exercise a real camera or run instrumented tests — the burden of verifying
real camera behaviour is on you and the reviewer.

### Running the demo on a physical device

**Android**

1. Enable Developer Options and USB debugging on the phone, and plug it in.
2. `./gradlew :composeApp:installDebug` (or press Run in Android Studio with the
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

Documentation is not optional in the `scanner` module. A PR that adds or changes
API without docs will be sent back.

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
- **`scanner/README.md`** — update the relevant section in the same PR whenever you
  add a public type, composable, or supported format. Add a new section if the
  feature warrants one.

If you change the supported-format matrix, update the table in both
`README.md` and `scanner/README.md` so they do not drift.

---

## Tests

- Platform-agnostic logic → `scanner/src/commonTest/`.
- Android-specific logic that runs on the JVM → `scanner/src/androidHostTest/`.
- iOS-specific logic (format mapping, UPC-A disambiguation) → `scanner/src/iosTest/`.
- Anything needing a real Android device/camera → `scanner/src/androidDeviceTest/`
  (configured in the build, but no instrumented tests are checked in yet).

Bug fixes should come with a regression test whenever the bug is reachable without
a camera. Much of this library's difficulty lives in geometry and lifecycle code —
coordinate-space conversion, crop handling, unbinding on dispose — and that code
*is* testable without hardware. Please test it.

For camera-dependent behaviour that genuinely cannot be automated, describe your
manual verification in the PR: which device, which OS version, which barcode
formats you scanned.

---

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
- Both CI jobs (Linux `check` and macOS `test-ios`) must be green.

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
