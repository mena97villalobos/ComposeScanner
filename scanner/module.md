# Module scannerKit

A **Kotlin Multiplatform** barcode and QR-code scanning library for Android and iOS,
built on Compose Multiplatform.

Supported platforms: Android (CameraX + ML Kit) and iOS (AVFoundation + Vision).

For the full getting-started guide, installation instructions, and usage examples,
see the [README](https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/README.md).

# Package com.mena97villalobos.scanner

Public API for the scannerKit library. All composables, data types, and enums live here.

Key entry points:
- [BarcodeScanner] — live camera viewfinder with barcode detection overlay
- [CameraPreview] — plain camera viewfinder with no scanning logic
- [BarcodeResult] — decoded barcode payload returned on selection
- [BarcodeFormat] — enum of all supported barcode symbologies
- [BarcodeRect] — normalized barcode position within the camera preview
