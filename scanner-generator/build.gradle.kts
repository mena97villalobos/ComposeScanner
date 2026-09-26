import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The barcode generator: encodeBarcode, BarcodeMatrix, BarcodeImage, the exporters and the
// ZXing-derived encoders. It is pure Kotlin plus Compose, with no camera dependency and no manifest,
// so an app that only draws barcodes depends on this artifact alone. `scanner` depends on it with
// api(), so scanner consumers see no change. See docs/adr/0002-the-generator-is-its-own-artifact.md.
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

    android {
        // Not the scanner's namespace: two modules of one app cannot share one.
        namespace = "com.mena97villalobos.scanner.generator"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        // 11, as in `scanner`: the published bytecode must not depend on the JDK running the build.
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }

        withHostTestBuilder {
        }
    }

    // The scanner's iOS targets. No framework is built here: Swift reaches the generator through the
    // scannerKit XCFramework, which `scanner` builds and which exports this module.
    iosArm64()
    iosSimulatorArm64()

    // Desktop Compose. The generator has no platform code, so the target costs nothing, and a plain
    // JVM is where a consumer runs Compose UI tests (the Android host test cannot compose). commonTest
    // runs here too, which checks the goldens on one more platform.
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    // The web. Everything here is common Kotlin and Compose, so a Compose web app, or a library that
    // targets wasmJs (ComposeDesignSystem does), can draw barcodes too. The gate compiles commonTest
    // for wasm but does not run it: Compose's Skia runtime (skiko.mjs) loads only in a browser, not
    // under Node, and no browser test runner is provisioned, the choice ComposeDesignSystem made
    // too. (Run once in headless Chrome, with Karma and binaries.executable(), all of commonTest
    // passed, goldens included.)
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            testTask {
                enabled = false
            }
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.kotlin.stdlib)
                // api(): @Composable, Modifier, Dp, Color and Size appear in the public signatures, so
                // consumers need them on their compile classpath.
                api(libs.compose.runtime)
                api(libs.compose.ui)
                api(libs.compose.foundation)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }

        // The test-only oracle and parity reference. ZXing never reaches a main source set or a
        // published POM (CI's "ZXing stays test-only" step checks this).
        getByName("androidHostTest") {
            dependencies {
                implementation(libs.zxing.core)
            }
        }

        iosTest {
            dependencies {
                // runComposeUiTest for BarcodeImage. Test-only.
                implementation(libs.compose.uiTest)
            }
        }
    }
}

// Apple Vision, the independent oracle of the generator's iOS tests, returns an empty result with no
// error under `simctl spawn --standalone`, which is KGP's default for simulator tests
// (KotlinNativeSimulatorTest.standalone has the convention `true`). Pass
// -Pscanner.iosSimulator=<UDID or name of a BOOTED simulator> to run the tests on that device instead
// and make the Vision oracle mandatory. Without the property the Vision tests log and pass.
// simctl forwards SIMCTL_CHILD_<NAME> to the test process as <NAME>.
val iosTestSimulator = providers.gradleProperty("scanner.iosSimulator")
if (iosTestSimulator.isPresent) {
    // A booted simulator starts the test binary through its own launchd, which macOS does not let
    // read TCC-protected folders (Desktop, Documents, Downloads): with the checkout in one of them,
    // `simctl spawn` hangs forever in open() of the binary. Run a copy of the binary directory
    // (test.kexe, its dSYM and compose-resources) from the system temp dir instead, one directory
    // per checkout so parallel checkouts do not collide.
    val stagedIosTestDir = File(
        System.getProperty("java.io.tmpdir"),
        "scannerKit-generator-iosSimulatorArm64Test-" + rootDir.absolutePath.hashCode().toUInt().toString(16),
    )
    val stageIosTestBinary = tasks.register<Sync>("stageIosSimulatorArm64TestBinary") {
        description = "Copies the iOS simulator test binary out of the checkout for a booted-simulator run."
        dependsOn("linkDebugTestIosSimulatorArm64", "assembleIosSimulatorArm64TestResources")
        from(layout.buildDirectory.dir("bin/iosSimulatorArm64/debugTest"))
        into(stagedIosTestDir)
    }
    tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
        standalone.set(false)
        device.set(iosTestSimulator)
        environment("SIMCTL_CHILD_SCANNER_REQUIRE_VISION", "1")
        dependsOn(stageIosTestBinary)
        executable(stageIosTestBinary.map { File(it.destinationDir, "test.kexe") })
    }
}

dokka {
    moduleName.set("scanner-generator")
    dokkaSourceSets.configureEach {
        // module.md is this module's landing page in the API reference.
        if (name == "commonMain") {
            includes.from("module.md")
        }
        val sourceRoot = "src/$name/kotlin"
        if (file(sourceRoot).exists()) {
            sourceLink {
                localDirectory.set(file(sourceRoot))
                remoteUrl("https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner-generator/$sourceRoot")
                remoteLineSuffix.set("#L")
            }
        }
    }
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("scannerKit generator")
            description.set(
                "Kotlin Multiplatform barcode and QR code generator for Android, iOS, desktop and the " +
                    "web, built on Compose Multiplatform. The drawing half of scannerKit, with no camera " +
                    "and no permission."
            )
        }
    }
}
