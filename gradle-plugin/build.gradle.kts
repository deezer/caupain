@file:OptIn(ExperimentalAbiValidation::class)

import com.vanniktech.maven.publish.GradlePublishPlugin
import dev.detekt.gradle.Detekt
import org.gradle.plugin.compatibility.compatibility
import org.jetbrains.dokka.gradle.engine.parameters.VisibilityModifier
import org.jetbrains.dokka.gradle.tasks.DokkaGeneratePublicationTask
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.dokka)
    `java-gradle-plugin`
    alias(libs.plugins.tapmoc)
    alias(libs.plugins.vanniktech.maven.publish)
    alias(libs.plugins.gradle.plugin.publish)
    alias(libs.plugins.dependency.guard)
    alias(libs.plugins.build.config)
    alias(libs.plugins.testkit.support)
}

tapmoc {
    java(17)
    kotlin(libs.versions.kotlin.get())
}

buildConfig {
    buildConfigField("VERSION", version.toString())
    useKotlinOutput()
}

kotlin {
    abiValidation()
}

evaluationDependsOn(projects.core.path)
val coreProject = project(projects.core.path)
// Looked up by name: the Dokka plugin is loaded separately in each project, so its task class can't
// be shared between them
val coreDokka = coreProject.tasks.named("dokkaGeneratePublicationHtml")
val coreDokkaOutput = coreProject.layout.buildDirectory.dir("dokka/html")
// The API reference of core is published next to this one: the release one at api/core/ and the
// snapshot one at api/snapshot/core/. The base URL of the site is given by the docs workflow
// (-PdocsBaseUrl=...). Without it (local and publish builds), core is not linked.
val coreDocsUrl = providers
    .gradleProperty("docsBaseUrl")
    .orNull
    ?.let { baseUrl ->
        val folder = if (version.toString().endsWith("-SNAPSHOT")) "snapshot/core" else "core"
        "${baseUrl.trimEnd('/')}/api/$folder/"
    }

dokka {
    dokkaSourceSets.configureEach {
        documentedVisibilities(VisibilityModifier.Public)
        suppressedFiles.from(project.layout.buildDirectory.dir("generated"))
        // Link the types of core to its API reference. The package list comes from the core docs
        // generated in the same build, so the links always match this version and no network access
        // is needed for it.
        if (coreDocsUrl != null) {
            externalDocumentationLinks.register("caupain-core") {
                url(coreDocsUrl)
                packageListUrl.set(
                    coreDokkaOutput.map { it.file("core/package-list").asFile.toURI() }
                )
            }
        }
        // Link the types of the Gradle API used in the plugin DSL to the Gradle documentation
        externalDocumentationLinks.register("gradle") {
            url("https://docs.gradle.org/current/javadoc/")
            packageListUrl("https://docs.gradle.org/current/javadoc/element-list")
        }
        sourceLink {
            localDirectory.set(rootDir)
            val ref = version
                .toString()
                .takeIf { !it.endsWith("-SNAPSHOT") }
                ?.let { "v$it" }
                ?: "main"
            remoteUrl("https://github.com/deezer/caupain/blob/$ref")
            remoteLineSuffix.set("#L")
        }
    }
}

if (coreDocsUrl != null) {
    tasks.withType<DokkaGeneratePublicationTask>().configureEach {
        // The core package list is read while generating the docs
        dependsOn(coreDokka)
    }
}

gradleTestKitSupport {
    withSupportLibrary()
}

dependencies {
    api(projects.core)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    functionalTestImplementation(libs.ktor.http)
    functionalTestImplementation(libs.junit)
    functionalTestImplementation(libs.kotlin.test)
    functionalTestImplementation(libs.kotlin.test.junit)
    functionalTestImplementation(libs.mockwebserver)
    functionalTestImplementation(libs.mockwebserver.junit)
    functionalTestImplementation(libs.kotlinx.coroutines.test)
    functionalTestImplementation(libs.test.parameter.injector)
    functionalTestImplementation(projects.tools)
}

dependencyGuard {
    configuration("runtimeClasspath")
    configuration("compileClasspath")
}

gradlePlugin {
    website = "https://github.com/deezer/caupain"
    vcsUrl = "https://github.com/deezer/caupain"
    plugins {
        create("dependencies") {
            id = "com.deezer.caupain"
            displayName = "Caupain"
            description = "Plugin to check for dependency updates from version catalog"
            tags = listOf("dependencies", "update", "version-catalog")
            implementationClass = "com.deezer.caupain.plugin.DependencyUpdatePlugin"
            compatibility {
                features {
                    configurationCache = true
                    isolatedProjects = true
                }
            }
        }
    }
}

mavenPublishing {
    configure(GradlePublishPlugin())
    if (version.toString().endsWith("-SNAPSHOT")) {
        // Publish snapshots to Maven Central
        publishToMavenCentral(automaticRelease = true)
        signAllPublications()
    }
    pom {
        name = "Caupain Gradle plugin"
        description = "Gradle plugin generating reports for dependency updates."
        inceptionYear = "2025"
        url = "https://github.com/deezer/caupain"
        licenses {
            license {
                name = "The MIT License"
                url = "https://opensource.org/license/mit"
                distribution = url
            }
        }
        developers {
            developer {
                id = "deezer-android-team"
                name = "Deezer Android Team"
                url = "https://github.com/deezer"
            }
        }
        scm {
            url = "https://github.com/deezer/caupain"
            connection = "scm:git:git://github.com/deezer/caupain.git"
            developerConnection = "scm:git:ssh://git@github.com:deezer/caupain.git"
        }
    }
}

tasks.withType<Detekt> {
    setSource(files("src/main/java"))
}
