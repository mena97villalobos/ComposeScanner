# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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

[1.1.0]: https://github.com/mena97villalobos/ComposeScanner/compare/v1.0.1...v1.1.0
[1.0.1]: https://github.com/mena97villalobos/ComposeScanner/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/mena97villalobos/ComposeScanner/releases/tag/v1.0.0
