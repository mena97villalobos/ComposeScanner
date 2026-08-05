import java.net.URL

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
    androidLibrary {
        namespace = "com.mena97villalobos.scanner"
        compileSdk = 36
        minSdk = 24

        withHostTestBuilder {
        }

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

    iosX64 {
        binaries.framework {
            baseName = xcfName
            xcf.add(this)
        }
    }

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
                // Plugin (KGP) that each specific iOS target (e.g., iosX64) depends on as
                // part of KMP’s default source set hierarchy. Note that this source set depends
                // on common by default and will correctly pull the iOS artifacts of any
                // KMP dependencies declared in commonMain.
            }
        }
    }

}

tasks.named<org.jetbrains.dokka.gradle.DokkaTask>("dokkaHtml") {
    moduleName.set("scannerKit")
    dokkaSourceSets {
        // Treat README.md as the module landing page so consumers see the
        // getting-started guide alongside the generated API reference.
        named("commonMain") {
            includes.from("module.md")
            sourceLink {
                localDirectory.set(file("src/commonMain/kotlin"))
                remoteUrl.set(
                    URL("https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/src/commonMain/kotlin")
                )
                remoteLineSuffix.set("#L")
            }
        }
        named("androidMain") {
            sourceLink {
                localDirectory.set(file("src/androidMain/kotlin"))
                remoteUrl.set(
                    URL("https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/src/androidMain/kotlin")
                )
                remoteLineSuffix.set("#L")
            }
        }
        named("iosMain") {
            sourceLink {
                localDirectory.set(file("src/iosMain/kotlin"))
                remoteUrl.set(
                    URL("https://github.com/mena97villalobos/ComposeScanner/blob/main/scanner/src/iosMain/kotlin")
                )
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
// Dokka 1.9.x is also not configuration-cache compatible, so any Gradle invocation whose
// task graph reaches dokkaHtml — which now includes every publish task — must be run with
// --no-configuration-cache (org.gradle.configuration-cache=true is on in gradle.properties).
val javadocJar by tasks.registering(Jar::class) {
    group = "documentation"
    description = "Packages the Dokka HTML output as the -javadoc publication artifact."
    archiveClassifier.set("javadoc")
    from(tasks.named("dokkaHtml"))
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        // Sources jars are already produced and attached by the Kotlin Multiplatform
        // plugin (scanner-*-sources.jar), so only the javadoc artifact is added here.
        artifact(javadocJar)

        // POM metadata applies to ALL publications — the root kotlinMultiplatform module
        // plus the android/iosX64/iosArm64/iosSimulatorArm64 ones. Note that this is also
        // exactly the metadata Maven Central requires; the only pieces still missing for a
        // Central migration are the Sonatype host config and GPG signing, so that stays a
        // later flip rather than a rewrite.
        pom {
            name.set("scannerKit")
            description.set(
                "Kotlin Multiplatform barcode and QR code scanner for Android and iOS, " +
                    "built on Compose Multiplatform."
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