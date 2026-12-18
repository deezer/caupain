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

import com.deezer.caupain.internal.absoluteTestPath
import com.deezer.caupain.model.DefaultRepositories
import com.deezer.caupain.model.Dependency
import com.deezer.caupain.model.GradleDependencyVersion
import com.deezer.caupain.model.Logger
import com.deezer.caupain.model.MavenLocalResolver
import com.deezer.caupain.model.Repository
import com.deezer.caupain.model.maven.MavenInfo
import com.deezer.caupain.model.maven.Metadata
import com.deezer.caupain.model.maven.Versioning
import com.deezer.caupain.model.versionCatalog.Version
import com.deezer.caupain.serialization.xml.DefaultXml
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import okio.Path
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import com.deezer.caupain.model.maven.Version as MavenVersion

@OptIn(ExperimentalCoroutinesApi::class)
class LocalRepositoryResolverTest {

    private val fileSystem = FakeFileSystem()
    private val testDispatcher = UnconfinedTestDispatcher()
    private val localRoot = absoluteTestPath("/local/repo")
    private val mavenLocalRoot = absoluteTestPath("/home/.m2/repository")

    private var mavenLocalPath: Path? = mavenLocalRoot

    private val mavenLocalResolver = object : MavenLocalResolver {
        override fun resolveMavenLocalRepositoryPath(): Path? = mavenLocalPath
    }

    private lateinit var engine: MockEngine
    private lateinit var httpClient: HttpClient
    private lateinit var versionsResolver: AvailableVersionsResolver
    private lateinit var infoResolver: MavenInfoResolver

    private val localRepository: Repository
        get() = Repository(fileSystem, localRoot)

    @BeforeTest
    fun setup() {
        fileSystem.createDirectories(localRoot)
        fileSystem.createDirectories(mavenLocalRoot)
        // Any HTTP request means a local repository was wrongly handled as a remote one
        engine = MockEngine { respond("Should not be called", HttpStatusCode.InternalServerError) }
        httpClient = HttpClient(engine)
        versionsResolver = DefaultAvailableVersionsResolver(
            fileSystem = fileSystem,
            httpClient = httpClient,
            ioDispatcher = testDispatcher,
            mavenLocalResolver = mavenLocalResolver,
        )
        infoResolver = DefaultMavenInfoResolver(
            httpClient = httpClient,
            fileSystem = fileSystem,
            mavenLocalResolver = mavenLocalResolver,
            ioDispatcher = testDispatcher,
            logger = Logger.EMPTY,
        )
    }

    @AfterTest
    fun teardown() {
        engine.close()
        fileSystem.close()
    }

    private fun writeMetadata(root: Path, fileName: String = "maven-metadata.xml") {
        val dir = root / "org" / "example" / "lib"
        fileSystem.createDirectories(dir)
        fileSystem.write(dir / fileName) {
            writeUtf8(
                DefaultXml.encodeToString(
                    Metadata(
                        versioning = Versioning(
                            latest = GradleDependencyVersion("2.0"),
                            release = GradleDependencyVersion("1.5"),
                            versions = listOf("1.0", "1.5", "2.0").map {
                                MavenVersion(GradleDependencyVersion(it))
                            }
                        )
                    )
                )
            )
        }
    }

    private fun writePom(root: Path, info: MavenInfo) {
        val dir = root / "org" / "example" / "lib" / "2.0"
        fileSystem.createDirectories(dir)
        fileSystem.write(dir / "lib-2.0.pom") { writeUtf8(DefaultXml.encodeToString(info)) }
    }

    private fun request(repository: Repository) = DependencyRequest(
        dependency = Dependency.Library(
            module = "org.example:lib",
            version = Version.Simple(GradleDependencyVersion("1.0"))
        ),
        repository = repository
    )

    private val expectedVersions = AvailableVersions(
        versions = listOf("1.0", "1.5", "2.0").map { GradleDependencyVersion(it) },
        latest = GradleDependencyVersion("2.0"),
        release = GradleDependencyVersion("1.5"),
    )

    @Test
    fun testLocalRepositoryVersions() = runTest(testDispatcher) {
        writeMetadata(localRoot)
        assertEquals(
            expected = expectedVersions,
            actual = versionsResolver.getAvailableVersions(request(localRepository)).getOrThrow()
        )
        assertEquals(0, engine.requestHistory.size)
    }

    @Test
    fun testLocalRepositoryFallbackToLocalMetadata() = runTest(testDispatcher) {
        writeMetadata(localRoot, "maven-metadata-local.xml")
        assertEquals(
            expected = expectedVersions,
            actual = versionsResolver.getAvailableVersions(request(localRepository)).getOrThrow()
        )
    }

    @Test
    fun testLocalRepositoryPrefersRegularMetadata() = runTest(testDispatcher) {
        writeMetadata(localRoot)
        // Invalid content: it must never be read if the regular file exists
        val dir = localRoot / "org" / "example" / "lib"
        fileSystem.write(dir / "maven-metadata-local.xml") { writeUtf8("not xml") }
        assertEquals(
            expected = expectedVersions,
            actual = versionsResolver.getAvailableVersions(request(localRepository)).getOrThrow()
        )
    }

    @Test
    fun testLocalRepositoryDependencyNotFound() = runTest(testDispatcher) {
        val result = versionsResolver.getAvailableVersions(request(localRepository))
        assertIs<DependencyNotFoundException>(result.exceptionOrNull())
    }

    @Test
    fun testLocalRepositoryMalformedMetadata() = runTest(testDispatcher) {
        val dir = localRoot / "org" / "example" / "lib"
        fileSystem.createDirectories(dir)
        fileSystem.write(dir / "maven-metadata.xml") { writeUtf8("not xml") }
        val result = versionsResolver.getAvailableVersions(request(localRepository))
        assertIs<Throwable>(result.exceptionOrNull())
    }

    @Test
    fun testMavenLocalVersions() = runTest(testDispatcher) {
        writeMetadata(mavenLocalRoot)
        assertEquals(
            expected = expectedVersions,
            actual = versionsResolver
                .getAvailableVersions(request(DefaultRepositories.mavenLocal))
                .getOrThrow()
        )
        assertEquals(0, engine.requestHistory.size)
    }

    @Test
    fun testMavenLocalFallbackToLocalMetadata() = runTest(testDispatcher) {
        writeMetadata(mavenLocalRoot, "maven-metadata-local.xml")
        assertEquals(
            expected = expectedVersions,
            actual = versionsResolver
                .getAvailableVersions(request(DefaultRepositories.mavenLocal))
                .getOrThrow()
        )
    }

    @Test
    fun testMavenLocalUnresolvable() = runTest(testDispatcher) {
        mavenLocalPath = null
        val result = versionsResolver.getAvailableVersions(request(DefaultRepositories.mavenLocal))
        assertIs<DependencyNotFoundException>(result.exceptionOrNull())
    }

    @Test
    fun testLocalRepositoryMavenInfo() = runTest(testDispatcher) {
        val info = MavenInfo(name = "Lib", url = "http://www.example.com/lib")
        writePom(localRoot, info)
        assertEquals(
            expected = info,
            actual = infoResolver.getMavenInfo(
                dependency = request(localRepository).dependency,
                repository = localRepository,
                updatedVersion = GradleDependencyVersion.Exact("2.0")
            )
        )
        assertEquals(0, engine.requestHistory.size)
    }

    @Test
    fun testMavenLocalMavenInfo() = runTest(testDispatcher) {
        val info = MavenInfo(name = "Lib", url = "http://www.example.com/lib")
        writePom(mavenLocalRoot, info)
        assertEquals(
            expected = info,
            actual = infoResolver.getMavenInfo(
                dependency = request(DefaultRepositories.mavenLocal).dependency,
                repository = DefaultRepositories.mavenLocal,
                updatedVersion = GradleDependencyVersion.Exact("2.0")
            )
        )
    }

    @Test
    fun testLocalRepositoryMissingMavenInfo() = runTest(testDispatcher) {
        assertNull(
            infoResolver.getMavenInfo(
                dependency = request(localRepository).dependency,
                repository = localRepository,
                updatedVersion = GradleDependencyVersion.Exact("2.0")
            )
        )
    }

    @Test
    fun testLocalRepositoryMalformedMavenInfo() = runTest(testDispatcher) {
        val dir = localRoot / "org" / "example" / "lib" / "2.0"
        fileSystem.createDirectories(dir)
        fileSystem.write(dir / "lib-2.0.pom") { writeUtf8("not xml") }
        assertNull(
            infoResolver.getMavenInfo(
                dependency = request(localRepository).dependency,
                repository = localRepository,
                updatedVersion = GradleDependencyVersion.Exact("2.0")
            )
        )
    }
}
