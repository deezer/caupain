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
@file:JvmName("Repositories")

package com.deezer.caupain.model

import com.deezer.caupain.Serializable
import com.deezer.caupain.core.BuildConfig
import com.deezer.caupain.internal.Uri
import com.deezer.caupain.internal.isFile
import com.deezer.caupain.internal.processRequest
import com.deezer.caupain.internal.toFileUri
import com.deezer.caupain.internal.toLocalPath
import com.deezer.caupain.serialization.xml.DefaultXml
import dev.drewhamilton.poko.Poko
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import kotlinx.coroutines.CancellationException
import kotlinx.io.buffered
import kotlinx.io.okio.asKotlinxIoRawSource
import net.devrieze.xmlutil.serialization.kxio.decodeFromSource
import okio.FileNotFoundException
import okio.FileSystem
import okio.Path
import kotlin.io.encoding.Base64
import kotlin.jvm.JvmName
import kotlin.jvm.JvmOverloads

/**
 * Maven repository
 *
 * @property url The URL of the repository.
 * @property credentials The credentials to use for authentication with the repository. Not used if
 * [isRemote] is false
 * @property isRemote whether the repository is remote or local
 */
public interface Repository : Serializable {
    public val url: String

    public val credentials: Credentials?

    public val isRemote: Boolean
        get() = !Uri(url).isFile

    @Deprecated("Use credentials instead")
    public val user: String?
        get() = (credentials as? PasswordCredentials)?.user

    @Deprecated("Use credentials instead")
    public val password: String?
        get() = (credentials as? PasswordCredentials)?.password

    /**
     * Checks if the given [Dependency] is accepted by this repository.
     */
    public operator fun contains(dependency: Dependency): Boolean
}

internal val Repository.rootPath: Path?
    get() = try {
        Uri(url).toLocalPath()
    } catch (e: IllegalArgumentException) {
        throw IllegalArgumentException("Invalid repository URI $url", e)
    }

/**
 * Represents credentials for accessing a repository.
 * Implementations should provide a way to configure the HTTP request with the necessary authentication headers.
 */
public interface Credentials : Serializable {
    /**
     * Configures the HTTP request with the necessary authentication headers.
     *
     * @receiver the [HttpRequestBuilder] to configure.
     */
    public fun HttpRequestBuilder.configureAuthentication()
}

/**
 * Represents credentials for accessing a repository using a username and password.
 * The credentials are encoded in Base64 and added to the HTTP request as a Basic Authentication header.
 *
 * @property user The username for authentication.
 * @property password The password for authentication.
 */
@Poko
public class PasswordCredentials(
    public val user: String,
    public val password: String
) : Credentials {
    override fun HttpRequestBuilder.configureAuthentication() {
        header(
            HttpHeaders.Authorization,
            "Basic ${Base64.encode("$user:$password".encodeToByteArray())}"
        )
    }
}

/**
 * Represents credentials for accessing a repository using a custom header.
 * The header is added to the HTTP request as a key-value pair.
 *
 * @property name The name of the header.
 * @property value The value of the header.
 */
@Poko
public class HeaderCredentials(
    public val name: String,
    public val value: String
) : Credentials {
    override fun HttpRequestBuilder.configureAuthentication() {
        header(name, value)
    }
}

/**
 * Creates a [Repository] with the given URL, user, password, and optional [ComponentFilter].
 */
@JvmOverloads
public fun Repository(
    url: String,
    credentials: Credentials?,
    componentFilter: ComponentFilter? = null
): Repository = DefaultRepository(url, credentials, componentFilter)

/**
 * Creates a [Repository] with the given URL, user, password, and optional [ComponentFilter].
 */
@JvmOverloads
public fun Repository(
    url: String,
    user: String?,
    password: String?,
    componentFilter: ComponentFilter? = null
): Repository = Repository(
    url = url,
    credentials = if (user == null || password == null) null else PasswordCredentials(
        user,
        password
    ),
    componentFilter = componentFilter
)

/**
 * Creates a [Repository] with the given URL and optional [ComponentFilter].
 */
@JvmOverloads
public fun Repository(
    url: String,
    componentFilter: ComponentFilter? = null
): Repository = Repository(url, null, componentFilter)

/**
 * Creates a local [Repository] from the provided [path]
 */
public fun Repository(
    fileSystem: FileSystem,
    path: Path,
    componentFilter: ComponentFilter? = null
): Repository = Repository(
    url = path.toFileUri(fileSystem).toString(),
    componentFilter = componentFilter,
)

/**
 * Returns a repository with the given [ComponentFilter] applied.
 *
 * @see ComponentFilterBuilder.includes
 * @see ComponentFilterBuilder.excludes
 */
public inline fun Repository.withComponentFilter(builder: ComponentFilterBuilder.() -> Unit): Repository {
    return Repository(
        url = url,
        credentials = credentials,
        componentFilter = buildComponentFilter(builder)
    )
}

internal data class DefaultRepository(
    override val url: String,
    override val credentials: Credentials?,
    private val componentFilter: ComponentFilter? = null
) : Repository {

    override operator fun contains(dependency: Dependency): Boolean {
        return componentFilter == null || componentFilter.accepts(dependency)
    }

    companion object {
        private const val serialVersionUID = 1L
    }
}

internal object MavenLocal : Repository {

    override val url: String = "file://mavenLocal"

    override val credentials: Credentials? = null

    override val isRemote: Boolean = false

    override fun contains(dependency: Dependency): Boolean = true
}

/**
 * Represents a filter for components in a repository. If used in the [Repository], only the [Dependency]
 * that match the filter will be checked against the given [Repository].
 */
public interface ComponentFilter : Serializable {
    /**
     * Checks if the given [Dependency] is accepted by this filter.
     *
     * @param dependency The dependency to check.
     * @return `true` if the dependency is accepted, `false` otherwise.
     */
    public fun accepts(dependency: Dependency): Boolean
}

/**
 * Builder for [ComponentFilter]. If only excludes are defined, then all dependencies except those
 * excluded will be accepted. If only includes are defined, then only those dependencies will be accepted.
 * If both are defined, then only those dependencies that are included and not excluded will be accepted.
 */
public class ComponentFilterBuilder {
    private val includes = mutableListOf<PackageSpec>()
    private val excludes = mutableListOf<PackageSpec>()

    /**
     * Excludes a dependency from this repository. If name is null, group is used as a glob, with the following rules:
     * - `?`: Wildcard that matches exactly one character, other than `.`
     * - `*`: wildcard that matches zero, one or multiple characters, other than `.`
     * - `**`: Wildcard that matches zero, one or multiple packages. For example, `**.sub.name` matches
     * `com.example.sub.name`, `com.example.sub.sub.name`. `**` must be either preceded by `.` or be at
     * the beginning of the glob. `**` must be either followed by `.` or be at the end of the glob.
     * If the glob only consist of a `**`, it will be a match for everything.
     *
     * @property group The group to exclude. If `name` is null, then this is interpreted as a glob
     * @property name The name to exclude. If null, all libraries in the group are excluded.
     */
    @JvmOverloads
    public fun exclude(group: String, name: String? = null): ComponentFilterBuilder {
        excludes.add(PackageSpec(group, name))
        return this
    }

    /**
     * Includes a dependency in this repository. If name is null, group is used as a glob, with the following rules:
     * - `?`: Wildcard that matches exactly one character, other than `.`
     * - `*`: wildcard that matches zero, one or multiple characters, other than `.`
     * - `**`: Wildcard that matches zero, one or multiple packages. For example, `**.sub.name` matches
     * `com.example.sub.name`, `com.example.sub.sub.name`. `**` must be either preceded by `.` or be at
     * the beginning of the glob. `**` must be either followed by `.` or be at the end of the glob.
     * If the glob only consist of a `**`, it will be a match for everything.
     *
     * @property group The group to include. If `name` is null, then this is interpreted as a glob
     * @property name The name to included. If null, all libraries in the group are included.
     */
    @JvmOverloads
    public fun include(group: String, name: String? = null): ComponentFilterBuilder {
        includes.add(PackageSpec(group, name))
        return this
    }

    /**
     * Builds the [ComponentFilter] with the current includes and excludes.
     */
    public fun build(): ComponentFilter {
        return DefaultComponentFilter(includes.toList(), excludes.toList())
    }
}

/**
 * Builds a [ComponentFilter] using the given builder function.
 *
 * @see ComponentFilterBuilder.includes
 * @see ComponentFilterBuilder.excludes
 */
public inline fun buildComponentFilter(builder: ComponentFilterBuilder.() -> Unit): ComponentFilter {
    return ComponentFilterBuilder().apply(builder).build()
}

internal data class DefaultComponentFilter(
    private val includes: List<PackageSpec>,
    private val excludes: List<PackageSpec>,
) : ComponentFilter {
    override fun accepts(dependency: Dependency): Boolean {
        if (excludes.isNotEmpty()) {
            if (excludes.any { it.matches(dependency) }) return false
        }
        if (includes.isNotEmpty()) {
            if (includes.none { it.matches(dependency) }) return false
        }
        return true
    }
}

@Suppress("SuspendFunWithCoroutineScopeReceiver") // We need to use HttpClient as receiver
internal suspend fun HttpClient.executeRepositoryRequest(
    repository: Repository,
    urlBuilder: URLBuilder.() -> Unit = {}
): HttpResponse = get(repository.url) {
    url(urlBuilder)
    repository.credentials?.run { configureAuthentication() }
}

internal class RepositoryRequestBuilder {
    private val pathSegments = mutableListOf<String>()

    fun appendPathSegment(segment: String) {
        pathSegments.add(segment)
    }

    fun appendPathSegments(vararg segments: String) {
        pathSegments.addAll(segments)
    }

    fun appendPathSegments(segments: Iterable<String>) {
        pathSegments.addAll(segments)
    }

    fun applyTo(builder: URLBuilder) {
        builder.appendPathSegments(pathSegments)
    }

    fun applyTo(rootPath: Path): Path {
        var path = rootPath
        for (segment in pathSegments) path /= segment
        return path
    }
}

@Suppress("LongParameterList") // All needed
internal suspend inline fun <reified T, R> Repository.retrieveResource(
    fileSystem: FileSystem,
    httpClient: HttpClient,
    mavenLocalResolver: MavenLocalResolver,
    default: R,
    transform: (T) -> R,
    onRecoverableError: (Throwable) -> Unit = {},
    buildRequest: RepositoryRequestBuilder.() -> Unit,
): R {
    val builder = RepositoryRequestBuilder().apply(buildRequest)
    return if (isRemote) {
        httpClient.processRequest<T, R>(
            default = default,
            transform = transform,
            onRecoverableError = onRecoverableError,
            executeRequest = {
                executeRepositoryRequest(this@retrieveResource) {
                    builder.applyTo(this)
                }
            }
        )
    } else {
        try {
            val rootPath = if (this is MavenLocal) {
                mavenLocalResolver.resolveMavenLocalRepositoryPath()
            } else {
                this.rootPath
            } ?: throw FileNotFoundException("Unable to find repository root path")
            val resourcePath = builder.applyTo(rootPath)
            if (!fileSystem.exists(resourcePath)) {
                throw FileNotFoundException("Path $resourcePath does not exist")
            }
            fileSystem.read(resourcePath) {
                transform(DefaultXml.decodeFromSource<T>(asKotlinxIoRawSource().buffered()))
                    ?: default
            }
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") ignored: Exception) {
            // Local files may be missing, unreadable, malformed (XML errors) or have an invalid URI
            onRecoverableError(ignored)
            default
        }
    }
}

internal suspend inline fun <reified T, R> Repository.retrieveResource(
    fileSystem: FileSystem,
    httpClient: HttpClient,
    mavenLocalResolver: MavenLocalResolver,
    transform: (T) -> R,
    buildRequest: RepositoryRequestBuilder.() -> Unit,
): Result<R> {
    val builder = RepositoryRequestBuilder().apply(buildRequest)
    return if (isRemote) {
        httpClient.processRequest<T, R>(
            transform = transform,
            executeRequest = {
                executeRepositoryRequest(this@retrieveResource) {
                    builder.applyTo(this)
                }
            }
        )
    } else {
        runCatching {
            val rootPath = if (this is MavenLocal) {
                mavenLocalResolver.resolveMavenLocalRepositoryPath()
            } else {
                this.rootPath
            } ?: throw FileNotFoundException("Unable to find repository root path")
            val resourcePath = builder.applyTo(rootPath)
            if (!fileSystem.exists(resourcePath)) {
                throw FileNotFoundException("Path $resourcePath does not exist")
            }
            fileSystem.read(resourcePath) {
                transform(DefaultXml.decodeFromSource<T>(asKotlinxIoRawSource().buffered()))
            }
        }
    }
}

@Suppress("LongParameterList") // All needed
internal suspend inline fun <reified R> Repository.retrieveResource(
    fileSystem: FileSystem,
    httpClient: HttpClient,
    mavenLocalResolver: MavenLocalResolver,
    default: R,
    onRecoverableError: (Throwable) -> Unit = {},
    buildRequest: RepositoryRequestBuilder.() -> Unit,
): R {
    return retrieveResource<R, R>(
        fileSystem = fileSystem,
        httpClient = httpClient,
        mavenLocalResolver = mavenLocalResolver,
        default = default,
        transform = { it },
        onRecoverableError = onRecoverableError,
        buildRequest = buildRequest,
    )
}

/**
 * Resolver for the local maven repository
 */
public interface MavenLocalResolver {

    /**
     * Returns the path of the maven local repository
     */
    public fun resolveMavenLocalRepositoryPath(): Path?
}

internal expect object DefaultMavenLocalResolver : MavenLocalResolver {

    override fun resolveMavenLocalRepositoryPath(): Path?
}

/**
 * Default repositories for dependency resolution.
 */
public object DefaultRepositories {
    /**
     * Represents the Google Maven repository.
     */
    public val google: Repository = Repository("https://dl.google.com/dl/android/maven2")

    /**
     * Represents the Maven Central repository.
     */
    public val mavenCentral: Repository = Repository("https://repo.maven.apache.org/maven2")

    /**
     * Represents the Gradle Plugin repository.
     */
    public val gradlePlugins: Repository = Repository("https://plugins.gradle.org/m2")

    /**
     * Represents the Maven Local repository. Unsupported on JS.
     */
    public val mavenLocal: Repository
        get() = if (BuildConfig.SUPPORTS_MAVEN_LOCAL) {
            MavenLocal
        } else {
            throw UnsupportedOperationException("Local repository not supported on this platform")
        }

    /**
     * Returns a list of all default repositories.
     */
    public val all: List<Repository> = buildList {
        add(mavenCentral)
        add(google)
        add(gradlePlugins)
        if (BuildConfig.SUPPORTS_MAVEN_LOCAL) add(mavenLocal)
    }
}
