/*
 * MIT License
 *
 * Copyright (c) 2026 Deezer
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 *
 */

package com.deezer.caupain.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.File
import javax.inject.Inject

/** Shells for which a completion script is generated and committed in the repository. */
enum class CompletionShell(val extension: String = "sh") {
    BASH,
    ZSH,
    FISH,
    POWERSHELL("ps1");

    val completionScriptFilename = "${name.lowercase()}-completion.$extension"
}

private const val HELP_FILE_NAME = "help.txt"

/**
 * Runs the CLI to dump its help message and its completion scripts in [outputDir].
 */
@CacheableTask
abstract class GenerateCliDocsTask @Inject constructor(
    private val execOperations: ExecOperations,
) : DefaultTask() {

    @get:Classpath
    abstract val classpath: ConfigurableFileCollection

    @get:Input
    abstract val mainClass: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val dir = outputDir.get().asFile
        dir.mkdirs()
        run(dir.resolve(HELP_FILE_NAME), "--help")
        for (shell in CompletionShell.entries) {
            run(
                dir.resolve(shell.completionScriptFilename),
                "--generate-completion",
                shell.name.lowercase()
            )
        }
    }

    private fun run(output: File, vararg args: String) {
        output.outputStream().use { stream ->
            execOperations.javaexec {
                classpath = this@GenerateCliDocsTask.classpath
                mainClass.set(this@GenerateCliDocsTask.mainClass)
                args(*args)
                standardOutput = stream
            }
        }
    }
}

/**
 * Common base for the tasks comparing the generated docs with the ones committed in the repository:
 * the completion scripts in [completionsDir] and the usage section of [readme].
 */
abstract class CliDocsTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val generatedDir: DirectoryProperty

    abstract val completionsDir: DirectoryProperty

    abstract val readme: RegularFileProperty

    protected fun generatedHelp(): String =
        generatedDir.get().asFile.resolve(HELP_FILE_NAME).readText()

    protected fun generatedCompletion(shell: CompletionShell): File =
        generatedDir.get().asFile.resolve(shell.completionScriptFilename)

    protected fun committedCompletion(shell: CompletionShell): File =
        completionsDir.get().asFile.resolve(shell.completionScriptFilename)

    /** Returns the README content with its usage section replaced by [help]. */
    protected fun readmeWithUsage(readmeText: String, help: String): String {
        val match = USAGE_REGEX.find(readmeText)
            ?: throw GradleException(
                "Couldn't find the usage section in ${readme.get().asFile}: expected a code " +
                    "block right after the \"## Usage\" heading"
            )
        val block = match.groups[1]!!
        return readmeText.replaceRange(block.range, help.trimEnd('\n'))
    }

    companion object {
        private val USAGE_REGEX = Regex(
            """^## Usage\s*\n```\n(.*?)\n```$""",
            setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL),
        )
    }
}

/**
 * Fails if the committed completion scripts or the README usage section are outdated.
 */
@CacheableTask
abstract class CheckCliDocsTask : CliDocsTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract override val completionsDir: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract override val readme: RegularFileProperty

    private val rootDir = project.rootDir

    @get:Input
    abstract val updateTaskPath: Property<String>

    // Only there to make the task up-to-date when nothing changed
    @get:OutputFile
    abstract val markerFile: RegularFileProperty

    @TaskAction
    fun check() {
        val outdated = buildList {
            for (shell in CompletionShell.entries) {
                val committed = committedCompletion(shell)
                if (!committed.isFile || committed.readText() != generatedCompletion(shell).readText()) {
                    add(committed)
                }
            }
            val readmeFile = readme.get().asFile
            val readmeText = readmeFile.readText()
            if (readmeWithUsage(readmeText, generatedHelp()) != readmeText) add(readmeFile)
        }
        if (outdated.isNotEmpty()) {
            throw GradleException(
                buildString {
                    appendLine("The CLI documentation is outdated, the following files need to be regenerated:")
                    for (file in outdated) appendLine("  - ${file.relativeTo(rootDir)}")
                    append("Run './gradlew ${updateTaskPath.get()}' to update them.")
                }
            )
        }
        markerFile.get().asFile.writeText("OK")
    }
}

/**
 * Updates the committed completion scripts and the README usage section.
 */
abstract class UpdateCliDocsTask : CliDocsTask() {

    @get:OutputDirectory
    abstract override val completionsDir: DirectoryProperty

    // Both read and written, so the task is never considered up-to-date
    @get:Internal
    abstract override val readme: RegularFileProperty

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun update() {
        val dir = completionsDir.get().asFile
        dir.mkdirs()
        for (shell in CompletionShell.entries) {
            generatedCompletion(shell).copyTo(committedCompletion(shell), overwrite = true)
        }
        val readmeFile = readme.get().asFile
        val readmeText = readmeFile.readText()
        val updated = readmeWithUsage(readmeText, generatedHelp())
        if (updated != readmeText) readmeFile.writeText(updated)
    }
}
