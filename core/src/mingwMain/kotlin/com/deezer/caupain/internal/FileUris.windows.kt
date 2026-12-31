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

@file:OptIn(ExperimentalForeignApi::class)

package com.deezer.caupain.internal

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.windows.MAX_PATH
import platform.windows.PathCreateFromUrlW
import platform.windows.S_OK
import platform.windows.URL_PART_SCHEME
import platform.windows.UrlCreateFromPathW
import platform.windows.UrlGetPartW
import platform.windows.WCHARVar

// INTERNET_MAX_URL_LENGTH
private const val MAX_URL_LENGTH = 2084

internal actual fun isFileURI(uri: String): Boolean = memScoped {
    val scheme = allocArray<WCHARVar>(MAX_URL_LENGTH)
    val size = alloc<UIntVar> { value = MAX_URL_LENGTH.toUInt() }
    val parseResult = UrlGetPartW(
        pszIn = uri,
        pszOut = scheme,
        pcchOut = size.ptr,
        dwPart = URL_PART_SCHEME,
        dwFlags = 0u
    )
    parseResult == S_OK && scheme.toKString().equals("file", ignoreCase = true)
}

internal actual fun toLocalPath(fileUri: String): Path? {
    if (!isFileURI(fileUri)) return null
    return memScoped {
        val path = allocArray<WCHARVar>(MAX_PATH)
        val size = alloc<UIntVar> { value = MAX_PATH.toUInt() }
        if (PathCreateFromUrlW(fileUri, path, size.ptr, 0u) == S_OK) {
            path.toKString().toPath()
        } else {
            null
        }
    }
}

internal actual fun toFileURI(fileSystem: FileSystem, path: Path): String? {
    // UrlCreateFromPathW keeps relative paths relative, so resolve them first
    val absolutePath = path.absolute(fileSystem)
    // Same as java.io.File.toURI(): directories end with a slash
    val isDirectory = fileSystem.metadataOrNull(absolutePath)?.isDirectory == true
    val input = if (isDirectory) "$absolutePath\\" else absolutePath.toString()
    return memScoped {
        val url = allocArray<WCHARVar>(MAX_URL_LENGTH)
        val size = alloc<UIntVar> { value = MAX_URL_LENGTH.toUInt() }
        if (UrlCreateFromPathW(input, url, size.ptr, 0u) == S_OK) {
            url.toKString()
        } else {
            null
        }
    }
}

