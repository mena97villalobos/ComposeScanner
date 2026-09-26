# Module scanner-generator

The barcode and QR code **generator** of scannerKit, as its own artifact: pure Kotlin on Compose
Multiplatform, for Android, iOS, desktop (JVM) and the web (wasmJs). It has no camera dependency and
no Android manifest, so an app that only draws barcodes does not inherit the scanner's `CAMERA`
permission, ML Kit or CameraX.

| Target | Barcode generation |
|---|---|
| Android (minSdk 24) | shared Kotlin code |
| iOS (`iosArm64`, `iosSimulatorArm64`) | shared Kotlin code |
| Desktop (`jvm`) | shared Kotlin code |
| Web (`wasmJs`) | shared Kotlin code |

The encoders are a Kotlin port of ZXing 3.5.4, so every target produces the same symbol, module for
module, and generation adds no runtime dependency beyond Compose. Nothing throws: input that cannot
be encoded comes back as a typed `BarcodeEncodingError`, and `BarcodeImage` draws your
`encodingFailedContent` in its place.

```kotlin
BarcodeImage(
    "https://github.com/mena97villalobos/ComposeScanner",
    BarcodeFormat.QR_CODE,
    contentDescription = "QR code linking to the repository",
    modifier = Modifier.size(240.dp),
)

val matrix = encodeBarcode(
    ticketBytes,
    BarcodeFormat.PDF_417,
    BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 5, dataColumns = 6)),
).getOrNull()
val png: ByteArray? = matrix?.toPng(moduleSizePx = 4)
```

## Getting the artifact

```kotlin
implementation("com.mena97villalobos:scanner-generator:<version>")   // draw only
implementation("com.mena97villalobos:scanner:<version>")             // scan and draw
```

`com.mena97villalobos:scanner` depends on this artifact with `api`, so a scanner consumer already has
the whole generator. Depend on `scanner-generator` alone when you only draw barcodes. Both are
published to **GitHub Packages** (`https://maven.pkg.github.com/mena97villalobos/ComposeScanner`),
which requires a personal access token with the `read:packages` scope even though the repository is
public. The declarations are in the package `com.mena97villalobos.scanner` in both artifacts, so
moving between them changes no import.

Its consumer floor is lower than the scanner's: Compose Multiplatform 1.11.1 or newer and, on
Android, `minSdk` 24 and `compileSdk` 35 or newer. Kotlin 2.4.20 or newer reads its iOS and wasm
klibs, and Kotlin Gradle plugin 2.3.0 or newer its Android and desktop classes. The full table is
under [Requirements](https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/README.md#requirements-of-scanner-generator-alone).
If a graph holds both artifacts, Gradle keeps them at one version.

Swift reaches the generator through the `scannerKit` XCFramework, which exports this module. A KMP
app whose own framework exports `scanner` must export this module too, or Swift sees `BarcodeFormat`
under a module-prefixed name. The per-format input rules, character sets and ECI, scan-reliability
guidance and the Swift names are in the
[library README](https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/README.md#generating-barcodes).

## Further reading

- [Design decision: a Kotlin port of ZXing](https://github.com/mena97villalobos/ComposeScanner/blob/main/docs/adr/0001-pure-kotlin-barcode-generation.md)
- [Design decision: the generator is its own artifact](https://github.com/mena97villalobos/ComposeScanner/blob/main/docs/adr/0002-the-generator-is-its-own-artifact.md)
- [Third-party licensing](https://github.com/mena97villalobos/ComposeScanner/blob/main/NOTICE) — the
  generator contains code ported from ZXing (Apache-2.0); the artifacts carry `NOTICE` and `LICENSE`
  under `META-INF/scanner-generator/`. QR Code is a registered trademark of DENSO WAVE INCORPORATED.

# Package com.mena97villalobos.scanner

The generation half of the scannerKit API. The scanner's composables live in the same package, in
the `scanner` module.

- [encodeBarcode] — encodes text or bytes as a [BarcodeMatrix]; returns a [BarcodeEncodingResult]
  and never throws
- [BarcodeEncodingError] — why a value could not be encoded, one subtype per reason; its `message`
  never contains the payload
- [BarcodeFormat] — the supported symbologies, shared with the scanner
- [BarcodeMatrix] and [QuietZone] — the immutable grid of modules and its recommended margin
- [BarcodeOptions] — character set, ECI and the per-format options: [QrCodeOptions],
  [DataMatrixOptions], [AztecOptions], [Pdf417Options], [Code128Options] and [Code39Options]
- [BarcodeImage] — encodes and draws a barcode, or draws an already-encoded [BarcodeMatrix]
- [BarcodeStyle] — colours, quiet zone and [BarcodeScaling] for every renderer
- [rememberBarcodePainter] and [drawBarcode] — a `Painter` and the `DrawScope` primitive
- [toSvg], [toPng] and [toImageBitmap] — export a [BarcodeMatrix] without composition

Notes that apply across the API:

- [BarcodeFormat.allFormats] is exactly the set of formats [encodeBarcode] can generate;
  [BarcodeFormat.UNKNOWN] gives [BarcodeEncodingError.UnsupportedFormat].
- Every generation option class is immutable, compares by value, has a `copy(...)` and a `Default`,
  and never throws from its constructor: an out-of-range option is reported by [encodeBarcode] as
  [BarcodeEncodingError.InvalidOption], and only when the requested format reads it.
