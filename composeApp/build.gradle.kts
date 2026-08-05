import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }
    
    sourceSets {
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.activity.compose)
        }
        commonMain.dependencies {
            implementation(projects.scanner)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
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
    namespace = "com.mena97villalobos.composescanner"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.mena97villalobos.composescanner"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = semverToVersionCode(demoAppVersionName)
        versionName = demoAppVersionName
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
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    debugImplementation(libs.compose.uiTooling)
}

