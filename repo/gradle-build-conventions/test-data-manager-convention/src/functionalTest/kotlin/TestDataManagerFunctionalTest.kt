/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import groovy.json.JsonSlurper
import org.gradle.testkit.runner.GradleRunner
import java.io.File
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Runs the test data manager tasks of a module of this repository on a few test data files and compares the module report.
 */
class TestDataManagerFunctionalTest {
    @Test
    fun `checkTestData runs the managed tests of a module`() {
        assertEquals(
            """
                mode: CHECK
                status: PASSED
                tests: discovered 2, passed 2, failed 0, skipped 0
            """.trimIndent(),
            runPsiImplTask("checkTestData"),
        )
    }

    @Test
    fun `updateTestData runs the managed tests of a module and keeps their up-to-date test data`() {
        assertEquals(
            """
                mode: UPDATE
                status: PASSED
                tests: discovered 2, passed 2, failed 0, skipped 0
            """.trimIndent(),
            runPsiImplTask("updateTestData"),
        )
    }

    @Test
    fun `checkTestData runs the compiler-based tests of a later group`() {
        assertEquals(
            """
                mode: CHECK
                status: PASSED
                tests: discovered 5, passed 5, failed 0, skipped 0
            """.trimIndent(),
            runTestDataManagerTask(
                taskPath = ":analysis:low-level-api-fir:checkTestData",
                projectDirectory = "analysis/low-level-api-fir",
                testDataPath = listOf(
                    // Its tests have no variants, so they run in the first group, and the compiler-based tests run after it
                    "analysis/low-level-api-fir/testData/getOrBuildFir/types/annotatedValueParameterType.kt",
                    "analysis/low-level-api-fir/testData/compilerLikeAnalysis/kt72704.kt",
                ).joinToString(","),
            ),
        )
    }

    @Test
    fun `checkTestData runs only the managed tests that the test task of a module runs`() {
        // The `test` task of the module excludes its Native tests by a tag: they are contract tests for Native,
        // a subset it doesn't declare
        assertEquals(
            """
                mode: CHECK
                status: ERROR
                tests: discovered 0, passed 0, failed 0, skipped 0
                run errors:
                  java.lang.IllegalStateException: Undeclared test subsets for task ':plugins:plugin-sandbox:checkTestData'
            """.trimIndent(),
            runTestDataManagerTask(
                taskPath = ":plugins:plugin-sandbox:checkTestData",
                projectDirectory = "plugins/plugin-sandbox",
                testDataPath = "plugins/plugin-sandbox/testData/diagnostics/checkers/mixingInlineableAndNormalFunctions.kt",
                expectFailure = true,
            ),
        )
    }
}

private fun runPsiImplTask(taskName: String): String = runTestDataManagerTask(
    taskPath = ":compiler:psi:psi-impl:$taskName",
    projectDirectory = "compiler/psi/psi-impl",
    testDataPath = listOf(
        "compiler/psi/psi-impl/testData/psi/richErrors/errorModifierSmoke.kt",
        "compiler/psi/psi-impl/testData/expressionCodeFragment/annotatedAssignment.kt",
    ).joinToString(","),
)

/**
 * Runs the test data manager task [taskPath] on [testDataPath] and returns the report of its module in a readable form.
 *
 * @param expectFailure whether the task is expected to fail, as it does when the check finds problems
 */
private fun runTestDataManagerTask(
    taskPath: String,
    projectDirectory: String,
    testDataPath: String,
    expectFailure: Boolean = false,
): String {
    val runId = UUID.randomUUID().toString()
    val gradleUserHome = System.getenv("GRADLE_USER_HOME") ?: error("Missing 'GRADLE_USER_HOME' environment variable")
    val runner = GradleRunner.create()
        .withProjectDir(File("").absoluteFile)
        .withTestKitDir(File(gradleUserHome))
        // The manager runs all managed tests, also when the environment requests a subset of the tests or tags they don't have
        .withEnvironment(
            System.getenv() - "TEST_FEDERATION_TASK_DECLARED_SUBSETS" + mapOf(
                "TEST_FEDERATION_SUBSETS" to "SmokeTests",
                "TEST_FEDERATION_TASK_INCLUDE_TAGS" to "absentTag",
                "TEST_FEDERATION_TASK_EXCLUDE_TAGS" to "absentTag",
            )
        )
        .withArguments(
            taskPath,
            "-Porg.jetbrains.kotlin.testDataManager.options.testDataPath=$testDataPath",
            "-Porg.jetbrains.kotlin.testDataManager.options.runId=$runId",
            "-Dorg.gradle.daemon.idletimeout=${10.seconds.inWholeMilliseconds}",
        )
        .forwardOutput()

    val result = if (expectFailure) runner.buildAndFail() else runner.build()

    val reportFile = File("$projectDirectory/build/test-data-manager/$runId.json")
    assertTrue(reportFile.exists(), "No report of the run in $reportFile\nOutput:\n${result.output}")
    return formatReport(JsonSlurper().parse(reportFile) as Map<*, *>)
}

private fun formatReport(report: Map<*, *>): String = buildString {
    appendLine("mode: ${report["mode"]}")
    appendLine("status: ${report["status"]}")
    val tests = report["tests"] as Map<*, *>
    appendLine("tests: discovered ${tests["discovered"]}, passed ${tests["passed"]}, failed ${tests["failed"]}, skipped ${tests["skipped"]}")
    appendList("run errors", report["runErrors"] as List<*>) { it.toString().lineSequence().first() }
    appendList("test errors", (report["testErrors"] as List<*>).sortedBy { (it as Map<*, *>)["test"].toString() }) { error ->
        error as Map<*, *>
        val message = (error["message"] as String?)?.lineSequence()?.first()
        listOfNotNull(error["test"], error["exception"], message).joinToString(": ")
    }
    appendList("file actions", report["fileActions"] as List<*>) { it.toString() }
}.trimEnd()

private fun StringBuilder.appendList(title: String, entries: List<*>, render: (Any?) -> String) {
    if (entries.isEmpty()) return
    appendLine("$title:")
    for (entry in entries) {
        appendLine("  ${render(entry)}")
    }
}
