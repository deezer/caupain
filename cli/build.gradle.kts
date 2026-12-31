@file:OptIn(ExperimentalKotlinGradlePluginApi::class)

import com.deezer.caupain.BUILD_TARGETS
import com.deezer.caupain.fullArchName
import com.deezer.caupain.getFilePath
import com.deezer.caupain.getOutFileName
import com.deezer.caupain.rename
import com.deezer.caupain.tasks.CheckCliDocsTask
import com.deezer.caupain.tasks.CreateChocolateyFilesTask
import com.deezer.caupain.tasks.GenerateCliDocsTask
import com.deezer.caupain.tasks.RenameCurrentBinaryTask
import com.deezer.caupain.tasks.UpdateCliDocsTask
import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import com.netflix.gradle.plugins.deb.Deb
import com.netflix.gradle.plugins.packaging.ProjectPackagingExtension
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.konan.target.Architecture
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.HostManager
import org.redline_rpm.header.Os

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlinx.serialization)
    alias(libs.plugins.mokkery)
    alias(libs.plugins.tapmoc)
    alias(libs.plugins.build.config)
    alias(libs.plugins.netflix.nebula.ospackage)
    alias(libs.plugins.dependency.guard)
    alias(libs.plugins.shadow)
}

fun org.jetbrains.kotlin.gradle.plugin.mpp.NativeBinary.addLinuxLinkerOpts() {
    linkerOpts.add("--allow-multiple-definition")
    // The platform.posix klib always links -lcrypt (and others) even when no symbol is used.
    // Only record the libraries the binary actually needs, so it doesn't depend on libcrypt.so.1.
    linkerOpts.add("--as-needed")
    // Lets packagers (e.g. Homebrew) point the binary at their own shared libraries, like libz,
    // with -Pcaupain.linux.rpath=<dir>[:<dir>...]
    providers.gradleProperty("caupain.linux.rpath").orNull?.let { rpath ->
        linkerOpts.addAll(listOf("-rpath", rpath))
    }
}

fun KotlinNativeTarget.configureTarget() {
    binaries {
        executable(listOf(NativeBuildType.RELEASE)) {
            entryPoint = "main"
            baseName = "caupain"
            if (konanTarget.family == Family.LINUX) addLinuxLinkerOpts()
        }
        getTest(NativeBuildType.DEBUG).apply {
            if (konanTarget.family == Family.LINUX) addLinuxLinkerOpts()
        }
    }
}

tapmoc {
    java(17)
    kotlin(libs.versions.kotlin.get())
}

kotlin {
    compilerOptions.freeCompilerArgs.add("-Xexpect-actual-classes")

    sourceSets {
        macosArm64 { configureTarget() }
        mingwX64 { configureTarget() }
        linuxX64 { configureTarget() }
        linuxArm64 { configureTarget() }

        applyDefaultHierarchyTemplate()

        jvm {
            binaries {
                executable {
                    mainClass = "com.deezer.caupain.cli.JvmMainKt"
                    applicationName = "caupain"
                }
            }
        }

        commonMain {
            dependencies {
                implementation(libs.kotlinx.serialization.toml)
                implementation(libs.kotlinx.serialization.properties)
                implementation(libs.bundles.clikt)
                implementation(libs.kotlinx.coroutines.core)
                implementation(projects.core)
                implementation(projects.cliConfig)
                implementation(libs.app.dirs)
                implementation(libs.kotlinx.io.okio)
                implementation(projects.tools)
            }
        }
        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.okio.fake.filesystem)
                implementation(libs.kotlinx.coroutines.test)
                compileOnly(libs.jetbrains.annotations)
                implementation(libs.ktor.client.mock)
                implementation(libs.ktor.client.content.negociation)
                implementation(libs.ktor.serialization.kotlinx.json)
            }
        }
        val nonLinuxOrMacTest = create("nonLinuxOrMacTest") {
            dependsOn(commonTest.get())
        }
        jvmTest {
            dependsOn(nonLinuxOrMacTest)
            dependencies {
                implementation(libs.test.parameter.injector)
            }
        }
        mingwTest.get().dependsOn(nonLinuxOrMacTest)
    }
}

val shadowJar = tasks.named<ShadowJar>("shadowJar") {
    // Service files must all reach the merging transformer
    filesMatching("META-INF/services/**") { duplicatesStrategy = DuplicatesStrategy.INCLUDE }
    mergeServiceFiles()
    manifest { attributes("Main-Class" to "com.deezer.caupain.cli.JvmMainKt") }
    minimize {
        r8 {
            // External policy JARs link against these at runtime
            keepRules.add("-keep class com.deezer.caupain.** { *; }")
            keepRules.add("-keep class kotlin.** { *; }")
            // Accessed from native code
            keepRules.add("-keep class com.sun.jna.** { *; }")
            keepRules.add("-keep class * implements com.sun.jna.** { *; }")
            // Optional TLS providers referenced by OkHttp
            keepRules.add("-dontwarn org.bouncycastle.**")
            keepRules.add("-dontwarn org.conscrypt.**")
            keepRules.add("-dontwarn org.openjsse.**")
        }
    }
}

// The JVM distribution ships the minimized jar in place of all the jars it was built from
extensions.configure<DistributionContainer> {
    matching { it.name == "jvm" }.configureEach {
        contents {
            // Also applies to the child spec below, hence the exception for the minimized jar
            exclude { it.name.endsWith(".jar") && !it.name.endsWith("-all.jar") }
            into("lib") { from(shadowJar) }
        }
    }
}

tasks
    .withType<CreateStartScripts>()
    .matching { it.name == "startScriptsForJvm" }
    .configureEach { classpath = files(shadowJar) }

buildConfig {
    buildConfigField("VERSION", version.toString())
    buildConfigField("CAN_USE_PLUGINS", expect(false))
    sourceSets.named("jvmMain") {
        buildConfigField("CAN_USE_PLUGINS", true)
    }

    useKotlinOutput()
}

dependencyGuard {
    configuration("jvmMainCompileClasspath")
    configuration("jvmMainRuntimeClasspath")
    configuration("metadataCommonMainCompileClasspath")
    configuration("metadataNativeMainCompileClasspath")
}

ospackage {
    packageName = "caupain"
    packageGroup = "devel"
    maintainer = "Deezer <androidteam@deezer.com>"
    distribution = "stable"
    packageDescription = "CLI tool to manage Gradle version catalog updates"
    url = "https://github.com/deezer/caupain"
    release = "1"
    os = Os.LINUX

    into("/usr")

    // Bash completion
    from(layout.projectDirectory.file("completions/bash-completion.sh")) {
        into("share/bash-completion/completions")
        rename("caupain")
        filePermissions {
            user {
                read = true
                write = true
            }
            group.read = true
            other.read = true
        }
    }
    // Zsh completion
    from(layout.projectDirectory.file("completions/zsh-completion.sh")) {
        into("share/zsh/vendor-completions")
        rename("_caupain")
        filePermissions {
            user {
                read = true
                write = true
            }
            group.read = true
            other.read = true
        }
    }
    // Fish completion
    from(layout.projectDirectory.file("completions/fish-completion.sh")) {
        into("share/fish/vendor_completions.d")
        rename("caupain.fish")
        filePermissions {
            user {
                read = true
                write = true
            }
            group.read = true
            other.read = true
        }
    }
}

fun ProjectPackagingExtension.from(sourcePath: Any, configure: CopySpec.() -> Unit) {
    from(sourcePath, closureOf(configure))
}

val buildAllDebs = tasks.register("buildAllDebs")
val linuxTargets = BUILD_TARGETS.filter { it.family == Family.LINUX }
for (target in linuxTargets) {
    val buildLinuxBinariesTask = tasks.named("${target.fullArchName}Binaries")
    val buildDebTask = tasks.register<Deb>("build${target.fullArchName}Deb") {
        dependsOn(buildLinuxBinariesTask)
        archStr = if (target.architecture == Architecture.ARM64) "arm64" else "amd64"
        from(layout.buildDirectory.dir("bin/${target.fullArchName}/releaseExecutable/caupain.kexe")) {
            into("/usr/bin")
            rename("caupain")
            filePermissions {
                user {
                    read = true
                    write = true
                    execute = true
                }
                group {
                    read = true
                    execute = true
                }
                other {
                    read = true
                    execute = true
                }
            }
        }
    }
    buildAllDebs {
        dependsOn(buildDebTask)
    }
}

val createChocolateyFilesTask = tasks.register<CreateChocolateyFilesTask>("createChocolateyFiles") {
    id = "caupain"
    title = "Caupain"
    authors = "Deezer"
    summary = "CLI tool to manage Gradle version catalog updates"
    descriptionFile = project.layout.projectDirectory.file("chocolatey/description.md")
    tags.addAll("gradle", "dependencies")
    repositoryUrl = "https://github.com/deezer/caupain"
    licenseUrl = "https://opensource.org/license/mit"
}
tasks.register<Copy>("buildChoco") {
    dependsOn("mingwX64Binaries", createChocolateyFilesTask)
    into(layout.buildDirectory.dir("distributions/chocolatey/tools"))
    from(layout.buildDirectory.dir("bin/mingwX64/releaseExecutable/caupain.exe")) {
        into("bin")
    }
    // PowerShell completion, not shimmed by Chocolatey and to be dot-sourced from the user's profile
    from(layout.projectDirectory.file("completions/powershell-completion.ps1")) {
        into("completions")
        rename("caupain.ps1")
    }
}

val renameCurrentBinaryTask = tasks.register<RenameCurrentBinaryTask>("renameCurrentArchBinary")
tasks.register("buildCurrentArchBinary") {
    dependsOn(HostManager.host.let { "${it.fullArchName}Binaries" })
    finalizedBy(renameCurrentBinaryTask)
}

val runJvm = tasks.named<JavaExec>("runJvm") {
    workingDir = rootProject.projectDir
}

// CLI docs (completion scripts and README usage section) validation, in the same fashion as ABI validation
val generateCliDocs = tasks.register<GenerateCliDocsTask>("generateCliDocs") {
    description = "Generates the CLI help message and completion scripts"
    // Same setup as the run task. Its properties are read directly, mapping the task provider
    // would make this task depend on it (and actually run the CLI)
    classpath.from(runJvm.get().classpath)
    mainClass = runJvm.get().mainClass
    outputDir = layout.buildDirectory.dir("cli-docs")
}
val updateCliDocs = tasks.register<UpdateCliDocsTask>("updateCliDocs") {
    group = "documentation"
    description = "Updates the completion scripts and the README usage section"
    generatedDir = generateCliDocs.flatMap { it.outputDir }
    completionsDir = layout.projectDirectory.dir("completions")
    readme = layout.projectDirectory.file("README.md")
}
val checkCliDocs = tasks.register<CheckCliDocsTask>("checkCliDocs") {
    group = "verification"
    description = "Checks that the completion scripts and the README usage section are up-to-date"
    generatedDir = generateCliDocs.flatMap { it.outputDir }
    completionsDir = layout.projectDirectory.dir("completions")
    readme = layout.projectDirectory.file("README.md")
    // Plain string, mapping the task provider would make this task depend on it
    updateTaskPath = "${project.path}:${updateCliDocs.name}"
    markerFile = layout.buildDirectory.file("cli-docs-check/marker")
}
tasks.named("check") {
    dependsOn(checkCliDocs)
}

val zipAndCopyTasks = BUILD_TARGETS.map { target ->
    tasks.register<Zip>("${target.fullArchName}ZipAndCopyBinary") {
        from(project.layout.buildDirectory.file("bin/${target.getFilePath("caupain")}"))
        rename { target.getOutFileName("caupain") }
        useFileSystemPermissions()
        isPreserveFileTimestamps = true
        destinationDirectory.set(project.layout.buildDirectory.dir("bin/zip"))
        archiveFileName.set("caupain-$version-${target.fullArchName}.zip")
        dependsOn("${target.fullArchName}Binaries")
    }
}
val zipAndCopyBinaries = tasks.register("zipAndCopyBinaries") {
    dependsOn(zipAndCopyTasks)
}
tasks.register("assembleAll") {
    dependsOn(zipAndCopyBinaries, "jvmDistZip")
}
