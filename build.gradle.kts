plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    // Also pins the Kotlin that AGP 9's built-in Kotlin support compiles `androidApp`
    // with. Without it on the root classpath AGP falls back to the (older) Kotlin
    // Gradle plugin it depends on, which would no longer match the Compose compiler.
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.androidKotlinMultiplatformLibrary) apply false
    alias(libs.plugins.androidLint) apply false
    alias(libs.plugins.dokka) apply false
}
