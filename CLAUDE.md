# ComposeScanner — Claude Agent Instructions

## Project Goal

Build a **Kotlin Multiplatform scanner library** (barcode scanner, QR code scanner, and future scanning capabilities) inside the `scanner` module, targeting Android and iOS, with its barcode **generator** in the `scanner-generator` module so that apps which only draw barcodes do not inherit the camera. The `composeApp` and `androidApp` modules are a demo app that exercises the library.

## Module Map

| Module | Purpose |
|--------|---------|
| `scanner-generator/` | The barcode generator — `encodeBarcode`, `BarcodeMatrix`, `BarcodeFormat`, `BarcodeImage`, `BarcodeStyle`, `toSvg`/`toPng` and the ZXing-derived `encoding/` package. Published as `com.mena97villalobos:scanner-generator`. Pure Kotlin + Compose: no camera dependency, no Android manifest, no permission. Targets Android, iOS, JVM (desktop) and wasmJs. |
| `scanner/` | The scanner — camera, ML Kit, AVFoundation/Vision; published as `com.mena97villalobos:scanner`. Depends on `scanner-generator` with `api()`, and its `scannerKit` XCFramework `export()`s it, so scanner consumers and Swift callers get the generator unchanged. |
| `composeApp/` | Demo app UI shared by Android and iOS (`App()`), a KMP library that also builds the iOS `ComposeApp` framework. Shows library usage; not the library itself. |
| `androidApp/` | Android entry point of the demo (`MainActivity`, manifest, launcher icons). AGP 9 does not allow an Android application and KMP in one module. |
| `generator-consumer/` | CI fixture, never published: an empty Android app that depends on `scanner-generator` alone at the generator's `compileSdk` floor. CI reads its AAR metadata check, runtime classpath and merged manifest. |
| `iosApp/` | Xcode wrapper for the iOS demo app. |

### Source Set Layout (scanner module)

```
scanner/src/
  commonMain/   — public API, expect declarations, platform-agnostic logic
  androidMain/  — Android actual implementations (CameraX, ML Kit, etc.)
  iosMain/      — iOS actual implementations (AVFoundation, Vision framework)
  commonTest/   — shared unit tests
  androidHostTest/   — JVM-hosted Android unit tests
  iosTest/           — iOS unit tests, run on the simulator
  androidDeviceTest/ — on-device instrumented tests (declared; no sources yet)
```

### Source Set Layout (scanner-generator module)

```
scanner-generator/src/
  commonMain/        — the generator: public API + internal encoding/ (no expect/actual)
  commonTest/        — unit vectors, ported ZXing cases, goldens (run on Android host, JVM, iOS)
  androidHostTest/   — ZXing parity and decoding oracle (com.google.zxing:core, test-only)
  iosTest/           — Apple Vision decoding oracle and BarcodeImage UI tests, run on the simulator
```

## How to Modify Code

### Adding a Scanner Feature

1. Declare the API in `scanner/src/commonMain/` using `expect` or a common interface.
2. Implement for Android in `scanner/src/androidMain/` with platform-specific camera/decoding libraries.
3. Implement for iOS in `scanner/src/iosMain/` using AVFoundation + Vision.
4. Expose it in the demo app (`composeApp/src/commonMain/kotlin/.../App.kt`).
5. Cover it with tests. Put platform-agnostic logic in `commonTest/`; put platform mapping
   logic in `androidHostTest/` or `iosTest/`. Make helpers `internal`, never `private`, when they
   need to be reachable from a test source set.

Barcode **generation** is the exception to steps 1–3: it lives in the `scanner-generator` module,
pure Kotlin in `scanner-generator/src/commonMain` (`encodeBarcode`, `BarcodeImage` and the
ZXing-derived encoders under `encoding/`), with no `expect`/`actual` and no platform code. ZXing is
a test-only oracle in `androidHostTest`; Apple Vision is the oracle in `iosTest`. See `docs/adr/0001-pure-kotlin-barcode-generation.md` and
`docs/adr/0002-the-generator-is-its-own-artifact.md`.

### Rules

- All public scanner types/functions: package `com.mena97villalobos.scanner`.
- `expect`/`actual` is the canonical pattern for platform differences — keep the common interface minimal.
- Platform-specific dependencies belong **only** in the matching source set (`androidMain`, `iosMain`), never in `commonMain`.
- The demo app must always build and run after any library change.
- Android minSdk is **24**; do not use APIs below that level in `androidMain`.
- The iOS XCFramework is named **`scannerKit`**; do not rename it.
- `scanner-generator` must never gain a camera, ML Kit or permission dependency, or an Android
  manifest: CI fails if `generator-consumer` resolves CameraX, ML Kit or Play Services or merges a
  camera permission or feature, or if the generator's AAR declares a permission. Keep `scanner`'s
  dependency on it `api()` and scannerKit's `export()` of it (ADR 0002).
- `scanner-generator` keeps its own, lower consumer floor: its Compose dependencies use the
  `generator-*` catalog entries (Compose Multiplatform 1.11.1, `minCompileSdk` 35), never the
  scanner's. The catalog comment on `generator-composeMultiplatform` says when that floor may move.

### Documentation Requirements (scanner and scanner-generator modules)

Every addition or change to the `scanner` or `scanner-generator` module **must** include documentation:

- **Public API** (`commonMain`) — KDoc is required on every `public` or `internal expect` declaration:
  classes, data classes, enums (including each enum constant whose meaning isn't obvious), companion
  object properties, and composable functions. Use `@param`, `@property`, and `@return` tags where
  applicable. Include a short usage snippet in KDoc when the behaviour is non-trivial.
- **Internal/private helpers** — a single-line KDoc comment is enough when the name alone does not
  convey the *why* (e.g. workarounds, non-obvious throttling decisions, coordinate-space
  transformations).
- **Platform implementations** (`androidMain`, `iosMain`) — document any platform-specific
  constraint, limitation, or quirk that a future contributor would need to know (e.g. "Codabar is
  not supported by AVCaptureMetadataOutput — Vision is used instead").
- **`scanner/README.md`** (it documents both modules) — update the relevant section whenever a new
  public type, composable, or supported format is added. Add a new section if the feature is significant enough to warrant one.

### Running the Build

```shell
./gradlew :scanner-generator:build        # build + lint + test the generator (all targets)
./gradlew :scanner:build                  # build + lint + test the scanner (all targets)
./gradlew :scanner-generator:testAndroidHostTest :scanner-generator:jvmTest  # generator unit tests + ZXing oracle
./gradlew :scanner:testAndroidHostTest    # common + Android host unit tests
./gradlew :scanner-generator:iosSimulatorArm64Test :scanner:iosSimulatorArm64Test  # iOS unit tests (requires macOS)
./gradlew :androidApp:assembleDebug       # build the Android demo app
```

What CI runs is `scripts/check.sh` (`.github/workflows/ci.yml`; tiers in `.github/RUNNERS.md`):
`scripts/check.sh gate` (lint and unit tests) before every push, `scripts/check.sh full` (the gate,
then the wasm compile, the publication guards, the iOS compile and the demo APK) before a pull
request leaves draft, and `scripts/check.sh ios` on macOS for the iOS simulator tests.

The camera does not work in the Android emulator or the iOS Simulator — verifying any scanning
change requires a physical device.

---

<!-- code-review-graph MCP tools -->
## MCP Tools: code-review-graph

**IMPORTANT: This project has a knowledge graph. ALWAYS use the
code-review-graph MCP tools BEFORE using Grep/Glob/Read to explore
the codebase.** The graph is faster, cheaper (fewer tokens), and gives
you structural context (callers, dependents, test coverage) that file
scanning cannot.

### When to use graph tools FIRST

- **Exploring code**: `semantic_search_nodes` or `query_graph` instead of Grep
- **Understanding impact**: `get_impact_radius` instead of manually tracing imports
- **Code review**: `detect_changes` + `get_review_context` instead of reading entire files
- **Finding relationships**: `query_graph` with callers_of/callees_of/imports_of/tests_for
- **Architecture questions**: `get_architecture_overview` + `list_communities`

Fall back to Grep/Glob/Read **only** when the graph doesn't cover what you need.

### Key Tools

| Tool | Use when |
|------|----------|
| `detect_changes` | Reviewing code changes — gives risk-scored analysis |
| `get_review_context` | Need source snippets for review — token-efficient |
| `get_impact_radius` | Understanding blast radius of a change |
| `get_affected_flows` | Finding which execution paths are impacted |
| `query_graph` | Tracing callers, callees, imports, tests, dependencies |
| `semantic_search_nodes` | Finding functions/classes by name or keyword |
| `get_architecture_overview` | Understanding high-level codebase structure |
| `refactor_tool` | Planning renames, finding dead code |

### Workflow

1. The graph auto-updates on file changes (via hooks).
2. Use `detect_changes` for code review.
3. Use `get_affected_flows` to understand impact.
4. Use `query_graph` pattern="tests_for" to check coverage.

---

## Agent skills

### Issue tracker

Issues live as GitHub issues in `mena97villalobos/ComposeScanner`, managed with the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

The five canonical triage roles, used verbatim as label strings. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context — one `CONTEXT.md` plus `docs/adr/` at the repo root. See `docs/agents/domain.md`.