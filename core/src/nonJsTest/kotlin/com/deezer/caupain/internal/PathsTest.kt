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

import com.deezer.caupain.core.TestBuildConfig
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class PathsTest {

    @Test
    fun testHomeDir() {
        // Gradle gives the real home directory of the machine running the tests
        assertEquals(TestBuildConfig.HOME_DIR.toPath(), assertNotNull(HOME_DIR))
    }

    @Test
    fun testAbsolutePathIsUnchanged() {
        val path: Path = "/some/absolute/path".toPath()
        assertEquals(path, path.absolute(FakeFileSystem()))
    }

    @Test
    fun testRelativePathIsResolvedAgainstWorkingDirectory() {
        val fileSystem = FileSystem.SYSTEM
        val relative = "some/relative".toPath()
        assertEquals(
            fileSystem.canonicalize(".".toPath()) / relative,
            relative.absolute(fileSystem)
        )
    }
}
