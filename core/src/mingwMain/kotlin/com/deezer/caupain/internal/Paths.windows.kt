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
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import okio.Path
import okio.Path.Companion.toPath
import platform.posix.getenv
import platform.windows.CSIDL_PROFILE
import platform.windows.MAX_PATH
import platform.windows.S_OK
import platform.windows.SHGetFolderPathW
import platform.windows.WCHARVar

internal actual val HOME_DIR: Path?
    get() = profileFolder() ?: envHomeDir()

/**
 * Asks the Windows shell for the user profile folder, which is more reliable than environment
 * variables (that can be missing or overridden).
 */
private fun profileFolder(): Path? = memScoped {
    val buffer = allocArray<WCHARVar>(MAX_PATH)
    if (SHGetFolderPathW(null, CSIDL_PROFILE, null, 0u, buffer) == S_OK) {
        buffer.toKString().takeIf { it.isNotEmpty() }?.toPath()
    } else {
        null
    }
}

private fun envHomeDir(): Path? = getenv("USERPROFILE")?.toKString()?.toPath()
    ?: run {
        val homeDrive = getenv("HOMEDRIVE")?.toKString()
        val homePath = getenv("HOMEPATH")?.toKString()
        if (homeDrive != null && homePath != null) (homeDrive + homePath).toPath() else null
    }
