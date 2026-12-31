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

package com.deezer.caupain.internal

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

@JsModule("url")
@JsNonModule
@Suppress("RedundantSuppression")
private external object NodeUrl {

    @Suppress("UnusedPrivateProperty")
    class URL(input: String) {
        val protocol: String
        val username: String
        val password: String
        val host: String
        val pathname: String
    }

    @Suppress("UnusedParameter")
    fun fileURLToPath(url: URL): String

    @Suppress("UnusedParameter")
    fun pathToFileURL(path: String): URL
}

private val SCHEME_REGEX = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

private fun String.toURLOrNull(): NodeUrl.URL? = if (SCHEME_REGEX.containsMatchIn(this)) {
    runCatching { NodeUrl.URL(this) }.getOrNull()
} else {
    null
}

internal actual fun isFileURI(uri: String): Boolean =
    uri.toURLOrNull()?.protocol?.equals("file:", ignoreCase = true) == true

internal actual fun toLocalPath(fileUri: String): Path? =
    if (SCHEME_REGEX.containsMatchIn(fileUri)) {
        runCatching {
            NodeUrl.fileURLToPath(NodeUrl.URL(fileUri)).toPath()
        }.getOrNull()
    } else {
        null
    }

internal actual fun toFileURI(fileSystem: FileSystem, path: Path): String? {
    // Directories get a trailing slash, as on other platforms
    val suffix = if (fileSystem.metadataOrNull(path)?.isDirectory == true) "/" else ""
    return NodeUrl.pathToFileURL("$path$suffix").toString()
}
