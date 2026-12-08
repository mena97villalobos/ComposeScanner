#!/bin/bash
# The one command that checks this repository, locally and in CI (.github/workflows/ci.yml):
#   scripts/check.sh gate   Android lint and the unit tests. Run before every push. CI runs it on every pull request.
#   scripts/check.sh rest   everything the gate leaves out that Linux can do: the generator's wasm compile, its tests
#                           on the scanner's Compose, the publication guards, the iOS compile and the demo APK.
#                           CI runs it after the gate on main, on a manual run and on a pull request that changes the
#                           build or .github/.
#   scripts/check.sh full   gate, then rest. Run before a pull request leaves draft and before a tag.
#   scripts/check.sh ios    macOS only: boots an iOS simulator and runs the iOS tests on it, then links scannerKit.
#                           CI runs it in its own macOS job when the plan says ios=true.
set -euo pipefail
cd "$(dirname "$0")/.."

# CI runs on GitHub-hosted runners (16 GiB, .github/RUNNERS.md), so gradle.properties decides the heap there too.
gradle() {
  if [ "${CI:-}" = true ]; then
    ./gradlew --console=plain "$@"
  else
    ./gradlew "$@"
  fi
}

gate() {
  gradle :scanner-generator:lint :scanner:lint
  # commonTest compiles into the Android host test compilation, so this is where the shared tests run on Linux. The
  # generator's commonTest also runs on the desktop JVM, which checks the goldens on one more platform.
  gradle :scanner-generator:testAndroidHostTest :scanner:testAndroidHostTest :scanner-generator:jvmTest
}

# The guards on what gets published. The release publishes only a commit on which these passed (release.yml).
guards() {
  # The barcode generator is a Kotlin port of ZXing; com.google.zxing:core is only the tests' decoding oracle
  # (androidHostTest). Fail if it ever reaches either module's published Android POM or Gradle module metadata, which
  # is what consumers resolve.
  gradle \
    :scanner-generator:generatePomFileForAndroidPublication :scanner-generator:generateMetadataFileForAndroidPublication \
    :scanner:generatePomFileForAndroidPublication :scanner:generateMetadataFileForAndroidPublication
  local module pom meta
  for module in scanner-generator scanner; do
    pom="$module/build/publications/android/pom-default.xml"
    meta="$module/build/publications/android/module.json"
    test -s "$pom"
    test -s "$meta"
    if grep -q "com.google.zxing" "$pom" "$meta"; then
      echo "::error::com.google.zxing leaked into the published Android POM or module metadata of $module; it must stay test-only."
      exit 1
    fi
  done

  # scanner-generator's consumer floor is lower than the scanner's on purpose: Compose Multiplatform 1.11.1 and
  # compileSdk 35 (see `generator-composeMultiplatform` in the version catalog). :generator-consumer is an app that
  # depends on the generator alone and compiles against the promised 35, a literal in its build script rather than the
  # catalog key it guards. AGP fails its AAR metadata check if the generator, or anything the generator pulls in, asks
  # for a higher compileSdk: a Compose bump, a new dependency, or the AAR's own minCompileSdk.
  gradle :generator-consumer:checkDebugAarMetadata

  # The reason scanner-generator exists: an app that only draws barcodes must not inherit the scanner's camera stack
  # or its CAMERA permission. :generator-consumer is such an app. Fail if its resolved runtime classpath, transitives
  # included, holds CameraX, ML Kit or Play Services; if its merged manifest gains the camera permission or a camera
  # feature; or if the generator's own AAR manifest declares any permission or feature. (Compose's own dependencies
  # add an app-scoped DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION and a DUMP-guarded receiver to the merged manifest, so
  # that one is checked for camera entries only.)
  local deps=build/check/generator-consumer-runtime-classpath.txt
  mkdir -p build/check
  gradle -q :generator-consumer:dependencies --configuration debugRuntimeClasspath > "$deps"
  gradle :generator-consumer:processDebugMainManifest :scanner-generator:bundleAndroidMainAar
  local merged=generator-consumer/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml
  local aar=scanner-generator/build/outputs/aar/scanner-generator.aar
  test -s "$merged"
  test -s "$aar"
  # Guards against grepping an empty or wrong report.
  grep -q "project ':scanner-generator'" "$deps"
  if grep -Eq "androidx\.camera|com\.google\.mlkit|com\.google\.android\.gms" "$deps"; then
    echo "::error::An app depending only on scanner-generator resolves CameraX, ML Kit or Play Services; the generator must stay camera-free."
    grep -E "androidx\.camera|com\.google\.mlkit|com\.google\.android\.gms" "$deps"
    exit 1
  fi
  if grep -Eq "android\.permission\.CAMERA|android\.hardware\.camera" "$merged"; then
    echo "::error::An app depending only on scanner-generator merges the camera permission or a camera feature."
    exit 1
  fi
  local manifest
  manifest="$(unzip -p "$aar" AndroidManifest.xml)"
  test -n "$manifest"
  if printf '%s' "$manifest" | grep -Eq "uses-permission|uses-feature"; then
    echo "::error::scanner-generator's AAR manifest declares a permission or feature, which every consuming app would inherit."
    exit 1
  fi
}

# Each line is its own Gradle run.
rest() {
  # On wasm the generator only compiles: Compose's Skia runtime (skiko.mjs) loads only in a browser, not under Node,
  # and no browser test runner is provisioned, the same choice ComposeDesignSystem made for its wasm target.
  gradle :scanner-generator:compileKotlinWasmJs :scanner-generator:compileTestKotlinWasmJs
  # The generator is compiled against its Compose floor (1.11.1), but every scanner consumer and scannerKit run it on
  # the scanner's Compose (1.12.1). Run its JVM-hosted tests on that too, the combination that ships. The property
  # lifts the test classpaths only; the published dependencies keep the floor.
  gradle :scanner-generator:jvmTest :scanner-generator:testAndroidHostTest -Pscanner.generatorTestsOnScannerCompose
  guards
  # The iOS Kotlin sources, main and test, compile on Linux. Linking and running them needs Xcode: that is `ios`.
  gradle \
    :scanner-generator:compileKotlinIosArm64 :scanner-generator:compileKotlinIosSimulatorArm64 \
    :scanner-generator:compileTestKotlinIosSimulatorArm64 \
    :scanner:compileKotlinIosArm64 :scanner:compileKotlinIosSimulatorArm64 :scanner:compileTestKotlinIosSimulatorArm64
  gradle :androidApp:assembleDebug
}

# Apple Vision, the barcode generator's independent iOS oracle, returns nothing under KGP's default
# `simctl spawn --standalone` run, so the tests run on a booted simulator. -Pscanner.iosSimulator also makes the Vision
# round trips mandatory instead of no-ops. SIMULATOR_UDID picks an already booted simulator; without it the newest
# iOS runtime's first iPhone is used, booted here and shut down again at the end if it was not running before.
ios() {
  if [ "$(uname -s)" != Darwin ]; then
    echo "scripts/check.sh ios needs macOS and Xcode." >&2
    exit 2
  fi
  local udid="${SIMULATOR_UDID:-}"
  if [ -z "$udid" ]; then
    local picked state
    picked="$(xcrun simctl list devices available -j | python3 -c '
import json, re, sys
devices = json.load(sys.stdin)["devices"]
runtimes = sorted((k for k in devices if ".iOS-" in k),
                  key=lambda k: [int(n) for n in re.findall(r"\d+", k.split(".iOS-")[1])], reverse=True)
print(next(d["udid"] + " " + d["state"] for k in runtimes for d in devices[k] if d["name"].startswith("iPhone")))
')"
    udid="${picked%% *}"
    state="${picked#* }"
    if [ "$state" != Booted ]; then
      xcrun simctl boot "$udid"
      # shellcheck disable=SC2064 # expand now: udid is local
      trap "xcrun simctl shutdown '$udid' || true" EXIT
    fi
  fi
  xcrun simctl bootstatus "$udid" -b
  echo "iOS simulator: $udid"

  gradle :scanner-generator:iosSimulatorArm64Test :scanner:iosSimulatorArm64Test -Pscanner.iosSimulator="$udid"
  # The generator's iOS tests again, on the scanner's Compose (1.12.1): what scannerKit and every scanner consumer run.
  # BarcodeImageUiTest composes BarcodeImage there.
  gradle :scanner-generator:iosSimulatorArm64Test -Pscanner.iosSimulator="$udid" -Pscanner.generatorTestsOnScannerCompose
  # The scannerKit framework exports the whole generator, so its link is the only place every generator declaration is
  # linked against the scanner's Compose. scanner links its binaries with -Xpartial-linkage-loglevel=ERROR, so a symbol
  # missing there fails this run instead of throwing IrLinkageError in an app.
  gradle :scanner:linkDebugFrameworkIosSimulatorArm64
}

case "${1:-}" in
  gate) gate ;;
  rest) rest ;;
  full) gate; rest ;;
  ios) ios ;;
  *) echo "usage: scripts/check.sh gate|rest|full|ios" >&2; exit 2 ;;
esac
