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

// NOTICE and LICENSE travel inside the published artifacts, not only in the repository: the encoders
// are a derivative of ZXing (Apache-2.0), and section 4(d) of the licence requires ZXing's NOTICE
// (the Barcode4J notice, reproduced in ours) to accompany every redistribution. They land in the jvm
// jar, in the Android AAR's classes.jar and in the -sources jar of every publication, the klib targets
// included. The path is module-specific, so they cannot collide with another library's copy in an APK
// or a desktop uber-jar (AGP's packaging drops a bare META-INF/NOTICE anyway).
val legalNotices = tasks.register<Sync>("legalNotices") {
    description = "Copies NOTICE and LICENSE to META-INF/scanner-generator for the published jars."
    from(files(rootDir.resolve("NOTICE"), rootDir.resolve("LICENSE"))) {
        into("META-INF/scanner-generator")
    }
    into(layout.buildDirectory.dir("generated/legal"))
}

kotlin {

    android {
        // Not the scanner's namespace: two modules of one app cannot share one.
        namespace = "com.mena97villalobos.scanner.generator"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        // What the AAR asks a consumer to compile against. Set explicitly: AGP 9 otherwise copies
        // compileSdk (37) into it, which would hand every consumer the scanner's floor. 35 is what the
        // Compose 1.11 AARs underneath already demand (see `generator-composeMultiplatform`).
        aarMetadata {
            minCompileSdk = libs.versions.generator.minCompileSdk.get().toInt()
        }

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

    // The test binaries fail to link on an unresolved symbol instead of throwing IrLinkageError at
    // run time, as scannerKit's framework does (see `scanner`). That matters most when the tests run
    // on the scanner's Compose (`scanner.generatorTestsOnScannerCompose`, below).
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.configureEach {
            freeCompilerArgs += "-Xpartial-linkage-loglevel=ERROR"
        }
    }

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
                // consumers need them on their compile classpath. The generator's own Compose version,
                // lower than the scanner's: see `generator-composeMultiplatform` in the catalog.
                api(libs.generator.compose.runtime)
                api(libs.generator.compose.ui)
                api(libs.generator.compose.foundation)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }

        // The two targets whose main artifact is a jar; see `legalNotices`.
        jvmMain {
            resources.srcDir(legalNotices)
        }
        androidMain {
            resources.srcDir(legalNotices)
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
                implementation(libs.generator.compose.uiTest)
                // Compose 1.11.1 alone resolves kotlinx-coroutines 1.9.0, whose klib calls the pre-Kotlin
                // 2.1 constructor of SubclassOptInRequired. The linker drops that annotation, a minor
                // partial-linkage issue, which -Xpartial-linkage-loglevel=ERROR (above) turns into a
                // failed link. The scanner's coroutines (1.11.0) link cleanly, as they do in scannerKit.
                // Test-only: it does not reach the published dependencies.
                implementation(libs.kotlinx.coroutines.core)
            }
        }
    }
}

// BarcodeFormat was in `scanner` up to 2.0.0 and is in this artifact from 3.0.0. An app on an older
// `scanner` that also gets this generator (from a library that draws tickets, say) would have the class
// twice: a duplicate-class failure on Android, two klibs defining it on iOS. This constraint makes any
// graph that holds both lift `scanner` to this generator's version. It adds no dependency, so a graph
// without `scanner` (a draw-only app, every jvm and wasm consumer) is unaffected. A constraint rather
// than a shared capability: `scanner` depends on this module, so a capability both declare would make
// every scanner graph conflict with itself. KMP source-set blocks have no constraints { }, hence the
// configuration name.
dependencies {
    constraints {
        add("commonMainApi", "$group:scanner:$version") {
            because("BarcodeFormat moved from scanner to scanner-generator in 3.0.0; the two must match")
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

// -Pscanner.generatorTestsOnScannerCompose runs this module's tests on the Compose that ships: the
// scanner's (`composeMultiplatform`), which every scanner consumer and scannerKit resolve the
// generator to, instead of the generator's 1.11.1 floor. CI runs the tests both ways. Only the test
// classpaths are lifted; the published dependencies, and so the floor in the POM and module metadata,
// never change.
if (providers.gradleProperty("scanner.generatorTestsOnScannerCompose").isPresent) {
    val floorCompose = libs.versions.generator.composeMultiplatform.get()
    val shippedCompose = libs.versions.composeMultiplatform.get()
    configurations.matching { it.name.contains("Test") }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group.startsWith("org.jetbrains.compose") && requested.version == floorCompose) {
                useVersion(shippedCompose)
                because("-Pscanner.generatorTestsOnScannerCompose: test on the Compose scanner ships")
            }
        }
    }
}

// The Compose Gradle plugin checks every target's resolved Compose against its own version, the
// scanner's 1.12.1, and warns on each one here, where 1.11.1 is deliberate. Its task type is internal,
// so the check cannot be pointed at the generator's version; it is switched off in this module only.
// :generator-consumer guards the floor instead.
tasks.matching { it.name.endsWith("ComposeLibrariesCompatibility") }.configureEach {
    enabled = false
}

// The iOS and wasm publications ship klibs, not jars, so every publication's -sources jar carries the
// notices too. KGP registers those tasks as org.gradle.jvm.tasks.Jar, which the DSL's default `Jar`
// (a subclass) does not match.
tasks.withType<org.gradle.jvm.tasks.Jar>()
    .matching { it.name == "sourcesJar" || it.name.endsWith("SourcesJar") }
    .configureEach { from(legalNotices) }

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
