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

package com.deezer.caupain.plugin

import com.autonomousapps.kit.AbstractGradleProject.Companion.PLUGIN_UNDER_TEST_VERSION
import com.autonomousapps.kit.GradleBuilder.build
import com.autonomousapps.kit.GradleBuilder.buildAndFail
import com.autonomousapps.kit.GradleBuilder.runner
import com.google.testing.junit.testparameterinjector.KotlinTestParameters.testValuesIn
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import io.ktor.http.HttpHeaders
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import mockwebserver3.junit4.MockWebServerRule
import okhttp3.Headers
import org.gradle.testkit.runner.TaskOutcome
import org.gradle.util.GradleVersion
import org.intellij.lang.annotations.Language
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.StringWriter
import java.util.Properties
import kotlin.test.assertContains
import kotlin.test.assertEquals

@RunWith(TestParameterInjector::class)
class CaupainPluginTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mockWebserverRule = MockWebServerRule()

    private val gradleServicesBaseUrlPropertyArgument: String
        get() = "-Dorg.gradle.internal.services.base.url=${mockWebserverRule.server.url("gradle")}"

    private lateinit var htmlOutputFile: File
    private lateinit var markdownOutputFile: File
    private lateinit var jsonOutputFile: File

    private val pluginVersion = PLUGIN_UNDER_TEST_VERSION

    @Before
    fun setup() {
        // Create output files
        htmlOutputFile = tempFolder.newFile("output.html")
        markdownOutputFile = tempFolder.newFile("output.md")
        jsonOutputFile = tempFolder.newFile("output.json")
        mockWebserverRule.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                when {
                    path.startsWith("/maven-androidx/") ->
                        if (request.headers[HttpHeaders.Authorization] != "Basic dXNlcjpwYXNzd29yZA==") {
                            return MockResponse(code = 404)
                        }

                    path.startsWith("/maven/") ->
                        if (request.headers["X-Specific-Header"] != "value") {
                            return MockResponse(code = 404)
                        }

                    path.startsWith("/maven-plugins/") ->
                        if (request.headers["X-Plugin-Header"] != "value") {
                            return MockResponse(code = 404)
                        }
                }

                val body = when (path) {
                    "/maven-androidx/androidx/core/core-ktx/maven-metadata.xml" -> CORE_KTX_METADATA
                    "/maven-androidx/androidx/core/core-ktx/1.17.0/core-ktx-1.17.0.pom" -> CORE_KTX_POM
                    "/maven-plugins/org/jetbrains/kotlin/android/org.jetbrains.kotlin.android.gradle.plugin/maven-metadata.xml" -> ANDROID_KOTLIN_PLUGIN_METADATA
                    "/maven-plugins/org/jetbrains/kotlin/android/org.jetbrains.kotlin.android.gradle.plugin/2.1.20/org.jetbrains.kotlin.android.gradle.plugin-2.1.20.pom" -> ANDROID_KOTLIN_PLUGIN_POM
                    "/maven-plugins/org/jetbrains/kotlin/kotlin-gradle-plugin/2.1.20/kotlin-gradle-plugin-2.1.20.pom" -> ANDROID_KOTLIN_PLUGIN_REAL_POM
                    "/maven-plugins/com/deezer/caupain/com.deezer.caupain.gradle.plugin/maven-metadata.xml" -> CAUPAIN_METADATA
                    "/maven/com/example/ignored/maven-metadata.xml" -> IGNORED_METADATA
                    "/maven/com/example/up-to-date/maven-metadata.xml" -> UP_TO_DATE_METADATA
                    "/gradle/versions/current" -> return MockResponse(
                        code = 200,
                        body = GRADLE_VERSION_JSON,
                        headers = Headers.headersOf("Content-Type", "application/json")
                    )

                    "/gradle/distributions/gradle-99.0.0-bin.zip" -> return MockResponse(200)

                    else -> null
                }
                return if (body == null) {
                    MockResponse(code = 404)
                } else {
                    MockResponse(
                        code = 200,
                        body = body,
                        headers = Headers.headersOf("Content-Type", "application/xml")
                    )
                }
            }
        }
    }

    private fun createProject(
        pluginRepositoryUrl: String = mockWebserverRule.server.url("maven-plugins").toString(),
        forbiddenRepositoryUrl: String = mockWebserverRule.server.url("maven-forbidden").toString(),
        supplementaryCaupainConfiguration: String = "",
        filteredRepositoryUrl: String = mockWebserverRule.server.url("maven-androidx")
            .toString(),
        fallbackRepositoryUrl: String = mockWebserverRule.server.url("maven").toString(),
        configureLibraryRepositories: Boolean = false,
    ) = TestProject(
        filteredRepositoryUrl = filteredRepositoryUrl,
        fallbackRepositoryUrl = fallbackRepositoryUrl,
        pluginRepositoryUrl = pluginRepositoryUrl,
        forbiddenRepositoryUrl = forbiddenRepositoryUrl,
        htmlOutputFile = htmlOutputFile,
        markdownOutputFile = markdownOutputFile,
        jsonOutputFile = jsonOutputFile,
        configureLibraryRepositories = configureLibraryRepositories,
        supplementaryCaupainConfiguration = supplementaryCaupainConfiguration,
    ).build()

    @Test
    fun testPlugin(@TestParameter gradleVersion: GradleVersion = testValuesIn(GRADLE_TESTED_VERSIONS)) {
        val project = createProject()
        build(
            gradleVersion = gradleVersion,
            projectDir = project.rootDir,
            ":wrapper"
        )
        val result = build(
            gradleVersion = gradleVersion,
            projectDir = project.rootDir,
            ":checkDependencyUpdates",
            "--stacktrace",
            gradleServicesBaseUrlPropertyArgument,
        )
        assertEquals(TaskOutcome.SUCCESS, result.task(":checkDependencyUpdates")?.outcome)
        assertContains(
            result.output.replace("\r\n", "\n"),
            expectedConsoleResult(gradleVersion.version, pluginVersion),
        )
        assertContains(result.output, "Infos size : 2")
        assertEquals(
            expected = expectedHtmlResult(gradleVersion.version, pluginVersion),
            actual = htmlOutputFile.readText().trim()
        )
        assertEquals(
            expected = expectedMarkdownResult(gradleVersion.version, pluginVersion),
            actual = markdownOutputFile.readText().trim()
        )
        assertEquals(
            expected = expectedJsonResult(gradleVersion.version, pluginVersion),
            actual = jsonOutputFile.readText().trim()
        )
        assertEquals(11, mockWebserverRule.server.requestCount)
    }

    @Test
    fun testIsolatedProjects(
        @TestParameter gradleVersion: GradleVersion = testValuesIn(
            GRADLE_TESTED_VERSIONS.filter { it >= GRADLE_ISOLATED_PROJECTS_MIN_VERSION }
        ),
    ) {
        val project = createProject(configureLibraryRepositories = true)
        val result = build(
            gradleVersion = gradleVersion,
            projectDir = project.rootDir,
            ":checkDependencyUpdates",
            "--stacktrace",
            "--isolated-projects",
            gradleServicesBaseUrlPropertyArgument,
        )
        assertEquals(TaskOutcome.SUCCESS, result.task(":checkDependencyUpdates")?.outcome)
        assertContains(
            result.output.replace("\r\n", "\n"),
            expectedConsoleResult(gradleVersion.version, pluginVersion),
        )
    }

    @Test
    fun testIsolatedProjectsWithDefaults(
        @TestParameter gradleVersion: GradleVersion = testValuesIn(
            GRADLE_TESTED_VERSIONS.filter { it >= GRADLE_ISOLATED_PROJECTS_MIN_VERSION }
        ),
    ) {
        val project = createProject(configureLibraryRepositories = false)
        val result = buildAndFail(
            gradleVersion = gradleVersion,
            projectDir = project.rootDir,
            ":checkDependencyUpdates",
            "--stacktrace",
            "--isolated-projects",
            gradleServicesBaseUrlPropertyArgument,
        )
        assertEquals(TaskOutcome.FAILED, result.task(":checkDependencyUpdates")?.outcome)
        assertContains(result.output, "com.deezer.caupain.plugin.isolatedProjects.useDefault")
    }

    @Test
    fun testConfigurationCacheIncompatible(
        @TestParameter gradleVersion: GradleVersion = testValuesIn(
            GRADLE_TESTED_VERSIONS
        )
    ) {
        val project = createProject()
        val result = build(
            gradleVersion = gradleVersion,
            projectDir = project.rootDir,
            ":checkDependencyUpdates",
            "--configuration-cache",
            "--configuration-cache-problems=fail",
            "--stacktrace",
            gradleServicesBaseUrlPropertyArgument,
        )
        assertEquals(TaskOutcome.SUCCESS, result.task(":checkDependencyUpdates")?.outcome)
    }

    @Test
    fun testLocalRepository(
        @TestParameter gradleVersion: GradleVersion = testValuesIn(GRADLE_TESTED_VERSIONS)
    ) {
        // Local repository containing the only available metadata for core-ktx
        val localRepository = tempFolder.newFolder("local-repo")
        val coreKtxDir = File(localRepository, "androidx/core/core-ktx").apply { mkdirs() }
        File(coreKtxDir, "maven-metadata.xml").writeText(CORE_KTX_METADATA.trim())
        File(coreKtxDir, "1.17.0").apply { mkdirs() }
            .resolve("core-ktx-1.17.0.pom")
            .writeText(CORE_KTX_POM.trim())
        val project = createProject(
            filteredRepositoryUrl = localRepository.toURI().toString(),
        )
        val result = build(
            gradleVersion = gradleVersion,
            projectDir = project.rootDir,
            ":checkDependencyUpdates",
            "--stacktrace",
            gradleServicesBaseUrlPropertyArgument,
        )
        assertEquals(TaskOutcome.SUCCESS, result.task(":checkDependencyUpdates")?.outcome)
        // core-ktx is not available in any remote repository, so the update can only come from
        // the local one
        val json = jsonOutputFile.readText()
        assertContains(json, "androidx.core")
        assertContains(json, "1.17.0")
    }

    @Test
    fun testDoNotCheckSelfUpdates(
        @TestParameter gradleVersion: GradleVersion = testValuesIn(GRADLE_TESTED_VERSIONS)
    ) {
        val project = createProject(
            supplementaryCaupainConfiguration = "doNotCheckSelfUpdates.set(true)",
        )
        val result = build(
            gradleVersion = gradleVersion,
            projectDir = project.rootDir,
            ":checkDependencyUpdates",
            "--stacktrace",
            gradleServicesBaseUrlPropertyArgument,
        )
        assertEquals(TaskOutcome.SUCCESS, result.task(":checkDependencyUpdates")?.outcome)
        assertEquals(
            expected = expectedJsonResultWithoutSelfUpdate(gradleVersion.version),
            actual = jsonOutputFile.readText().trim()
        )
        assertEquals(10, mockWebserverRule.server.requestCount)
    }

    @Test
    fun testReplace(
        @TestParameter gradleVersion: GradleVersion = testValuesIn(
            GRADLE_TESTED_VERSIONS
        ),
        @TestParameter checkGradle: Boolean,
    ) {
        val project = createProject()
        if (checkGradle) {
            build(
                gradleVersion = gradleVersion,
                projectDir = project.rootDir,
                ":wrapper"
            )
        }
        val result = build(
            gradleVersion = gradleVersion,
            projectDir = project.rootDir,
            ":replaceOutdatedDependencies",
            "--stacktrace",
            gradleServicesBaseUrlPropertyArgument,
            "-Pcaupain.internal.checkGradleVersion=$checkGradle"
        )
        assertEquals(TaskOutcome.SUCCESS, result.task(":checkDependencyUpdates")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":replaceOutdatedDependencies")?.outcome)
        if (checkGradle) {
            assertEquals(TaskOutcome.SUCCESS, result.task(":updateWrapper")?.outcome)
        } else {
            assertEquals(TaskOutcome.SKIPPED, result.task(":updateWrapper")?.outcome)
        }
        assertEquals(
            expected = createVersionCatalog(updated = true),
            actual = File(project.rootDir, "gradle/libs.versions.toml").readText()
        )
        if (checkGradle) {
            val wrapperPropertiesFile =
                File(project.rootDir, "gradle/wrapper/gradle-wrapper.properties")
            val wrapperProperties = wrapperPropertiesFile.bufferedReader().use { reader ->
                Properties().apply { load(reader) }
            }
            assertEquals(
                expected = mockWebserverRule
                    .server
                    .url("gradle/distributions/gradle-99.0.0-bin.zip")
                    .toString(),
                actual = wrapperProperties.getProperty("distributionUrl")
            )
        }
    }

    @Test
    fun testMultipleFiles(
        @TestParameter gradleVersion: GradleVersion = testValuesIn(
            GRADLE_TESTED_VERSIONS
        )
    ) {
        val project = createProject(
            supplementaryCaupainConfiguration = """
            versionCatalogFile.set(file("gradle/other.versions.toml"))
            versionCatalogFiles.from(file("gradle/libs.versions.toml"))
            """.trimIndent()
        )
        val errorOutput = StringWriter()
        val result = runner(
            gradleVersion = gradleVersion,
            projectDir = project.rootDir,
            ":checkDependencyUpdates",
            "--stacktrace",
            gradleServicesBaseUrlPropertyArgument,
        ).forwardStdError(errorOutput).build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":checkDependencyUpdates")?.outcome)
        assertContains(
            result.output,
            "Both versionCatalogFile and versionCatalogFiles are set. versionCatalogFile will be ignored."
        )
    }

    @Test
    fun testGradleTooOld() {
        val project = createProject()
        val result = buildAndFail(
            gradleVersion = GradleVersion.version("8.14.3"),
            projectDir = project.rootDir,
            ":checkDependencyUpdates",
            "--no-configuration-cache",
            "--stacktrace",
            "-s"
        )
        assertContains(result.output, "Caupain plugin requires Gradle 9.0 or higher")
    }
}

@Language("XML")
private val CORE_KTX_METADATA = """
<?xml version='1.0' encoding='UTF-8'?>
<metadata>
  <groupId>androidx.core</groupId>
  <artifactId>core-ktx</artifactId>
  <versioning>
    <latest>1.17.0</latest>
    <release>1.17.0</release>
    <versions>
      <version>1.12.0</version>
      <version>1.13.0-alpha01</version>
      <version>1.13.0-alpha02</version>
      <version>1.13.0-alpha03</version>
      <version>1.13.0-alpha04</version>
      <version>1.13.0-alpha05</version>
      <version>1.13.0-beta01</version>
      <version>1.13.0-rc01</version>
      <version>1.13.0</version>
      <version>1.13.1</version>
      <version>1.14.0-alpha01</version>
      <version>1.15.0-alpha01</version>
      <version>1.15.0-alpha02</version>
      <version>1.15.0-beta01</version>
      <version>1.15.0-rc01</version>
      <version>1.15.0</version>
      <version>1.16.0-alpha01</version>
      <version>1.16.0-alpha02</version>
      <version>1.16.0-beta01</version>
      <version>1.16.0-rc01</version>
      <version>1.16.0</version>
      <version>1.17.0</version>
    </versions>
    <lastUpdated>20250409170101</lastUpdated>
  </versioning>
</metadata>
""".trimIndent()

@Language("XML")
private val CORE_KTX_POM = """
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <!-- This module was also published with a richer model, Gradle metadata,  -->
  <!-- which should be used instead. Do not delete the following line which  -->
  <!-- is to indicate to Gradle or any Gradle module metadata file consumer  -->
  <!-- that they should prefer consuming it instead. -->
  <!-- do_not_remove: published-with-gradle-metadata -->
  <modelVersion>4.0.0</modelVersion>
  <groupId>androidx.core</groupId>
  <artifactId>core-ktx</artifactId>
  <version>1.17.0</version>
  <packaging>aar</packaging>
  <name>Core Kotlin Extensions</name>
  <description>Kotlin extensions for 'core' artifact</description>
  <url>https://developer.android.com/jetpack/androidx/releases/core#1.17.0</url>
  <inceptionYear>2018</inceptionYear>
  <organization>
    <name>The Android Open Source Project</name>
  </organization>
  <licenses>
    <license>
      <name>The Apache Software License, Version 2.0</name>
      <url>http://www.apache.org/licenses/LICENSE-2.0.txt</url>
      <distribution>repo</distribution>
    </license>
  </licenses>
  <developers>
    <developer>
      <name>The Android Open Source Project</name>
    </developer>
  </developers>
  <scm>
    <connection>scm:git:https://android.googlesource.com/platform/frameworks/support</connection>
    <url>https://cs.android.com/androidx/platform/frameworks/support</url>
  </scm>
  <dependencyManagement>
    <dependencies>
      <dependency>
        <groupId>org.jetbrains.kotlin</groupId>
        <artifactId>kotlin-stdlib</artifactId>
        <version>1.8.22</version>
      </dependency>
      <dependency>
        <groupId>androidx.core</groupId>
        <artifactId>core</artifactId>
        <version>1.16.0</version>
      </dependency>
    </dependencies>
  </dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>androidx.core</groupId>
      <artifactId>core</artifactId>
      <version>1.16.0</version>
      <scope>compile</scope>
      <type>aar</type>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-stdlib</artifactId>
      <scope>compile</scope>
    </dependency>
    <dependency>
      <groupId>androidx.annotation</groupId>
      <artifactId>annotation</artifactId>
      <version>1.8.1</version>
      <scope>compile</scope>
    </dependency>
  </dependencies>
</project>
""".trimIndent()

@Language("XML")
private val ANDROID_KOTLIN_PLUGIN_METADATA = """
<?xml version="1.0" encoding="UTF-8"?>
<metadata modelVersion="1.1.0">
  <groupId>org.jetbrains.kotlin.android</groupId>
  <artifactId>org.jetbrains.kotlin.android.gradle.plugin</artifactId>
  <version>2.2.0-Beta1</version>
  <versioning>
    <latest>2.2.0-Beta1</latest>
    <release>2.2.0-Beta1</release>
    <versions>
      <version>0.0.1-test-1</version>
      <version>0.0.1-test-2</version>
      <version>0.1.1.2-5-test-2</version>
      <version>0.1.1.2-5-test-4</version>
      <version>0.1.1.2-5-test-5</version>
      <version>1.1-SNAPSHOT</version>
      <version>1.1.1</version>
      <version>1.1.2</version>
      <version>1.1.2-2</version>
      <version>1.1.2-5</version>
      <version>1.1.3</version>
      <version>1.1.3-2</version>
      <version>1.1.4</version>
      <version>1.1.4-2</version>
      <version>1.1.4-3</version>
      <version>1.1.50</version>
      <version>1.1.51</version>
      <version>1.1.60</version>
      <version>1.1.61</version>
      <version>1.2.0</version>
      <version>1.2.10</version>
      <version>1.2.20</version>
      <version>1.2.21</version>
      <version>1.2.30</version>
      <version>1.2.31</version>
      <version>1.2.40</version>
      <version>1.2.41</version>
      <version>1.2.50</version>
      <version>1.2.51</version>
      <version>1.2.60</version>
      <version>1.2.61</version>
      <version>1.2.70</version>
      <version>1.2.71</version>
      <version>1.3.0-rc-190</version>
      <version>1.3.0-rc-198</version>
      <version>1.3.0</version>
      <version>1.3.10</version>
      <version>1.3.11</version>
      <version>1.3.20</version>
      <version>1.3.21</version>
      <version>1.3.30</version>
      <version>1.3.31</version>
      <version>1.3.40</version>
      <version>1.3.41</version>
      <version>1.3.50</version>
      <version>1.3.60</version>
      <version>1.3.61</version>
      <version>1.3.70</version>
      <version>1.3.71</version>
      <version>1.3.72</version>
      <version>1.4.0-rc</version>
      <version>1.4-SNAPSHOT</version>
      <version>1.4.0</version>
      <version>1.4.10</version>
      <version>1.4.20-M1</version>
      <version>1.4.20-M2</version>
      <version>1.4.20-RC</version>
      <version>1.4.20</version>
      <version>1.4.21</version>
      <version>1.4.21-2</version>
      <version>1.4.30-M1</version>
      <version>1.4.30-RC</version>
      <version>1.4.30</version>
      <version>1.4.31</version>
      <version>1.4.32</version>
      <version>1.4.255-SNAPSHOT</version>
      <version>1.5.0-M1</version>
      <version>1.5.0-M2</version>
      <version>1.5.0-RC</version>
      <version>1.5.0</version>
      <version>1.5.10</version>
      <version>1.5.20-M1</version>
      <version>1.5.20-RC</version>
      <version>1.5.20</version>
      <version>1.5.21</version>
      <version>1.5.30-M1</version>
      <version>1.5.30-RC</version>
      <version>1.5.30</version>
      <version>1.5.31</version>
      <version>1.5.32</version>
      <version>1.5.255-SNAPSHOT</version>
      <version>1.6.0-M1</version>
      <version>1.6.0-RC</version>
      <version>1.6.0-RC2</version>
      <version>1.6.0</version>
      <version>1.6.10-RC</version>
      <version>1.6.10</version>
      <version>1.6.20-M1</version>
      <version>1.6.20-RC</version>
      <version>1.6.20-RC2</version>
      <version>1.6.20</version>
      <version>1.6.21</version>
      <version>1.7.0-Beta</version>
      <version>1.7.0-RC</version>
      <version>1.7.0-RC2</version>
      <version>1.7.0</version>
      <version>1.7.10</version>
      <version>1.7.20-Beta</version>
      <version>1.7.20-RC</version>
      <version>1.7.20</version>
      <version>1.7.21</version>
      <version>1.7.22</version>
      <version>1.7.255-SNAPSHOT</version>
      <version>1.8.0-Beta</version>
      <version>1.8.0-RC</version>
      <version>1.8.0-RC2</version>
      <version>1.8.0</version>
      <version>1.8.10</version>
      <version>1.8.20-Beta</version>
      <version>1.8.20-RC</version>
      <version>1.8.20-RC2</version>
      <version>1.8.20</version>
      <version>1.8.21</version>
      <version>1.8.22</version>
      <version>1.8.255-SNAPSHOT</version>
      <version>1.9.0-Beta</version>
      <version>1.9.0-RC</version>
      <version>1.9.0</version>
      <version>1.9.10</version>
      <version>1.9.20-Beta</version>
      <version>1.9.20-Beta2</version>
      <version>1.9.20-RC</version>
      <version>1.9.20-RC2</version>
      <version>1.9.20</version>
      <version>1.9.21</version>
      <version>1.9.22</version>
      <version>1.9.23</version>
      <version>1.9.24</version>
      <version>1.9.25</version>
      <version>1.9.255-SNAPSHOT</version>
      <version>2.0.0-Beta1</version>
      <version>2.0.0-Beta2</version>
      <version>2.0.0-Beta3</version>
      <version>2.0.0-Beta4</version>
      <version>2.0.0-Beta5</version>
      <version>2.0.0-RC1</version>
      <version>2.0.0-RC2</version>
      <version>2.0.0-RC3</version>
      <version>2.0.0</version>
      <version>2.0.10-RC</version>
      <version>2.0.10-RC2</version>
      <version>2.0.10</version>
      <version>2.0.20-Beta1</version>
      <version>2.0.20-Beta2</version>
      <version>2.0.20-RC</version>
      <version>2.0.20-RC2</version>
      <version>2.0.20</version>
      <version>2.0.21-RC</version>
      <version>2.0.21</version>
      <version>2.0.255-SNAPSHOT</version>
      <version>2.1.0-Beta1</version>
      <version>2.1.0-Beta2</version>
      <version>2.1.0-RC</version>
      <version>2.1.0-RC2</version>
      <version>2.1.0</version>
      <version>2.1.10-RC</version>
      <version>2.1.10-RC2</version>
      <version>2.1.10</version>
      <version>2.1.20-Beta1</version>
      <version>2.1.20-Beta2</version>
      <version>2.1.20-RC</version>
      <version>2.1.20-RC2</version>
      <version>2.1.20-RC3</version>
      <version>2.1.20</version>
      <version>2.1.21-RC</version>
      <version>2.2.0-Beta1</version>
    </versions>
    <lastUpdated>20250417070011</lastUpdated>
  </versioning>
</metadata>    
""".trimIndent()

@Language("XML")
private val ANDROID_KOTLIN_PLUGIN_POM = """
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>
  <groupId>org.jetbrains.kotlin.android</groupId>
  <artifactId>org.jetbrains.kotlin.android.gradle.plugin</artifactId>
  <version>2.1.20</version>
  <packaging>pom</packaging>
  <name>Kotlin Android plugin</name>
  <description>Kotlin Android plugin</description>
  <url>https://kotlinlang.org/</url>
  <licenses>
    <license>
      <name>The Apache License, Version 2.0</name>
      <url>http://www.apache.org/licenses/LICENSE-2.0.txt</url>
    </license>
  </licenses>
  <developers>
    <developer>
      <name>Kotlin Team</name>
      <organization>JetBrains</organization>
      <organizationUrl>https://www.jetbrains.com</organizationUrl>
    </developer>
  </developers>
  <scm>
    <connection>scm:git:https://github.com/JetBrains/kotlin.git</connection>
    <developerConnection>scm:git:https://github.com/JetBrains/kotlin.git</developerConnection>
    <url>https://github.com/JetBrains/kotlin</url>
  </scm>
  <dependencies>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-gradle-plugin</artifactId>
      <version>2.1.20</version>
    </dependency>
  </dependencies>
</project>    
""".trimIndent()

@Language("XML")
private val ANDROID_KOTLIN_PLUGIN_REAL_POM = """
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <!-- This module was also published with a richer model, Gradle metadata,  -->
  <!-- which should be used instead. Do not delete the following line which  -->
  <!-- is to indicate to Gradle or any Gradle module metadata file consumer  -->
  <!-- that they should prefer consuming it instead. -->
  <!-- do_not_remove: published-with-gradle-metadata -->
  <modelVersion>4.0.0</modelVersion>
  <groupId>org.jetbrains.kotlin</groupId>
  <artifactId>kotlin-gradle-plugin</artifactId>
  <version>2.1.20</version>
  <name>Kotlin Gradle Plugin</name>
  <description>Kotlin Gradle Plugin</description>
  <url>https://kotlinlang.org/</url>
  <licenses>
    <license>
      <name>The Apache License, Version 2.0</name>
      <url>http://www.apache.org/licenses/LICENSE-2.0.txt</url>
    </license>
  </licenses>
  <developers>
    <developer>
      <name>Kotlin Team</name>
      <organization>JetBrains</organization>
      <organizationUrl>https://www.jetbrains.com</organizationUrl>
    </developer>
  </developers>
  <scm>
    <connection>scm:git:https://github.com/JetBrains/kotlin.git</connection>
    <developerConnection>scm:git:https://github.com/JetBrains/kotlin.git</developerConnection>
    <url>https://github.com/JetBrains/kotlin</url>
  </scm>
  <dependencyManagement>
    <dependencies>
      <dependency>
        <groupId>org.jetbrains.kotlin</groupId>
        <artifactId>kotlin-gradle-plugins-bom</artifactId>
        <version>2.1.20</version>
        <type>pom</type>
        <scope>import</scope>
      </dependency>
    </dependencies>
  </dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-gradle-plugin-api</artifactId>
      <version>2.1.20</version>
      <scope>compile</scope>
      <exclusions>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-reflect</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk8</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk7</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-script-runtime</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-common</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-gradle-plugin-model</artifactId>
      <version>2.1.20</version>
      <scope>compile</scope>
      <exclusions>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-reflect</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk8</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk7</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-script-runtime</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-common</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>fus-statistics-gradle-plugin</artifactId>
      <version>2.1.20</version>
      <scope>compile</scope>
      <exclusions>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-reflect</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk8</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk7</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-script-runtime</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-common</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-gradle-plugin-idea</artifactId>
      <version>2.1.20</version>
      <scope>runtime</scope>
      <exclusions>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-reflect</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk8</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk7</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-script-runtime</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-common</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-gradle-plugin-idea-proto</artifactId>
      <version>2.1.20</version>
      <scope>runtime</scope>
      <exclusions>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-reflect</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk8</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk7</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-script-runtime</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-common</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-klib-commonizer-api</artifactId>
      <version>2.1.20</version>
      <scope>runtime</scope>
      <exclusions>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-reflect</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk8</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk7</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-script-runtime</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-common</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-build-statistics</artifactId>
      <version>2.1.20</version>
      <scope>runtime</scope>
      <exclusions>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-reflect</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk8</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk7</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-script-runtime</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-common</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-util-klib-metadata</artifactId>
      <version>2.1.20</version>
      <scope>runtime</scope>
      <exclusions>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-reflect</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk8</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk7</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-script-runtime</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-common</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-compiler-runner</artifactId>
      <version>2.1.20</version>
      <scope>runtime</scope>
      <exclusions>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-compiler-embeddable</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-reflect</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk8</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-jdk7</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-script-runtime</artifactId>
        </exclusion>
        <exclusion>
          <groupId>org.jetbrains.kotlin</groupId>
          <artifactId>kotlin-stdlib-common</artifactId>
        </exclusion>
      </exclusions>
    </dependency>
  </dependencies>
</project>    
""".trimIndent()

@Language("XML")
private val IGNORED_METADATA = """
<?xml version='1.0' encoding='UTF-8'?>
<metadata>
  <groupId>com.example</groupId>
  <artifactId>ignored</artifactId>
  <versioning>
    <latest>1.1.0</latest>
    <release>1.1.0</release>
    <versions>
      <version>1.0.0</version>
      <version>1.1.0</version>
    </versions>
    <lastUpdated>20250409170101</lastUpdated>
  </versioning>
</metadata>
""".trimIndent()

@Language("XML")
private val UP_TO_DATE_METADATA = """
<?xml version='1.0' encoding='UTF-8'?>
<metadata>
  <groupId>com.example</groupId>
  <artifactId>up-to-date</artifactId>
  <versioning>
    <latest>1.0.0</latest>
    <release>1.0.0</release>
    <versions>
      <version>1.0.0</version>
      <version>0.9.0</version>
    </versions>
    <lastUpdated>20250409170101</lastUpdated>
  </versioning>
</metadata>
""".trimIndent()

@Language("XML")
private val CAUPAIN_METADATA = """
    <?xml version='1.0' encoding='US-ASCII'?>
    <metadata>
      <groupId>com.deezer.caupain</groupId>
      <artifactId>com.deezer.caupain.gradle.plugin</artifactId>
      <version>999999.99999.9999</version>
      <versioning>
        <latest>999999.99999.9999</latest>
        <release>999999.99999.9999</release>
        <versions>
          <version>1.0.0</version><version>1.0.1</version><version>1.1.0</version><version>999999.99999.9999</version>
        </versions>
        <lastUpdated>20250525142626</lastUpdated>
      </versioning>
    </metadata>    
""".trimIndent()

@Language("JSON")
private val GRADLE_VERSION_JSON = """
{
  "version" : "99.0.0",
  "buildTime" : "20250225092214+0000",
  "current" : true,
  "snapshot" : false,
  "nightly" : false,
  "releaseNightly" : false,
  "activeRc" : false,
  "rcFor" : "",
  "milestoneFor" : "",
  "broken" : false,
  "checksum": "84fbba45c7f4c64abc77460e1c00f541e9f960e3c7ed2538f1ede19eacd873ae"
}    
""".trimIndent()

@Language("HTML")
private fun expectedHtmlResult(
    gradleVersion: String,
    version: String,
) = """
<html>
  <head>
    <style>
        body {
          background-color: Canvas;
          color: CanvasText;
          color-scheme: light dark;
        }
            
        th,
        td {
          border: 1px solid ButtonBorder;
          padding: 8px 10px;
        }
        
        td {
          text-align: center;
        }
        
        tr:nth-of-type(even) {
          background-color: ButtonFace;
        }
        
        table {
          border-collapse: collapse;
          border: 2px solid ButtonBorder;
          width: 100%;
        }  
        </style>
  </head>
  <body>
    <h1>Dependency updates</h1>
    <h2>Self Update</h2>
    <p>Caupain current version is $version whereas last version is 999999.99999.9999.<br>You can update Caupain via plugins</p>
    <h2>Gradle</h2>
    <p>Gradle current version is $gradleVersion whereas last version is 99.0.0. See <a href="https://docs.gradle.org/99.0.0/release-notes.html">release note</a>.</p>
    <h2>Version References</h2>
    <p>
      <table>
        <tr>
          <th>Id</th>
          <th>Current version</th>
          <th>Updated version</th>
          <th>Details</th>
        </tr>
        <tr>
          <td>coreKtx</td>
          <td>1.16.0</td>
          <td>1.17.0</td>
          <td>Libraries: <a href="#update_LIBRARY_androidx-core-ktx">androidx-core-ktx</a></td>
        </tr>
        <tr>
          <td>kotlin</td>
          <td>2.0.21</td>
          <td>2.1.20</td>
          <td>Plugins: <a href="#update_PLUGIN_kotlin-android">kotlin-android</a></td>
        </tr>
      </table>
    </p>
    <h2>Libraries</h2>
    <p>
      <table>
        <tr>
          <th>Id</th>
          <th>Name</th>
          <th>Current version</th>
          <th>Updated version</th>
          <th>URLs</th>
        </tr>
        <tr id="update_LIBRARY_androidx-core-ktx">
          <td>androidx.core:core-ktx</td>
          <td>Core Kotlin Extensions</td>
          <td>1.16.0</td>
          <td>1.17.0</td>
          <td><a href="https://developer.android.com/jetpack/androidx/releases/core#1.17.0">Project</a></td>
        </tr>
      </table>
    </p>
    <h2>Plugins</h2>
    <p>
      <table>
        <tr>
          <th>Id</th>
          <th>Name</th>
          <th>Current version</th>
          <th>Updated version</th>
          <th>URLs</th>
        </tr>
        <tr id="update_PLUGIN_kotlin-android">
          <td>org.jetbrains.kotlin.android</td>
          <td>Kotlin Gradle Plugin</td>
          <td>2.0.21</td>
          <td>2.1.20</td>
          <td><a href="https://kotlinlang.org/">Project</a></td>
        </tr>
      </table>
    </p>
    <h2>Ignored</h2>
    <p>
      <table>
        <tr>
          <th>Id</th>
          <th>Current version</th>
          <th>Updated version</th>
        </tr>
        <tr>
          <td>com.example:ignored</td>
          <td>1.0.0</td>
          <td>1.1.0</td>
        </tr>
      </table>
    </p>
    <h2>Up-to-date</h2>
    <p>
      <table>
        <tr>
          <th>Type</th>
          <th>Id</th>
          <th>Current version</th>
        </tr>
        <tr>
          <td>Library</td>
          <td>com.example:up-to-date</td>
          <td>1.0.0</td>
        </tr>
      </table>
    </p>
  </body>
</html>    
""".trimIndent().trim()

private fun expectedConsoleResult(
    gradleVersion: String,
    version: String,
) = """
Updates are available
Caupain can be updated from version $version to version 999999.99999.9999 via plugins
Gradle: $gradleVersion -> 99.0.0
Versions updates:
- coreKtx: 1.16.0 -> 1.17.0
- kotlin: 2.0.21 -> 2.1.20
Library updates:
- androidx.core:core-ktx: 1.16.0 -> 1.17.0
Plugin updates:
- org.jetbrains.kotlin.android: 2.0.21 -> 2.1.20
Ignored updates:
- com.example:ignored: 1.0.0 -> 1.1.0
Up-to-date dependencies:
- Library com.example:up-to-date: 1.0.0
""".trimIndent().trim()

@Language("Markdown")
private fun expectedMarkdownResult(
    gradleVersion: String,
    version: String,
) = """
# Dependency updates
## Caupain
Caupain current version is $version whereas last version is 999999.99999.9999
You can update Caupain via plugins
## Gradle
Gradle current version is $gradleVersion whereas last version is 99.0.0. See [https://docs.gradle.org/99.0.0/release-notes.html](https://docs.gradle.org/99.0.0/release-notes.html).
## Version References
| Id      | Current version | Updated version | Details                      |
| ------- | --------------- | --------------- | ---------------------------- |
| coreKtx | 1.16.0          | 1.17.0          | Libraries: androidx-core-ktx |
| kotlin  | 2.0.21          | 2.1.20          | Plugins: kotlin-android      |
## Libraries
| Id                     | Name                   | Current version | Updated version | URL                                                                            |
| ---------------------- | ---------------------- | --------------- | --------------- | ------------------------------------------------------------------------------ |
| androidx.core:core-ktx | Core Kotlin Extensions | 1.16.0          | 1.17.0          | [Project](https://developer.android.com/jetpack/androidx/releases/core#1.17.0) |
## Plugins
| Id                           | Name                 | Current version | Updated version | URL                                |
| ---------------------------- | -------------------- | --------------- | --------------- | ---------------------------------- |
| org.jetbrains.kotlin.android | Kotlin Gradle Plugin | 2.0.21          | 2.1.20          | [Project](https://kotlinlang.org/) |
## Ignored
| Id                  | Current version | Updated version |
| ------------------- | --------------- | --------------- |
| com.example:ignored | 1.0.0           | 1.1.0           |
## Up-to-date
| Type    | Id                     | Current version |
| ------- | ---------------------- | --------------- |
| Library | com.example:up-to-date | 1.0.0           |
""".trimIndent().trim()

@Language("JSON")
private fun expectedJsonResult(
    gradleVersion: String,
    version: String,
) = """
{
    "gradleUpdateInfo": {
        "currentVersion": {
            "version": "$gradleVersion",
            "isSnapshot": false
        },
        "updatedVersion": {
            "version": "99.0.0",
            "isSnapshot": false
        },
        "checksum": null
    },
    "updateInfos": {
        "libraries": [
            {
                "dependency": "androidx-core-ktx",
                "dependencyId": "androidx.core:core-ktx",
                "name": "Core Kotlin Extensions",
                "url": "https://developer.android.com/jetpack/androidx/releases/core#1.17.0",
                "releaseNoteUrl": null,
                "currentVersion": "1.16.0",
                "updatedVersion": "1.17.0"
            }
        ],
        "plugins": [
            {
                "dependency": "kotlin-android",
                "dependencyId": "org.jetbrains.kotlin.android",
                "name": "Kotlin Gradle Plugin",
                "url": "https://kotlinlang.org/",
                "releaseNoteUrl": null,
                "currentVersion": "2.0.21",
                "updatedVersion": "2.1.20"
            }
        ]
    },
    "ignoredUpdateInfos": [
        {
            "dependency": "ignored",
            "dependencyId": "com.example:ignored",
            "name": null,
            "url": null,
            "releaseNoteUrl": null,
            "currentVersion": "1.0.0",
            "updatedVersion": "1.1.0"
        }
    ],
    "upToDateDependencies": [
        {
            "type": "library",
            "group": "com.example",
            "name": "up-to-date",
            "version": "1.0.0"
        }
    ],
    "versionReferenceInfo": [
        {
            "id": "coreKtx",
            "libraryKeys": [
                "androidx-core-ktx"
            ],
            "updatedLibraries": {
                "androidx-core-ktx": "1.17.0"
            },
            "pluginKeys": [],
            "updatedPlugins": {},
            "currentVersion": "1.16.0",
            "updatedVersion": "1.17.0"
        },
        {
            "id": "kotlin",
            "libraryKeys": [],
            "updatedLibraries": {},
            "pluginKeys": [
                "kotlin-android"
            ],
            "updatedPlugins": {
                "kotlin-android": "2.1.20"
            },
            "currentVersion": "2.0.21",
            "updatedVersion": "2.1.20"
        }
    ],
    "selfUpdateInfo": {
        "currentVersion": "$version",
        "updatedVersion": "999999.99999.9999",
        "sources": [
            "plugins"
        ]
    }
}    
""".trimIndent().trim()

@Language("JSON")
private fun expectedJsonResultWithoutSelfUpdate(
    gradleVersion: String,
) = """
{
    "gradleUpdateInfo": {
        "currentVersion": {
            "version": "$gradleVersion",
            "isSnapshot": false
        },
        "updatedVersion": {
            "version": "99.0.0",
            "isSnapshot": false
        },
        "checksum": null
    },
    "updateInfos": {
        "libraries": [
            {
                "dependency": "androidx-core-ktx",
                "dependencyId": "androidx.core:core-ktx",
                "name": "Core Kotlin Extensions",
                "url": "https://developer.android.com/jetpack/androidx/releases/core#1.17.0",
                "releaseNoteUrl": null,
                "currentVersion": "1.16.0",
                "updatedVersion": "1.17.0"
            }
        ],
        "plugins": [
            {
                "dependency": "kotlin-android",
                "dependencyId": "org.jetbrains.kotlin.android",
                "name": "Kotlin Gradle Plugin",
                "url": "https://kotlinlang.org/",
                "releaseNoteUrl": null,
                "currentVersion": "2.0.21",
                "updatedVersion": "2.1.20"
            }
        ]
    },
    "ignoredUpdateInfos": [
        {
            "dependency": "ignored",
            "dependencyId": "com.example:ignored",
            "name": null,
            "url": null,
            "releaseNoteUrl": null,
            "currentVersion": "1.0.0",
            "updatedVersion": "1.1.0"
        }
    ],
    "upToDateDependencies": [
        {
            "type": "library",
            "group": "com.example",
            "name": "up-to-date",
            "version": "1.0.0"
        }
    ],
    "versionReferenceInfo": [
        {
            "id": "coreKtx",
            "libraryKeys": [
                "androidx-core-ktx"
            ],
            "updatedLibraries": {
                "androidx-core-ktx": "1.17.0"
            },
            "pluginKeys": [],
            "updatedPlugins": {},
            "currentVersion": "1.16.0",
            "updatedVersion": "1.17.0"
        },
        {
            "id": "kotlin",
            "libraryKeys": [],
            "updatedLibraries": {},
            "pluginKeys": [
                "kotlin-android"
            ],
            "updatedPlugins": {
                "kotlin-android": "2.1.20"
            },
            "currentVersion": "2.0.21",
            "updatedVersion": "2.1.20"
        }
    ],
    "selfUpdateInfo": null
}    
""".trimIndent().trim()

private val GRADLE_ISOLATED_PROJECTS_MIN_VERSION = GradleVersion.version("9.7.0")

private val GRADLE_TESTED_VERSIONS by lazy {
    setOf(
        GradleVersion.current(),
        GRADLE_ISOLATED_PROJECTS_MIN_VERSION,
        GradleVersion.version("9.0.0")
    ).toList()
}
