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
    // Applied here, not only in the modules: the root aggregates both published modules'
    // API reference into the one site that release.yml deploys (see `dokka` below).
    alias(libs.plugins.dokka)
}

// Releases are driven by the git tag: release.yml exports COMPOSESCANNER_VERSION=<tag minus "v">.
val releaseVersion: String? = System.getenv("COMPOSESCANNER_VERSION")?.takeIf { it.isNotBlank() }
// A local build with no tag gets a mutable SNAPSHOT so an accidental publish is never permanent.
val libraryVersion: String = releaseVersion ?: "0.0.0-SNAPSHOT"

// Every published module (`scanner-generator` and `scanner`) ships under one group and one
// version, with the same POM metadata, repository and guard, so a release publishes a matching
// pair. Each module adds only its own POM name and description. A module is "published" when it
// applies maven-publish; the demo modules do not.
subprojects {
    pluginManager.withPlugin("maven-publish") {
        group = "com.mena97villalobos"
        version = libraryVersion

        // Every Maven publication needs a `-javadoc` artifact. Dokka's Javadoc format cannot
        // produce it here: its pre-generation check hard-fails on any non-JVM source set with
        // "Dokka Javadoc plugin currently does not support generating documentation for
        // multiplatform project", so `dokkaJavadoc` is unusable for a KMP module. Repositories
        // only require *a* jar carrying that classifier, so the module's Dokka HTML output is
        // packaged instead — the same thing essentially every published KMP library does.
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

        extensions.configure<PublishingExtension> {
            publications.withType<MavenPublication>().configureEach {
                // Sources jars are already produced and attached by the Kotlin Multiplatform
                // plugin (<module>-*-sources.jar), so only the javadoc artifact is added here.
                artifact(javadocJar)

                // POM metadata applies to ALL publications — each module's root
                // kotlinMultiplatform module plus its per-target ones. Note that this is also
                // exactly the metadata Maven Central requires; the only pieces still missing for a
                // Central migration are the Sonatype host config and GPG signing, so that stays a
                // later flip rather than a rewrite. `name` and `description` are set per module.
                pom {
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
        // Copied into locals so the task action captures two strings, not this script or a
        // Project, which the configuration cache could not serialize.
        val taggedVersion = releaseVersion
        val snapshotVersion = libraryVersion
        tasks.withType<PublishToMavenRepository>().configureEach {
            doFirst {
                require(taggedVersion != null) {
                    "COMPOSESCANNER_VERSION must be set to publish (got version=$snapshotVersion)"
                }
            }
        }
    }
}

// One API reference for the whole library: `./gradlew :dokkaGeneratePublicationHtml` writes both
// modules to build/dokka/html, which release.yml zips and deploys to GitHub Pages. Each module's own
// `dokkaGeneratePublicationHtml` still feeds its -javadoc jar.
dokka {
    moduleName.set("scannerKit")
}

dependencies {
    dokka(project(":scanner-generator"))
    dokka(project(":scanner"))
}
