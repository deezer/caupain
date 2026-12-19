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

import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UriTest {

    @Test
    fun testParsing() {
        val uri = Uri("https://user@www.example.com:8080/a%20b?q=1")
        assertTrue(uri.isAbsolute())
        assertFalse(uri.isFile)
        assertEquals("user@www.example.com:8080", uri.getAuthority())
        assertEquals("/a b", uri.getPath())
        assertNull(Uri("mailto:user@example.com").getPath())
    }

    @Test
    fun testRelativeAndInvalid() {
        val uri = Uri("some/relative/path")
        assertFalse(uri.isAbsolute())
        assertFalse(uri.isFile)
        assertEquals("some/relative/path", uri.getPath())
        assertFailsWith<IllegalArgumentException> { uri.toLocalPath() }
        assertFailsWith<IllegalArgumentException> { Uri("http://exa mple.com") }
        assertFailsWith<IllegalArgumentException> { Uri("http://example.com/a").toLocalPath() }
    }

    @Test
    fun testFileRoundTrip() {
        val fileSystem = FakeFileSystem()
        val path = "/home/us er/rép o".toPath()
        fileSystem.createDirectories(path)
        val uri = path.toFileUri(fileSystem)
        assertTrue(uri.isFile)
        assertNull(uri.getAuthority())
        assertTrue(uri.toString().endsWith("/"))
        assertEquals(path, uri.toLocalPath())
    }
}
