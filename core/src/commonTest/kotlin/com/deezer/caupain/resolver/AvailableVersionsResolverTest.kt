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
 */


package com.deezer.caupain.resolver

import com.deezer.caupain.internal.HttpException
import com.deezer.caupain.NoMavenLocalResolver
import com.deezer.caupain.model.Dependency
import com.deezer.caupain.model.GradleDependencyVersion
import com.deezer.caupain.model.Repository
import com.deezer.caupain.model.maven.Metadata
import com.deezer.caupain.model.maven.Versioning
import com.deezer.caupain.model.versionCatalog.Version
import com.deezer.caupain.serialization.xml.DefaultXml
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.serialization
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.deezer.caupain.model.maven.Version as MavenVersion

@OptIn(ExperimentalCoroutinesApi::class)
class AvailableVersionsResolverTest {

    private val fileSystem = FakeFileSystem()

    private lateinit var engine: MockEngine
    private lateinit var resolver: AvailableVersionsResolver

    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setup() {
        engine = MockEngine { requestData ->
            when (requestData.url.encodedPath) {
                "/org/example/lib/maven-metadata.xml" -> respond(
                    content = DefaultXml.encodeToString(
                        Metadata(
                            versioning = Versioning(
                                latest = GradleDependencyVersion("2.0"),
                                release = GradleDependencyVersion("1.5"),
                                versions = listOf("1.0", "1.5", "2.0").map {
                                    MavenVersion(GradleDependencyVersion(it))
                                }
                            )
                        )
                    ),
                    headers = headersOf(HttpHeaders.ContentType, "application/xml")
                )

                "/com/example/plugin/com.example.plugin.gradle.plugin/maven-metadata.xml" -> respond(
                    content = DefaultXml.encodeToString(
                        Metadata(
                            versioning = Versioning(
                                latest = GradleDependencyVersion("3.0"),
                                versions = listOf(MavenVersion(GradleDependencyVersion("3.0")))
                            )
                        )
                    ),
                    headers = headersOf(HttpHeaders.ContentType, "application/xml")
                )

                "/org/example/error/maven-metadata.xml" ->
                    respond("Error", HttpStatusCode.InternalServerError)

                else -> respond("Not found", HttpStatusCode.NotFound)
            }
        }
        val httpClient = HttpClient(engine) {
            install(ContentNegotiation) {
                serialization(ContentType.Any, DefaultXml)
            }
        }
        resolver = DefaultAvailableVersionsResolver(
            fileSystem = fileSystem,
            httpClient = httpClient,
            mavenLocalResolver = NoMavenLocalResolver,
            ioDispatcher = testDispatcher
        )
    }

    @AfterTest
    fun teardown() {
        engine.close()
        fileSystem.checkNoOpenFiles()
        fileSystem.close()
    }

    @Test
    fun testLibraryVersions() = runTest(testDispatcher) {
        val result = resolver.getAvailableVersions(
            DependencyRequest(
                dependency = Dependency.Library(
                    module = "org.example:lib",
                    version = Version.Simple(GradleDependencyVersion("1.0"))
                ),
                repository = REPOSITORY
            )
        )
        assertEquals(
            expected = AvailableVersions(
                versions = listOf("1.0", "1.5", "2.0").map { GradleDependencyVersion(it) },
                latest = GradleDependencyVersion("2.0"),
                release = GradleDependencyVersion("1.5"),
            ),
            actual = result.getOrThrow()
        )
    }

    @Test
    fun testPluginVersions() = runTest(testDispatcher) {
        val result = resolver.getAvailableVersions(
            DependencyRequest(
                dependency = Dependency.Plugin(
                    id = "com.example.plugin",
                    version = Version.Simple(GradleDependencyVersion("1.0"))
                ),
                repository = REPOSITORY
            )
        )
        val versions = result.getOrThrow()
        assertEquals(listOf(GradleDependencyVersion("3.0")), versions.versions)
        assertEquals(GradleDependencyVersion("3.0"), versions.latest)
        assertNull(versions.release)
    }

    @Test
    fun testNotFound() = runTest(testDispatcher) {
        val result = resolver.getAvailableVersions(
            DependencyRequest(
                dependency = Dependency.Library(
                    module = "org.example:unknown",
                    version = Version.Simple(GradleDependencyVersion("1.0"))
                ),
                repository = REPOSITORY
            )
        )
        assertTrue(result.isFailure)
        assertIs<DependencyNotFoundException>(result.exceptionOrNull())
    }

    @Test
    fun testError() = runTest(testDispatcher) {
        val result = resolver.getAvailableVersions(
            DependencyRequest(
                dependency = Dependency.Library(
                    module = "org.example:error",
                    version = Version.Simple(GradleDependencyVersion("1.0"))
                ),
                repository = REPOSITORY
            )
        )
        assertTrue(result.isFailure)
        assertEquals(
            expected = HttpStatusCode.InternalServerError,
            actual = assertIs<HttpException>(result.exceptionOrNull()).status,
        )
    }

    @Test
    fun testInvalidDependency() = runTest(testDispatcher) {
        val result = resolver.getAvailableVersions(
            DependencyRequest(
                dependency = Dependency.Library(
                    module = "invalid",
                    version = Version.Simple(GradleDependencyVersion("1.0"))
                ),
                repository = REPOSITORY
            )
        )
        assertTrue(result.isFailure)
        assertEquals(0, engine.requestHistory.size)
    }

    private companion object {
        val REPOSITORY = Repository("http://www.example.com")
    }
}
