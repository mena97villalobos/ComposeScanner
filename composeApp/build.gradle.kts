import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The shared half of the demo app: App() and the iOS entry point. It is a KMP
// *library* because AGP 9 no longer allows `com.android.application` and
// `org.jetbrains.kotlin.multiplatform` in the same module. The Android application
// (MainActivity, manifest, launcher icons, versioning) lives in :androidApp, which
// depends on this module. The iOS side is unchanged: this module still produces the
// static `ComposeApp` framework that iosApp embeds through the
// `:composeApp:embedAndSignAppleFrameworkForXcode` build phase.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        // Must differ from the application's namespace: AGP 9 requires every module
        // to have a unique one (android.uniquePackageNames).
        namespace = "com.mena97villalobos.composescanner.composeapp"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }

        // Off by default for KMP libraries. The demo makes no `Res` lookups today; this
        // keeps src/commonMain/composeResources packed into the APK as it was before
        // the androidApp split, so a future `Res` lookup does not fail at runtime with
        // MissingResourceException.
        androidResources {
            enable = true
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
        commonMain.dependencies {
            implementation(projects.scanner)
            // api(), not implementation(): App() is a public @Composable that :androidApp
            // calls, so the Compose runtime is part of this module's API. Kotlin 2.4
            // rejects calls whose signatures reference types the caller cannot see.
            api(libs.compose.runtime)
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
