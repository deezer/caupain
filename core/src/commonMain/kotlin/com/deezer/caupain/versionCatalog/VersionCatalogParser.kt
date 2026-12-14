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

package com.deezer.caupain.versionCatalog

import com.deezer.caupain.internal.DefaultFileSystem
import com.deezer.caupain.internal.IODispatcher
import com.deezer.caupain.model.VersionCatalogInfo
import com.deezer.caupain.model.versionCatalog.VersionCatalog
import com.deezer.caupain.serialization.DefaultToml
import com.deezer.caupain.serialization.decodeFromPath
import dev.drewhamilton.poko.Poko
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import net.peanuuutz.tomlkt.Toml
import okio.FileSystem
import okio.Path

/**
 * Parser for a Gradle version catalog file
 */
public interface VersionCatalogParser {

    /**
     * Parses version catalog from [versionCatalogPath].
     */
    public suspend fun parse(versionCatalogPath: Path): VersionCatalogParseResult
}

/**
 * Creates a [VersionCatalogParser]
 */
public fun VersionCatalogParser(
    fileSystem: FileSystem = DefaultFileSystem,
    ioDispatcher: CoroutineDispatcher = IODispatcher
): VersionCatalogParser = DefaultVersionCatalogParser(
    fileSystem = fileSystem,
    ioDispatcher = ioDispatcher,
)

internal class DefaultVersionCatalogParser(
    private val toml: Toml = DefaultToml,
    private val fileSystem: FileSystem = DefaultFileSystem,
    private val ioDispatcher: CoroutineDispatcher = IODispatcher
) : VersionCatalogParser {

    private val parser = SupplementaryParser(fileSystem, ioDispatcher)

    override suspend fun parse(versionCatalogPath: Path): VersionCatalogParseResult =
        withContext(ioDispatcher) {
            VersionCatalogParseResult(
                versionCatalog = toml.decodeFromPath<VersionCatalog>(
                    path = versionCatalogPath,
                    fileSystem = fileSystem
                ),
                info = parser.parse(versionCatalogPath)
            )
        }
}

/**
 * Result of parsing a version catalog, containing the version catalog alongside with additional
 * info
 */
@Poko
public class VersionCatalogParseResult(
    public val versionCatalog: VersionCatalog,
    public val info: VersionCatalogInfo
) {
    internal operator fun component1(): VersionCatalog = versionCatalog
    internal operator fun component2(): VersionCatalogInfo = info
}
