plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.androidLint)
    alias(libs.plugins.dokka)
    id("maven-publish")
}

group = "com.mena97villalobos"

// Releases are driven by the git tag: release.yml exports COMPOSESCANNER_VERSION=<tag minus "v">.
val releaseVersion: String? = System.getenv("COMPOSESCANNER_VERSION")?.takeIf { it.isNotBlank() }
// A local build with no tag gets a mutable SNAPSHOT so an accidental publish is never permanent.
version = releaseVersion ?: "0.0.0-SNAPSHOT"
// Snapshotted at configuration time: reading `version` from inside a task action would
// capture the Project and break the configuration cache.
val resolvedVersion = version.toString()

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
    iosArm64 {
        binaries.framework {
            baseName = xcfName
            xcf.add(this)
        }
    }

    iosSimulatorArm64 {
        binaries.framework {
            baseName = xcfName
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
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.configureEach {
            freeCompilerArgs += "-Xoverride-konan-properties=minVersion.ios=14.0"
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

        // The barcode generator's test-only oracle and parity reference. ZXing never reaches a
        // main source set or a published POM (CI's "ZXing stays test-only" step checks this).
        getByName("androidHostTest") {
            dependencies {
                implementation(libs.zxing.core)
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

        iosTest {
            dependencies {
                // runComposeUiTest for BarcodeImage. Test-only.
                implementation(libs.compose.uiTest)
            }
        }
    }

}

// Apple Vision, the independent oracle of the barcode generator's iOS tests, returns an empty result
// with no error under `simctl spawn --standalone`, which is KGP's default for simulator tests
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
        "scannerKit-iosSimulatorArm64Test-" + rootDir.absolutePath.hashCode().toUInt().toString(16),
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

// Dokka 2.x DSL. The task-configuration form used with Dokka 1.9 is gone: docs are
// configured through the `dokka { }` extension and generated by
// `dokkaGeneratePublicationHtml` instead of `dokkaHtml`.
dokka {
    moduleName.set("scannerKit")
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

// Every Maven publication needs a `-javadoc` artifact. Dokka's Javadoc format cannot
// produce it here: its pre-generation check hard-fails on any non-JVM source set with
// "Dokka Javadoc plugin currently does not support generating documentation for
// multiplatform project", so `dokkaJavadoc` is unusable for a KMP module. Repositories
// only require *a* jar carrying that classifier, so the Dokka HTML output is packaged
// instead — the same thing essentially every published KMP library does.
//
// Dokka 2.x is configuration-cache compatible, so unlike 1.9.x no publish or docs task
// needs --no-configuration-cache any more.
//
// tasks.register rather than `by tasks.registering`: Gradle 9.6 deprecated Kotlin DSL
// delegated properties, and removes them in Gradle 10.
val javadocJar = tasks.register<Jar>("javadocJar") {
    group = "documentation"
    description = "Packages the Dokka HTML output as the -javadoc publication artifact."
    archiveClassifier.set("javadoc")
    from(tasks.named("dokkaGeneratePublicationHtml"))
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        // Sources jars are already produced and attached by the Kotlin Multiplatform
        // plugin (scanner-*-sources.jar), so only the javadoc artifact is added here.
        artifact(javadocJar)

        // POM metadata applies to ALL publications — the root kotlinMultiplatform module
        // plus the android/iosArm64/iosSimulatorArm64 ones. Note that this is also
        // exactly the metadata Maven Central requires; the only pieces still missing for a
        // Central migration are the Sonatype host config and GPG signing, so that stays a
        // later flip rather than a rewrite.
        pom {
            name.set("scannerKit")
            description.set(
                "Kotlin Multiplatform barcode and QR code scanner and generator for Android " +
                    "and iOS, built on Compose Multiplatform."
            )
            url.set("https://github.com/mena97villalobos/ComposeScanner")
            inceptionYear.set("2025")
            licenses {
                license {
                    name.set("The Apache License, Version 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    distribution.set("repo")
                }
            }
            developers {
                developer {
                    id.set("mena97villalobos")
                    name.set("Bryan Mena")
                    url.set("https://github.com/mena97villalobos")
                }
            }
            scm {
                url.set("https://github.com/mena97villalobos/ComposeScanner")
                connection.set("scm:git:git://github.com/mena97villalobos/ComposeScanner.git")
                developerConnection.set("scm:git:ssh://git@github.com/mena97villalobos/ComposeScanner.git")
            }
            issueManagement {
                system.set("GitHub Issues")
                url.set("https://github.com/mena97villalobos/ComposeScanner/issues")
            }
        }
    }

    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/mena97villalobos/ComposeScanner")
            credentials {
                username = System.getenv("GITHUB_ACTOR")
                password = System.getenv("GITHUB_TOKEN")
            }
        }
    }
}

// Without the env var the version is 0.0.0-SNAPSHOT, which must never reach a remote
// repository. PublishToMavenLocal extends AbstractPublishToMaven, NOT this type, so
// `publishToMavenLocal` keeps working untagged — only remote publishes are guarded.
tasks.withType<PublishToMavenRepository>().configureEach {
    doFirst {
        require(releaseVersion != null) {
            "COMPOSESCANNER_VERSION must be set to publish (got version=$resolvedVersion)"
        }
    }
}
