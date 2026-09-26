// A CI fixture, not a demo and never published: the smallest Android app that depends on
// scanner-generator alone, compiled against the generator's consumer floor. It has no sources. CI
// runs three of its tasks (pr.yml and main.yml):
//
// - checkDebugAarMetadata: AGP fails it if the generator's AAR, or any AAR it pulls in, asks for a
//   compileSdk above `generator-minCompileSdk`. That catches the generator moving to the scanner's
//   Compose, a new dependency with a higher floor, and the AAR's own minCompileSdk going up.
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

android {
    namespace = "com.mena97villalobos.scanner.generator.consumer"
    // The floor itself, not the build's compileSdk: a consumer that compiles against exactly what
    // the generator's AAR declares must be able to use it.
    compileSdk = libs.versions.generator.minCompileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.mena97villalobos.scanner.generator.consumer"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.generator.minCompileSdk.get().toInt()
    }
}

dependencies {
    implementation(projects.scannerGenerator)
}
