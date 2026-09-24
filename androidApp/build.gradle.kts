// The Android demo application: MainActivity, the manifest, launcher icons and the
// APK's version. All UI lives in :composeApp (App()), shared with the iOS demo.
//
// No Kotlin plugin is applied here: AGP 9 compiles Kotlin itself ("built-in Kotlin"),
// and applying org.jetbrains.kotlin.android alongside it is an error. The Kotlin
// version comes from the Kotlin Gradle plugin on the root build's classpath.
plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

// The demo APK is attached to every GitHub Release, so it must carry the version
// it was cut from. It used to be hardcoded, which meant every release shipped an
// APK claiming to be 1.0. CI exports COMPOSESCANNER_VERSION (same env var the
// `scanner` module reads); local builds have no such variable and fall back to a
// marker that is obviously not a release.
val demoAppVersionName: String = System.getenv("COMPOSESCANNER_VERSION") ?: "dev"

/**
 * Maps a semver string onto a monotonically increasing Android versionCode:
 * `1.1.0` -> `10100`, `1.10.3` -> `11003`. Any pre-release suffix is dropped
 * (`1.1.0-rc1` and `1.1.0` collide) because versionCode is a plain Int with no
 * room to encode one — acceptable here, since the demo APK is a convenience
 * download and never a Play Store upload. Anything unparseable falls back to 1.
 */
fun semverToVersionCode(version: String): Int {
    val segments = version.substringBefore('-').split('.')
    val numbers = segments.mapNotNull { it.toIntOrNull() }
    if (segments.size != 3 || numbers.size != 3) return 1
    val (major, minor, patch) = numbers
    return major * 10_000 + minor * 100 + patch
}

android {
    // Unchanged from when the app lived in composeApp, so ".MainActivity" in the
    // manifest still resolves and the installed app keeps its identity.
    namespace = "com.mena97villalobos.composescanner"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.mena97villalobos.composescanner"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = semverToVersionCode(demoAppVersionName)
        versionName = demoAppVersionName
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
    // Built-in Kotlin takes its jvmTarget from targetCompatibility.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(projects.composeApp)
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}
