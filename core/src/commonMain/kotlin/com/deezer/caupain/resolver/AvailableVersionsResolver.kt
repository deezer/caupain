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

package com.deezer.caupain.resolver

import com.deezer.caupain.internal.DefaultFileSystem
import com.deezer.caupain.internal.HttpException
import com.deezer.caupain.internal.IODispatcher
import com.deezer.caupain.internal.mapError
import com.deezer.caupain.model.DefaultMavenLocalResolver
import com.deezer.caupain.model.Dependency
import com.deezer.caupain.model.GradleDependencyVersion
import com.deezer.caupain.model.MavenLocalResolver
import com.deezer.caupain.model.Repository
import com.deezer.caupain.model.group
import com.deezer.caupain.model.maven.Metadata
import com.deezer.caupain.model.maven.Versioning
import com.deezer.caupain.model.name
import com.deezer.caupain.model.retrieveResource
import com.deezer.caupain.serialization.xml.DefaultXml
import dev.drewhamilton.poko.Poko
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.serialization
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okio.FileNotFoundException
import okio.FileSystem

/**
 * Allows to find all available versions for a specific dependency
 */
public interface AvailableVersionsResolver : AutoCloseable {

    /**
     * Returns all available versions
     */
    public suspend fun getAvailableVersions(
        request: DependencyRequest
    ): Result<AvailableVersions>
}

/**
 * Creates a new [AvailableVersionsResolver].
 */
public fun AvailableVersionsResolver(
    fileSystem: FileSystem = DefaultFileSystem,
    ioDispatcher: CoroutineDispatcher = IODispatcher,
    mavenLocalResolver: MavenLocalResolver = DefaultMavenLocalResolver,
): AvailableVersionsResolver = DefaultAvailableVersionsResolver(
    fileSystem = fileSystem,
    ioDispatcher = ioDispatcher,
    mavenLocalResolver = mavenLocalResolver,
    manageHttpClient = true,
)

internal class DefaultAvailableVersionsResolver(
    private val fileSystem: FileSystem,
    private val httpClient: HttpClient = HttpClient {
        install(ContentNegotiation) {
            serialization(ContentType.Any, DefaultXml)
        }
        install(HttpRequestRetry) {
            retryOnException(maxRetries = 3, retryOnTimeout = true)
            exponentialDelay(baseDelayMs = 500)
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 10_000
        }
    },
    private val ioDispatcher: CoroutineDispatcher,
    private val mavenLocalResolver: MavenLocalResolver,
    private val manageHttpClient: Boolean = false,
) : AvailableVersionsResolver {

    override suspend fun getAvailableVersions(request: DependencyRequest): Result<AvailableVersions> {
        val group = request.dependency.group
        val name = request.dependency.name
        if (group == null || name == null) {
            return Result.failure(InvalidDependencyException(group, name))
        }
        return withContext(ioDispatcher) {
            retrieveMetadata(
                repository = request.repository,
                group = group,
                name = name,
                metadataFileName = "maven-metadata.xml"
            )
                .recoverCatching { e ->
                    if (e is FileNotFoundException && !request.repository.isRemote) {
                        retrieveMetadata(
                            repository = request.repository,
                            group = group,
                            name = name,
                            metadataFileName = "maven-metadata-local.xml"
                        ).getOrThrow()
                    } else {
                        throw e
                    }
                }
                .map { versioning ->
                    AvailableVersions(
                        versions = versioning.versions.map { it.version },
                        latest = versioning.latest,
                        release = versioning.release,
                    )
                }
                .mapError { error ->
                    if (
                        error is HttpException
                        && error.status == HttpStatusCode.NotFound
                        || error is FileNotFoundException
                    ) {
                        DependencyNotFoundException(
                            dependency = request.dependency,
                            repository = request.repository,
                            cause = error,
                        )
                    } else {
                        error
                    }
                }
        }
    }

    private suspend fun retrieveMetadata(
        repository: Repository,
        group: String,
        name: String,
        metadataFileName: String,
    ): Result<Versioning> {
        return repository.retrieveResource<Metadata, Versioning>(
            fileSystem = fileSystem,
            httpClient = httpClient,
            mavenLocalResolver = mavenLocalResolver,
            transform = { it.versioning }
        ) {
            appendPathSegments(group.split('.'))
            appendPathSegments(name, metadataFileName)
        }
    }

    override fun close() {
        if (manageHttpClient) httpClient.close()
    }
}

/**
 * Dependency info for [AvailableVersionsResolver]
 */
@Poko
public class DependencyRequest(
    public val dependency: Dependency,
    public val repository: Repository,
)

/**
 * Available versions for a [DependencyRequest]
 */
@Poko
public class AvailableVersions(
    public val versions: List<GradleDependencyVersion>,
    public val latest: GradleDependencyVersion?,
    public val release: GradleDependencyVersion?,
)

private class InvalidDependencyException(group: String?, name: String?) :
    Exception("Invalid dependency $group:$name")

/**
 * Exception thrown when a [dependency] cannot be found in a [repository] (meaning it returns an
 * HTTP 404 error)
 */
public class DependencyNotFoundException(
    dependency: Dependency,
    repository: Repository,
    cause: Throwable? = null,
) : Exception(
    /* message */
    "Dependency ${dependency.moduleId} not found in repository with url ${repository.url}",
    /* cause */
    cause,
)
