/*
 * MIT License
 *
 * Copyright (c) 2025 Deezer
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
 */
@file:Suppress("UnusedImport")

package com.deezer.caupain.cli

import ca.gosyer.appdirs.AppDirs
import com.deezer.caupain.CaupainException
import com.deezer.caupain.CorruptedCacheException
import com.deezer.caupain.DependencyUpdateChecker
import com.deezer.caupain.DependencyVersionsReplacer
import com.deezer.caupain.GradleWrapperVersionReplacer
import com.deezer.caupain.UnavailableCacheException
import com.deezer.caupain.cli.internal.GradleWrapperPropertiesWriter
import com.deezer.caupain.cli.internal.OutputSink
import com.deezer.caupain.cli.internal.PowershellCompletionGenerator
import com.deezer.caupain.cli.internal.ZshCompletionGenerator
import com.deezer.caupain.cli.internal.path
import com.deezer.caupain.cli.internal.sink
import com.deezer.caupain.cli.model.Formatter
import com.deezer.caupain.cli.resolver.CLISelfUpdateResolver
import com.deezer.caupain.config.ConfigurationOverrides
import com.deezer.caupain.config.ConfigurationParser
import com.deezer.caupain.config.ConfigurationResolver
import com.deezer.caupain.formatting.console.ConsoleFormatter
import com.deezer.caupain.formatting.console.ConsolePrinter
import com.deezer.caupain.formatting.html.HtmlFormatter
import com.deezer.caupain.formatting.json.JsonFormatter
import com.deezer.caupain.formatting.markdown.MarkdownFormatter
import com.deezer.caupain.formatting.model.Input
import com.deezer.caupain.model.Configuration
import com.deezer.caupain.model.GradleConfiguration
import com.deezer.caupain.model.Logger
import com.deezer.caupain.model.gradle.GradleStabilityLevel
import com.deezer.caupain.resolver.SelfUpdateResolver
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.completion.CompletionGenerator.generateCompletionForCommand
import com.github.ajalt.clikt.core.Abort
import com.github.ajalt.clikt.core.PrintCompletionMessage
import com.github.ajalt.clikt.core.PrintMessage
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.installMordant
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.clikt.output.HelpFormatter
import com.github.ajalt.clikt.output.MordantMarkdownHelpFormatter
import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.groups.cooccurring
import com.github.ajalt.clikt.parameters.groups.default
import com.github.ajalt.clikt.parameters.groups.mutuallyExclusiveOptions
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.nullableFlag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.options.unique
import com.github.ajalt.clikt.parameters.options.validate
import com.github.ajalt.clikt.parameters.options.versionOption
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.mordant.animation.coroutines.CoroutineProgressTaskAnimator
import com.github.ajalt.mordant.animation.coroutines.animateInCoroutine
import com.github.ajalt.mordant.widgets.progress.marquee
import com.github.ajalt.mordant.widgets.progress.percentage
import com.github.ajalt.mordant.widgets.progress.progressBar
import com.github.ajalt.mordant.widgets.progress.progressBarContextLayout
import com.github.ajalt.mordant.widgets.progress.timeElapsed
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import kotlin.time.TimeSource
import com.deezer.caupain.config.model.Configuration as ParsedConfiguration

@Suppress(
    "LongParameterList", // Needed for dependency injection
    "TooManyFunctions", // Entry class
)
class CaupainCLI(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val parseConfiguration: (FileSystem, Path) -> ParsedConfiguration = { fs, path ->
        ConfigurationParser.parse(fs, path)
    },
    @Suppress("NoNameShadowing") // Ok to repeat here for clarity
    private val createUpdateChecker: (Configuration, GradleConfiguration?, FileSystem, CoroutineDispatcher, Logger, SelfUpdateResolver?) -> DependencyUpdateChecker = { config, gradleConfig, fs, ioDispatcher, logger, selfUpdateResolver ->
        DependencyUpdateChecker(
            configuration = config,
            gradleConfiguration = gradleConfig,
            fileSystem = fs,
            ioDispatcher = ioDispatcher,
            logger = logger,
            selfUpdateResolver = selfUpdateResolver
        )
    },
    @Suppress("NoNameShadowing") // Ok to repeat here for clarity
    private val createVersionReplacer: (GradleWrapperVersionReplacer, FileSystem, CoroutineDispatcher, CoroutineDispatcher) -> DependencyVersionsReplacer = { gradleVersionReplacer, filesystem, ioDispatcher, defaultDispatcher ->
        DependencyVersionsReplacer(
            gradleVersionReplacer = gradleVersionReplacer,
            fileSystem = filesystem,
            ioDispatcher = ioDispatcher,
            defaultDispatcher = defaultDispatcher
        )
    },
    private val appDirs: AppDirs = AppDirs { appName = "caupain" },
) : SuspendingCliktCommand(name = "caupain") {

    private val versionCatalogPaths by
    option(
        "-i",
        "--version-catalog",
        help = "Version catalog path. Use multiple times to use multiple version catalogs",
        helpTags = mapOf(HelpFormatter.Tags.DEFAULT to Configuration.DEFAULT_CATALOG_PATH.toString()),
    )
        .path(mustExist = true, canBeFile = true, canBeDir = false, fileSystem = fileSystem)
        .multiple()

    private val gradleWrapperPropertiesPath by
    option(
        "--gradle-wrapper-properties",
        help = "Gradle wrapper properties path",
        helpTags = mapOf(
            HelpFormatter.Tags.DEFAULT to ConfigurationResolver.DEFAULT_GRADLE_PROPERTIES_PATH.toString()
        )
    )
        .path(canBeFile = true, canBeDir = false, fileSystem = fileSystem)

    private val excluded by option("-e", "--excluded", help = "Excluded keys")
        .multiple()
        .unique()

    private val configurationFile by option("-c", "--config", help = "Configuration file")
        .path(canBeFile = true, canBeDir = false, fileSystem = fileSystem)
        .default("caupain.toml".toPath())

    private val policyPluginDir by option(
        "--policy-plugin-dir",
        help = "Custom policies plugin dir",
        hidden = !BuildConfig.CAN_USE_PLUGINS
    ).path(canBeFile = false, canBeDir = true, fileSystem = fileSystem)

    private val policies by option(
        "-p",
        "--policy",
        help = "Update policy (default: `stability-level`). Multiple policies can be specified by using a comma-separated list, and will be combined (a version must satisfy all policies to be accepted)."
    ).split(",")

    private val listPolicies by option("--list-policies", help = "List available policies")
        .flag()

    private val gradleStabilityLevel by option(
        help = "Gradle stability level",
        helpTags = mapOf(HelpFormatter.Tags.DEFAULT to GradleStabilityLevel.STABLE.key)
    )
        .choice(GradleStabilityLevel.entries.associateBy { it.key })

    private val outputTypes by option(
        "-t", "--output-type",
        help = "Output type",
        helpTags = mapOf(HelpFormatter.Tags.DEFAULT to ParsedConfiguration.OutputType.CONSOLE.key)
    )
        .choice(ParsedConfiguration.OutputType.entries.associateBy { it.key })
        .multiple()

    private val outputSink by option(
        "-o", "--output",
        help = "Report output path (or - if you want to ouput to standard output). If a file is specified, only used if a single output type is specified",
        helpTags = mapOf(HelpFormatter.Tags.DEFAULT to "$DEFAULT_OUTPUT_DIR/$DEFAULT_OUTPUT_BASE_NAME.(html|md|json)")
    ).sink(truncateExisting = true, fileSystem = fileSystem)

    private val multiplePathOptions by MultiplePathOptions(fileSystem).cooccurring()

    private val showVersionReferences by option(help = "Show versions references update summary in the report")
        .flag()

    private val replace by option(
        "--in-place",
        help = "Replace versions in version catalog in place"
    ).flag()

    private val releaseNoteOptions by ReleaseNoteOptions().cooccurring()

    private val cacheDir by option(
        help = "Cache directory. This is not used if --no-cache is set",
        helpTags = mapOf(HelpFormatter.Tags.DEFAULT to "user cache dir")
    ).path(canBeDir = true, canBeFile = false, fileSystem = fileSystem)

    private val doNotCache by option("--no-cache", help = "Disable HTTP cache")
        .flag()

    private val cleanCache by option("--clean-cache", help = "Clean the cache before running")
        .flag()

    private val logLevel by mutuallyExclusiveOptions(
        option("-q", "--quiet", help = "Suppress all output")
            .flag()
            .convert { LogLevel.QUIET },
        option("-v", "--verbose", help = "Verbose output")
            .flag()
            .convert { LogLevel.VERBOSE },
        option("-d", "--debug", help = "Debug output")
            .flag()
            .convert { LogLevel.DEBUG }
    ).default(LogLevel.DEFAULT)

    private val debugHttpCalls by option(
        "--debug-http-calls",
        help = "Enable debugging for HTTP calls"
    ).flag()

    private val verifyExistence by option(
        "--verify-existence",
        help = "Verify that .pom file exists before accepting version updates (warning: may slow down checks)"
    ).flag()

    private val doNotCheckSelfUpdates by option(
        "--do-not-check-self-updates",
        help = "Do not check for Caupain updates on GitHub",
    ).flag()

    private val reportUpToDate by option(
        "--report-up-to-date",
        help = "Display up-to-date dependencies in the reports",
    ).flag()

    private val timesource = TimeSource.Monotonic

    init {
        installMordant()
        context {
            helpFormatter = { ctx ->
                MordantMarkdownHelpFormatter(
                    context = ctx,
                    showDefaultValues = true,
                )
            }
        }
        completionOption()
        versionOption(BuildConfig.VERSION)
    }

    private fun completionOption() {
        registerOption(
            option(
                "--generate-completion",
                help = "Generate completion script",
                hidden = true,
                eager = true,
                metavar = "(bash|zsh|fish|powershell)"
            ).validate { shell ->
                throw PrintCompletionMessage(
                    when (shell.trim().lowercase()) {
                        "zsh" -> ZshCompletionGenerator.generateZshCompletion(context.command)

                        "powershell" ->
                            PowershellCompletionGenerator.generatePowershellCompletion(context.command)

                        else -> generateCompletionForCommand(context.command, shell)
                    }
                )
            })
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    override suspend fun run() {
        val start = timesource.markNow()

        val backgroundScope = CoroutineScope(SupervisorJob() + defaultDispatcher)
        val logger = ClicktLogger()

        val configuration = loadConfiguration()
        validateConfiguration(parsedConfiguration = configuration, logger = logger)
        val finalConfiguration = createConfiguration(configuration)
        if (finalConfiguration.policyPluginsDir != null && !BuildConfig.CAN_USE_PLUGINS) {
            echo("Policy plugins are not supported on this platform", err = true)
        } else if (
            replace
            && (finalConfiguration.versionCatalogPaths.count() > 1 || !finalConfiguration.onlyCheckStaticVersions)
        ) {
            throw ReplaceNotAvailableException()
        }

        try {
            createUpdateChecker(
                finalConfiguration,
                loadGradleConfiguration(configuration),
                fileSystem,
                ioDispatcher,
                logger,
                if (shouldNotCheckSelfUpdates(configuration)) {
                    null
                } else {
                    CLISelfUpdateResolver(
                        logger = logger,
                        ioDispatcher = ioDispatcher,
                        fileSystem = fileSystem,
                        githubToken = finalConfiguration.githubToken
                    )
                }
            ).use { updateChecker ->
                if (listPolicies) {
                    throw PrintMessage(
                        statusCode = 0,
                        message = buildString {
                            appendLine("Available policies:")
                            for (policy in updateChecker.policies) {
                                append("- ")
                                append(policy.name)
                                if (policy.description.isNullOrEmpty()) {
                                    appendLine()
                                } else {
                                    append(": ")
                                    appendLine(policy.description)
                                }
                            }
                        }
                    )
                }

                val progress = backgroundScope.createProgress(updateChecker.progress)

                val updates = updateChecker.checkForUpdates()

                val formatters = outputFormatters(configuration)
                val formatToConsole = formatters.any { it is Formatter.Console }
                if (formatToConsole) {
                    // Clear progress early to avoid sending progress to console while formatting
                    progress?.clear()
                    backgroundScope.cancel()
                }

                format(
                    input = Input(
                        updateResult = updates,
                        showVersionReferences = showVersionReferences
                                || configuration?.showVersionReferences == true
                    ),
                    formatters = formatters,
                    configuration = configuration,
                )

                if (formatToConsole) {
                    progress?.clear()
                    backgroundScope.cancel()
                }

                if (replace) {
                    val gradleWrapperPropertiesPath = ConfigurationResolver
                        .resolveGradleWrapperPropertiesPath(
                            parsedConfiguration = configuration,
                            override = gradleWrapperPropertiesPath,
                        )
                    val gradleWrapperPropertiesWriter = GradleWrapperPropertiesWriter(
                        fileSystem = fileSystem,
                        ioDispatcher = ioDispatcher,
                        gradleWrapperPropertiesPath = gradleWrapperPropertiesPath,
                    )
                    createVersionReplacer(
                        gradleWrapperPropertiesWriter,
                        fileSystem,
                        ioDispatcher,
                        defaultDispatcher
                    ).replaceVersions(
                        versionCatalogPath = finalConfiguration.versionCatalogPaths.single(),
                        updateResult = updates
                    )
                }
            }
        } catch (_: CorruptedCacheException) {
            if (logLevel > LogLevel.QUIET) {
                echo(
                    "The cache is corrupted. Try to run again with --clean-cache to refresh it",
                    err = true
                )
            }
            throw Abort()
        } catch (e: UnavailableCacheException) {
            if (logLevel > LogLevel.QUIET) {
                echo(
                    "Cache dir at ${e.cacheDir} is not available. Check your permissions, or " +
                            "try to specify another cache dir with --cache-dir or disable caching " +
                            "with --no-cache",
                    err = true
                )
            }
            throw Abort()
        } catch (e: CaupainException) {
            if (logLevel > LogLevel.QUIET) echo(e.message, err = true)
            throw Abort()
        }

        if (logLevel > LogLevel.DEFAULT) {
            start.elapsedNow().toComponents { minutes, seconds, nanoseconds ->
                val milliseconds = nanoseconds / 1_000_000
                echo(
                    buildString {
                        append("Execution time: ")
                        if (minutes > 0) append("$minutes min ")
                        append("$seconds.$milliseconds sec")
                    }
                )
            }
        }

        backgroundScope.cancel()

        throw ProgramResult(0)
    }

    private fun CoroutineScope.createProgress(progressFlow: Flow<DependencyUpdateChecker.Progress?>): CoroutineProgressTaskAnimator<String>? {
        return if (logLevel == LogLevel.DEFAULT) {
            val terminalProgress = progressBarContextLayout {
                marquee(DependencyUpdateChecker.MAX_TASK_NAME_LENGTH) { context }
                percentage()
                progressBar(width = 50)
                timeElapsed()
            }.animateInCoroutine(terminal, context = "Starting")

            launch {
                terminalProgress.execute()
            }

            launch {
                progressFlow
                    .filterNotNull()
                    .collect { progress ->
                        terminalProgress.update {
                            context = progress.taskName
                            when (progress) {
                                is DependencyUpdateChecker.Progress.Indeterminate -> {
                                    total = null
                                    completed = 0
                                }

                                is DependencyUpdateChecker.Progress.Determinate -> {
                                    total = 100
                                    completed = progress.percentage.toLong()
                                }
                            }
                        }
                    }
            }

            terminalProgress
        } else {
            null
        }
    }

    private fun createConfiguration(parsedConfiguration: ParsedConfiguration?): Configuration {
        return ConfigurationResolver.resolveConfiguration(
            parsedConfiguration = parsedConfiguration,
            overrides = ConfigurationOverrides(
                versionCatalogPaths = versionCatalogPaths,
                excludedKeys = excluded,
                policies = policies,
                policyPluginsDir = policyPluginDir,
                cacheDir = cacheDir,
                disableCache = doNotCache,
                cleanCache = cleanCache,
                debugHttpCalls = debugHttpCalls,
                gradleStabilityLevel = gradleStabilityLevel,
                searchReleaseNote = releaseNoteOptions?.searchReleaseNote,
                githubToken = releaseNoteOptions?.githubToken,
                verifyExistence = verifyExistence,
                reportUpToDateDependencies = reportUpToDate,
            ),
            defaultCacheDir = { appDirs.getUserCacheDir().toPath() },
            defaultGithubToken = { currentContext.readEnvvar("CAUPAIN_GITHUB_TOKEN") },
        )
    }

    private fun shouldNotCheckSelfUpdates(parsedConfiguration: ParsedConfiguration?): Boolean =
        doNotCheckSelfUpdates || parsedConfiguration?.doNotCheckSelfUpdates == true

    private fun validateConfiguration(
        parsedConfiguration: ParsedConfiguration?,
        logger: ClicktLogger,
    ) {
        parsedConfiguration?.validate(logger)
        if (parsedConfiguration?.policyPluginDir != null && !BuildConfig.CAN_USE_PLUGINS) {
            logger.error("Policy plugins are not supported on this platform")
        }
        if (outputTypes.count { it != ParsedConfiguration.OutputType.CONSOLE } > 1 && outputSink != null) {
            logger.warn("Output path is ignored when multiple output types are specified. Use --output-dir and --output-base-name instead.")
        }
        if (policyPluginDir != null && !BuildConfig.CAN_USE_PLUGINS) {
            logger.error("Policy plugins are not supported on this platform and will be ignored.")
        }
    }

    private suspend fun loadGradleConfiguration(parsedConfiguration: ParsedConfiguration?): GradleConfiguration? {
        return withContext(ioDispatcher) {
            ConfigurationResolver.loadGradleConfiguration(
                fileSystem = fileSystem,
                path = ConfigurationResolver.resolveGradleWrapperPropertiesPath(
                    parsedConfiguration = parsedConfiguration,
                    override = gradleWrapperPropertiesPath,
                )
            )
        }
    }

    private suspend fun loadConfiguration(): ParsedConfiguration? {
        return withContext(ioDispatcher) {
            configurationFile
                .takeIf { fileSystem.exists(it) }
                ?.let { parseConfiguration(fileSystem, it) }
        }
    }

    private fun outputFormatters(configuration: ParsedConfiguration?): List<Formatter> {
        val outputTypes = outputTypes.takeUnless { it.isEmpty() }
            ?: configuration?.outputTypes
            ?: configuration?.outputType?.let(::listOf)
            ?: listOf(ParsedConfiguration.OutputType.CONSOLE)
        return outputTypes.map { outputType ->
            when (outputType) {
                ParsedConfiguration.OutputType.CONSOLE ->
                    Formatter.Console(ConsoleFormatter(CliktConsolePrinter()))

                ParsedConfiguration.OutputType.HTML ->
                    Formatter.Html(HtmlFormatter(ioDispatcher = ioDispatcher))

                ParsedConfiguration.OutputType.MARKDOWN ->
                    Formatter.Markdown(MarkdownFormatter(ioDispatcher = ioDispatcher))

                ParsedConfiguration.OutputType.JSON ->
                    Formatter.Json(JsonFormatter(ioDispatcher = ioDispatcher))
            }
        }
    }

    private fun createOuputSink(
        dir: Path,
        baseName: String,
        outputType: ParsedConfiguration.OutputType,
        formatterTypes: List<ParsedConfiguration.OutputType>,
    ): OutputSink {
        val optionOutputSink = outputSink
        val hasSingleNonConsoleOutput =
            formatterTypes.count { it != ParsedConfiguration.OutputType.CONSOLE } == 1
        return when {
            // Standard output, used by all formatters
            optionOutputSink is OutputSink.System -> optionOutputSink

            // Only a single non-console output, so use output sink directly
            optionOutputSink != null && hasSingleNonConsoleOutput -> optionOutputSink

            // Otherwise, use outputDir and outputBaseName
            else -> {
                val extension = outputType.fileExtension
                    ?: error("Unsupported output type: $outputType")
                fileSystem.createDirectories(dir)
                val outputPath = dir / "$baseName.$extension"
                OutputSink.File(fileSystem.sink(outputPath), outputPath)
            }
        }
    }

    private suspend fun format(
        input: Input,
        formatters: List<Formatter>,
        configuration: ParsedConfiguration?,
    ) {
        val outputDir = multiplePathOptions?.outputDir
            ?: configuration?.outputDir
            ?: DEFAULT_OUTPUT_DIR.toPath()
        val outputBaseName = multiplePathOptions?.outputBaseName
            ?: configuration?.outputBaseName
            ?: DEFAULT_OUTPUT_BASE_NAME
        val formatterTypes = formatters.map { it.outputType }

        for (formatter in formatters) {
            when (formatter) {
                is Formatter.Console -> formatter.format(input)
                is Formatter.Sink -> {
                    val sink = createOuputSink(
                        dir = outputDir,
                        baseName = outputBaseName,
                        outputType = formatter.outputType,
                        formatterTypes = formatterTypes,
                    )
                    formatter.format(input, sink)
                    if (logLevel >= LogLevel.DEFAULT && sink is OutputSink.File) {
                        echo("Report generated at ${sink.path}")
                    }
                }
            }
        }
    }

    private inner class CliktConsolePrinter : ConsolePrinter {
        override fun print(message: String) {
            if (logLevel > LogLevel.QUIET) echo(message, err = false)
        }

        override fun printError(message: String) {
            if (logLevel > LogLevel.QUIET) echo(message, err = true)
        }
    }

    private inner class ClicktLogger : Logger {
        override fun debug(message: String) {
            if (logLevel >= LogLevel.DEBUG) echo(message, err = false)
        }

        override fun info(message: String) {
            if (logLevel >= LogLevel.VERBOSE) echo(message, err = false)
        }

        override fun lifecycle(message: String) {
            if (logLevel >= LogLevel.DEFAULT) echo(message, err = false)
        }

        private fun echoError(message: String, throwable: Throwable?) {
            if (logLevel <= LogLevel.QUIET) return
            if (throwable == null || logLevel < LogLevel.DEBUG) {
                echo(message, err = true)
            } else {
                echo(
                    message = buildString {
                        appendLine(message)
                        append(throwable.stackTraceToString())
                    },
                    err = true
                )
            }
        }

        override fun warn(message: String, throwable: Throwable?) {
            echoError(message, throwable)
        }

        override fun error(message: String, throwable: Throwable?) {
            echoError(message, throwable)
        }
    }

    private enum class LogLevel {
        QUIET, DEFAULT, VERBOSE, DEBUG
    }

    private class ReplaceNotAvailableException : PrintMessage(
        statusCode = 1,
        message = "Replace option cannot be used if multiple version catalogs are provided, or if checking non-static versions",
        printError = true
    )
}

private class ReleaseNoteOptions : OptionGroup() {
    val searchReleaseNote by option(
        "--search-release-notes",
        help = "Search for release notes for updated versions on GitHub",
    ).nullableFlag().required()

    val githubToken by option(
        "--github-token",
        help = "GitHub token for searching release notes. Taken from CAUPAIN_GITHUB_TOKEN environment variable if not set",
    )
}

private class MultiplePathOptions(fileSystem: FileSystem) : OptionGroup() {

    val outputDir by option(
        "--output-dir",
        help = "Report output dir. Only used if multiple output types are specified, and output is not set to standard output",
        helpTags = mapOf(HelpFormatter.Tags.DEFAULT to DEFAULT_OUTPUT_DIR)
    )
        .path(canBeFile = false, canBeDir = true, fileSystem = fileSystem)
        .required()

    val outputBaseName by option(
        "--output-base-name",
        help = "Report output base name, without extension. Only used if multiple output types are specified, and output is not set to standard output",
    ).default(DEFAULT_OUTPUT_BASE_NAME)
}

internal const val DEFAULT_OUTPUT_DIR = "build/reports"
internal const val DEFAULT_OUTPUT_BASE_NAME = "dependencies-update"
