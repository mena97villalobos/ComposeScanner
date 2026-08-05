# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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

[2.0.0]: https://github.com/mena97villalobos/ComposeScanner/compare/v1.1.0...v2.0.0
[1.1.0]: https://github.com/mena97villalobos/ComposeScanner/compare/v1.0.1...v1.1.0
[1.0.1]: https://github.com/mena97villalobos/ComposeScanner/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/mena97villalobos/ComposeScanner/releases/tag/v1.0.0
