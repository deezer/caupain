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

package com.deezer.caupain.internal.uri

import com.deezer.caupain.assertThrows
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UriToPathConverterTest {

    @Test
    fun testUriParsing() {
        val uri = Uri("https://user@www.example.com:8080/a/b?q=1")
        assertEquals("https", uri.scheme)
        assertEquals("www.example.com", uri.host)
        assertEquals("/a/b", uri.path)
        assertFalse(uri.isFile)
        assertTrue(uri.isAbsolute)
    }

    @Test
    fun testFileUri() {
        val uri = Uri("file:///home/user/repo")
        assertTrue(uri.isFile)
        assertNull(uri.host)
        assertEquals("/home/user/repo", uri.path)
    }

    @Test
    fun testFragmentsAreRejected() {
        assertThrows<IllegalArgumentException> { Uri("file:///home/user/repo#frag") }
    }

    @Test
    fun testRelativeUriIsNotFile() {
        val uri = Uri("some/relative/path")
        assertFalse(uri.isFile)
        assertFalse(uri.isAbsolute)
    }

    @Test
    fun testInvalidUri() {
        assertThrows<IllegalArgumentException> { Uri("http://exa mple.com") }
    }

    @Test
    fun testUnixToLocalPath() = with(UnixUriToPathConverter) {
        assertEquals("/home/user/repo".toPath(), Uri("file:///home/user/repo").toLocalPath())
    }

    @Test
    fun testUnixToLocalPathTrailingSlash() = with(UnixUriToPathConverter) {
        assertEquals("/home/user/repo".toPath(), Uri("file:///home/user/repo/").toLocalPath())
    }

    @Test
    fun testUnixToLocalPathDecodesEscapes() = with(UnixUriToPathConverter) {
        assertEquals("/home/my repo".toPath(), Uri("file:///home/my%20repo").toLocalPath())
    }

    @Test
    fun testUnixToLocalPathRejectsOtherScheme() = with(UnixUriToPathConverter) {
        assertThrows<IllegalArgumentException> { Uri("http://www.example.com/a").toLocalPath() }
    }

    @Test
    fun testUnixToLocalPathRejectsRelative() = with(UnixUriToPathConverter) {
        assertThrows<IllegalArgumentException> { Uri("a/b").toLocalPath() }
    }

    @Test
    fun testUnixToLocalPathRejectsAuthority() = with(UnixUriToPathConverter) {
        assertThrows<IllegalArgumentException> { Uri("file://server/a").toLocalPath() }
    }

    @Test
    fun testUnixToFileUri() = with(UnixUriToPathConverter) {
        val fileSystem = FakeFileSystem()
        fileSystem.createDirectories("/home/user/repo".toPath())
        // Directories get a trailing slash
        assertEquals(
            "file:/home/user/repo/",
            "/home/user/repo".toPath().toFileUri(fileSystem).toString()
        )
        // Plain (non existing) paths don't
        assertEquals(
            "file:/home/user/file.txt",
            "/home/user/file.txt".toPath().toFileUri(fileSystem).toString()
        )
    }

    @Test
    fun testUnixToFileUriEscapes() = with(UnixUriToPathConverter) {
        assertEquals(
            "file:/home/my%20repo",
            "/home/my repo".toPath().toFileUri(FakeFileSystem()).toString()
        )
    }

    @Test
    fun testUnixRoundTrip() = with(UnixUriToPathConverter) {
        val fileSystem = FakeFileSystem()
        val path = "/home/us er/rép o".toPath()
        assertEquals(path, path.toFileUri(fileSystem).toLocalPath())
    }

    @Test
    fun testWindowsToLocalPath() = with(WindowsUriToPathConverter) {
        assertEquals("C:\\Users\\user\\repo".toPath(), Uri("file:///C:/Users/user/repo").toLocalPath())
    }

    @Test
    fun testWindowsToLocalPathUnc() = with(WindowsUriToPathConverter) {
        assertEquals("\\\\server\\share\\repo".toPath(), Uri("file://server/share/repo").toLocalPath())
    }

    @Test
    fun testWindowsToLocalPathRejectsOtherScheme() = with(WindowsUriToPathConverter) {
        assertThrows<IllegalArgumentException> { Uri("http://www.example.com/a").toLocalPath() }
    }

    @Test
    fun testWindowsToFileUri() = with(WindowsUriToPathConverter) {
        val fileSystem = FakeFileSystem()
        assertEquals(
            "file:/C:/Users/user/repo",
            "C:\\Users\\user\\repo".toPath().toFileUri(fileSystem).toString()
        )
    }
}
