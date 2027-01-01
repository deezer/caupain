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

package com.deezer.caupain.model

import com.deezer.caupain.internal.HOME_DIR
import okio.Path

internal object MavenLocal : Repository {

    override val url: String = "file://mavenLocal"

    override val credentials: Credentials? = null

    override val isRemote: Boolean = false

    override val localPath: Path?
        get() = HOME_DIR?.div(".m2")?.div("repository")

    override fun contains(dependency: Dependency): Boolean = true
}

/**
 * Default repositories for dependency resolution.
 */
public actual object DefaultRepositories {
    /**
     * Represents the Google Maven repository.
     */
    public actual val google: Repository = CommonDefaultRepositories.google

    /**
     * Represents the Maven Central repository.
     */
    public actual val mavenCentral: Repository = CommonDefaultRepositories.mavenCentral

    /**
     * Represents the Gradle Plugin repository.
     */
    public actual val gradlePlugins: Repository = CommonDefaultRepositories.gradlePlugins

    /**
     * Represents the Maven Local repository.
     */
    public val mavenLocal: Repository = MavenLocal

    /**
     * Returns a list of all default repositories.
     */
    public actual val all: List<Repository> = listOf(
        google,
        mavenCentral,
        gradlePlugins,
        mavenLocal,
    )
}
