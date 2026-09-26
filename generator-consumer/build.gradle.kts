// A CI fixture, not a demo and never published: the smallest Android app that depends on
// scanner-generator alone, compiled against the generator's promised consumer floor. It has no
// sources. CI runs three of its tasks (pr.yml, main.yml and the release's build job):
//
// - checkDebugAarMetadata: AGP fails it if the generator's AAR, or any AAR it pulls in, asks for a
//   compileSdk above the promised floor. That catches the generator moving to the scanner's Compose,
//   a new dependency with a higher floor, and the AAR's own minCompileSdk going up, including a raise
//   of `generator-minCompileSdk` in the catalog.
// - dependencies --configuration debugRuntimeClasspath: the whole graph a draw-only app resolves,
//   transitives included, which must hold no CameraX, ML Kit or Play Services.
// - processDebugMainManifest: the manifest such an app ships, which must hold no camera permission
//   and no camera feature.
//
// It depends on the generator as a project, so it resolves the same dependencies the generator
// publishes, without a publish step in CI.
plugins {
    alias(libs.plugins.androidApplication)
}

// The compileSdk the documentation promises draw-only consumers: scanner/README.md (Requirements of
// scanner-generator alone), CHANGELOG.md, ADR 0002 and scanner-generator/module.md. A literal on
// purpose, not the catalog's `generator-minCompileSdk`, which is what this fixture guards: raising that
// key must fail CI rather than move the fixture with it. Changing this number is a consumer-visible
// break; change it only together with those documents and a CHANGELOG entry.
val promisedCompileSdk = 35

android {
    namespace = "com.mena97villalobos.scanner.generator.consumer"
    compileSdk = promisedCompileSdk

    defaultConfig {
        applicationId = "com.mena97villalobos.scanner.generator.consumer"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = promisedCompileSdk
    }
}

dependencies {
    implementation(projects.scannerGenerator)
}
