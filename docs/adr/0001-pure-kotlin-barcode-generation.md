# 0001. Generate barcodes with a pure-Kotlin port of the ZXing encoders

- **Status:** accepted
- **Date:** 2026-09-23
- **Scope:** `scanner` module, barcode and QR code generation (`encodeBarcode`, `BarcodeMatrix`,
  `BarcodeImage`, `toSvg`, `toPng`)
- **Amended by:** [ADR 0002](0002-the-generator-is-its-own-artifact.md), 2026-09-25. The generator
  now lives in its own module and artifact, `scanner-generator`, so the paths below that start with
  `scanner/src/` now start with `scanner-generator/src/`. Nothing else here changes.

## Context

Until now scannerKit could only read barcodes. Apps asked to show them too: a loyalty card, a
boarding pass, a ticket, a QR link, or a barcode the user just scanned. Generation had to meet
these requirements:

- **Every format the scanner reads**: the 13 concrete `BarcodeFormat` entries (QR, Data Matrix,
  Aztec, PDF417, EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, Code 93, Codabar and ITF), on
  Android and iOS.
- **The same symbol on both platforms.** The same input should give the same modules on Android
  and iOS, so one set of tests and one bug report cover both.
- **Unicode text.** The 2-D formats must carry any text, not just Latin-1, and say how it is encoded
  (ECI), so readers do not guess wrong.
- **No new runtime dependency.** The Android artifact already pulls in ML Kit and CameraX. Adding
  another engine means more for consumers to download, license and audit.
- **Checked against independent decoders**, not only against the encoder's own tests.

The scanner uses `expect`/`actual` for platform differences, because the camera APIs are
platform-specific. Generating a barcode is only computation: text in, a grid of modules out.

We checked several facts before deciding:

1. **ZXing 3.5.4 writes Data Matrix 144×144 symbols that are not conformant.** Its interleave of
   the error-correction codewords is not the one decoders expect. Rotating the EC region by two
   blocks fixes it. With the rotation, 3,116 digits decode in ZXing's own decoder and in Apple
   Vision. Without it, every decoder we tried fails. BWIPP, Zint and Apple already use the rotated
   layout.
2. **ZXing 3.5.4's Aztec encoder leaves out the outermost reference-grid lines** at 12 and 27
   full-range layers. The fix is on ZXing's master branch (commit `0cf4f20da5`, PR #2116) and is
   the only encoder change between the `zxing-3.5.4` tag and master.
3. **Apple Vision decodes in iOS simulator tests only on a booted simulator.** Under KGP's default
   `simctl spawn --standalone` run, every Vision request returns an empty result with no error. On
   a booted simulator, revision 2 with the compute device forced to the CPU decodes all 13
   symbologies.
4. **ECI 26 (UTF-8) decodes correctly** in QR, Aztec, Data Matrix and PDF417, both with ZXing and
   with Vision.

## Decision

**Port the ZXing encoders to Kotlin, into `scanner/src/commonMain`.** The port lives in the
internal package `com.mena97villalobos.scanner.encoding`, and the public API is a thin layer over
it in `com.mena97villalobos.scanner`.

- **Source.** The port starts from tag `zxing-3.5.4` (commit `f651b0a0`), plus the one-line Aztec
  reference-grid fix from master. It follows ZXing faithfully, so ZXing's own tests can be ported
  and used as known answers. It departs from ZXing only in the 14 deliberate, tested ways listed
  under [Deliberate deviations from ZXing](#deliberate-deviations-from-zxing). The ones consumers
  notice are:
  - Data Matrix 144×144 uses the rotated EC interleave.
  - ECI (UTF-8 by default) is written only when the bytes contain a value above 0x7F.
  - Code 128 rejects characters above 127 instead of turning `ñ` into FNC1.
  - Code 39 and Codabar use a 3:1 wide-to-narrow ratio.
  - Code 39 Full ASCII is opt-in.
  - PDF417 uses ISO's row and column limits, an automatic error-correction level, and integer
    arithmetic when it chooses the aspect ratio.
- **No platform code.** There is no `expect`/`actual`, no `androidMain` or `iosMain` file, and no
  platform dependency. Floating point is kept only where ZXing's own algorithm needs it: the
  Data Matrix look-ahead keeps ZXing's single-precision `Float` character counts (thirds and
  quarters of a codeword), because rounding them any other way would move ties and change the
  codewords. IEEE 754 single-precision addition and `ceil` give the same results on Kotlin/JVM
  and Kotlin/Native, so both platforms still produce the same symbol. PDF417's aspect-ratio
  `float` becomes exact integer arithmetic, and no encoder uses floating point to choose a
  symbol's size or shape.
- **Never throw.** `encodeBarcode` returns a sealed `BarcodeEncodingResult` with typed errors.
  `BarcodeImage` shows a caller-supplied slot on failure, as `BarcodeScanner` does for an
  unavailable camera. Error messages never contain the payload.
- **Two independent oracles, both test-only.**
  - `com.google.zxing:core:3.5.4` is a test dependency of `androidHostTest`. There it checks our
    matrices bit for bit against ZXing's writers and decodes them with ZXing's readers. CI fails
    if ZXing appears in the published Android POM or Gradle module metadata.
  - Apple Vision decodes our matrices in `iosTest`, on a booted simulator
    (`-Pscanner.iosSimulator=<UDID>`). CI boots one.
  - Golden matrices in `commonTest` run on the JVM and on the simulator. They prove that both
    platforms give the same output.
- **Attribution.** Every ported file keeps ZXing's copyright header and adds a line saying what
  was changed. Every other file under `encoding/` says it is not derived from ZXing. `NOTICE`
  section 4 lists the ported code and the Barcode4J notice.

## Deliberate deviations from ZXing

These are the only places where the port differs from ZXing 3.5.4 on purpose. Each one has a
named test, and the parity tests against ZXing exempt exactly these cases. A new deviation needs
a row here and a test. Test classes are in `scanner/src/commonTest` unless marked *(host)*, for
`androidHostTest`, or *(iOS)*, for `iosTest`.

| # | Deviation | Reason | Test |
|---|---|---|---|
| 1 | Data Matrix 144×144: EC codeword *i* of block *b* is placed at `D + 10i + (b + 2) mod 10`, the EC region rotated by two blocks. | ZXing's layout is not the one decoders expect; the rotated one is what BWIPP, Zint and Apple write (see fact 1). | `DataMatrix144Test` *(host)*: maximum-capacity symbols decode in ZXing, and a negative control shows the unrotated layout fails ZXing's checksum. `DataMatrixVisionTest` *(iOS)* decodes them in Vision. |
| 2 | Aztec reference grid: loop bound `i < base / 2` (the master fix). | ZXing 3.5.4 leaves out the outermost grid lines at 12 and 27 layers (zxing/zxing#2115). | The ported `testEncodeReferenceGridComplete` in `AztecEncoderTest`, and `AztecReferenceGridTest`, which checks every grid line for all 32 full-range layer counts. |
| 3 | Code 128: no in-band `U+00F1`–`U+00F4` function-code escapes; characters above 127 are rejected. | ZXing silently turned `ñ` into FNC1. | `Code128EncoderTest`: `"España"` gives `InvalidCharacter(index = 4, codePoint = 0xF1)`. |
| 4 | Code 39 Full ASCII is opt-in and, when on, applies to **every** character (`$` → `/D`, `%` → `/E`, `/` → `/O`, `+` → `/K`). | ZXing converts silently, and only when a character outside the base set is present, which makes `A$B` ambiguous. | `Code39EncoderTest`: Full ASCII vectors. |
| 5 | Wide-to-narrow ratio 3:1 for Code 39 and Codabar (ZXing uses 2:1); ITF is unchanged at 3:1. | The Code 39 and ITF standards (ISO/IEC 16388 and 16390) require at least 2.2:1 when the narrow bar is under 0.5 mm, which is always true on a screen. | `Code39EncoderTest` and `CodabarEncoderTest` check the 3:1 widths; the oracles decode at 3:1. `LinearZxingParityTest` *(host)* compares bit for bit at ZXing's 2:1 through an internal parameter. |
| 6 | An ECI designator is written only when the encoded bytes contain a value above 0x7F. The default is UTF-8 (ECI 26); ISO-8859-1 uses ECI 3. | ZXing's default silently turns text outside Latin-1 into `?`. | `TextBytesTest`, and the per-format ECI tests (for example `AztecEciTest` and `DataMatrixEncoderTest`). |
| 7 | Data Matrix ECI: codeword 241 followed by the ECI number + 1. | ZXing's default (non-minimal) Data Matrix encoder cannot write an ECI. | `DataMatrixEncoderTest`: the `[241, 27, …]` vector; ZXing *(host)* and Vision *(iOS)* decode it. |
| 8 | PDF417: 3–90 rows and 1–30 data columns (ZXing: 2–30 and 2–30); an automatic error-correction level from the ISO table (ZXing: fixed level 2); the aspect ratio compared in integer arithmetic; the row height built into the matrix (default 3, ZXing 4). | The ISO limits and recommendation, and results that cannot depend on platform floating point. | `Pdf417DimensionsTest`, and `Pdf417ZxingParityTest` *(host)*, which checks every dimension choice against ZXing configured to the same limits. |
| 9 | QR Code searches `minVersion..maxVersion` for the smallest version that fits (ZXing takes one fixed version or the smallest overall). | The public API. | `QrCodeEncoderTest`: version-bound tests. |
| 10 | Aztec forms `COMPACT` and `FULL_RANGE`, with an automatic layer count within the chosen form. | The public API. | `AztecFormTest`. |
| 11 | Codabar start/stop aliases `T N * E` (any case) become `A B C D`, and any start/stop pair is allowed after that. | Simpler, and lossless for readers. | `CodabarEncoderTest`: alias vectors. |
| 12 | Code 39 mod-43 check character option. | ZXing's writer has none. | `Code39EncoderTest`: `"CODE39"` gives `CODE39W`. |
| 13 | Data Matrix Macro 05/06 header compression is turned off when an ECI is written. | The macro codeword must be the first codeword, and so must the ECI. | `DataMatrixEncoderTest`: a macro message with an ECI is not compressed. |
| 14 | Text with an unpaired UTF-16 surrogate is rejected before it is turned into bytes. | `encodeToByteArray` gives `?` on the JVM and U+FFFD on Kotlin/Native, so the two platforms would differ. | `TextBytesTest`, and `BarcodeEncodingContractTest` for every format. |
| 15 | Data Matrix look-ahead: a latch into X12 or EDIFACT is refused when the next 3 or 4 characters are not all encodable in that mode. | ZXing 3.5.4 latches anyway and then throws "Illegal character" on valid input. Every other look-ahead decision (including its single-precision `Float` arithmetic) is kept for bit parity. | `DataMatrixEncoderTest`: `lookAheadNeverLatchesIntoX12OrEdifactBeforeAForeignChar`, `lookAheadVetoKeepsEveryOtherDecision`; `DataMatrixZxingOracleTest.lookAheadVetoInputsDecode` *(host)*. |
| 16 | Data Matrix: a Base 256 run too long for its length field gives `ContentTooLong`. | ZXing throws `IllegalStateException`, which would surface as `Unexpected`. Only inputs ZXing cannot encode are affected. | `DataMatrixEncoderTest.base256RunTooLongForItsLengthFieldIsContentTooLong`; `DataMatrixZxingParityTest.base256LengthFieldOverflowIsTooLongWhereZxingThrows` *(host)*. |
| 17 | PDF417 symbols hold at most 928 codewords in total. | ISO/IEC 15438. ZXing allows 929 and, with fixed columns, picks sizes such as 30 × 31 = 930. | `Pdf417ZxingParityTest` *(host)*: `fixedColumnsNeverExceed928Codewords`, `dimensionChoiceEqualsZxingExhaustively`. |
| 18 | Compact PDF417 rows are 17c + 35 modules wide and end in the one-module stop bar. | ISO/IEC 15438 compact form. ZXing's compact rows are 17c + 69 wide, padded with 34 light modules. | `Pdf417EncoderTest.compactSymbolsAreNarrowerAndEndWithOneBar`. |
| 19 | PDF417: when no row count in 3..90 fits the requested columns, the fallback is the narrowest column count that holds the data. | ZXing returns min columns × min rows even when that is too small for the data. | `Pdf417DimensionsTest.tooFewRowsFallbackHoldsTheData`. |
| 20 | PDF417 general-purpose ECI (codeword 925) is written as `eci − 810900`. | The ISO form; ZXing writes `810900 − eci`. Not reachable through the public API, which only emits ECI 3 and 26 (codeword 927). | `Pdf417HighLevelEncoderTest.eciDesignatorsUseTheirIsoForms`. |
| 21 | PDF417 text-compaction look-ahead over UTF-8 input counts positions in bytes. | The encoder works on bytes; ZXing counts UTF-16 units, so after a multi-byte character the compaction choice can differ. Both symbols decode to the same text. ISO-8859-1 output is identical to ZXing. | `Pdf417ZxingParityTest` *(host)*: `utf8LookAheadPositionIsCountedInBytes`, `utf8RunsEqualZxingOrDifferOnlyByTheLookAheadUnit`. |
| 22 | Code 128 and Codabar accept at most 80 input characters, like Code 39, Code 93 and ITF. Codabar start/stop characters count only when the input contains them. | One uniform cap for the variable-length linear formats; ZXing caps only Code 39, Code 93 and ITF. | `Code128EncoderTest.eightyCharactersIsTheCap`, `CodabarEncoderTest.capCountsTheInputWithItsGuards`. |

## Alternatives rejected

| Alternative | Why it was rejected |
|---|---|
| **Platform-native**: the ZXing jar on Android, Core Image on iOS, and ports for whatever Core Image lacks | Three engines, and output that differs by platform (QR masks, PDF417 row counts). Core Image cannot write ECI, which would limit Aztec, PDF417 and Data Matrix to Latin-1. Android would ship ZXing's broken 144×144 Data Matrix writer. It also adds about 132 KB of runtime dependency. |
| **qrose 1.3.0**, as a dependency or vendored | Two reviewers independently reproduced nine defects: Code 93 emits Code 39, UPC-E is broken for digits 0–3, full-range Aztec is unreadable, Data Matrix corrupts text above U+00FF, QR is transposed with a fixed mask and jumps to version 40, and `ñ` becomes FNC1. Its licence history mixes MIT and Apache, and its API was a week old. Not even a fallback. |
| **zxing-cpp** through cinterop or JNI | A native toolchain for every ABI. It would break the Linux CI job that compiles the iOS sources, and it still means two engines. |
| **Clean-room implementation** from the ISO specifications | Weeks of work on Data Matrix, Aztec and PDF417, with no upstream to compare against. |

## Consequences

**Good:**

- The same input gives the same symbol, module for module, on Android and iOS. One golden suite
  proves it on the JVM and on the simulator.
- No new runtime dependency. `NOTICE` gains a source-code section but no new dependency.
- Generation needs no camera, so it works on the Android emulator and the iOS Simulator, and it can
  be tested in CI.
- Swift can call the generation API (`encodeBarcode`, `BarcodeMatrix`, `toSvg`, `toPng`). Until
  now the whole public API was `@Composable` functions, which Swift cannot call.
- The 2-D formats carry any Unicode text, announced with an ECI designator, and a `ByteArray`
  overload covers binary payloads.

**Costs and risks:**

- **We maintain the ported code.** ZXing fixes do not arrive by themselves. A later ZXing encoder
  fix has to be ported by hand, with its test, as was done for the Aztec grid fix.
- **The deviations break bit-parity with ZXing on purpose.** Each one has a named test, and the
  Data Matrix and Aztec ones also have a negative or diff control. The parity tests exempt exactly
  those cases.
- **Attribution has to stay correct.** `NOTICE` section 4 and the per-file headers have to stay
  accurate. A test (`AttributionHeaderTest`) checks the headers mechanically.
- **Binary size grows** by an estimated few hundred KB of classes. The PDF417 codeword table and
  the high-level encoders are most of it.
- **Generation-only apps inherit the scanner's footprint:** ML Kit's terms, CameraX, and the merged
  `CAMERA` permission. The `encoding/` package does not reference camera code, so moving it into a
  separate `scanner-generator` artifact later only means moving files. Decide that before the next
  major release. *Decided in [ADR 0002](0002-the-generator-is-its-own-artifact.md): the
  generator is the `scanner-generator` artifact, and `scanner` depends on it.*
- **The Vision oracle depends on legacy Vision revisions** (1 and 2, on the CPU) and on a booted
  simulator. If Apple removes revision 2, CI fails, which is intended, and the maintainer decides
  whether to fall back to revision 1, which has no Codabar. Without `-Pscanner.iosSimulator`, the
  Vision tests do nothing. ZXing and the cross-platform goldens stay the main gate.
- **ECI support in AVFoundation and ML Kit has not been verified**, only in ZXing and Vision.
  `BarcodeOptions.emitEci = false` is the way out for readers that reject ECI.
- **Deferred:** QR Kanji mode, the mixed-segment optimisers (`MinimalEncoder`), GS1/FNC1, Structured
  Append, EAN/UPC add-ons, human-readable text, bearer bars, DMRE and MicroPDF417.

## References

- [`NOTICE`](../../NOTICE), section 4: the ported code and its licences.
- [`CONTRIBUTING.md`](../../CONTRIBUTING.md#working-on-the-barcode-generator): the porting rules,
  file headers and test layers.
- ZXing: <https://github.com/zxing/zxing>, tag `zxing-3.5.4`; Aztec fix `0cf4f20da5` (zxing/zxing#2115,
  #2116).
- zxing-cpp issue #259: it retries 144×144 Data Matrix with the rotated interleave.
