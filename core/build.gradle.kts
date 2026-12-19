@file:OptIn(ExperimentalAbiValidation::class)

import com.strumenta.antlrkotlin.gradle.AntlrKotlinTask
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinMultiplatform
import com.vanniktech.maven.publish.SourcesJar
import dev.detekt.gradle.Detekt
import org.jetbrains.dokka.gradle.engine.parameters.VisibilityModifier
import org.jetbrains.dokka.gradle.tasks.DokkaGeneratePublicationTask
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlinx.serialization)
    alias(libs.plugins.kotlinx.atomicfu)
    alias(libs.plugins.dokka)
    alias(libs.plugins.antlr.kotlin)
    alias(libs.plugins.tapmoc)
    alias(libs.plugins.kotlinx.kover)
    alias(libs.plugins.vanniktech.maven.publish)
    alias(libs.plugins.dependency.guard)
    alias(libs.plugins.cashapp.burst)
    alias(libs.plugins.mokkery)
    alias(libs.plugins.poko)
    alias(libs.plugins.testkit.support)
    alias(libs.plugins.build.config)
}

dependencies {
    "detektPlugins"(libs.detekt.libraries)
}

tapmoc {
    gradle(libs.versions.gradle.min.version.get())
}

fun KotlinNativeTarget.addLinuxLinkerOptions() {
    binaries {
        getTest(NativeBuildType.DEBUG).apply {
            linkerOpts.add("--allow-multiple-definition")
        }
    }
}

kotlin {
    explicitApi()
    compilerOptions.freeCompilerArgs.addAll(
        "-Xexpect-actual-classes",
    )

    sourceSets {
        macosArm64()
        mingwX64()
        linuxX64 { addLinuxLinkerOptions() }
        linuxArm64 { addLinuxLinkerOptions() }
        jvm()
        js {
            nodejs()
        }

        applyDefaultHierarchyTemplate()

        commonMain {
            kotlin {
                srcDir(layout.buildDirectory.dir("generated-src/antlr"))
            }
            dependencies {
                implementation(libs.kotlinx.serialization.xml)
                implementation(libs.kotlinx.serialization.xml.io)
                implementation(libs.kotlinx.serialization.toml)
                implementation(libs.kotlinx.serialization.json.io)
                api(libs.okio)
                implementation(libs.bundles.ktor)
                api(libs.ktor.client.core)
                implementation(libs.bundles.ktor.serialization)
                implementation(libs.xmlutil.core.io)
                implementation(libs.kotlinx.io.okio)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.html)
                implementation(libs.semver)
                implementation(libs.antlr.kotlin.runtime)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.serialization.json.okio)
                implementation(projects.tools)
            }
        }
        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.okio.fake.filesystem)
                implementation(libs.ktor.client.mock)
                implementation(libs.kotlinx.coroutines.test)
                compileOnly(libs.jetbrains.annotations)
                implementation(libs.bundles.ktor.test.server)
                implementation(libs.ktor.client.cio)
            }
        }
        val nonJsMain = create("nonJsMain") {
            dependsOn(commonMain.get())
        }
        val nonJsTest = create("nonJsTest") {
            dependsOn(commonTest.get())
        }
        nativeMain.get().dependsOn(nonJsMain)
        nativeTest.get().dependsOn(nonJsTest)
        val nonWindowsMain = create("nonWindowsMain") {
            dependsOn(nativeMain.get())
        }
        val nonWindowsTest = create("nonWindowsTest") {
            dependsOn(nativeTest.get())
        }
        val unixMain = create("unixMain") {
            dependsOn(nativeMain.get())
        }
        val unixTest = create("unixTest") {
            dependsOn(nativeTest.get())
        }
        jvmMain {
            dependsOn(nonJsMain)
            dependencies {
                implementation(libs.slf4j.nop)
                implementation(libs.ktor.client.okhttp)
            }
        }
        jvmTest {
            dependsOn(nonJsTest)
            dependencies {
                implementation(libs.kotlin.test.junit)
                implementation(libs.junit)
            }
        }
        macosMain {
            dependsOn(nonWindowsMain)
            dependsOn(unixMain)
            dependencies {
                implementation(libs.ktor.client.darwin)
            }
        }
        macosTest.get().dependsOn(nonWindowsTest)
        mingwMain {
            dependencies {
                implementation(libs.ktor.client.winhttp)
            }
        }
        linuxMain {
            dependsOn(nonWindowsMain)
            dependsOn(unixMain)
            dependencies {
                implementation(libs.ktor.client.curl)
            }
        }
        linuxTest.get().apply { 
            dependsOn(nonWindowsTest)
            dependsOn(unixTest)
        }
        jsMain {
            dependencies {
                implementation(libs.ktor.client.js)
                implementation(libs.okio.node.filesystem)
            }
        }
    }

    abiValidation {
        filters.exclude.byNames.add("com.deezer.caupain.antlr.**")
    }
}

val generateKotlinGrammarSource = tasks.register<AntlrKotlinTask>("generateKotlinGrammarSource") {
    dependsOn("cleanGenerateKotlinGrammarSource")
    source = fileTree(layout.projectDirectory.dir("src/antlr")) {
        include("**/*.g4")
    }
    packageName = "com.deezer.caupain.antlr"
    arguments = listOf("-visitor")
    outputDirectory = layout
        .buildDirectory
        .dir("generated-src/antlr/${packageName!!.replace(".", "/")}")
        .get()
        .asFile
}
tasks.withType<KotlinCompilationTask<*>> {
    dependsOn(generateKotlinGrammarSource)
}
tasks
    .matching { it.name.endsWith("SourcesJar", ignoreCase = true) }
    .configureEach { dependsOn(generateKotlinGrammarSource) }
tasks.withType<Detekt> {
    dependsOn(generateKotlinGrammarSource)
    exclude("**/antlr/**")
}

buildConfig {
    buildConfigField("SUPPORTS_MAVEN_LOCAL", expect(true))
    sourceSets.named("jsMain") {
        buildConfigField("SUPPORTS_MAVEN_LOCAL", false)
    }
    // Real home directory of the build machine, to check the platform-specific home dir lookups
    sourceSets.named("nonJsTest") {
        className("TestBuildConfig")
        buildConfigField("HOME_DIR", providers.systemProperty("user.home").get())
    }
    useKotlinOutput()
}

kover {
    reports {
        filters {
            excludes {
                classes("com.deezer.caupain.antlr.*")
            }
        }
    }
}

detekt {
    config.from(rootProject.layout.projectDirectory.file("code-quality/detekt-core.yml"))
}

dokka {
    dokkaSourceSets.configureEach {
        documentedVisibilities(VisibilityModifier.Public)
        suppressedFiles.from(project.layout.buildDirectory.dir("generated-src"))
        // Link the types of the public API that come from other libraries to their documentation
        externalDocumentationLinks.register("okio") {
            url("https://lysine.dev/okio/3.x/")
        }
        externalDocumentationLinks.register("kotlinx.coroutines") {
            url("https://kotlinlang.org/api/kotlinx.coroutines/")
        }
        externalDocumentationLinks.register("kotlinx.serialization") {
            url("https://kotlinlang.org/api/kotlinx.serialization/")
        }
        externalDocumentationLinks.register("ktor") {
            url("https://api.ktor.io/")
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
tasks.withType<DokkaGeneratePublicationTask> {
    mustRunAfter("fixKMPMetadata")
}

dependencyGuard {
    configuration("jvmMainCompileClasspath")
    configuration("jvmMainRuntimeClasspath")
    configuration("metadataCommonMainCompileClasspath")
    configuration("metadataNativeMainCompileClasspath")
}

val fromForkedPullRequest = providers
    .gradleProperty("fromForkedPullRequest")
    .map { it.toBoolean() }

mavenPublishing {
    configure(
        KotlinMultiplatform(
            javadocJar = JavadocJar.Dokka("dokkaGeneratePublicationHtml"),
            sourcesJar = SourcesJar.Sources()
        )
    )
    publishToMavenCentral(automaticRelease = true)
    if (!fromForkedPullRequest.getOrElse(false)) {
        // Do not sign if the build is from a forked PR because secrets are not available
        signAllPublications()
    }
    pom {
        name = "Caupain core library"
        description =
            "Dependency update check for Gradle version catalog. This is the core library " +
                    "used by the CLI tool and the Gradle plugin."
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

tasks.register("testAll") {
    dependsOn(tasks.withType<Test>(), tasks.withType<KotlinNativeTest>())
}
