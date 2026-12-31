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
import platform.Foundation.NSURL

internal actual fun isFileURI(uri: String): Boolean = toLocalPath(uri) != null

internal actual fun toLocalPath(fileUri: String): Path? {
    val url = NSURL.URLWithString(fileUri)?.takeIf { it.fileURL } ?: return null
    // NSURL.path silently drops these, java.io.File(URI) rejects them
    if (!url.host.isNullOrEmpty() || url.query != null || url.fragment != null) return null
    return url.path?.takeIf { it.isNotEmpty() }?.toPath()
}

internal actual fun toFileURI(fileSystem: FileSystem, path: Path): String? {
    val absolutePath = path.absolute(fileSystem)
    val isDirectory = fileSystem.metadataOrNull(absolutePath)?.isDirectory == true
    return NSURL.fileURLWithPath(absolutePath.toString(), isDirectory).absoluteString
}
