import com.deezer.caupain.tasks.FixKMPMetadata
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import dev.detekt.gradle.report.ReportMergeTask
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.tasks.KotlinCompileTool

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlinx.serialization) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.detekt)
    alias(libs.plugins.changelog)
    alias(libs.plugins.dependency.guard) apply false
    alias(libs.plugins.vanniktech.maven.publish) apply false
}

val currentVersion = "1.13.0"

val isSnapshot = project.findProperty("isSnapshot")?.toString().toBoolean()
val isRelease = project.findProperty("isRelease")?.toString().toBoolean()
val versionSuffix = project.findProperty("versionSuffix")?.toString()
val isCI = System.getenv("CI").toBoolean()
version = buildString {
    append(currentVersion)
    if (!isRelease && (isSnapshot || !isCI)) append(".0")
    if (!versionSuffix.isNullOrBlank()) append("-$versionSuffix")
    if (!isRelease && (isSnapshot || !isCI)) append("-SNAPSHOT")
}

changelog {
    version.set(currentVersion)
    outputFile.set(layout.buildDirectory.file("release-notes.md"))
}

val mergeDetektReports = tasks.register<ReportMergeTask>("mergeDetektReports") {
    output = layout.buildDirectory.file("reports/detekt/merged.sarif")
}

subprojects {
    group = "com.deezer.caupain"
    version = rootProject.version

    if (name != "core-compat") {
        apply(plugin = "dev.detekt")

        extensions.configure<DetektExtension> {
            config.from(rootProject.layout.projectDirectory.file("code-quality/detekt.yml"))
            basePath.set(rootDir.absoluteFile)
            buildUponDefaultConfig = true
        }
        val detektAll = tasks.register("detektAll") {
            group = "verification"
            description = "Run detekt analysis for all targets"
        }
        tasks.withType<Detekt> {
            if (!name.contains("test", ignoreCase = true)) {
                detektAll {
                    dependsOn(this@withType)
                }
                mergeDetektReports {
                    input.from(this@withType.reports.sarif.outputLocation)
                }
                finalizedBy(mergeDetektReports)
            }
            reports.sarif.required = true
        }
        afterEvaluate {
            tasks.named("check") {
                dependsOn(detektAll)
            }
        }
    }

    // Tapmoc restricts the language and API versions of all compilations to the one supported by the minimum
    // Gradle version. This only matters for shipped code: test code can use the latest ones (test libraries may
    // need them).
    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        if (name.contains("Test")) {
            compilerOptions {
                languageVersion.set(KotlinVersion.DEFAULT)
                apiVersion.set(KotlinVersion.DEFAULT)
            }
        }
    }

    // Modules bundled in the Gradle plugin: the API (stdlib) version is limited by the one embedded in the minimum
    // Gradle version (set through Tapmoc), but the language version can be higher as it only affects syntax
    if (name in setOf("core", "tools", "gradle-plugin")) {
        tasks.withType<KotlinCompilationTask<*>>().configureEach {
            if (!name.contains("Test")) {
                compilerOptions.languageVersion.set(KotlinVersion.KOTLIN_2_5)
            }
        }
    }
    val fixKMPMetadata = tasks.register<FixKMPMetadata>("fixKMPMetadata")
    tasks.withType<KotlinCompileTool> {
        if (name.startsWith("compile") && name.endsWith("MainKotlinMetadata")) {
            finalizedBy(fixKMPMetadata)
            fixKMPMetadata.configure {
                compileOutputs.from(this@withType.outputs.files)
            }
        }
    }
    tasks.withType<Jar> {
        if (name == "allMetadataJar") {
            mustRunAfter(fixKMPMetadata)
        }
    }
    tasks.matching { it.name == "assembleKotlinArchive" }.configureEach {
        mustRunAfter(fixKMPMetadata)
    }
    tasks.matching {
        it.name.startsWith("exportCommonSourceSetsMetadataLocationsFor")
    }.configureEach {
        mustRunAfter(fixKMPMetadata)
    }
}
