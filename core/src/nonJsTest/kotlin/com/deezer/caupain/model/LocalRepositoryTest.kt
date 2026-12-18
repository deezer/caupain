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

package com.deezer.caupain.model

import com.deezer.caupain.internal.absoluteTestPath
import com.deezer.caupain.internal.uri.Uri
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalRepositoryTest {

    @Test
    fun testLocalRepositoryIsNotRemote() {
        val fileSystem = FakeFileSystem()
        val path = absoluteTestPath("/local/repo")
        fileSystem.createDirectories(path)
        val repository = Repository(fileSystem, path)
        assertFalse(repository.isRemote)
        assertEquals(path, repository.rootPath)
    }

    @Test
    fun testFileUrlRepositoryIsNotRemote() {
        assertFalse(Repository("file:///local/repo").isRemote)
    }

    @Test
    fun testHttpRepositoryIsRemote() {
        val repository = Repository("https://www.example.com/repo")
        assertTrue(repository.isRemote)
    }

    @Test
    fun testLocalRepositoryKeepsComponentFilter() {
        val filter = buildComponentFilter { include("com.example") }
        val repository = Repository(FakeFileSystem(), absoluteTestPath("/local/repo"), filter)
        assertTrue(Dependency.Library(module = "com.example:lib") in repository)
        assertFalse(Dependency.Library(module = "com.other:lib") in repository)
    }

    @Test
    fun testMavenLocal() {
        val repository = DefaultRepositories.mavenLocal
        assertFalse(repository.isRemote)
        assertNull(repository.credentials)
        assertTrue(Dependency.Library(module = "com.example:lib") in repository)
    }

    @Test
    fun testMavenLocalInDefaults() {
        assertTrue(DefaultRepositories.mavenLocal in DefaultRepositories.all)
        assertTrue(DefaultRepositories.mavenLocal in Configuration.DEFAULT_REPOSITORIES)
        assertTrue(DefaultRepositories.mavenLocal in Configuration.DEFAULT_PLUGIN_REPOSITORIES)
        // Maven local must be checked last
        assertEquals(DefaultRepositories.mavenLocal, Configuration.DEFAULT_REPOSITORIES.last())
    }

    @Test
    fun testDefaultMavenLocalResolver() {
        val path = DefaultMavenLocalResolver.resolveMavenLocalRepositoryPath()
        assertEquals(".m2/repository", path?.let { "${it.parent?.name}/${it.name}" })
    }

    @Test
    fun testUriIsFile() {
        assertTrue(Uri("file:///a").isFile)
    }
}
