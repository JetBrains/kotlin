/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
import org.jetbrains.kotlin.build.report.statistics.BuildFinishStatisticsData
import org.jetbrains.kotlin.build.report.statistics.StatTag
import org.jetbrains.kotlin.build.report.statistics.json.buildExecutionDataGson
import org.jetbrains.kotlin.gradle.report.BuildReportType
import org.jetbrains.kotlin.gradle.report.data.GradleCompileStatisticsData
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.BuildOptions.IsolatedProjectsMode
import org.jetbrains.kotlin.gradle.util.awaitInitialization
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
    override val defaultBuildOptions: BuildOptions
        get() = super.defaultBuildOptions.disableBuildCache(
            "Build statistics have no compilation metrics for tasks loaded from the build cache"
        )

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

        private fun validateCall(port: Int, validate: (JsonObject) -> Unit) {
            try {
                val connection = URL("http://localhost:$port/validate").openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connect()
                assertEquals(HttpStatusCode.OK.value, connection.responseCode)
                val body = connection.inputStream.bufferedReader().readText()
                val jsonObject = JsonParser.parseString(body).asJsonObject
                validate(jsonObject)
            } catch (e: IOException) {
                fail("Unable to open connection: ${e.message}", e)
            }
        }

        fun validateTaskData(port: Int, validate: (GradleCompileStatisticsData) -> Unit) {
            validateCall(port) { jsonObject ->
                val type = jsonObject["type"].asString
                assertEquals(BuildDataType.TASK_DATA, BuildDataType.valueOf(type))
                val taskData = buildExecutionDataGson.fromJson(jsonObject, GradleCompileStatisticsData::class.java)
                validate(taskData)
            }
        }

        fun validateBuildData(port: Int, validate: (BuildFinishStatisticsData) -> Unit) {
            validateCall(port) { jsonObject ->
                val type = jsonObject["type"].asString
                assertEquals(BuildDataType.BUILD_DATA, BuildDataType.valueOf(type))
                val buildData = buildExecutionDataGson.fromJson(jsonObject, BuildFinishStatisticsData::class.java)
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
        compileTaskAssertions: (GradleCompileStatisticsData) -> Unit,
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
                assertEquals(":lib:compileKotlin", taskData.getTaskName())
                compileTaskAssertions(taskData)
            }
            validateTaskData(port) { taskData ->
                assertEquals(":app:compileKotlin", taskData.getTaskName())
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
            assertContains(taskData.getTags(), StatTag.NON_INCREMENTAL)
            assertContains(taskData.getNonIncrementalAttributes().map { it.name }, "UNKNOWN_CHANGES_IN_GRADLE_INPUTS")
            assertFalse(taskData.getPerformanceMetrics().keys.isEmpty())
            assertFalse(taskData.getBuildTimesMetrics().keys.isEmpty())
            assertFalse(taskData.getCompilerArguments().isEmpty())
            assertEquals(
                defaultBuildOptions.kotlinVersion, taskData.getKotlinVersion(),
                "Unexpected kotlinVersion: ${taskData.getKotlinVersion()} instead of ${defaultBuildOptions.kotlinVersion}"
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
            assertContains(taskData.getTags(), StatTag.NON_INCREMENTAL)
            assertContains(taskData.getNonIncrementalAttributes().map { it.name }, "UNKNOWN_CHANGES_IN_GRADLE_INPUTS")
            assertFalse(taskData.getPerformanceMetrics().keys.isEmpty())
            assertFalse(taskData.getBuildTimesMetrics().keys.isEmpty())
            assertTrue(taskData.getCompilerArguments().isEmpty())
            assertEquals(
                defaultBuildOptions.kotlinVersion, taskData.getKotlinVersion(),
                "Unexpected kotlinVersion: ${taskData.getKotlinVersion()} instead of ${defaultBuildOptions.kotlinVersion}"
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
                assertEquals(":lib:compileKotlin", taskData.getTaskName())
                assertContentEquals(
                    listOf(
                        StatTag.ARTIFACT_TRANSFORM,
                        StatTag.NON_INCREMENTAL,
                        StatTag.CONFIGURATION_CACHE,
                        StatTag.KOTLIN_2,
                    ),
                    taskData.getTags().sorted(),
                )
                assertEquals(
                    defaultBuildOptions.kotlinVersion, taskData.getKotlinVersion(),
                    "Unexpected kotlinVersion: ${taskData.getKotlinVersion()} instead of ${defaultBuildOptions.kotlinVersion}"
                )
            }
            validateTaskData(port) { taskData ->
                assertEquals(":app:compileKotlin", taskData.getTaskName())
                assertContentEquals(
                    listOf(
                        StatTag.ARTIFACT_TRANSFORM,
                        StatTag.NON_INCREMENTAL,
                        StatTag.CONFIGURATION_CACHE,
                        StatTag.KOTLIN_2
                    ), taskData.getTags().sorted()
                )
                assertEquals(
                    defaultBuildOptions.kotlinVersion, taskData.getKotlinVersion(),
                    "Unexpected kotlinVersion: ${taskData.getKotlinVersion()} instead of ${defaultBuildOptions.kotlinVersion}"
                )
            }
            validateBuildData(port) { buildData ->
                assertContains(buildData.startParameters.tasks, "assemble")
            }
            //second build
            validateTaskData(port) { taskData ->
                assertEquals(":lib:compileKotlin", taskData.getTaskName())
                assertContentEquals(
                    listOf(StatTag.ARTIFACT_TRANSFORM, StatTag.INCREMENTAL, StatTag.CONFIGURATION_CACHE, StatTag.KOTLIN_2),
                    taskData.getTags().sorted()
                )
            }
            validateTaskData(port) { taskData ->
                assertEquals(":app:compileKotlin", taskData.getTaskName())
                assertContentEquals(
                    listOf(StatTag.ARTIFACT_TRANSFORM, StatTag.INCREMENTAL, StatTag.CONFIGURATION_CACHE, StatTag.KOTLIN_2),
                    taskData.getTags().sorted()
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
                assertEquals(":lib:compileKotlin", taskData.getTaskName())
            }
            validateTaskData(port) { taskData ->
                assertEquals(":app:compileKotlin", taskData.getTaskName())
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
                assertEquals(commonizerNativeDistributionTask, taskReport.getTaskName())

                assertContains(
                    taskReport.getBuildTimesMetrics().keys,
                    NATIVE_IN_EXECUTOR,
                    "Assertion failed for task \"$commonizerNativeDistributionTask\""
                )
                assertEquals(
                    defaultBuildOptions.kotlinVersion, taskReport.getKotlinVersion(),
                    "Unexpected kotlinVersion: ${taskReport.getKotlinVersion()} instead of ${defaultBuildOptions.kotlinVersion}"
                )
            }

            val compileNativeTasks = listOf(
                ":compileCommonMainKotlinMetadata",
                ":compileNativeMainKotlinMetadata",
            )

            for (task in compileNativeTasks) {
                validateTaskData(port) { taskReport ->
                    //can be sure in task execution order
                    assertEquals(task, taskReport.getTaskName())

                    assertContains(
                        taskReport.getBuildTimesMetrics().keys,
                        NATIVE_IN_PROCESS,
                        "Assertion failed for task \"$task\""
                    )
                    assertContains(
                        taskReport.getBuildTimesMetrics().keys,
                        RUN_ENTRY_POINT,
                        "Assertion failed for task \"$task\""
                    )
                    assertEquals(
                        defaultBuildOptions.kotlinVersion, taskReport.getKotlinVersion(),
                        "Unexpected kotlinVersion: ${taskReport.getKotlinVersion()} instead of ${defaultBuildOptions.kotlinVersion}"
                    )
                }
            }
        }
    }

    private fun TestProject.setProjectForTest(port: Int) {
        enableStatisticReports(BuildReportType.HTTP, "http://localhost:$port/put")
    }
}






