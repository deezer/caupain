@file:OptIn(ExperimentalAbiValidation::class)

import com.github.jengelman.gradle.plugins.shadow.relocation.Relocator
import com.github.jengelman.gradle.plugins.shadow.relocation.SimpleRelocator
import com.gradleup.tapmoc.Severity
import com.vanniktech.maven.publish.GradlePublishPlugin
import dev.detekt.gradle.Detekt
import org.gradle.plugin.compatibility.compatibility
import org.jetbrains.dokka.gradle.engine.parameters.VisibilityModifier
import org.jetbrains.dokka.gradle.tasks.DokkaGeneratePublicationTask
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.dokka)
    `java-gradle-plugin`
    alias(libs.plugins.tapmoc)
    alias(libs.plugins.shadow)
    alias(libs.plugins.vanniktech.maven.publish)
    alias(libs.plugins.gradle.plugin.publish)
    alias(libs.plugins.dependency.guard)
    alias(libs.plugins.build.config)
    alias(libs.plugins.testkit.support)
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
    // Everything below is bundled (and relocated) in the plugin jar, see shadowJar. Gradle provides the Kotlin
    // stdlib at runtime, so it is only a compile dependency, at the version embedded in the minimum Gradle.
    implementation(projects.core)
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

// Dependencies (kotlinx-serialization 1.13 needs stdlib 2.4.10) raise the stdlib above the one embedded in the minimum
// Gradle. Pin it so we never compile against, and inline code from, a stdlib that Gradle 9.0 can't run.
configurations.compileClasspath {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin" && requested.name.startsWith("kotlin-stdlib")) {
            useVersion(libs.versions.gradle.embedded.kotlin.get())
        }
    }
}

// Groups of libraries provided by Gradle at runtime: they are neither bundled nor relocated
val providedByGradle = listOf("org.jetbrains.kotlin", "org.jetbrains", "org.slf4j")

/**
 * Root packages of the classes in the given jars, so each bundled library can be relocated without having to
 * list them by hand. These are the first package segment, or the first two for reversed domain names
 * (io.ktor, com.charleskorn...).
 */
abstract class RootPackages : ValueSource<Set<String>, RootPackages.Parameters> {
    interface Parameters : ValueSourceParameters {
        val jars: ConfigurableFileCollection
    }

    override fun obtain(): Set<String> {
        val domainPrefixes = setOf("com", "org", "net", "io", "it", "dev", "nl", "de", "fr", "me")
        return parameters.jars.files.flatMapTo(sortedSetOf()) { jar ->
            ZipFile(jar).use { zip ->
                zip
                    .entries()
                    .asSequence()
                    .map { it.name }
                    .filter { it.endsWith(".class") && !it.startsWith("META-INF/") && '/' in it }
                    .map { path ->
                        val segments = path.split('/')
                        if (segments.first() in domainPrefixes && segments.size > 2) {
                            "${segments[0]}.${segments[1]}"
                        } else {
                            segments.first()
                        }
                    }
                    .toSet()
            }
        }
    }
}

// Libraries bundled in the plugin: all the external ones. The project ones (core and tools) must not be relocated,
// as their types are used in the plugin API.
val bundledLibraries = configurations.runtimeClasspath.map { runtimeClasspath ->
    runtimeClasspath.incoming.artifactView {
        componentFilter { id -> id is ModuleComponentIdentifier && id.group !in providedByGradle }
    }.files
}
val bundledPackages = providers.of(RootPackages::class) {
    parameters.jars.from(bundledLibraries)
}

tasks.shadowJar {
    archiveClassifier = ""
    // The merging transformers only see all the duplicates if they are included
    filesMatching(listOf("META-INF/services/**", "META-INF/**/*.kotlin_module")) {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    mergeServiceFiles()
    dependencies {
        providedByGradle.forEach { exclude(dependency("$it:.*")) }
    }
    // Relocate all bundled libraries so they can't clash with the ones of other plugins
    relocators.addAll(
        bundledPackages.map { packages ->
            packages.map<String, Relocator> { SimpleRelocator(it, "com.deezer.caupain.shaded.$it") }
        }
    )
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

// What actually ends up in the plugin jar: the dependencies of the project minus those provided by Gradle. This is
// checked by Tapmoc instead of runtimeElements, which still contains the unshaded dependency graph
configurations.register("shipped") {
    isCanBeConsumed = false
    isCanBeResolved = true
    extendsFrom(configurations.implementation.get())
    providedByGradle.forEach { exclude(group = it) }
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
    }
}

tapmoc {
    gradle(libs.versions.gradle.min.version.get())
    checkJavaClassFiles("shipped", provider { Severity.ERROR })
}
