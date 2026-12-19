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
}
