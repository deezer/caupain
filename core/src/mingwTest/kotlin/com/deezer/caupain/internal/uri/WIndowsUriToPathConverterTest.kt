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

package com.deezer.caupain.internal.uri

import com.deezer.caupain.assertThrows
import com.deezer.caupain.internal.Uri
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals

class WIndowsUriToPathConverterTest {

    @Test
    fun testWindowsToLocalPath() = with(UriToPathConverter) {
        assertEquals(
            "C:\\Users\\user\\repo".toPath(),
            Uri("file:///C:/Users/user/repo").toLocalPath()
        )
    }

    @Test
    fun testWindowsToLocalPathUnc() = with(UriToPathConverter) {
        assertEquals(
            "\\\\server\\share\\repo".toPath(),
            Uri("file://server/share/repo").toLocalPath()
        )
    }

    @Test
    fun testWindowsToLocalPathRejectsOtherScheme() = with(UriToPathConverter) {
        assertThrows<IllegalArgumentException> { Uri("http://www.example.com/a").toLocalPath() }
    }

    @Test
    fun testWindowsToFileUri() = with(UriToPathConverter) {
        val fileSystem = FakeFileSystem()
        assertEquals(
            "file:/C:/Users/user/repo",
            "C:\\Users\\user\\repo".toPath().toFileUri(fileSystem).toString()
        )
    }
}
