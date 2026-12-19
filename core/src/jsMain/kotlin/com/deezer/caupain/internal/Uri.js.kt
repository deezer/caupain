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

private external fun decodeURIComponent(encoded: String): String

private val SCHEME_REGEX = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

internal actual class Uri private constructor(
    private val value: String,
    // Null for relative references, which the WHATWG URL class cannot represent
    private val url: NodeUrl.URL?,
) {

    actual constructor(uri: String) : this(
        value = uri,
        url = if (SCHEME_REGEX.containsMatchIn(uri)) parseUrl(uri) else null
    )

    actual fun isAbsolute(): Boolean = url != null

    actual fun getAuthority(): String? {
        if (url == null) return null
        val userInfo = listOf(url.username, url.password).dropLastWhile { it.isEmpty() }.joinToString(":")
        val authority = if (userInfo.isEmpty()) url.host else "$userInfo@${url.host}"
        return authority.ifEmpty { null }?.let(::decodeURIComponent)
    }

    actual fun getPath(): String? {
        val rawPath = when {
            url == null -> value.substringBefore('#').substringBefore('?')
            // Opaque URIs (like mailto:) have no path, as on other platforms
            !value.substringAfter(':').startsWith('/') -> return null
            else -> url.pathname
        }
        return decodeURIComponent(rawPath)
    }

    val isFileScheme: Boolean
        get() = url?.protocol == "file:"

    @Suppress("TooGenericExceptionCaught")
    fun toFilePath(): String {
        val fileUrl = requireNotNull(url) { "URI is not absolute: $this" }
        return try {
            NodeUrl.fileURLToPath(fileUrl)
        } catch (e: Throwable) {
            throw IllegalArgumentException("Not a local file URI: $this", e)
        }
    }

    override fun toString(): String = url?.toString() ?: value
}

@Suppress("TooGenericExceptionCaught")
private fun parseUrl(uri: String): NodeUrl.URL = try {
    NodeUrl.URL(uri)
} catch (e: Throwable) {
    throw IllegalArgumentException("Invalid URI: $uri", e)
}

internal actual val Uri.isFile: Boolean
    get() = isFileScheme

internal actual fun Uri.toLocalPath(): Path = toFilePath().toPath(normalize = true)

internal actual fun Path.toFileUri(fileSystem: FileSystem): Uri {
    // Directories get a trailing slash, as on other platforms
    val suffix = if (fileSystem.metadataOrNull(this)?.isDirectory == true) "/" else ""
    return Uri(NodeUrl.pathToFileURL(toString() + suffix).toString())
}
