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

package com.deezer.caupain.config.model

import com.deezer.caupain.config.serialization.ConfigurationSerializer
import com.deezer.caupain.model.Filter
import com.deezer.caupain.model.LibraryExclusion
import com.deezer.caupain.model.LibraryInclusion
import com.deezer.caupain.model.Logger
import com.deezer.caupain.model.PluginExclusion
import com.deezer.caupain.model.PluginInclusion
import com.deezer.caupain.model.gradle.GradleStabilityLevel
import kotlinx.serialization.Serializable
import okio.Path

@Serializable(ConfigurationSerializer::class)
interface Configuration {
    val repositories: List<Repository>?
    val pluginRepositories: List<Repository>?
    val versionCatalogPath: Path?
    val versionCatalogPaths: Iterable<Path>?
    val excludedKeys: Set<String>?
    val excludedLibraries: List<LibraryExclusion>?
    val excludedPlugins: List<PluginExclusion>?
    val includedKeys: Set<String>?
    val includedLibraries: List<LibraryInclusion>?
    val includedPlugins: List<PluginInclusion>?
    val filters: List<Filter>?
    val policy: String?
    val policies: Iterable<String>?
    val policyPluginDir: Path?
    val cacheDir: Path?
    val showVersionReferences: Boolean?
    val outputType: OutputType?
    val outputTypes: Set<OutputType>?
    val outputPath: Path?
    val outputDir: Path?
    val outputBaseName: String?
    val gradleWrapperPropertiesPath: Path?
    val onlyCheckStaticVersions: Boolean?
    val gradleStabilityLevel: GradleStabilityLevel?
    val checkIgnored: Boolean?
    val searchReleaseNote: Boolean?
    val githubToken: String?
    val verifyExistence: Boolean?
    val doNotCheckSelfUpdates: Boolean?
    val reportUpToDateDependencies: Boolean?

    fun validate(logger: Logger)

    /**
     * Output type.
     *
     * @property key The name of the output type, as used in the configuration file, CLI options and
     * action inputs
     * @property fileExtension The extension of the report files, or null if this output type does
     * not produce files
     */
    enum class OutputType(val key: String, val fileExtension: String? = null) {
        CONSOLE("console"),
        HTML("html", "html"),
        MARKDOWN("markdown", "md"),
        JSON("json", "json");

        companion object {
            /**
             * Returns the output type with the given [key] (ignoring case), or null if there is none.
             */
            fun fromKey(key: String): OutputType? =
                entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
        }
    }
}
