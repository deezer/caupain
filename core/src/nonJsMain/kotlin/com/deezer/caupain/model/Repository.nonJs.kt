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

package com.deezer.caupain.model

import com.deezer.caupain.internal.HOME_DIR
import com.deezer.caupain.internal.uri.Uri
import com.deezer.caupain.internal.uri.toFileUri
import com.deezer.caupain.internal.uri.toLocalPath
import okio.FileSystem
import okio.Path

internal actual val SUPPORTS_LOCAL_REPOSITORY: Boolean = true

internal actual val Repository.rootPath: Path?
    get() = try {
        Uri(url).toLocalPath()
    } catch (e: IllegalArgumentException) {
        throw IllegalArgumentException("Invalid repository URI $url", e)
    }

internal actual fun isRemoteRepositoryUrl(url: String): Boolean = !Uri(url).isFile

/**
 * Creates a local [Repository] from the provided [path]
 */
public fun Repository(
    fileSystem: FileSystem,
    path: Path,
    componentFilter: ComponentFilter? = null
): Repository = Repository(
    url = path.toFileUri(fileSystem).toString(),
    componentFilter = componentFilter,
)

internal actual object DefaultMavenLocalResolver : MavenLocalResolver {

    actual override fun resolveMavenLocalRepositoryPath(): Path? =
        HOME_DIR?.div(".m2")?.div("repository")
}
