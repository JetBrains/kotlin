/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.internal.GradleInternal
import org.gradle.api.logging.LogLevel
import org.gradle.api.logging.configuration.WarningMode
import org.gradle.internal.operations.BuildOperationListener
import org.gradle.internal.operations.BuildOperationListenerManager
import org.gradle.internal.operations.DefaultBuildOperationListenerManager
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.build.report.statistics.formatSize
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.gradle.internal.build.metrics.GradleBuildMetricsData
import org.jetbrains.kotlin.gradle.internals.asFinishLogMessage
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.report.BuildReportType
import org.jetbrains.kotlin.gradle.report.data.BuildExecutionData
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilerExecutionStrategy
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.BuildOptions.ConfigurationCacheValue
import org.jetbrains.kotlin.gradle.testbase.BuildOptions.IsolatedProjectsMode
import org.jetbrains.kotlin.gradle.testbase.TestVersions.ThirdPartyDependencies.GRADLE_DEVELOCITY_PLUGIN_VERSION
import org.jetbrains.kotlin.gradle.testbase.TestVersions.ThirdPartyDependencies.GRADLE_ENTERPRISE_PLUGIN_VERSION
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.util.BuildOperationRecordImpl
import org.jetbrains.kotlin.gradle.util.readJsonReport
import org.jetbrains.kotlin.gradle.utils.normalizedAbsolutePath
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import java.io.ObjectInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.*
import kotlin.streams.asSequence
import kotlin.test.*

@DisplayName("Build reports")
@MustRunOnChangesInGradle
class BuildReportsIT : KGPBaseTest() {
    override val defaultBuildOptions: BuildOptions
        get() = super.defaultBuildOptions.copy(
            buildReport = listOf(BuildReportType.FILE)
        )

    private val GradleProject.reportFile: Path
        get() = projectPath.getSingleFileInDir("build/reports/kotlin-build")

    @TestMetadata("simpleProject")
    @DisplayName("Build report is created")
    @GradleTest
    @JvmGradlePluginTests
    fun testBuildReportSmokeTest(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            build("assemble") {
                assertBuildReportPathIsPrinted()
            }

            build("clean", "assemble") {
                assertBuildReportPathIsPrinted()
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("Build report output property accepts only certain values")
    @GradleTest
    @JvmGradlePluginTests
    fun testBuildReportOutputProperty(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            buildAndFail("assemble", "-Pkotlin.build.report.output=file,invalid") {
                assertOutputContains("Unknown output type:")
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("Build metrics produces valid report")
    @GradleTest
    @JvmGradlePluginTests
    fun testBuildMetricsSmokeTest(gradleVersion: GradleVersion) {
        testBuildReport("simpleProject", "assemble", gradleVersion)
    }

    @TestMetadata("mppJvmWithJava")
    @DisplayName("Build metrics produces valid report for mpp-jvm")
    @GradleTest
    @JvmGradlePluginTests
    fun testBuildMetricsForMppJvm(gradleVersion: GradleVersion) {
        testBuildReport("mppJvmWithJava", "assemble", gradleVersion)
    }

    @TestMetadata("kotlin-js-package-module-name")
    @DisplayName("Build metrics produces valid report for mpp-js")
    @GradleTest
    @JvmGradlePluginTests
    fun testBuildMetricsForMppJs(gradleVersion: GradleVersion) {
        testBuildReport(
            "kotlin-js-package-module-name",
            "assemble",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            disableIsolatedProjects = true,
        )
    }

    @DisplayName("Build metrics produces valid report for JS project")
    @GradleTest
    @TestMetadata("kotlin-js-plugin-project")
    @JvmGradlePluginTests
    fun testBuildMetricsForJsProject(gradleVersion: GradleVersion) {
        testBuildReport(
            "kotlin-js-plugin-project",
            "compileKotlinJs",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            disableIsolatedProjects = true,
        )
    }

    @DisplayName("Build metrics produces valid report for lowerings in JS project")
    @GradleTest
    @TestMetadata("kotlin-js-plugin-project")
    @JvmGradlePluginTests
    fun testLoweringsBuildMetricsForJsProject(gradleVersion: GradleVersion) {
        testBuildReport(
            "kotlin-js-plugin-project",
            "compileKotlinJs",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            disableIsolatedProjects = true,
            freeCompilerArgs = listOf(
                "-Xklib-ir-inliner=full",
            ),
            buildReportOutput = BuildReportType.JSON,
        ) {
            validateJsonReport(
                taskName = "compileKotlinJs",
                CustomBuildTimeMetric.createIfDoesNotExistAndReturn("JsCodeOutliningLowering", IR_PRE_LOWERING),
                IR_PRE_LOWERING
            )
        }
    }

    private fun TestProject.validateJsonReport(
        taskName: String? = null,
        vararg metrics: BuildPerformanceMetric,
        additionalChecks: (BuildExecutionData) -> Unit = {},
    ) {
        val jsonReportFile = projectPath.getSingleFileInDir("report")
        assertTrue { jsonReportFile.exists() }
        val jsonReport = readJsonReport(jsonReportFile)
        assertNotNull(jsonReport)

        val buildMetrics = if (taskName != null) {
            jsonReport.buildOperationRecord.find { it.path.endsWith(taskName) }?.buildMetrics
                ?: error("No metrics for task $taskName was found")
        } else {
            jsonReport.aggregatedMetrics
        }

        val buildTimeMetrics = buildMetrics.buildTimes.buildTimesMapMs().keys + buildMetrics.buildPerformanceMetrics.asMap().keys
        val missedMetrics = metrics.filter { it !in buildTimeMetrics }.map { it.name }
        assertTrue("<${missedMetrics.joinToString(separator = ",")}> metrics are missing in JSON report") { missedMetrics.isEmpty() }

        additionalChecks(jsonReport)
    }

    private fun testBuildReport(
        project: String,
        task: String,
        gradleVersion: GradleVersion,
        disableIsolatedProjects: Boolean = false,
        freeCompilerArgs: List<String> = listOf(),
        expectedReportLines: List<String> = listOf(),
        buildReportOutput: BuildReportType = BuildReportType.FILE,
        reportValidation: TestProject.(String) -> Unit = { languageVersion ->
            validateBuildReportFile(
                nonIncrementalBuildFileExpectedContents(languageVersion),
                expectedReportLines
            )
        },
    ) {
        val buildOptions = if (disableIsolatedProjects) defaultBuildOptions.copy(
            isolatedProjects = IsolatedProjectsMode.DISABLED
        ) else defaultBuildOptions

        project(project, gradleVersion, buildOptions = buildOptions.copy(buildReport = listOf(buildReportOutput))) {
            val buildArguments = if (buildReportOutput == BuildReportType.JSON)
                arrayOf(task, "-Pkotlin.build.report.json.directory=${projectPath.resolve("report").pathString}")
            else arrayOf(task)

            addCompilerArgs(freeCompilerArgs)
            build(*buildArguments) {
                assertBuildReportPathIsPrinted()
            }
            //Should contain build metrics for all compile kotlin tasks
            reportValidation(LanguageVersion.LATEST_STABLE.versionString)
        }
    }

    private fun TestProject.addCompilerArgs(args: List<String>) {
        if (args.isNotEmpty()) {
            buildGradleKts.appendText(
                """
                tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
                    compilerOptions {
                        freeCompilerArgs.addAll(${args.joinToString { "\"$it\"" }})
                    }
                }
                """.trimIndent()
            )
        }
    }

    @DisplayName("Build metrics produces valid report for lowerings in Native project")
    @GradleTest
    @TestMetadata("native-incremental-simple")
    @NativeGradlePluginTests
    fun testLoweringsBuildMetricsForNativeProject(gradleVersion: GradleVersion) {
        testNativeBuildReport(
            "native-incremental-simple",
            "build",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            disableIsolatedProjects = true,
            freeCompilerArgs = listOf(
                "-Xklib-ir-inliner=full",
            ),
            buildReportOutput = BuildReportType.JSON,
            reportValidation = {
                validateJsonReport(taskName = null, *nativeBuildExpectedMetrics)
            }
        )
    }

    private fun testNativeBuildReport(
        project: String,
        task: String,
        gradleVersion: GradleVersion,
        disableIsolatedProjects: Boolean = false,
        freeCompilerArgs: List<String> = listOf(),
        additionalReportLines: List<String> = listOf(),
        buildReportOutput: BuildReportType = BuildReportType.FILE,
        reportValidation: TestProject.() -> Unit = {
            validateBuildReportFile(
                nativeBuildFileExpectedContents,
                additionalReportLines,
                doValidateSizeMetrics = false
            )
        },
    ) {
        val buildOptions = if (disableIsolatedProjects) defaultBuildOptions.copy(
            isolatedProjects = IsolatedProjectsMode.DISABLED
        ) else defaultBuildOptions

        nativeProject(project, gradleVersion, buildOptions = buildOptions.copy(buildReport = listOf(buildReportOutput))) {
            addNativeCompilerArgs(freeCompilerArgs)
            build(task, "-Pkotlin.build.report.json.directory=${projectPath.resolve("report").pathString}") {
                assertBuildReportPathIsPrinted()
            }
            //Should contain build metrics for all compile kotlin tasks
            reportValidation()
        }
    }

    private fun TestProject.addNativeCompilerArgs(args: List<String>) {
        if (args.isNotEmpty()) {
            buildGradleKts.appendText(
                """
                    
                kotlin {
                    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile>().configureEach {
                        compilerOptions {
                            freeCompilerArgs.addAll(${args.joinToString { "\"$it\"" }})
                        }
                    }
                }
                """.trimIndent()
            )
        }
    }

    val nativeBuildExpectedMetrics = arrayOf(
        CustomBuildTimeMetric.createIfDoesNotExistAndReturn("InlineFunctionSerializationPreProcessing", IR_PRE_LOWERING),
        CustomBuildTimeMetric.createIfDoesNotExistAndReturn("IrValidationBeforeLoweringsKlibSecondStagePhase", IR_LOWERING),
        CustomBuildTimeMetric.createIfDoesNotExistAndReturn("IrValidationAfterLoweringsSecondStagePhase", IR_LOWERING),
        CustomBuildTimeMetric.createIfDoesNotExistAndReturn("llvm-default.AlwaysInlinerPass", BACKEND),
        CustomBuildTimeMetric.createIfDoesNotExistAndReturn("InlineFunctionSerializationPreProcessing", IR_PRE_LOWERING),
        RUN_COMPILATION_IN_WORKER,
        NATIVE_IN_PROCESS,
        IR_PRE_LOWERING,
        IR_SERIALIZATION,
        IR_LOWERING,
        BACKEND
    )

    val nativeBuildFileExpectedContents = listOf(
        "Time metrics:",
        "Size metrics:",
    ) + nativeBuildExpectedMetrics.map { "${it.readableString}:" }

    val baseExpectedBuildTimeMetrics = listOf(
        RUN_COMPILATION,
        INCREMENTAL_COMPILATION_DAEMON,
    )
    val baseExpectedPerformanceBuildMetrics = listOf(
        CACHE_DIRECTORY_SIZE,
        COMPILE_ITERATION,
        SNAPSHOT_SIZE
    )

    private fun baseBuildFileExpectedContents(kotlinLanguageVersion: String) =
        (baseExpectedBuildTimeMetrics + baseExpectedPerformanceBuildMetrics).map { "${it.readableString}:" } + listOf(
            //region Metrics
            "Time metrics:",
            "Size metrics:",
            //endregion
            //region GC metrics
            "GC count:",
            "GC time:",
            //endregion
            //region Task info
            "Task info:",
            "Kotlin language version: $kotlinLanguageVersion",
            //endregion
        )

    private fun nonIncrementalBuildFileExpectedContents(kotlinLanguageVersion: String) =
        baseBuildFileExpectedContents(kotlinLanguageVersion) + listOf(
            //region for non-incremental builds
            "Build attributes:",
            "REBUILD_REASON:",
            //endregion
            //region Compilation log lines
            "Source changes: Unknown",
            //endregion
        )

    private fun TestProject.validateBuildReportFile(
        expectedReportLines: List<String>,
        additionalReportLines: List<String>,
        doValidateSizeMetrics: Boolean = true,
    ) {
        val fileContents = assertFileContains(
            reportFile,
            *expectedReportLines.toTypedArray(),
            *additionalReportLines.toTypedArray()
        )

        fun validateTotalCachesSizeMetric() {
            val cachesDirectories = Files.walk(projectPath).use { files ->
                val knownCachesDirectories = setOf("caches-jvm", "caches-js")
                files.asSequence().filter { Files.isDirectory(it) && it.name in knownCachesDirectories }.toList()
            }
            val actualCacheDirectoriesSize = cachesDirectories.sumOf { files ->
                Files.walk(files).use { cacheFiles ->
                    cacheFiles.filter { Files.isRegularFile(it) }.mapToLong { Files.size(it) }.sum()
                }
            }
            // the first found line of the report should contain a sum of the metric per all the tasks
            val reportedCacheDirectoriesSize = fileContents.lineSequence().find { "Total size of the cache directory:" in it }
                ?.replace("Total size of the cache directory:", "")?.trim()
            assertEquals(formatSize(actualCacheDirectoriesSize), reportedCacheDirectoriesSize)
        }

        fun validateSnapshotSizeMetric() {
            // traverse only the `build` directory files, because Gradle also contains a file with the name `last-build.bin`
            val actualSnapshotSize = Files.walk(projectPath.resolve("build")).use { files ->
                val knownSnapshotFiles = setOf("last-build.bin", "build-history.bin")
                files.asSequence().filter { Files.isRegularFile(it) && it.name in knownSnapshotFiles }.map { Files.size(it) }.sum()
            }
            // the first found line of the report should contain a sum of the metric per all the tasks
            val reportedSnapshotSize = fileContents.lineSequence().find { "ABI snapshot size:" in it }
                ?.replace("ABI snapshot size:", "")?.trim()
            assertEquals(formatSize(actualSnapshotSize), reportedSnapshotSize)
        }

        if (doValidateSizeMetrics) {
            validateTotalCachesSizeMetric()
            validateSnapshotSizeMetric()
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("Compiler build metrics report is produced")
    @GradleTest
    @JvmGradlePluginTests
    fun testCompilerBuildMetricsSmokeTest(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            build("assemble") {
                assertBuildReportPathIsPrinted()
            }
            assertFileContains(
                reportFile,
                "Compiler code analysis:",
                "Compiler code generation:",
                "Compiler initialization time:",
                "Number of lines analyzed:",
                "Compiler translation to IR:",
                "Compiler IR lowering:",
                "Compiler backend:",
            )
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("with no kotlin task executed")
    @GradleTest
    @JvmGradlePluginTests
    fun testFileReportWithoutKotlinTask(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion, buildOptions = defaultBuildOptions.copy(buildReport = listOf(BuildReportType.JSON))) {
            val jsonReportPath = projectPath.resolve("report")
            build("assemble", "--dry-run", "-Pkotlin.build.report.json.directory=${jsonReportPath.pathString}") {
                assertBuildReportPathIsPrinted()
            }
            val jsonReportFile = jsonReportPath.getSingleFileInDir()
            val jsonReport = readJsonReport(jsonReportFile)
            assertEquals(1, jsonReport.buildOperationRecord.size)
            assertEquals(":configuration", jsonReport.buildOperationRecord.first().path)
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("validation")
    @GradleTest
    @JvmGradlePluginTests
    fun testSingleBuildMetricsFileValidation(gradleVersion: GradleVersion) {
        project(
            "simpleProject", gradleVersion,
            buildOptions = defaultBuildOptions.copy(buildReport = listOf(BuildReportType.SINGLE_FILE))
        ) {
            buildAndFail("compileKotlin") {
                assertOutputContains("Can't configure single file report: 'kotlin.build.report.single_file' property is mandatory")
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("single build report output")
    @GradleTest
    @JvmGradlePluginTests
    fun testSingleBuildMetricsFile(gradleVersion: GradleVersion) {
        project(
            "simpleProject", gradleVersion,
            buildOptions = defaultBuildOptions.copy(buildReport = listOf(BuildReportType.SINGLE_FILE))
        ) {
            val newMetricsPath = projectPath.resolve("metrics.bin")
            build(
                "compileKotlin", "-Pkotlin.build.report.single_file=${newMetricsPath.pathString}",
            )
            assertTrue { newMetricsPath.exists() }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("deprecated properties")
    @GradleTest
    @JvmGradlePluginTests
    fun testDeprecatedReportProperties(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            val deprecatedMetricsPath = projectPath.resolve("deprecated_metrics.bin")
            build(
                "compileKotlin", "-Pkotlin.build.report.dir=${projectPath.resolve("reports").pathString}",
                "-Pkotlin.internal.single.build.metrics.file=${deprecatedMetricsPath.pathString}"
            ) {
                assertHasDiagnostic(KotlinToolingDiagnostics.DeprecatedWarningGradleProperties, "kotlin.internal.single.build.metrics.file")
                assertHasDiagnostic(KotlinToolingDiagnostics.DeprecatedWarningGradleProperties, "kotlin.build.report.dir")
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("smoke")
    @GradleTest
    @JvmGradlePluginTests
    fun testSingleBuildMetricsFileSmoke(gradleVersion: GradleVersion) {
        project(
            "simpleProject", gradleVersion,
            buildOptions = defaultBuildOptions.copy(buildReport = listOf(BuildReportType.SINGLE_FILE))
        ) {
            val metricsFile = projectPath.resolve("metrics.bin").toFile()
            build(
                "compileKotlin",
                "-Pkotlin.build.report.single_file=${metricsFile.normalizedAbsolutePath().toString()}"
            )

            assertTrue { metricsFile.exists() }
            // test whether we can deserialize data from the file
            ObjectInputStream(metricsFile.inputStream().buffered()).use { input ->
                input.readObject() as GradleBuildMetricsData
            }
        }
    }

    @TestMetadata("simpleProject")
    @Suppress("DEPRECATION")
    @DisplayName("BuildMetricsService unsubscribes from BuildOperationListenerManager on close")
    @GradleTest
    @JvmGradlePluginTests
    fun testBuildOperationListenerUnsubscribed(gradleVersion: GradleVersion) {
        project(
            "simpleProject", gradleVersion,
            buildOptions = defaultBuildOptions.copy(
                buildReport = listOf(BuildReportType.JSON),
                configurationCache = ConfigurationCacheValue.DISABLED,
                isolatedProjects = IsolatedProjectsMode.DISABLED,
            )
        ) {
            val errorMessage = "BuildMetricsService should remove itself from BuildOperationListenerManager"
            fun assertBuildMetricServiceIsNotRegistered(buildOperationListeners: List<BuildOperationListener>) {
                val classNames = buildOperationListeners.map { lister ->
                    val delegateField = lister.javaClass.getDeclaredField("delegate").apply { isAccessible = true }
                    (delegateField.get(lister)).javaClass.simpleName
                }
                if (classNames.firstOrNull { it.startsWith("BuildMetricsService") } != null) {
                    fail(errorMessage)
                }
            }

            if (gradleVersion.baseVersion >= GradleVersion.version(TestVersions.Gradle.G_9_1)) {
                buildScriptInjection {
                    val buildOperationListenerManager =
                        (project.gradle as GradleInternal).services.get(BuildOperationListenerManager::class.java) as DefaultBuildOperationListenerManager

                    project.gradle.buildFinished {
                        val listenersField = buildOperationListenerManager.javaClass.getDeclaredField("listeners")
                        listenersField.isAccessible = true
                        @Suppress("UNCHECKED_CAST")
                        val buildOperationListeners =
                            listenersField.get(buildOperationListenerManager) as AtomicReference<List<BuildOperationListener>>

                        assertBuildMetricServiceIsNotRegistered(buildOperationListeners.get())
                    }
                }
            } else {
                buildScriptInjection {
                    val buildOperationListenerManager =
                        (project.gradle as GradleInternal).services.get(BuildOperationListenerManager::class.java) as DefaultBuildOperationListenerManager
                    project.gradle.buildFinished {
                        val listenersField = buildOperationListenerManager.javaClass.getDeclaredField("listeners")
                        listenersField.isAccessible = true
                        @Suppress("UNCHECKED_CAST")
                        val buildOperationListeners = listenersField.get(buildOperationListenerManager) as List<BuildOperationListener>

                        assertBuildMetricServiceIsNotRegistered(buildOperationListeners)
                    }
                }
            }

            build(
                "compileKotlin",
            ) {
                assertOutputDoesNotContain(errorMessage)
            }
        }

    }

    @TestMetadata("simpleProject")
    @DisplayName("custom value limit")
    @GradleTest
    @JvmGradlePluginTests
    fun testCustomValueLimitForBuildScan(gradleVersion: GradleVersion) {
        project(
            "simpleProject",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.DEBUG, buildReport = listOf(BuildReportType.BUILD_SCAN))
        ) {
            build(
                "compileKotlin",
                "-Pkotlin.build.report.build_scan.custom_values_limit=0",
                "--scan"
            ) {
                assertOutputContains(CAN_NOT_ADD_CUSTOM_VALUES_TO_BUILD_SCAN_MESSAGE)
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("build scan listener lazy initialisation")
    @GradleTest
    @JvmGradlePluginTests
    fun testBuildScanListenerLazyInitialisation(gradleVersion: GradleVersion) {
        project(
            "simpleProject",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.DEBUG, buildReport = listOf(BuildReportType.BUILD_SCAN))
        ) {
            build(
                "compileKotlin",
                "-Pkotlin.build.report.build_scan.custom_values_limit=0",
            ) {
                assertOutputDoesNotContain(CAN_NOT_ADD_CUSTOM_VALUES_TO_BUILD_SCAN_MESSAGE)
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("build scan with project isolation")
    @GradleTest
    @JvmGradlePluginTests
    fun testBuildReportWithProjectIsolation(gradleVersion: GradleVersion) {
        project(
            "simpleProject", gradleVersion,
            buildOptions = defaultBuildOptions.copy(
                isolatedProjects = IsolatedProjectsMode.ENABLED,
                buildReport = listOf(BuildReportType.FILE, BuildReportType.JSON)
            )
        ) {
            build(
                "compileKotlin", "-Pkotlin.build.report.json.directory=${projectPath.resolve("report").pathString}"
            ) {
                val jsonReportFile = projectPath.getSingleFileInDir("report")
                assertTrue { jsonReportFile.exists() }
                val jsonReport = readJsonReport(jsonReportFile)
                assertNotNull(jsonReport)
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("Error file is created")
    @GradleTest
    @JvmGradlePluginTests
    fun testErrorsFileSmokeTest(
        gradleVersion: GradleVersion,
    ) {
        project(
            projectName = "simpleProject",
            gradleVersion = gradleVersion,
            buildOptions = defaultBuildOptions.copy(warningMode = WarningMode.Fail),
        ) {

            val lookupsTab = projectPath.resolve("build/kotlin/compileKotlin/cacheable/caches-jvm/lookups/lookups.tab")
            val kotlinErrorPaths = setOf(
                projectPersistentCache.resolve("errors"),
                projectPath.resolve(".gradle/kotlin/errors")
            )

            buildGradle.appendText(
                """
                    tasks.named("compileKotlin") {
                        def lookupsTab = file("${lookupsTab.relativeTo(projectPath).invariantSeparatorsPathString}")
                        doLast {
                            lookupsTab.write("Invalid contents")
                        }
                    }
                """.trimIndent()
            )

            build("compileKotlin") {
                for (kotlinErrorPath in kotlinErrorPaths) {
                    assertDirectoryDoesNotExist(kotlinErrorPath)
                }
                assertOutputDoesNotContain("errors were stored into file")
            }
            val kotlinFile = kotlinSourcesDir().resolve("helloWorld.kt")
            kotlinFile.modify { it.replace("ArrayList", "skjfghsjk") }
            buildAndFail("compileKotlin", buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.DEBUG)) {
                assertOutputContains("errors were stored into file")
                kotlinErrorPaths.forEach { kotlinErrorPath ->
                    val files = kotlinErrorPath.listDirectoryEntries()
                    assertFileExists(files.single())
                    files.single().bufferedReader().use { reader ->
                        val kotlinVersion = reader.readLine()
                        assertTrue("kotlin version should be in the error file") {
                            kotlinVersion != null && kotlinVersion.trim() == "kotlin version: ${buildOptions.kotlinVersion}"
                        }
                        val errorMessage = reader.readLine()
                        assertTrue("Error message should start with 'error message: ' to parse it on IDEA side") {
                            errorMessage != null && errorMessage.trim().startsWith("error message:")
                        }
                    }
                }
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("Error file should not contain compilation exceptions")
    @GradleTest
    @JvmGradlePluginTests
    fun testErrorsFileWithCompilationError(
        gradleVersion: GradleVersion,
    ) {
        project(
            projectName = "simpleProject",
            gradleVersion = gradleVersion,
        ) {
            validateFusDirectory(
                "compileKotlin",
                buildAction = BuildActions.build,
            )
            val kotlinFile = kotlinSourcesDir().resolve("helloWorld.kt")
            kotlinFile.modify { it.replace("ArrayList", "skjfghsjk") }
            validateFusDirectory(
                "compileKotlin",
                buildAction = BuildActions.buildAndFail,
            )
        }
    }

    @TestMetadata("simpleProject")
    @JvmGradlePluginTests
    @DisplayName("Error file is not written into .gradle/kotlin/errors")
    @GradleTest
    fun testDisableWritingErrorsIntoGradleProjectDir(
        gradleVersion: GradleVersion,
    ) {
        project(
            projectName = "simpleProject",
            gradleVersion = gradleVersion,
            buildOptions = defaultBuildOptions.copy(warningMode = WarningMode.Fail),
        ) {
            val kotlinErrorPath = projectPersistentCache.resolve("errors")
            val gradleErrorPath = projectPath.resolve(".gradle/kotlin/errors")
            gradleProperties.appendText(
                """
                |
                |kotlin.project.persistent.dir.gradle.disableWrite=true
                """.trimMargin()
            )

            val lookupsTab = projectPath.resolve("build/kotlin/compileKotlin/cacheable/caches-jvm/lookups/lookups.tab")
            buildGradle.appendText(
                //language=groovy
                """
                |tasks.named("compileKotlin") {
                |    def lookupsTab = file("${lookupsTab.relativeTo(projectPath).invariantSeparatorsPathString}")
                |    doLast {
                |       lookupsTab.write("Invalid contents")
                |   }
                |}
                """.trimMargin()
            )

            build("compileKotlin") {
                assertDirectoryDoesNotExist(kotlinErrorPath.toAbsolutePath())
                assertDirectoryDoesNotExist(gradleErrorPath.toAbsolutePath())
            }

            val kotlinFile = kotlinSourcesDir().resolve("helloWorld.kt")
            kotlinFile.modify { it.replace("ArrayList", "skjfghsjk") }
            buildAndFail("compileKotlin", buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.DEBUG)) {
                assertOutputContains("errors were stored into file")
                assertDirectoryExists(kotlinErrorPath.toAbsolutePath())
                val errorFiles = kotlinErrorPath.listDirectoryEntries()
                assertFileExists(errorFiles.single())

                assertDirectoryDoesNotExist(gradleErrorPath.toAbsolutePath())
            }
        }
    }


    @TestMetadata("simpleProject")
    @DisplayName("build scan metrics validation")
    @JvmGradlePluginTests
    @GradleTest
    fun testBuildScanMetricsValidation(gradleVersion: GradleVersion) {
        project(
            "simpleProject", gradleVersion,
            buildOptions = defaultBuildOptions.copy(buildReport = listOf(BuildReportType.BUILD_SCAN))
        ) {
            buildAndFail(
                "compileKotlin", "-Pkotlin.build.report.build_scan.metrics=unknown_prop"
            ) {
                assertOutputContains("Unknown metric: 'unknown_prop', list of available metrics")
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("build reports work with init script")
    @JvmGradlePluginTests
    @GradleTest
    fun testBuildReportsWithInitScript(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            gradleProperties.modify { "$it\nkotlin.build.report.output=BUILD_SCAN,FILE\n" }

            val initScript = projectPath.resolve("init.gradle").createFile()
            initScript.modify {
                val develocityClasspath = if (gradleVersion < GradleVersion.version(TestVersions.Gradle.G_9_5)) {
                    "classpath 'com.gradle:gradle-enterprise-gradle-plugin:$GRADLE_ENTERPRISE_PLUGIN_VERSION'"
                } else {
                    "classpath 'com.gradle:develocity-gradle-plugin:$GRADLE_DEVELOCITY_PLUGIN_VERSION'"
                }
                val applyPlugin = if (gradleVersion < GradleVersion.version(TestVersions.Gradle.G_9_5)) {
                    "it.pluginManager.apply(com.gradle.enterprise.gradleplugin.GradleEnterprisePlugin)"
                } else {
                    "it.pluginManager.apply(com.gradle.develocity.agent.gradle.DevelocityPlugin)"
                }

                """
                    initscript {
                        repositories {
                            maven { url = 'https://plugins.gradle.org/m2/' }
                        }

                        dependencies {
                            $develocityClasspath
                        }
                    }

                    beforeSettings {
                        $applyPlugin
                    }
                """.trimIndent()
            }

            build(
                "compileKotlin",
                "-I", "init.gradle",
            )

            build(
                "compileKotlin",
                "-I", "init.gradle", "-Dscan.dump",
                enableBuildScan = true,
            )
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("json report default directory")
    @JvmGradlePluginTests
    @GradleTest
    fun testJsonReportDefaultDirectory(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            val defaultReportPath = "build/reports/kotlin-build"
            build(
                "compileKotlin",
                buildOptions = defaultBuildOptions.copy(
                    buildReport = listOf(BuildReportType.JSON),
                )
            ) {
                val jsonReport = projectPath.getSingleFileInDir(defaultReportPath)
                assertTrue(jsonReport.exists())
                assertConfigurationCacheStored()
                jsonReport.deleteExisting()
            }

            build("clean")
            projectPath.getSingleFileInDir(defaultReportPath).deleteExisting()

            build(
                "compileKotlin",
                buildOptions = defaultBuildOptions.copy(
                    buildReport = listOf(BuildReportType.JSON),
                )
            ) {
                val jsonReport = projectPath.getSingleFileInDir(defaultReportPath)
                assertTrue(jsonReport.exists())
                assertConfigurationCacheReused()
                jsonReport.deleteExisting()
            }

        }
    }

    @TestMetadata("incrementalMultiproject")
    @DisplayName("json report")
    @JvmGradlePluginTests
    @GradleTest
    fun testJsonBuildReport(gradleVersion: GradleVersion) {
        project("incrementalMultiproject", gradleVersion) {
            val relativeJsonReportPath = "report"
            val listOfSubprojects = listOf("app", "lib")
            build(
                "compileKotlin",
                "-Pkotlin.build.report.json.directory=$relativeJsonReportPath",
                buildOptions = defaultBuildOptions.copy(
                    buildReport = listOf(BuildReportType.JSON),
                    logLevel = LogLevel.DEBUG,
                )
            ) {
                val jsonReport = projectPath.getSingleFileInDir(relativeJsonReportPath)
                val buildExecutionData = readJsonReport(jsonReport)
                buildExecutionData.findTaskRecordsForSubprojects(listOfSubprojects, "compileKotlin")
                    .forEach {
                        assertEquals(LanguageVersion.LATEST_STABLE.name, it.kotlinLanguageVersion)
                    }
                assertOutputDoesNotContain("Skipping duplicate message with")
                jsonReport.deleteExisting()
            }

            projectPath.resolve("lib/src/main/kotlin/bar/A.kt").modify {
                it.replace("fun a() {}", "fun a() = \"aaa\"")
            }

            build(
                "compileKotlin",
                "-Pkotlin.build.report.json.directory=${projectPath.resolve("report").pathString}",
                buildOptions = defaultBuildOptions.copy(
                    buildReport = listOf(BuildReportType.JSON),
                    incremental = true,
                    logLevel = LogLevel.DEBUG,
                )
            ) {
                val jsonReport = projectPath.getSingleFileInDir("report")
                val buildExecutionData = readJsonReport(jsonReport)
                buildExecutionData.findTaskRecordsForSubprojects(listOfSubprojects, "compileKotlin")
                    .forEach { buildOperationRecord ->
                        assertEquals(LanguageVersion.LATEST_STABLE.name, buildOperationRecord.kotlinLanguageVersion)

                        val buildPerformanceMetrics = buildOperationRecord.buildMetrics.buildPerformanceMetrics.asMap().keys
                        val buildTimeMeasurements = buildOperationRecord.buildMetrics.buildTimes.measurements()
                        baseExpectedBuildTimeMetrics.forEach {
                            assertContains(buildTimeMeasurements.keys, it)
                            assertTrue(
                                buildTimeMeasurements.getValue(it).all { measurement -> measurement.startTimeMs != null },
                                "Start time is expected to be reported for each measurement of $it"
                            )
                        }
                        baseExpectedPerformanceBuildMetrics.forEach {
                            assertContains(buildPerformanceMetrics, it)
                        }
                    }
                buildExecutionData.findTaskRecordsForSubprojects(listOfSubprojects, "configuration")
                    .forEach {
                        assertContains(it.buildMetrics.buildTimes.buildTimesMapMs().keys, GRADLE_CONFIGURATION_TIME)
                    }
                buildExecutionData.aggregatedMetrics.buildTimes.measurements().forEach { (metric, measurements) ->
                    assertEquals(1, measurements.size, "Aggregated metric $metric is expected to have a single measurement")
                    assertNull(measurements.single().startTimeMs, "Start time is not expected for aggregated metric $metric")
                }
                assertOutputDoesNotContain("Skipping duplicate message with")
            }
        }
    }

    private fun BuildExecutionData.findTaskRecordsForSubprojects(
        listOfSubprojects: List<String>,
        taskName: String,
    ): List<BuildOperationRecordImpl> {
        val configurationRecords =
            buildOperationRecord.filter { listOfSubprojects.map { ":$it:$taskName" }.contains(it.path) }
                .map { it as BuildOperationRecordImpl }
        assertEquals(
            listOfSubprojects.size,
            configurationRecords.size,
            "Records for '${
                configurationRecords.joinToString(", ") { it.path }
            }' were found, but expected '${listOfSubprojects.size}'"
        )
        return configurationRecords
    }

    @TestMetadata("simpleProject")
    @DisplayName("build report should not be overridden")
    @JvmGradlePluginTests
    @GradleTest
    fun testMultipleRuns(gradleVersion: GradleVersion) {
        project(
            "simpleProject", gradleVersion, buildOptions = defaultBuildOptions.copy(
                buildReport = listOf(BuildReportType.FILE)
            )
        ) {
            val reportFolder = projectPath.resolve("build/reports/kotlin-build").toFile()
            reportFolder.mkdirs()
            assertEquals(0, reportFolder.listFiles()?.size)
            for (i in 1..10) {
                build("assemble") {
                    assertOutputContains("Kotlin build report is written to")
                }
            }
            assertEquals(10, reportFolder.listFiles()?.size)
        }
    }

    @TestMetadata("incrementalMultiproject")
    @DisplayName("build scan with project isolation")
    @JvmGradlePluginTests
    @GradleTestVersions(
        // https://youtrack.jetbrains.com/issue/KT-68847
        maxVersion = TestVersions.Gradle.G_8_14,
    )
    @GradleTest
    fun testBuildScanReportWithProjectIsolation(gradleVersion: GradleVersion) {
        project(
            "incrementalMultiproject", gradleVersion,
            buildOptions = defaultBuildOptions.copy(
                isolatedProjects = IsolatedProjectsMode.ENABLED,
                buildReport = listOf(BuildReportType.BUILD_SCAN)
            )
        ) {
            build(
                "compileKotlin", "--scan"
            )
        }
    }

    @TestMetadata("incrementalMultiproject")
    @DisplayName("for build scan with develocity plugin")
    @JvmGradlePluginTests
    @GradleTest
    fun testBuildScanReportWithDevelocityPlugin(gradleVersion: GradleVersion) {
        project(
            "incrementalMultiproject", gradleVersion,
            buildOptions = defaultBuildOptions.copy(
                logLevel = LogLevel.DEBUG,
                buildReport = listOf(BuildReportType.BUILD_SCAN),
                // KT-68847 Support build reports for build scan with project isolation
                isolatedProjects = IsolatedProjectsMode.DISABLED,
            )
        ) {
            settingsGradle.modify {
                """
                ${
                    it.replace(
                        "id(\"org.jetbrains.kotlin.test.gradle-warnings-detector\")",
                        """
                               id("org.jetbrains.kotlin.test.gradle-warnings-detector")
                               id "com.gradle.develocity" version "${TestVersions.ThirdPartyDependencies.GRADLE_DEVELOCITY_PLUGIN_VERSION}"
                        """.trimIndent()
                    )
                }
                        
                develocity {
                    buildScan {
                        termsOfUseUrl.set("https://gradle.com/help/legal-terms-of-use")
                        termsOfUseAgree.set("yes")

                        tag "test"
                    }
                }
                """.trimIndent()
            }
            // -Dscan.dump disables build scan publishing and instead dumps it onto disk
            build(
                "compileKotlin", "--scan", "-Dscan.dump"
            ) {
                assertOutputDoesNotContain("The build scan was not published due to a configuration problem.")
                assertOutputDoesNotContain("The following functionality has been deprecated and will be removed in the next major release of the Develocity Gradle plugin.")
                assertOutputContains("Build metrics are stored into build scan for")
                assertOutputContains("[com.gradle.develocity.agent.gradle.DevelocityPlugin] Build scan written to:")
            }
        }
    }

    @TestMetadata("native-incremental-simple")
    @DisplayName("Verify metrics for for 2nd phase native in-process compilation")
    @NativeGradlePluginTests
    @GradleTest
    fun testMetricFor2ndPhaseNativeProjectInProcess(gradleVersion: GradleVersion) {
        nativeProject(
            "native-incremental-simple", gradleVersion, buildOptions = defaultBuildOptions.copy(
                nativeOptions = defaultBuildOptions.nativeOptions.copy(
                    incremental = true
                ),
                buildReport = listOf(BuildReportType.JSON)
            )
        ) {
            build("linkDebugExecutableHost", "-Pkotlin.build.report.json.directory=${projectPath.resolve("report").pathString}") {
                validateJsonReport(
                    taskName = null, NATIVE_IN_PROCESS,
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("IrValidationBeforeLoweringsKlibSecondStagePhase", IR_LOWERING),
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("TestProcessor", IR_LOWERING),
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("Autoboxing", IR_LOWERING),
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("ConstructorsLowering", IR_LOWERING),
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("IrValidationAfterLoweringsSecondStagePhase", IR_LOWERING),
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("UpgradeCallableReferences", IR_PRE_LOWERING),
                    KlibSizeMetric.createIfDoesNotExistAndReturn("KLIB directory cumulative size"),
                    KlibSizeMetric.createIfDoesNotExistAndReturn("KLIB directory cumulative size/IR (main)"),
                    KlibSizeMetric.createIfDoesNotExistAndReturn("KLIB directory cumulative size/IR (main)/IR bodies")
                )
            }
        }
    }

    @TestMetadata("native-incremental-simple")
    @DisplayName("Verify that the metric for native in-process compilation")
    @NativeGradlePluginTests
    @GradleTest
    fun testMetricForNativeProjectInProcess(gradleVersion: GradleVersion) {
        nativeProject(
            "native-incremental-simple", gradleVersion, buildOptions = defaultBuildOptions.copy(
                nativeOptions = defaultBuildOptions.nativeOptions.copy(
                    incremental = true
                ),
                buildReport = listOf(BuildReportType.JSON)
            )
        ) {
            build("linkDebugExecutableHost", "-Pkotlin.build.report.json.directory=${projectPath.resolve("report").pathString}") {

                validateJsonReport(
                    taskName = null,
                    NATIVE_IN_PROCESS,
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("AvoidLocalFOsInInlineFunctionsLowering", IR_PRE_LOWERING),
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("llvm-default.AlwaysInlinerPass", BACKEND)
                ) { jsonReport ->
                    val compilerMetrics = COMPILER_PERFORMANCE.getAllChildren()
                    val reportedCompilerMetrics =
                        jsonReport.aggregatedMetrics.buildTimes.buildTimesMapMs().keys.filter { it in compilerMetrics }

                    // Recursively (only two levels) gather leaves of subtree under COMPILER_PERFORMANCE, excluding nodes like CODE_GENERATION
                    val expected = nativeCompilerPerformanceMetrics()
                    reportedCompilerMetrics.assertContainsValues(expected)
                }

            }
        }
    }

    @TestMetadata("native-incremental-simple")
    @DisplayName("Verify that the metric for native in-process compilation with IR Inliner on 1st phase")
    @NativeGradlePluginTests
    @GradleTest
    fun testMetricForNativeProjectWithInilnedFunInKlibInProcess(gradleVersion: GradleVersion) {
        nativeProject(
            "native-incremental-simple", gradleVersion, buildOptions = defaultBuildOptions.copy(
                nativeOptions = defaultBuildOptions.nativeOptions.copy(
                    incremental = true
                ),
                buildReport = listOf(BuildReportType.JSON)
            )
        ) {
            buildScriptInjection {
                project.applyMultiplatform {
                    compilerOptions.freeCompilerArgs.addAll(
                        "-Xklib-ir-inliner=full",
                    )
                }
            }
            build("linkDebugExecutableHost", "-Pkotlin.build.report.json.directory=${projectPath.resolve("report").pathString}") {

                validateJsonReport(
                    taskName = null,
                    NATIVE_IN_PROCESS,
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("UpgradeCallableReferences", IR_PRE_LOWERING),
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("NativeAssertionWrapperLowering", IR_PRE_LOWERING),
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("AvoidLocalFOsInInlineFunctionsLowering", IR_PRE_LOWERING),
                    CustomBuildTimeMetric.createIfDoesNotExistAndReturn("LateinitLowering", IR_PRE_LOWERING)
                ) { buildExecutionData ->
                    val compilerMetrics = COMPILER_PERFORMANCE.getAllChildren()
                    val reportedCompilerMetrics =
                        buildExecutionData.aggregatedMetrics.buildTimes.buildTimesMapMs().keys.filter { it in compilerMetrics }

                    // Recursively (only two levels) gather leaves of subtree under COMPILER_PERFORMANCE, excluding nodes like CODE_GENERATION
                    val expected = nativeCompilerPerformanceMetrics()
                    reportedCompilerMetrics.assertContainsValues(expected)
                }

            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("Build metrics on incremental compilation after some change – daemon")
    @GradleTest
    @JvmGradlePluginTests
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED) // this logic is Gradle-version independent, just verifies the integration is well
    fun testMetricsAfterIncrementalChangeDaemon(gradleVersion: GradleVersion) {
        doTestMetricsAfterIncrementalChange(gradleVersion, KotlinCompilerExecutionStrategy.DAEMON)
    }

    @TestMetadata("simpleProject")
    @DisplayName("Build metrics on incremental compilation after some change – in-process")
    @GradleTest
    @JvmGradlePluginTests
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED) // this logic is Gradle-version independent, just verifies the integration is well
    fun testMetricsAfterIncrementalChangeInProcess(gradleVersion: GradleVersion) {
        doTestMetricsAfterIncrementalChange(gradleVersion, KotlinCompilerExecutionStrategy.IN_PROCESS)
    }

    private fun doTestMetricsAfterIncrementalChange(gradleVersion: GradleVersion, executionStrategy: KotlinCompilerExecutionStrategy) {
        project("simpleProject", gradleVersion, buildOptions = defaultBuildOptions.copy(compilerExecutionStrategy = executionStrategy)) {
            build("assemble") {
                validateBuildReportFile(nonIncrementalBuildFileExpectedContents(LanguageVersion.LATEST_STABLE.versionString), emptyList())
            }
            reportFile.deleteExisting()
            val helloWorldSource = kotlinSourcesDir().resolve("helloWorld.kt")
            helloWorldSource.modify { it.replace("\" and \"", "\", \"") }
            build("assemble") {
                val helloWorldSourcePath = helloWorldSource.toRealPath().absolutePathString()
                val helloWorldBinaryPath = kotlinClassesDir().resolve("demo/KotlinGreetingJoiner.class").toRealPath().absolutePathString()
                validateBuildReportFile(
                    baseBuildFileExpectedContents(LanguageVersion.LATEST_STABLE.versionString), listOf(
                        "Compile iteration:",
                        "${helloWorldSource.relativeTo(projectPath)} <- Modified or added since the last build",
                        "Source changes: Known(modified=[$helloWorldSourcePath], removed=[], forDependencies=false)",
                        "Deleting $helloWorldBinaryPath on clearing cache for $helloWorldSourcePath",
                        "Moving $helloWorldBinaryPath to the stash as",
                        executionStrategy.asFinishLogMessage,
                        "[ClasspathSnapshot] Shrunk current classpath snapshot after compilation (shrink mode = UnchangedLookupsUnchangedClasspath), no updates since previous run"
                    )
                )
            }
        }
    }

    companion object {
        private const val CAN_NOT_ADD_CUSTOM_VALUES_TO_BUILD_SCAN_MESSAGE = "Can't add any more custom values into build scan"
        private fun nativeCompilerPerformanceMetrics(): List<BuildTimeMetric> = allBuildTimeMetricsByParentMap[COMPILER_PERFORMANCE]!!
            .flatMap { allBuildTimeMetricsByParentMap[it] ?: listOf(it) }
            .filter { it !is CustomBuildTimeMetric && it != KLIB_METADATA_WRITING } // KLIB_METADATA_WRITING is only for JVM and metadata compilers

        private fun Collection<BuildPerformanceMetric>.assertContainsValues(vararg expectedValues: String) {
            val missedKeys = expectedValues.filter { metricName -> find { it.name == metricName } == null }
            assertTrue(
                missedKeys.isEmpty(),
                "${missedKeys.joinToString(prefix = "<", postfix = ">")} build metrics are missed in " +
                        joinToString(prefix = "<", postfix = ">") { it.name }
            )
        }

        private fun Collection<BuildPerformanceMetric>.assertContainsValues(expectedValues: Collection<BuildPerformanceMetric>) {
            assertContainsValues(*expectedValues.map { it.name }.toTypedArray())
        }

        private fun BuildPerformanceMetric.getAllChildren(): List<BuildPerformanceMetric> =
            allBuildTimeMetricsByParentMap[this]?.flatMap { it.getAllChildren() + it } ?: emptyList()
    }
}
