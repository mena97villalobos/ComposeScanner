plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.androidLint)
    alias(libs.plugins.dokka)
    id("maven-publish")
}

// Group, version, the POM's shared metadata, the GitHub Packages repository, the -javadoc jar and
// the SNAPSHOT guard come from the root build script, the same for every published module.

kotlin {

    // Target declarations - add or remove as needed below. These define
    // which platforms this KMP module supports.
    // See: https://kotlinlang.org/docs/multiplatform-discover-project.html#targets
    // `android { }` is the AGP 9 name of this block; `androidLibrary { }` is deprecated.
    // The target is still called "android", so the source sets (androidMain,
    // androidHostTest, androidDeviceTest), the testAndroidHostTest task and the
    // scanner-android publication keep their names.
    android {
        namespace = "com.mena97villalobos.scanner"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        // Pinned so the published bytecode does not depend on the JDK running the
        // build. Unset, AGP 9's KMP library plugin derives jvmTarget from the Java
        // toolchain (Java 17 bytecode when built on JDK 17); AGP 8 defaulted to 1.8.
        // 11 matches composeApp and androidApp.
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        }

        withHostTestBuilder {
        }

        // Keep the builder form: withDeviceTest { } defaults sourceSetTreeName to null,
        // which would drop commonTest from the device tests.
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    // For iOS targets, this is also where you should
    // configure native binary output. For more information, see:
    // https://kotlinlang.org/docs/multiplatform-build-native-binaries.html#build-xcframeworks

    // A step-by-step guide on how to include this library in an XCode
    // project can be found here:
    // https://developer.android.com/kotlin/multiplatform/migrate
    val xcfName = "scannerKit"
    val xcf = org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFrameworkConfig(project, xcfName)

    // iosX64 (Intel simulator) is deliberately absent. Compose Multiplatform 1.11
    // and androidx.lifecycle 2.11 stopped publishing iosX64 artifacts, so the target
    // cannot be built against them. Apple silicon simulators use iosSimulatorArm64.
    //
    // export(): the generator lives in `scanner-generator`, and a framework exports only its own
    // module unless told otherwise. Exporting it keeps encodeBarcode, BarcodeMatrix, toSvg, toPng
    // and the rest of the generator's Swift API in scannerKit, exactly as when it lived here.
    iosArm64 {
        binaries.framework {
            baseName = xcfName
            export(projects.scannerGenerator)
            xcf.add(this)
        }
    }

    iosSimulatorArm64 {
        binaries.framework {
            baseName = xcfName
            export(projects.scannerGenerator)
            xcf.add(this)
        }
    }

    // Kotlin 2.4 raised the default iOS deployment target of native binaries from 14.0
    // to 15.0. Pin scannerKit to 14.0 so the published framework keeps the floor it has
    // always declared. This is the override JetBrains documents for keeping an older
    // minimum (kotlinlang.org/docs/whatsnew24.html, "Changes to Apple target support");
    // KGP has no DSL property for it. Everything statically linked supports 14.0:
    // Compose Multiplatform 1.12.1 lists iOS 14 as its minimum, and in the
    // skiko 0.150.1 / ui-uikit 1.12.1 device klibs every native object is built for
    // minos 14.0 or lower (checked with `otool -l`). Two caveats: the simulator slice
    // of skiko's ICU data object (icudtl_dat.o) is minos 18.5, so linking the
    // simulator framework prints an ld warning, as it did with skiko 0.144.6; and
    // Kotlin/Native 2.4.20's own runtime bitcode targets iOS 15.0, so iOS 14 is a
    // declared floor that has not been tested on a device. Codabar still needs
    // iOS 15 at runtime, which is documented in the README rather than enforced here.
    // This pin covers scannerKit only: a KMP app linking the klibs into its own
    // framework gets its own Kotlin's default unless it sets the same flag.
    //
    // -Xpartial-linkage-loglevel=ERROR: Kotlin/Native's partial linkage cannot be switched off, and by
    // default it is silent. A call into a klib that no longer has the callee links without a word and
    // throws IrLinkageError when it runs. scanner-generator is compiled against Compose 1.11.1 and
    // linked here against 1.12.1, and scannerKit exports all of it, so the framework link is where a
    // generator or Compose symbol that went missing must fail the build. (It also covers the test
    // binary, which links only the code the tests reach.)
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.configureEach {
            freeCompilerArgs += "-Xoverride-konan-properties=minVersion.ios=14.0"
            freeCompilerArgs += "-Xpartial-linkage-loglevel=ERROR"
        }
    }

    // Source set declarations.
    // Declaring a target automatically creates a source set with the same name. By default, the
    // Kotlin Gradle Plugin creates additional source sets that depend on each other, since it is
    // common to share sources between related targets.
    // See: https://kotlinlang.org/docs/multiplatform-hierarchy.html
    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.kotlin.stdlib)
                // The barcode generator (BarcodeFormat, encodeBarcode, BarcodeImage, ...). api(), so a
                // scanner consumer compiles against the generator's API as before the split, and
                // because BarcodeFormat appears in the scanner's own signatures.
                api(projects.scannerGenerator)
                // api(), not implementation(): these three appear in the library's PUBLIC
                // signatures (@Composable, Modifier, Dp), so consumers need them on their
                // COMPILE classpath. implementation() publishes them as POM `runtime` scope,
                // which compiles for Gradle consumers only by luck and not at all for Maven.
                api(libs.compose.runtime)
                api(libs.compose.ui)
                api(libs.compose.foundation)
                // BarcodeScanner uses kotlinx.coroutines.delay. It previously resolved only
                // transitively through Compose, which is not a contract we control.
                implementation(libs.kotlinx.coroutines.core)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }

        androidMain {
            dependencies {
                implementation(libs.androidx.activity.compose)
                // ContextCompat is used directly (permission checks, main executor). It was
                // previously reaching the compiler only as a transitive of CameraX.
                implementation(libs.androidx.core.ktx)
                implementation(libs.androidx.camera.core)
                implementation(libs.androidx.camera.camera2)
                implementation(libs.androidx.camera.lifecycle)
                implementation(libs.androidx.camera.view)
                implementation(libs.androidx.lifecycle.runtimeCompose)
                implementation(libs.mlkit.barcode.scanning)
            }
        }

        getByName("androidDeviceTest") {
            dependencies {
                implementation(libs.androidx.core)
                implementation(libs.androidx.runner)
                implementation(libs.androidx.testExt.junit)
            }
        }

        iosMain {
            dependencies {
                // Add iOS-specific dependencies here. This a source set created by Kotlin Gradle
                // Plugin (KGP) that each specific iOS target (e.g., iosArm64) depends on as
                // part of KMP’s default source set hierarchy. Note that this source set depends
                // on common by default and will correctly pull the iOS artifacts of any
                // KMP dependencies declared in commonMain.
            }
        }
    }

}

// Dokka 2.x DSL. The task-configuration form used with Dokka 1.9 is gone: docs are
// configured through the `dokka { }` extension and generated by
// `dokkaGeneratePublicationHtml` instead of `dokkaHtml`.
dokka {
    moduleName.set("scanner")
    dokkaSourceSets.configureEach {
        // Treat module.md as the module landing page so consumers see the
        // getting-started guide alongside the generated API reference.
        if (name == "commonMain") {
            includes.from("module.md")
        }
        val sourceRoot = "src/$name/kotlin"
        if (file(sourceRoot).exists()) {
            sourceLink {
                localDirectory.set(file(sourceRoot))
                remoteUrl("https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/$sourceRoot")
                remoteLineSuffix.set("#L")
            }
        }
    }
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("scannerKit")
            description.set(
                "Kotlin Multiplatform barcode and QR code scanner and generator for Android " +
                    "and iOS, built on Compose Multiplatform."
            )
        }
    }
}
