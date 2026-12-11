/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.BuildTask
import org.gradle.testkit.runner.TaskOutcome
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.BufferedReader

@OtherGradlePluginTests
@MustRunOnChangesInGradle
@DisplayName("Task outcome assertions")
class TasksAssertionsTest {

    @DisplayName("assertTasksExecuted accepts tasks that ran or were loaded from the build cache")
    @Test
    fun executedAcceptsSuccessAndFromCache() {
        val result = buildResult(":a" to TaskOutcome.SUCCESS, ":b" to TaskOutcome.FROM_CACHE)

        result.assertTasksExecuted(":a", ":b")
        result.assertTasksExecuted(listOf(":a", ":b"))
    }

    @DisplayName("assertTasksExecuted rejects tasks that did not produce outputs")
    @Test
    fun executedRejectsOtherOutcomes() {
        val result = buildResult(
            ":upToDate" to TaskOutcome.UP_TO_DATE,
            ":skipped" to TaskOutcome.SKIPPED,
            ":noSource" to TaskOutcome.NO_SOURCE,
            ":failed" to TaskOutcome.FAILED,
        )

        listOf(":upToDate", ":skipped", ":noSource", ":failed", ":missing").forEach { taskPath ->
            assertThrows<AssertionError>(taskPath) { result.assertTasksExecuted(taskPath) }
        }
    }

    @DisplayName("assertTasksExecutedNotFromCache only accepts tasks that ran")
    @Test
    fun executedNotFromCacheRejectsFromCache() {
        val result = buildResult(":a" to TaskOutcome.SUCCESS, ":b" to TaskOutcome.FROM_CACHE)

        result.assertTasksExecutedNotFromCache(":a")
        assertThrows<AssertionError> { result.assertTasksExecutedNotFromCache(":b") }
        assertThrows<AssertionError> { result.assertTasksExecutedNotFromCache(":missing") }
    }

    @DisplayName("assertAnyTaskHasBeenExecuted accepts a task loaded from the build cache")
    @Test
    fun anyExecutedAcceptsFromCache() {
        val result = buildResult(":a" to TaskOutcome.UP_TO_DATE, ":b" to TaskOutcome.FROM_CACHE)

        result.assertAnyTaskHasBeenExecuted(setOf(":a", ":b"))
        assertThrows<AssertionError> { result.assertAnyTaskHasBeenExecuted(setOf(":a")) }
    }

    private fun buildResult(vararg outcomes: Pair<String, TaskOutcome>): BuildResult = fakeBuildResult(*outcomes)
}

/**
 * A [BuildResult] with the given task outcomes and [output], for testing assertions without running a build.
 */
internal fun fakeBuildResult(vararg outcomes: Pair<String, TaskOutcome>, output: String = ""): BuildResult =
    FakeBuildResult(outcomes.map { (path, outcome) -> FakeBuildTask(path, outcome) }, output)

private class FakeBuildTask(private val path: String, private val outcome: TaskOutcome) : BuildTask {
    override fun getPath(): String = path
    override fun getOutcome(): TaskOutcome = outcome
}

private class FakeBuildResult(private val tasks: List<BuildTask>, private val output: String) : BuildResult {
    override fun getOutput(): String = output
    override fun getOutputReader(): BufferedReader = output.reader().buffered()
    override fun getTasks(): List<BuildTask> = tasks
    override fun tasks(outcome: TaskOutcome): List<BuildTask> = tasks.filter { it.outcome == outcome }
    override fun taskPaths(outcome: TaskOutcome): List<String> = tasks(outcome).map { it.path }
    override fun task(taskPath: String): BuildTask? = tasks.find { it.path == taskPath }
}
