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

package com.deezer.caupain.resolver

import com.deezer.caupain.NoMavenLocalResolver
import com.deezer.caupain.model.Dependency
import com.deezer.caupain.model.GradleDependencyVersion
import com.deezer.caupain.model.Logger
import com.deezer.caupain.model.Repository
import com.deezer.caupain.internal.HttpException
import com.deezer.caupain.model.maven.MavenInfo
import com.deezer.caupain.model.versionCatalog.Version
import com.deezer.caupain.policies.AlwaysAcceptPolicy
import com.deezer.caupain.toSimpleVersion
import dev.mokkery.MockMode
import dev.mokkery.answering.calls
import dev.mokkery.everySuspend
import dev.mokkery.matcher.any
import dev.mokkery.mock
import dev.mokkery.verify
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class UpdatedVersionResolverTest {
    private lateinit var mavenInfoResolver: MavenInfoResolver

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var logger: Logger

    private lateinit var versionsResolver: AvailableVersionsResolver

    private var hasError = false

    @BeforeTest
    fun setup() {
        logger = mock(MockMode.autoUnit)
        mavenInfoResolver = mock()
        everySuspend {
            mavenInfoResolver.getMavenInfo(any(), any(), any())
        } calls { (dependency: Dependency, repository: Repository, version: GradleDependencyVersion.Static) ->
            if (repository == BASE_REPOSITORY &&
                dependency.moduleId == "org.codehaus.groovy:groovy" &&
                version.toString() in setOf("3.0.5", "3.0.6")
            ) {
                EMPTY_MAVEN_INFO
            } else {
                null
            }
        }
        versionsResolver = mock()
        everySuspend { versionsResolver.getAvailableVersions(any()) } calls { (request: DependencyRequest) ->
            if (hasError) {
                Result.failure(TestException())
            } else {
                AVAILABLE_VERSIONS[request.repository.url to request.dependency.moduleId]
                    ?.let { Result.success(it) }
                    ?: Result.failure(HttpException(HttpStatusCode.NotFound))
            }
        }
    }

    @Test
    fun testUpdate() = runTest(testDispatcher) {
        val resolver = createResolver()
        assertEquals(
            expected = UpdatedVersionResolver.Result.Updated(
                currentVersion = Version.Simple(GradleDependencyVersion.Exact("3.0.5-alpha-1")),
                updatedVersion = GradleDependencyVersion.Exact("3.0.6"),
                repository = BASE_REPOSITORY
            ),
            actual = resolver.getUpdatedVersion(
                dependency = Dependency.Library(
                    module = "org.codehaus.groovy:groovy",
                    version = Version.Reference("groovy")
                ),
                versionReferences = VERSION_REFERENCES
            )
        )
        assertEquals(
            expected = UpdatedVersionResolver.Result.Failure,
            actual = resolver.getUpdatedVersion(
                dependency = Dependency.Library(
                    module = "org.codehaus.groovy:groovy-json",
                    version = Version.Reference("groovy")
                ),
                versionReferences = VERSION_REFERENCES
            )
        )
        assertEquals(
            expected = UpdatedVersionResolver.Result.Updated(
                currentVersion = Version.Simple(GradleDependencyVersion.Exact("3.0.5-alpha-1")),
                updatedVersion = GradleDependencyVersion.Exact("3.0.5"),
                repository = SIGNED_REPOSITORY
            ),
            actual = resolver.getUpdatedVersion(
                dependency = Dependency.Library(
                    module = "org.codehaus.groovy:groovy-nio",
                    version = Version.Reference("groovy")
                ),
                versionReferences = VERSION_REFERENCES
            )
        )
        assertEquals(
            expected = UpdatedVersionResolver.Result.Updated(
                currentVersion = Version.Simple(GradleDependencyVersion.Snapshot("0.45.0-SNAPSHOT")),
                updatedVersion = GradleDependencyVersion.Exact("1.0.0"),
                repository = SIGNED_REPOSITORY
            ),
            actual = resolver.getUpdatedVersion(
                dependency = Dependency.Plugin(
                    id = "com.github.ben-manes.versions",
                    version = Version.Simple(
                        GradleDependencyVersion.Snapshot("0.45.0-SNAPSHOT")
                    )
                ),
                versionReferences = VERSION_REFERENCES
            )
        )
    }

    @Test
    fun testError() = runTest(testDispatcher) {
        val resolver = createResolver()
        hasError = true
        assertEquals(
            expected = UpdatedVersionResolver.Result.Failure,
            actual = resolver.getUpdatedVersion(
                dependency = Dependency.Library(
                    module = "org.codehaus.groovy:groovy",
                    version = Version.Reference("groovy")
                ),
                versionReferences = VERSION_REFERENCES
            )
        )
        verify { logger.error(any(), any<TestException>()) }
    }

    @Test
    fun testPrefixIgnored() = runTest(testDispatcher) {
        val resolver = createResolver()
        assertEquals(
            expected = UpdatedVersionResolver.Result.Ignored,
            actual = resolver.getUpdatedVersion(
                dependency = Dependency.Library(
                    module = "com.example:prefix",
                    version = Version.Simple(
                        GradleDependencyVersion("1.0+")
                    )
                ),
                versionReferences = VERSION_REFERENCES
            )
        )
    }

    @Test
    fun testUpToDate() = runTest(testDispatcher) {
        val resolver = createResolver()
        assertEquals(
            expected = UpdatedVersionResolver.Result.UpToDate("1.0".toSimpleVersion()),
            actual = resolver.getUpdatedVersion(
                dependency = Dependency.Library(
                    module = "com.example:up-to-date",
                    version = "1.0".toSimpleVersion()
                ),
                versionReferences = VERSION_REFERENCES
            )
        )
    }

    @Test
    fun testVerifyExistence_WhenPomExists() = runTest(testDispatcher) {
        val resolver = createResolver(verifyExistence = true)
        assertEquals(
            expected = UpdatedVersionResolver.Result.Updated(
                currentVersion = Version.Simple(GradleDependencyVersion.Exact("3.0.5-alpha-1")),
                updatedVersion = GradleDependencyVersion.Exact("3.0.6"),
                repository = BASE_REPOSITORY
            ),
            actual = resolver.getUpdatedVersion(
                dependency = Dependency.Library(
                    module = "org.codehaus.groovy:groovy",
                    version = Version.Reference("groovy")
                ),
                versionReferences = VERSION_REFERENCES
            )
        )
    }

    @Test
    fun testVerifyExistence_WhenLatestPomDoesNotExist() = runTest(testDispatcher) {
        val resolver = createResolver(verifyExistence = true)

        // groovy-nio has 3.0.5 as the latest, but this version doesn't have pom
        assertEquals(
            expected = UpdatedVersionResolver.Result.UpToDate("3.0.5-alpha-1".toSimpleVersion()),
            actual = resolver.getUpdatedVersion(
                dependency = Dependency.Library(
                    module = "org.codehaus.groovy:groovy-nio",
                    version = Version.Reference("groovy")
                ),
                versionReferences = VERSION_REFERENCES
            )
        )
    }

    private fun createResolver(verifyExistence: Boolean = false): DefaultUpdatedVersionResolver {
        return DefaultUpdatedVersionResolver(
            fileSystem = FakeFileSystem(),
            mavenLocalResolver = NoMavenLocalResolver,
            httpClient = HttpClient(MockEngine { respond("", HttpStatusCode.NotFound) }),
            repositories = listOf(SIGNED_REPOSITORY, BASE_REPOSITORY),
            pluginRepositories = listOf(BASE_REPOSITORY, SIGNED_REPOSITORY),
            onlyCheckStaticVersions = true,
            policies = listOf(AlwaysAcceptPolicy),
            ioDispatcher = testDispatcher,
            logger = logger,
            verifyExistence = verifyExistence,
            mavenInfoResolver = mavenInfoResolver,
            versionsResolver = versionsResolver
        )
    }

    companion object {
        private val BASE_URL = Url("http://www.example.com")
        private val BASE_REPOSITORY = Repository(BASE_URL.toString())

        private const val USER = "user"
        private const val PASSWORD = "password"

        private val SIGNED_URL = Url("http://www.example.fr")

        private val SIGNED_REPOSITORY = Repository(
            url = SIGNED_URL.toString(),
            user = USER,
            password = PASSWORD
        )

        private fun availableVersions(latest: String, versions: List<String>) = AvailableVersions(
            versions = versions.map { GradleDependencyVersion(it) },
            latest = GradleDependencyVersion(latest),
            release = null
        )

        private val AVAILABLE_VERSIONS = mapOf(
            (BASE_REPOSITORY.url to "org.codehaus.groovy:groovy") to availableVersions(
                latest = "3.0.6",
                versions = listOf("3.0.5", "3.0.5-alpha-1", "3.0.6")
            ),
            (SIGNED_REPOSITORY.url to "org.codehaus.groovy:groovy-nio") to availableVersions(
                latest = "3.0.5-alpha-1",
                versions = listOf("3.0.5", "3.0.5-alpha-1")
            ),
            (BASE_REPOSITORY.url to "com.example:up-to-date") to availableVersions(
                latest = "1.0",
                versions = listOf("0.9", "1.0")
            ),
            (SIGNED_REPOSITORY.url to "com.github.ben-manes.versions") to availableVersions(
                latest = "1.0.0",
                versions = listOf("0.45.0-SNAPSHOT", "1.0.0")
            ),
        )

        private val VERSION_REFERENCES = mapOf(
            "groovy" to Version.Simple(
                GradleDependencyVersion.Exact("3.0.5-alpha-1")
            ),
            "checkstyle" to Version.Simple(
                GradleDependencyVersion.Exact("8.37")
            )
        )

        private val EMPTY_MAVEN_INFO = MavenInfo()
    }

    private class TestException : IOException()
}
