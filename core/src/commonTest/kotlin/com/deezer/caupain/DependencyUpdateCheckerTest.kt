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

package com.deezer.caupain

import com.deezer.caupain.model.Configuration
import com.deezer.caupain.model.DEFAULT_POLICIES
import com.deezer.caupain.model.DependenciesUpdateResult
import com.deezer.caupain.model.Dependency
import com.deezer.caupain.model.GradleConfiguration
import com.deezer.caupain.model.GradleDependencyVersion
import com.deezer.caupain.model.GradleUpdateInfo
import com.deezer.caupain.model.LibraryExclusion
import com.deezer.caupain.model.LibraryInclusion
import com.deezer.caupain.model.Logger
import com.deezer.caupain.model.Repository
import com.deezer.caupain.model.SelfUpdateInfo
import com.deezer.caupain.model.UpdateInfo
import com.deezer.caupain.model.VersionCatalogInfo
import com.deezer.caupain.model.github.Release
import com.deezer.caupain.model.gradle.GradleStabilityLevel
import com.deezer.caupain.model.gradle.GradleVersion
import com.deezer.caupain.model.maven.MavenInfo
import com.deezer.caupain.model.maven.Metadata
import com.deezer.caupain.model.maven.SCMInfos
import com.deezer.caupain.model.maven.Versioning
import com.deezer.caupain.model.versionCatalog.Version
import com.deezer.caupain.model.versionCatalog.VersionCatalog
import com.deezer.caupain.policies.AlwaysAcceptPolicy
import com.deezer.caupain.resolver.GradleVersionResolverTest
import com.deezer.caupain.resolver.SelfUpdateResolver
import com.deezer.caupain.serialization.DefaultJson
import com.deezer.caupain.serialization.xml.DefaultXml
import com.deezer.caupain.versionCatalog.VersionCatalogParseResult
import com.deezer.caupain.versionCatalog.VersionCatalogParser
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import io.ktor.http.headersOf
import io.ktor.http.takeFrom
import io.ktor.serialization.kotlinx.json.json
import io.ktor.serialization.kotlinx.serialization
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.deezer.caupain.model.maven.Dependency as MavenDependency
import com.deezer.caupain.model.maven.Version as MavenVersion

@OptIn(ExperimentalCoroutinesApi::class)
class DependencyUpdateCheckerTest {

    private lateinit var engine: MockEngine

    private lateinit var fileSystem: FakeFileSystem

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var checker: DependencyUpdateChecker

    private val cacheDir: Path = "cache".toPath()

    private val oldCacheFile: Path = cacheDir / "old-cache-file"

    @BeforeTest
    fun setup() {
        fileSystem = FakeFileSystem()
        fileSystem.createDirectories(cacheDir)
        fileSystem.write(oldCacheFile) {}
        val configuration = Configuration(
            repositories = listOf(SIGNED_REPOSITORY, BASE_REPOSITORY),
            pluginRepositories = listOf(BASE_REPOSITORY, SIGNED_REPOSITORY),
            excludedKeys = setOf("groovy-json"),
            excludedLibraries = listOf(LibraryExclusion(group = "org.apache.commons")),
            versionCatalogPaths = VERSION_CATALOGS.keys,
            githubToken = GITHUB_TOKEN,
            cacheDir = cacheDir,
            cleanCache = true,
            searchReleaseNote = true,
            policies = listOf(AlwaysAcceptPolicy.name)
        )
        for (versionCatalogPath in VERSION_CATALOGS.keys) {
            fileSystem.write(versionCatalogPath) {}
        }
        engine = MockEngine { requestData ->
            handleRequest(this, requestData)
                ?: respond("Not found", HttpStatusCode.NotFound)
        }
        checker = DefaultDependencyUpdateChecker(
            configuration = configuration,
            fileSystem = fileSystem,
            mavenLocalResolver = NoMavenLocalResolver,
            httpClient = HttpClient(engine) {
                install(ContentNegotiation) {
                    json(DefaultJson)
                    serialization(ContentType.Any, DefaultXml)
                }
            },
            ioDispatcher = testDispatcher,
            versionCatalogParser = FixedVersionCatalogParser(),
            logger = Logger.EMPTY,
            policies = DEFAULT_POLICIES,
            gradleConfiguration = GradleConfiguration(version = "8.11", needsChecksum = true),
            selfUpdateResolver = FixedSelfUpdateResolver
        )
    }

    private fun handleRequest(
        scope: MockRequestHandleScope,
        requestData: HttpRequestData
    ): HttpResponseData? {
        val url = requestData.url
        // Check authentification
        val authHeader = requestData.headers[HttpHeaders.Authorization]
        if (url.host == SIGNED_URL.host) {
            if (authHeader != AUTHORIZATION) {
                return scope.respond("Unauthorized", HttpStatusCode.Unauthorized)
            }
        }
        if (url == VERSIONS_RELEASES_URL) {
            if (authHeader != "Bearer $GITHUB_TOKEN") {
                return scope.respond("Unauthorized", HttpStatusCode.Unauthorized)
            }
        }
        return when (url) {
            GROOVY_CORE_METADATA_URL -> scope.respondElement(GROOVY_CORE_METADATA)

            GROOVY_CORE_INFO_URL -> scope.respondElement(GROOVY_CORE_INFO)

            GROOVY_JSON_METADATA_URL -> scope.respondElement(GROOVY_JSON_METADATA)

            GROOVY_NIO_METADATA_URL -> scope.respondElement(GROOVY_NIO_METADATA)

            GROOVY_NIO_INFO_URL -> scope.respondElement(GROOVY_NIO_INFO)

            VERSIONS_METADATA_URL -> scope.respondElement(VERSIONS_METADATA)

            VERSIONS_INFO_URL -> scope.respondElement(VERSIONS_INFO)

            RESOLVED_VERSIONS_INFO_URL -> scope.respondElement(RESOLVED_VERSIONS_INFO)

            VERSIONS_RELEASES_URL -> scope.respond(
                content = DefaultJson.encodeToString(VERSIONS_RELEASES),
                headers = headersOf(HttpHeaders.ContentType, "application/vnd.github+json")
            )

            UP_TO_DATE_METADATA_URL -> scope.respondElement(UP_TO_DATE_METADATA)

            GRADLE_VERSION_URL -> scope.respond(
                content = GradleVersionResolverTest.GRADLE_CURRENT,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )

            else -> null
        }
    }

    @AfterTest
    fun teardown() {
        engine.close()
        fileSystem.checkNoOpenFiles()
        fileSystem.close()
    }

    @Test
    fun testUpdate() = runTest(testDispatcher) {
        assertEquals(
            expected = DependenciesUpdateResult(
                gradleUpdateInfo = GradleUpdateInfo(
                    currentVersion = GradleVersion("8.11"),
                    updatedVersion = GradleVersion("9.6.1"),
                    checksum = "9c0f7faeeb306cb14e4279a3e084ca6b596894089a0638e68a07c945a32c9e14"
                ),
                upToDateDependencies = emptyList(),
                updateInfos = mapOf(
                    UpdateInfo.Type.LIBRARY to listOf(
                        UpdateInfo(
                            dependency = "groovy-core",
                            dependencyId = "org.codehaus.groovy:groovy",
                            name = "Groovy core",
                            url = "https://groovy-lang.org/",
                            currentVersion = "3.0.5-alpha-1".toSimpleVersion(),
                            updatedVersion = "3.0.6".toStaticVersion()
                        ),
                        UpdateInfo(
                            dependency = "groovy-nio",
                            dependencyId = "org.codehaus.groovy:groovy-nio",
                            name = "Groovy NIO",
                            url = "https://groovy-lang.org/",
                            currentVersion = "3.0.5-alpha-1".toSimpleVersion(),
                            updatedVersion = "3.0.5".toStaticVersion()
                        )
                    ),
                    UpdateInfo.Type.PLUGIN to listOf(
                        UpdateInfo(
                            dependency = "versions",
                            dependencyId = "com.github.ben-manes.versions",
                            name = "Resolved plugin",
                            url = "http://www.example.com/resolved",
                            releaseNoteUrl = VERSIONS_RELEASE_NOTE_URL,
                            currentVersion = "0.45.0-SNAPSHOT".toSimpleVersion(),
                            updatedVersion = "1.0.0".toStaticVersion()
                        )
                    )
                ),
                ignoredUpdateInfos = emptyList(),
                versionCatalog = null,
                versionCatalogInfo = null,
                selfUpdateInfo = SELF_UPDATE_INFO
            ),
            actual = checker.checkForUpdates()
        )
        assertFalse(
            engine.requestHistory.any { it.url.toString().contains("groovy-other") },
            "Unexpected request for groovy-other"
        )
        assertFalse(
            engine.requestHistory.any { it.url.toString().contains("groovy-json") },
            "Unexpected request for groovy-json"
        )
        assertFalse(fileSystem.exists(oldCacheFile))
    }

    @Test
    fun testIgnore() = runTest(testDispatcher) {
        val configuration = Configuration(
            repositories = listOf(SIGNED_REPOSITORY, BASE_REPOSITORY),
            pluginRepositories = listOf(BASE_REPOSITORY, SIGNED_REPOSITORY),
            excludedKeys = setOf("groovy-json", "groovy-core"),
            includedLibraries = listOf(LibraryInclusion(group = "org.codehaus.groovy")),
            versionCatalogPaths = VERSION_CATALOGS.keys,
            checkIgnored = true,
            policies = listOf(AlwaysAcceptPolicy.name)
        )
        checker = DefaultDependencyUpdateChecker(
            configuration = configuration,
            fileSystem = fileSystem,
            mavenLocalResolver = NoMavenLocalResolver,
            httpClient = HttpClient(engine) {
                install(ContentNegotiation) {
                    json(DefaultJson)
                    serialization(ContentType.Any, DefaultXml)
                }
            },
            ioDispatcher = testDispatcher,
            versionCatalogParser = FixedVersionCatalogParser(),
            logger = Logger.EMPTY,
            policies = DEFAULT_POLICIES,
            gradleConfiguration = GradleConfiguration(version = "8.11"),
            selfUpdateResolver = FixedSelfUpdateResolver
        )
        val result = checker.checkForUpdates()
        assertEquals(
            expected = listOf(
                UpdateInfo(
                    dependency = "groovy-core",
                    dependencyId = "org.codehaus.groovy:groovy",
                    currentVersion = "3.0.5-alpha-1".toSimpleVersion(),
                    updatedVersion = "3.0.6".toStaticVersion()
                ),
                UpdateInfo(
                    dependency = "groovy-json",
                    dependencyId = "org.codehaus.groovy:groovy-json",
                    currentVersion = "3.0.5-alpha-1".toSimpleVersion(),
                    updatedVersion = "3.0.6".toStaticVersion()
                ),
            ),
            actual = result.ignoredUpdateInfos
        )
        assertTrue(
            engine.requestHistory.any { it.url.toString().contains("groovy-json") },
            "No request found for groovy-json"
        )
    }

    @Test
    fun testShadowConflict() = runTest(testDispatcher) {
        val catalogPath = "libs.versions.toml".toPath()
        fileSystem.write(catalogPath) {}
        val configuration = Configuration(
            repositories = listOf(SIGNED_REPOSITORY, BASE_REPOSITORY),
            pluginRepositories = listOf(BASE_REPOSITORY, SIGNED_REPOSITORY),
            versionCatalogPaths = listOf(catalogPath),
            checkIgnored = true,
            policies = listOf(AlwaysAcceptPolicy.name)
        )
        checker = DefaultDependencyUpdateChecker(
            configuration = configuration,
            fileSystem = fileSystem,
            mavenLocalResolver = NoMavenLocalResolver,
            httpClient = HttpClient(engine) {
                install(ContentNegotiation) {
                    json(DefaultJson)
                    serialization(ContentType.Any, DefaultXml)
                }
            },
            ioDispatcher = testDispatcher,
            versionCatalogParser = FixedVersionCatalogParser(
                catalog = VERSION_CATALOG_SHADOW,
                info = VersionCatalogInfo()
            ),
            logger = Logger.EMPTY,
            policies = DEFAULT_POLICIES,
            gradleConfiguration = GradleConfiguration(version = "8.11"),
            selfUpdateResolver = FixedSelfUpdateResolver
        )
        assertEquals(
            expected = mapOf(
                UpdateInfo.Type.LIBRARY to listOf(
                    UpdateInfo(
                        dependency = "testName",
                        dependencyId = "org.codehaus.groovy:groovy",
                        name = "Groovy core",
                        url = "https://groovy-lang.org/",
                        currentVersion = "3.0.5-alpha-1".toSimpleVersion(),
                        updatedVersion = "3.0.6".toStaticVersion()
                    ),
                ),
                UpdateInfo.Type.PLUGIN to emptyList(),
            ),
            actual = checker.checkForUpdates().updateInfos
        )
    }

    @Test
    fun testUpToDate() = runTest(testDispatcher) {
        val configuration = Configuration(
            repositories = listOf(SIGNED_REPOSITORY, BASE_REPOSITORY),
            pluginRepositories = listOf(BASE_REPOSITORY, SIGNED_REPOSITORY),
            versionCatalogPaths = listOf(BASE_VERSION_CATALOG_PATH),
            reportUpToDateDependencies = true,
        )
        checker = DefaultDependencyUpdateChecker(
            configuration = configuration,
            fileSystem = fileSystem,
            mavenLocalResolver = NoMavenLocalResolver,
            httpClient = HttpClient(engine) {
                install(ContentNegotiation) {
                    json(DefaultJson)
                    serialization(ContentType.Any, DefaultXml)
                }
            },
            ioDispatcher = testDispatcher,
            versionCatalogParser = FixedVersionCatalogParser(),
            logger = Logger.EMPTY,
            policies = DEFAULT_POLICIES,
            gradleConfiguration = GradleConfiguration(version = "9.6.1"),
            selfUpdateResolver = FixedSelfUpdateResolver
        )
        val result = checker.checkForUpdates()
        assertEquals(
            expected = listOf(
                Dependency.Library(
                    group = "com.example",
                    name = "up-to-date",
                    version = "1.0".toSimpleVersion(),
                )
            ),
            actual = result.upToDateDependencies
        )
        assertEquals(
            expected = GradleUpdateInfo(
                currentVersion = GradleVersion("9.6.1"),
                updatedVersion = GradleVersion("9.6.1"),
            ),
            actual = result.gradleUpdateInfo,
        )
    }

    companion object {
        private inline fun <reified T> MockRequestHandleScope.respondElement(element: T): HttpResponseData {
            return respond(
                content = DefaultXml.encodeToString(element),
                headers = headersOf(HttpHeaders.ContentType, "application/xml")
            )
        }

        private val BASE_URL = Url("http://www.example.com")
        private val BASE_REPOSITORY = Repository(BASE_URL.toString())

        private const val USER = "user"
        private const val PASSWORD = "password"
        private const val AUTHORIZATION = "Basic dXNlcjpwYXNzd29yZA=="

        private val SIGNED_URL = Url("http://www.example.fr")

        private const val GITHUB_TOKEN = "token"

        private val SIGNED_REPOSITORY = Repository(
            url = SIGNED_URL.toString(),
            user = USER,
            password = PASSWORD
        )

        private class FixedVersionCatalogParser(
            private val catalog: VersionCatalog? = null,
            private val info: VersionCatalogInfo = VersionCatalogInfo(
                ignores = VersionCatalogInfo.Ignores(libraryKeys = setOf("groovy-other"))
            )
        ) : VersionCatalogParser {
            override suspend fun parse(versionCatalogPath: Path): VersionCatalogParseResult =
                VersionCatalogParseResult(
                    versionCatalog = catalog ?: VERSION_CATALOGS[versionCatalogPath]!!,
                    info = info,
                )
        }

        private fun metadata(
            latest: String,
            versions: List<String>
        ) = Metadata(
            versioning = Versioning(
                latest = GradleDependencyVersion(latest),
                versions = versions.map { MavenVersion(GradleDependencyVersion(it)) }
            )
        )

        private fun info(
            name: String?,
            url: String?,
            scmUrl: String? = null,
            dependency: Pair<String, String>? = null
        ) = MavenInfo(
            name = name,
            url = url,
            dependencies = listOfNotNull(
                dependency
                    ?.let { (group, artifact) ->
                        MavenDependency(
                            groupId = group,
                            artifactId = artifact,
                            version = "1.0"
                        )
                    }
            ),
            scm = scmUrl?.let { url ->
                SCMInfos(url = url)
            }
        )

        private val GROOVY_CORE_METADATA = metadata(
            latest = "3.0.6",
            versions = listOf("3.0.5", "3.0.5-alpha-1", "3.0.6")
        )
        private val GROOVY_CORE_METADATA_URL = URLBuilder()
            .takeFrom(BASE_URL)
            .appendPathSegments("org", "codehaus", "groovy", "groovy", "maven-metadata.xml")
            .build()

        private val GROOVY_CORE_INFO = info(
            name = "Groovy core",
            url = "https://groovy-lang.org/"
        )
        private val GROOVY_CORE_INFO_URL = URLBuilder()
            .takeFrom(BASE_URL)
            .appendPathSegments("org", "codehaus", "groovy", "groovy", "3.0.6", "groovy-3.0.6.pom")
            .build()

        private val GROOVY_JSON_METADATA = metadata(
            latest = "3.0.6",
            versions = listOf("3.0.5", "3.0.5-alpha-1", "3.0.6")
        )
        private val GROOVY_JSON_METADATA_URL = URLBuilder()
            .takeFrom(BASE_URL)
            .appendPathSegments("org", "codehaus", "groovy", "groovy-json", "maven-metadata.xml")
            .build()

        private val GROOVY_NIO_METADATA = metadata(
            latest = "3.0.5-alpha-1",
            versions = listOf("3.0.5", "3.0.5-alpha-1")
        )
        private val GROOVY_NIO_METADATA_URL = URLBuilder()
            .takeFrom(BASE_URL)
            .appendPathSegments("org", "codehaus", "groovy", "groovy-nio", "maven-metadata.xml")
            .build()

        private val GROOVY_NIO_INFO = info(
            name = "Groovy NIO",
            url = "https://groovy-lang.org/"
        )
        private val GROOVY_NIO_INFO_URL = URLBuilder()
            .takeFrom(BASE_URL)
            .appendPathSegments(
                "org",
                "codehaus",
                "groovy",
                "groovy-nio",
                "3.0.5",
                "groovy-nio-3.0.5.pom"
            )
            .build()

        private val VERSIONS_METADATA = metadata(
            latest = "1.0.0",
            versions = listOf("0.45.0-SNAPSHOT", "1.0.0")
        )
        private val VERSIONS_METADATA_URL = URLBuilder()
            .takeFrom(SIGNED_URL)
            .appendPathSegments(
                "com",
                "github",
                "ben-manes",
                "versions",
                "com.github.ben-manes.versions.gradle.plugin",
                "maven-metadata.xml"
            )
            .build()

        private val VERSIONS_INFO = info(
            name = null,
            url = null,
            dependency = "resolved" to "plugin"
        )
        private val VERSIONS_INFO_URL = URLBuilder()
            .takeFrom(SIGNED_URL)
            .appendPathSegments(
                "com",
                "github",
                "ben-manes",
                "versions",
                "com.github.ben-manes.versions.gradle.plugin",
                "1.0.0",
                "com.github.ben-manes.versions.gradle.plugin-1.0.0.pom"
            )
            .build()

        private val RESOLVED_VERSIONS_INFO = info(
            name = "Resolved plugin",
            url = "http://www.example.com/resolved",
            scmUrl = "https://github.com/ben-manes/gradle-versions-plugin"
        )
        private val RESOLVED_VERSIONS_INFO_URL = URLBuilder()
            .takeFrom(SIGNED_URL)
            .appendPathSegments(
                "resolved",
                "plugin",
                "1.0",
                "plugin-1.0.pom"
            )
            .build()

        private val VERSIONS_RELEASES_URL = URLBuilder()
            .takeFrom("https://api.github.com")
            .appendPathSegments("repos", "ben-manes", "gradle-versions-plugin", "releases")
            .build()

        private const val VERSIONS_RELEASE_NOTE_URL = "http://www.example.com/versions/releases"

        private val VERSIONS_RELEASES = listOf(
            Release(
                name = "1.0.0",
                tagName = null,
                url = VERSIONS_RELEASE_NOTE_URL,
            )
        )

        private val UP_TO_DATE_METADATA = metadata(
            latest = "1.0",
            versions = listOf("0.9", "1.0")
        )
        private val UP_TO_DATE_METADATA_URL = URLBuilder()
            .takeFrom(BASE_URL)
            .appendPathSegments("com", "example", "up-to-date", "maven-metadata.xml")
            .build()

        private val GRADLE_VERSION_URL = URLBuilder(GradleConfiguration.DEFAULT_BASE_VERSION_URL)
            .appendPathSegments(GradleStabilityLevel.STABLE.urlSuffix)
            .build()

        private val VERSION_CATALOG_MAIN = VersionCatalog(
            versions = mapOf(
                "groovy" to Version.Simple(GradleDependencyVersion.Exact("3.0.5-alpha-1")),
                "checkstyle" to Version.Simple(GradleDependencyVersion.Exact("8.37"))
            ),
            libraries = mapOf(
                "groovy-json" to Dependency.Library(
                    module = "org.codehaus.groovy:groovy-json",
                    version = Version.Reference("groovy")
                ),
                "groovy-core" to Dependency.Library(
                    module = "org.codehaus.groovy:groovy",
                    version = Version.Reference("groovy")
                ),
                "groovy-other" to Dependency.Library(
                    module = "org.codehaus.groovy:groovy-other",
                    version = "1.0".toSimpleVersion()
                ),
                "up-to-date" to Dependency.Library(
                    module = "com.example:up-to-date",
                    version = "1.0".toSimpleVersion()
                )
            ),
            plugins = mapOf(
                "versions" to Dependency.Plugin(
                    id = "com.github.ben-manes.versions",
                    version = Version.Simple(GradleDependencyVersion.Snapshot("0.45.0-SNAPSHOT"))
                )
            )
        )

        private val VERSION_CATALOG_SHADOW = VersionCatalog(
            libraries = mapOf(
                "testName" to Dependency.Library(
                    module = "org.codehaus.groovy:groovy",
                    version = Version.Simple(GradleDependencyVersion.Exact("3.0.5-alpha-1"))
                ),
            ),
            plugins = mapOf(
                "testName" to Dependency.Plugin(
                    id = "com.github.ben-manes.versions",
                    version = Version.Simple(GradleDependencyVersion.Exact("1.0.0"))
                )
            )
        )

        private val VERSION_CATALOG_OTHER = VersionCatalog(
            versions = mapOf(
                "groovy" to Version.Simple(GradleDependencyVersion.Exact("3.0.5-alpha-1")),
            ),
            libraries = mapOf(
                "groovy-nio" to Dependency.Library(
                    module = "org.codehaus.groovy:groovy-nio",
                    version = Version.Reference("groovy")
                ),
                "commons-lang3" to Dependency.Library(
                    group = "org.apache.commons",
                    name = "commons-lang3",
                    version = Version.Rich(
                        strictly = GradleDependencyVersion.Range("[3.8, 4.0["),
                        prefer = GradleDependencyVersion.Exact("3.9")
                    )
                ),
            ),
        )

        private val BASE_VERSION_CATALOG_PATH = "libs.versions.toml".toPath()

        private val VERSION_CATALOGS = mapOf(
            BASE_VERSION_CATALOG_PATH to VERSION_CATALOG_MAIN,
            "libs-other.versions.toml".toPath() to VERSION_CATALOG_OTHER
        )

        private val SELF_UPDATE_INFO = SelfUpdateInfo(
            currentVersion = "1.0.0",
            updatedVersion = "1.1.0",
            sources = SelfUpdateInfo.Source.entries
        )

        private object FixedSelfUpdateResolver : SelfUpdateResolver {
            override suspend fun resolveSelfUpdate(
                checker: DependencyUpdateChecker,
                versionCatalogs: List<VersionCatalog>
            ): SelfUpdateInfo? = SELF_UPDATE_INFO
        }
    }
}
