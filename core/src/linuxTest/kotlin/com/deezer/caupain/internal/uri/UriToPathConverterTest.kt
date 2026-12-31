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
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals

class UriToPathConverterTest {

    @Test
    fun testUnixToLocalPath() {
        assertEquals("/home/user/repo".toPath(), UriToPathConverter.toLocalPath(Uri("file:///home/user/repo")))
    }

    @Test
    fun testUnixToLocalPathTrailingSlash() {
        assertEquals("/home/user/repo".toPath(), UriToPathConverter.toLocalPath(Uri("file:///home/user/repo/")))
    }

    @Test
    fun testUnixToLocalPathDecodesEscapes() {
        assertEquals("/home/my repo".toPath(), UriToPathConverter.toLocalPath(Uri("file:///home/my%20repo")))
    }

    @Test
    fun testUnixToLocalPathRejectsOtherScheme() {
        assertThrows<IllegalArgumentException> { UriToPathConverter.toLocalPath(Uri("http://www.example.com/a")) }
    }

    @Test
    fun testUnixToLocalPathRejectsRelative() {
        assertThrows<IllegalArgumentException> { UriToPathConverter.toLocalPath(Uri("a/b")) }
    }

    @Test
    fun testUnixToLocalPathRejectsAuthority() {
        assertThrows<IllegalArgumentException> { UriToPathConverter.toLocalPath(Uri("file://server/a")) }
    }

    @Test
    fun testUnixToFileUri() {
        val fileSystem = FakeFileSystem()
        fileSystem.createDirectories("/home/user/repo".toPath())
        // Directories get a trailing slash
        assertEquals(
            "file:///home/user/repo/",
            UriToPathConverter.toFileUri(fileSystem, "/home/user/repo".toPath()).toString()
        )
        // Plain (non existing) paths don't
        assertEquals(
            "file:///home/user/file.txt",
            UriToPathConverter.toFileUri(fileSystem, "/home/user/file.txt".toPath()).toString()
        )
    }

    @Test
    fun testUnixToFileUriEscapes() {
        assertEquals(
            "file:///home/my%20repo",
            UriToPathConverter.toFileUri(FakeFileSystem(), "/home/my repo".toPath()).toString()
        )
    }

    @Test
    fun testUnixRoundTrip() {
        val fileSystem = FakeFileSystem()
        val path = "/home/us er/rép o".toPath()
        assertEquals(path, UriToPathConverter.toLocalPath(UriToPathConverter.toFileUri(fileSystem, path)))
    }
}
