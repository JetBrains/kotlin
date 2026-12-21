/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.tooling.events.OperationDescriptor
import org.gradle.tooling.events.PluginIdentifier
import org.gradle.tooling.events.task.TaskFinishEvent
import org.gradle.tooling.events.task.TaskOperationDescriptor
import org.gradle.tooling.events.task.TaskOperationResult
import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.build.report.statistics.BuildStartParameters
import org.jetbrains.kotlin.build.report.statistics.StatTag
import org.jetbrains.kotlin.build.report.statistics.json.buildExecutionDataGson
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.report.TaskRecord
import org.jetbrains.kotlin.gradle.report.data.BuildExecutionData
import org.jetbrains.kotlin.gradle.report.prepareData
import org.junit.jupiter.api.Disabled
import kotlin.test.Test
import java.util.concurrent.TimeUnit
import kotlin.math.sign
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ReportDataTest {
    private val kotlinTaskPath = "testKotlin"

    @Test
    @Suppress("DEPRECATION")
    fun testTags() {
        val buildOperationRecord =
            taskRecord(BuildMetrics(buildAttributes = BuildAttributes().also { it.add(BuildAttribute.CLASSPATH_SNAPSHOT_NOT_FOUND) }))
        val statisticData = prepareData(
            event = taskFinishEvent(),
            projectName = "test",
            uuid = "uuid",
            label = "label",
            kotlinVersion = "version",
            onlyKotlinTask = true,
            buildOperationRecord = buildOperationRecord,
            additionalTags = setOf(StatTag.KOTLIN_DEBUG)
        )

        assertNotNull(statisticData)
        assertTrue(statisticData.getTags().contains(StatTag.KOTLIN_DEBUG))
        assertTrue(statisticData.getTags().contains(StatTag.NON_INCREMENTAL))
        assertTrue(statisticData.getTags().contains(StatTag.KOTLIN_2))
    }

    @Test
    fun `test - JSON report keeps the language version format`() {
        val json = buildExecutionDataGson.toJsonTree(taskRecord(BuildMetrics())).asJsonObject

        assertEquals("KOTLIN_2_5", json["kotlinLanguageVersion"].asString)
    }

    private fun taskRecord(buildMetrics: BuildMetrics<BuildTimeMetric, BuildPerformanceMetric>) = TaskRecord(
        path = kotlinTaskPath,
        classFqName = "org.jetbrains.kotlin.TestTask",
        startTimeMs = 10,
        totalTimeMs = 20,
        buildMetrics = buildMetrics,
        didWork = true,
        skipMessage = null,
        icLogLines = emptyList(),
        kotlinLanguageVersion = KotlinVersion.V2_5,
        changedFiles = null,
        compilerArguments = emptyArray(),
        statTags = emptySet()
    )

    @Test
    fun testMetricFilter() {
        val buildOperationRecord = taskRecord(
            BuildMetrics(
                buildPerformanceMetrics = BuildPerformanceMetrics<BuildPerformanceMetric>().also {
                    it.addLong(COMPILE_ITERATION)
                    it.addLong(CLASSPATH_ENTRY_COUNT)
                    it.addLong(BUNDLE_SIZE)
                    it.addLong(CACHE_DIRECTORY_SIZE)
                },
                buildTimes = BuildTimes<BuildTimeMetric>().also {
                    it.addTimeMs(STORE_BUILD_INFO, 20)
                    it.addTimeMs(GRADLE_TASK_ACTION, 100)
                    it.addTimeMs(RESTORE_OUTPUT_FROM_BACKUP, 10)
                    it.addTimeMs(IC_ANALYZE_JAR_FILES, 10)
                }
            )
        )

        val statisticData = prepareData(
            event = taskFinishEvent(),
            projectName = "test",
            uuid = "uuid",
            label = "label",
            kotlinVersion = "version",
            buildOperationRecord = buildOperationRecord,
            onlyKotlinTask = true,
            additionalTags = setOf(StatTag.KOTLIN_DEBUG),
            metricsToShow = setOf(
                BUNDLE_SIZE.name,// from TaskExecutionResult
                GRADLE_TASK_ACTION.name,// from buildOperationRecord
                COMPILE_ITERATION.name, //from buildOperationRecord
                IC_CALCULATE_INITIAL_DIRTY_SET.name, //not set
                START_WORKER_EXECUTION.name, //not set
                RESTORE_OUTPUT_FROM_BACKUP.name, //from TaskExecutionResult
            )
        )

        assertNotNull(statisticData)
        assertEquals(2, statisticData.getPerformanceMetrics().size)
        assertTrue(statisticData.getPerformanceMetrics().containsKey(BUNDLE_SIZE))
        assertTrue(statisticData.getPerformanceMetrics().containsKey(COMPILE_ITERATION))
        assertEquals(2, statisticData.getBuildTimesMetrics().size)
        assertTrue(statisticData.getBuildTimesMetrics().containsKey(GRADLE_TASK_ACTION))
        assertTrue(statisticData.getBuildTimesMetrics().containsKey(RESTORE_OUTPUT_FROM_BACKUP))
    }

    @Disabled //temporary ignore flaky test
    @Test
    fun testCalculatedMetrics() {
        val startGradleTask = 20L
        val startTaskAction = 40L
        val callWorker = 100L
        val startWorker = 110L
        val finishGradleTask = System.nanoTime()

        val buildOperationRecord = taskRecord(
            BuildMetrics<BuildTimeMetric, BuildPerformanceMetric>(
                buildPerformanceMetrics = BuildPerformanceMetrics<BuildPerformanceMetric>().also {
                    it.addLong(FINISH_KOTLIN_DAEMON_EXECUTION, System.currentTimeMillis())
                    it.addLong(START_WORKER_EXECUTION, TimeUnit.MILLISECONDS.toNanos(startWorker))
                    it.addLong(START_TASK_ACTION_EXECUTION, startTaskAction)
                    it.addLong(CALL_WORKER, TimeUnit.MILLISECONDS.toNanos(callWorker))
                }
            )
        )

        val statisticData = prepareData(
            event = taskFinishEvent(startTime = startGradleTask, endTime = finishGradleTask),
            projectName = "test",
            uuid = "uuid",
            label = "label",
            kotlinVersion = "version",
            buildOperationRecord = buildOperationRecord,
            onlyKotlinTask = true,
            additionalTags = setOf(StatTag.KOTLIN_DEBUG),
        )
        assertNotNull(statisticData)
        assertEquals(startTaskAction - startGradleTask, statisticData.getBuildTimesMetrics()[GRADLE_TASK_PREPARATION])
        assertEquals(1, statisticData.getBuildTimesMetrics()[TASK_FINISH_LISTENER_NOTIFICATION]?.sign)
        assertEquals(startWorker - callWorker, statisticData.getBuildTimesMetrics()[RUN_WORKER_DELAY])
    }

    @Test
    fun testBuildTimeMeasurementsAreNotSummedUpPerTask() {
        val reporter = BuildMetricsReporterImpl<BuildTimeMetric, BuildPerformanceMetric>()
        reporter.measure(COMPILATION_ROUND) {}
        reporter.measure(COMPILATION_ROUND) {}
        reporter.addTimeMetricNs(RUN_COMPILATION, 5_000_000)

        val taskMetrics = BuildMetrics<BuildTimeMetric, BuildPerformanceMetric>()
        taskMetrics.addAll(reporter.getMetrics())

        val measurements = taskMetrics.buildTimes.measurements()
        val compilationRounds = measurements.getValue(COMPILATION_ROUND)
        assertEquals(2, compilationRounds.size)
        assertTrue(compilationRounds.all { it.startTimeMs != null })
        assertEquals(listOf(BuildTimeMeasurement(startTimeMs = null, durationNs = 5_000_000)), measurements[RUN_COMPILATION])
        assertEquals(
            compilationRounds.sumOf { it.durationNs } / 1_000_000,
            taskMetrics.buildTimes.buildTimesMapMs()[COMPILATION_ROUND]
        )
    }

    @Test
    fun testAggregatedBuildTimeMetricsHaveNoStartTime() {
        fun taskMetrics(vararg measurements: Pair<Long, Long>) = BuildMetrics<BuildTimeMetric, BuildPerformanceMetric>().also {
            measurements.forEach { (startTimeMs, durationMs) -> it.buildTimes.addTimeMs(COMPILATION_ROUND, durationMs, startTimeMs) }
        }

        val buildExecutionData = BuildExecutionData(
            metrics = emptyList(),
            startParameters = BuildStartParameters(tasks = emptyList()),
            failureMessages = emptyList(),
            buildOperationRecord = listOf(
                taskRecord(taskMetrics(100L to 10L, 200L to 20L)),
                taskRecord(taskMetrics(300L to 30L)),
            ),
        )

        assertEquals(
            mapOf<BuildTimeMetric, List<BuildTimeMeasurement>>(
                COMPILATION_ROUND to listOf(BuildTimeMeasurement(startTimeMs = null, durationNs = 60_000_000))
            ),
            buildExecutionData.aggregatedMetrics.buildTimes.measurements()
        )
        // records of the tasks are not affected by the aggregation
        assertEquals(
            listOf<Long?>(100L, 200L),
            buildExecutionData.buildOperationRecord.first().buildMetrics.buildTimes.measurements().getValue(COMPILATION_ROUND)
                .map { it.startTimeMs }
        )
    }

    @Test
    fun testAddAllDoesNotDuplicateBuildTimeMeasurements() {
        val metrics = BuildMetrics<BuildTimeMetric, BuildPerformanceMetric>().also {
            it.buildTimes.addTimeMs(COMPILATION_ROUND, 10, startTimeMs = 100)
        }
        val other = BuildMetrics<BuildTimeMetric, BuildPerformanceMetric>().also {
            it.buildTimes.addTimeMs(COMPILATION_ROUND, 20, startTimeMs = 200)
            it.buildTimes.addTimeMs(COMPILATION_ROUND, 30, startTimeMs = 300)
        }

        metrics.addAll(other)

        assertEquals(
            listOf(
                BuildTimeMeasurement(startTimeMs = 100, durationNs = 10_000_000),
                BuildTimeMeasurement(startTimeMs = 200, durationNs = 20_000_000),
                BuildTimeMeasurement(startTimeMs = 300, durationNs = 30_000_000),
            ),
            metrics.buildTimes.measurements()[COMPILATION_ROUND]
        )
        assertEquals(60L, metrics.buildTimes.buildTimesMapMs()[COMPILATION_ROUND])
    }

    private fun taskFinishEvent(startTime: Long = 1L, endTime: Long = 10L) = object : TaskFinishEvent {
        override fun getEventTime(): Long = System.currentTimeMillis()
        override fun getDisplayName(): String = "some name"
        override fun getDescriptor(): TaskOperationDescriptor = object : TaskOperationDescriptor {
            override fun getName(): String = "task_name"
            override fun getDisplayName(): String = "some name"
            override fun getParent(): OperationDescriptor? = null
            override fun getTaskPath(): String = kotlinTaskPath
            override fun getDependencies(): MutableSet<out OperationDescriptor> = mutableSetOf()
            override fun getOriginPlugin(): PluginIdentifier? = null
        }

        override fun getResult(): TaskOperationResult = object : TaskOperationResult {
            override fun getStartTime(): Long = startTime
            override fun getEndTime(): Long = endTime
        }
    }

}
