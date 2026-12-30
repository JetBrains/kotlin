/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import io.ktor.http.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.runBlocking
import org.gradle.api.logging.LogLevel
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.build.report.metrics.NATIVE_IN_EXECUTOR
import org.jetbrains.kotlin.build.report.metrics.NATIVE_IN_PROCESS
import org.jetbrains.kotlin.build.report.metrics.RUN_ENTRY_POINT
import org.jetbrains.kotlin.build.report.statistics.BuildDataType
import org.jetbrains.kotlin.build.report.statistics.StatTag
import org.jetbrains.kotlin.gradle.report.BuildReportType
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.BuildOptions.IsolatedProjectsMode
import org.jetbrains.kotlin.gradle.util.HttpBuildReport
import org.jetbrains.kotlin.gradle.util.HttpTaskReport
import org.jetbrains.kotlin.gradle.util.awaitInitialization
import org.jetbrains.kotlin.gradle.util.readHttpBuildReport
import org.jetbrains.kotlin.gradle.util.readHttpTaskReport
import org.jetbrains.kotlin.gradle.util.toJsonMetric
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.*

@DisplayName("Build statistics")
@MustRunOnChangesInGradle
class BuildStatisticsWithKtorIT : KGPBaseTest() {

    companion object {
        fun runWithKtorService(action: (Int) -> Unit) {
            var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
            try {
                server = embeddedServer(CIO, host = "localhost", port = 0)
                {
                    val requests = ArrayBlockingQueue<String>(10)

                    routing {
                        get("/isReady") {
                            call.respond(HttpStatusCode.OK)
                        }
                        post("/badRequest") {
                            call.respond(HttpStatusCode.BadRequest, "Some reason")
                        }
                        post("/put") {
                            val body = call.receive<String>()
                            requests.add(body)
                            call.respond(HttpStatusCode.OK)
                        }
                        get("/validate") {
                            try {
                                call.respond(status = HttpStatusCode.OK, requests.poll(2, TimeUnit.SECONDS))
                            } catch (e: Exception) {
                                call.respond(status = HttpStatusCode.NotFound, e.message ?: e::class)
                            }
                        }

                    }
                }.start()
                val port = runBlocking { server.engine.resolvedConnectors().single().port }
                awaitInitialization(port)
                action(port)
            } finally {
                server?.stop(1000, 1000)
            }
        }

        private fun validateCall(port: Int, validate: (String) -> Unit) {
            try {
                val connection = URL("http://localhost:$port/validate").openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connect()
                assertEquals(HttpStatusCode.OK.value, connection.responseCode)
                val body = connection.inputStream.bufferedReader().readText()
                validate(body)
            } catch (e: IOException) {
                fail("Unable to open connection: ${e.message}", e)
            }
        }

        private fun validateTaskData(port: Int, validate: (HttpTaskReport) -> Unit) {
            validateCall(port) { body ->
                val taskData = readHttpTaskReport(body)
                assertEquals(BuildDataType.TASK_DATA.name, taskData.type)
                validate(taskData)
            }
        }

        private fun validateBuildData(port: Int, validate: (HttpBuildReport) -> Unit) {
            validateCall(port) { body ->
                val buildData = readHttpBuildReport(body)
                assertEquals(BuildDataType.BUILD_DATA.name, buildData.type)
                validate(buildData)
            }
        }

    }

    @TestMetadata("incrementalMultiproject")
    @DisplayName("Http build report request problems are logged only ones")
    @GradleTest
    @JvmGradlePluginTests
    fun testHttpServiceWithBadRequest(gradleVersion: GradleVersion) {
        runWithKtorService { port ->
            project("incrementalMultiproject", gradleVersion) {
                enableStatisticReports(BuildReportType.HTTP, "http://localhost:$port/badRequest")
                build("assemble") {
                    assertOutputContainsExactlyTimes("Failed to send statistic to", 1)
                }
            }
        }
    }

    private fun simpleTestHttpReport(
        gradleVersion: GradleVersion,
        additionalProjectSetup: (TestProject) -> Unit = {},
        compileTaskAssertions: (HttpTaskReport) -> Unit,
    ) {
        runWithKtorService { port ->
            project("incrementalMultiproject", gradleVersion) {
                additionalProjectSetup(this)
                setProjectForTest(port)
                build("clean", "assemble") {
                    assertOutputDoesNotContain("Failed to send statistic to")
                }
            }
            validateTaskData(port) { taskData ->
                assertEquals(":lib:compileKotlin", taskData.taskName)
                compileTaskAssertions(taskData)
            }
            validateTaskData(port) { taskData ->
                assertEquals(":app:compileKotlin", taskData.taskName)
                compileTaskAssertions(taskData)
            }
            validateBuildData(port) { buildData ->
                assertContains(buildData.startParameters.tasks, "assemble")
            }
        }
    }

    @TestMetadata("incrementalMultiproject")
    @DisplayName("Validate mandatory field for http request body")
    @GradleTest
    @JvmGradlePluginTests
    fun testHttpRequest(gradleVersion: GradleVersion) {
        simpleTestHttpReport(gradleVersion) { taskData ->
            assertContains(taskData.tags, StatTag.NON_INCREMENTAL)
            assertContains(taskData.nonIncrementalAttributes, "UNKNOWN_CHANGES_IN_GRADLE_INPUTS")
            assertFalse(taskData.performanceMetrics.keys.isEmpty())
            assertFalse(taskData.buildTimesMetrics.keys.isEmpty())
            assertFalse(taskData.compilerArguments.isEmpty())
            assertEquals(
                defaultBuildOptions.kotlinVersion, taskData.kotlinVersion,
                "Unexpected kotlinVersion: ${taskData.kotlinVersion} instead of ${defaultBuildOptions.kotlinVersion}"
            )
        }
    }

    @TestMetadata("incrementalMultiproject")
    @DisplayName("Compiler arguments reporting can be disabled")
    @GradleTest
    @JvmGradlePluginTests
    fun testDisablingCompilerArgumentsReporting(gradleVersion: GradleVersion) {
        simpleTestHttpReport(gradleVersion, { project ->
            project.gradleProperties.append(
                """
                |
                |kotlin.build.report.include_compiler_arguments=false
                """.trimMargin()
            )
        }) { taskData ->
            assertContains(taskData.tags, StatTag.NON_INCREMENTAL)
            assertContains(taskData.nonIncrementalAttributes, "UNKNOWN_CHANGES_IN_GRADLE_INPUTS")
            assertFalse(taskData.performanceMetrics.keys.isEmpty())
            assertFalse(taskData.buildTimesMetrics.keys.isEmpty())
            assertTrue(taskData.compilerArguments.isEmpty())
            assertEquals(
                defaultBuildOptions.kotlinVersion, taskData.kotlinVersion,
                "Unexpected kotlinVersion: ${taskData.kotlinVersion} instead of ${defaultBuildOptions.kotlinVersion}"
            )
        }
    }

    @TestMetadata("incrementalMultiproject")
    @DisplayName("Validate configuration cache tag")
    @GradleTest
    @JvmGradlePluginTests
    fun testConfigurationCache(gradleVersion: GradleVersion) {
        runWithKtorService { port ->

            project("incrementalMultiproject", gradleVersion) {
                setProjectForTest(port)
                build("assemble") {
                    assertOutputDoesNotContain("Failed to send statistic to")
                }
                projectPath.resolve("lib/src/main/kotlin/bar/B.kt").modify { it.replace("fun b() {}", "fun b() = 1") }
                build("assemble") {
                    assertOutputDoesNotContain("Failed to send statistic to")
                }
            }
            validateTaskData(port) { taskData ->
                assertEquals(":lib:compileKotlin", taskData.taskName)
                assertContentEquals(
                    listOf(
                        StatTag.ARTIFACT_TRANSFORM,
                        StatTag.NON_INCREMENTAL,
                        StatTag.CONFIGURATION_CACHE,
                        StatTag.KOTLIN_2,
                    ),
                    taskData.tags.sorted(),
                )
                assertEquals(
                    defaultBuildOptions.kotlinVersion, taskData.kotlinVersion,
                    "Unexpected kotlinVersion: ${taskData.kotlinVersion} instead of ${defaultBuildOptions.kotlinVersion}"
                )
            }
            validateTaskData(port) { taskData ->
                assertEquals(":app:compileKotlin", taskData.taskName)
                assertContentEquals(
                    listOf(
                        StatTag.ARTIFACT_TRANSFORM,
                        StatTag.NON_INCREMENTAL,
                        StatTag.CONFIGURATION_CACHE,
                        StatTag.KOTLIN_2
                    ), taskData.tags.sorted()
                )
                assertEquals(
                    defaultBuildOptions.kotlinVersion, taskData.kotlinVersion,
                    "Unexpected kotlinVersion: ${taskData.kotlinVersion} instead of ${defaultBuildOptions.kotlinVersion}"
                )
            }
            validateBuildData(port) { buildData ->
                assertContains(buildData.startParameters.tasks, "assemble")
            }
            //second build
            validateTaskData(port) { taskData ->
                assertEquals(":lib:compileKotlin", taskData.taskName)
                assertContentEquals(
                    listOf(StatTag.ARTIFACT_TRANSFORM, StatTag.INCREMENTAL, StatTag.CONFIGURATION_CACHE, StatTag.KOTLIN_2),
                    taskData.tags.sorted()
                )
            }
            validateTaskData(port) { taskData ->
                assertEquals(":app:compileKotlin", taskData.taskName)
                assertContentEquals(
                    listOf(StatTag.ARTIFACT_TRANSFORM, StatTag.INCREMENTAL, StatTag.CONFIGURATION_CACHE, StatTag.KOTLIN_2),
                    taskData.tags.sorted()
                )
            }
        }
    }

    @DisplayName("Validate build with project isolation")
    @GradleTest
    @JvmGradlePluginTests
    @TestMetadata("incrementalMultiproject")
    fun testProjectIsolation(gradleVersion: GradleVersion) {
        runWithKtorService { port ->

            project(
                "incrementalMultiproject",
                gradleVersion,
                buildOptions = defaultBuildOptions.copy(
                    isolatedProjects = IsolatedProjectsMode.ENABLED,
                )
            ) {
                setProjectForTest(port)
                build("assemble", "--stacktrace") {
                    assertOutputDoesNotContain("Failed to send statistic to")
                }
            }
            validateTaskData(port) { taskData ->
                assertEquals(":lib:compileKotlin", taskData.taskName)
            }
            validateTaskData(port) { taskData ->
                assertEquals(":app:compileKotlin", taskData.taskName)
            }

            validateBuildData(port) { buildData ->
                assertContains(buildData.startParameters.tasks, "assemble")
                assertNotEquals(buildData.gitBranch, "Unset")
            }
        }
    }

    @TestMetadata("k2-native-intermediate-metadata")
    @DisplayName("Build reports for native")
    @GradleTest
    @NativeGradlePluginTests
    fun buildReportForNative(gradleVersion: GradleVersion) {
        runWithKtorService { port ->
            nativeProject(
                "k2-native-intermediate-metadata",
                gradleVersion,
                buildOptions = defaultBuildOptions.copy(
                    logLevel = LogLevel.WARN,
                    // CC disrupts task order to validate, so it's disabled to ensure the proper task order
                    configurationCache = BuildOptions.ConfigurationCacheValue.DISABLED,
                    isolatedProjects = IsolatedProjectsMode.DISABLED,
                ),
            ) {
                setProjectForTest(port)
                build(
                    "build",
                    // Disables cache for explicit task execution and metric collection
                    "-Pkotlin.mpp.enableNativeDistributionCommonizationCache=false",
                ) {
                    assertOutputDoesNotContain("Failed to send statistic to")
                }
            }
            val commonizerNativeDistributionTask = ":commonizeNativeDistribution"
            validateTaskData(port) { taskReport ->
                assertEquals(commonizerNativeDistributionTask, taskReport.taskName)

                assertContains(
                    taskReport.buildTimesMetrics.keys,
                    NATIVE_IN_EXECUTOR.toJsonMetric(),
                    "Assertion failed for task \"$commonizerNativeDistributionTask\""
                )
                assertEquals(
                    defaultBuildOptions.kotlinVersion, taskReport.kotlinVersion,
                    "Unexpected kotlinVersion: ${taskReport.kotlinVersion} instead of ${defaultBuildOptions.kotlinVersion}"
                )
            }

            val compileNativeTasks = listOf(
                ":compileCommonMainKotlinMetadata",
                ":compileNativeMainKotlinMetadata",
            )

            for (task in compileNativeTasks) {
                validateTaskData(port) { taskReport ->
                    //can be sure in task execution order
                    assertEquals(task, taskReport.taskName)

                    assertContains(
                        taskReport.buildTimesMetrics.keys,
                        NATIVE_IN_PROCESS.toJsonMetric(),
                        "Assertion failed for task \"$task\""
                    )
                    assertContains(
                        taskReport.buildTimesMetrics.keys,
                        RUN_ENTRY_POINT.toJsonMetric(),
                        "Assertion failed for task \"$task\""
                    )
                    assertEquals(
                        defaultBuildOptions.kotlinVersion, taskReport.kotlinVersion,
                        "Unexpected kotlinVersion: ${taskReport.kotlinVersion} instead of ${defaultBuildOptions.kotlinVersion}"
                    )
                }
            }
        }
    }

    private fun TestProject.setProjectForTest(port: Int) {
        enableStatisticReports(BuildReportType.HTTP, "http://localhost:$port/put")
    }
}






