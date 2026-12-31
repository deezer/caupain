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


package com.deezer.caupain.internal

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileUrisTest {

    private fun toURI(path: Path): String = assertNotNull(toFileURI(DefaultFileSystem, path))

    @Test
    fun testFileUri() {
        val uri = toURI(absoluteTestPath("/home/user/repo"))
        assertTrue(uri.startsWith("file:"))
        assertTrue(uri.endsWith("/home/user/repo"))
        assertTrue(isFileURI(uri))
    }

    @Test
    fun testOtherUrisAreNotFiles() {
        listOf("https://www.example.com/a", "some/relative/path").forEach { uri ->
            assertFalse(isFileURI(uri), uri)
            assertNull(toLocalPath(uri), uri)
        }
    }

    @Test
    fun testEscapedRoundTrip() {
        val path = absoluteTestPath("/home/us er/repo#1")
        val uri = toURI(path)
        assertTrue(uri.endsWith("/home/us%20er/repo%231"), uri)
        assertEquals(path, toLocalPath(uri))
    }

    @Test
    fun testDirectoryHasTrailingSlash() {
        val directory = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "caupain-uri-${Random.nextInt()}"
        DefaultFileSystem.createDirectory(directory)
        try {
            val uri = toURI(directory)
            assertTrue(uri.endsWith("/"), uri)
            assertEquals(directory, toLocalPath(uri))
        } finally {
            DefaultFileSystem.delete(directory)
        }
    }
}
