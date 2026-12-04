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
 * Runs the test data manager on a few test data files of a module of this repository, through its tasks and through its
 * wrapper, and compares the module report and the summary of the wrapper.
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
    fun `the wrapper checks the managed tests of the modules with the test data paths`() {
        assertEquals(
            """
                exit code: 0
                mode: CHECK
                status: PASSED
                tests: discovered 6, passed 6, failed 0, skipped 0
                modules that ran:
                  :analysis:stubs: PASSED
                  :compiler:psi:psi-impl: PASSED
            """.trimIndent(),
            runWrapperCheck(psiImplTestData),
        )
    }
}

private val psiImplTestData = listOf(
    "compiler/psi/psi-impl/testData/psi/richErrors/errorModifierSmoke.kt",
    "compiler/psi/psi-impl/testData/expressionCodeFragment/annotatedAssignment.kt",
)

/** The manager runs all managed tests, also when the environment requests a subset of the tests. */
private val testEnvironment: Map<String, String> =
    System.getenv() - "TEST_FEDERATION_TASK_DECLARED_SUBSETS" + ("TEST_FEDERATION_SUBSETS" to "SmokeTests")

private val daemonIdleTimeoutArgument = "-Dorg.gradle.daemon.idletimeout=${10.seconds.inWholeMilliseconds}"

private const val PROJECT_PROPERTY_VARIABLE_PREFIX = "ORG_GRADLE_PROJECT_"

/**
 * The Gradle properties that the environment sets for the builds of the test, like those of the build cache. `sh` drops
 * the variables with dots in their names, so the wrapper and its launcher get them as arguments.
 */
private val environmentProjectProperties: Map<String, String> = System.getenv()
    .filterKeys { it.startsWith(PROJECT_PROPERTY_VARIABLE_PREFIX) }
    .mapKeys { (name, _) -> name.removePrefix(PROJECT_PROPERTY_VARIABLE_PREFIX) }

private fun runPsiImplTask(taskName: String): String = runTestDataManagerTask(
    taskPath = ":compiler:psi:psi-impl:$taskName",
    projectDirectory = "compiler/psi/psi-impl",
    testDataPath = psiImplTestData.joinToString(","),
)

/**
 * Runs the test data manager task [taskPath] on [testDataPath] and returns the report of its module in a readable form.
 */
private fun runTestDataManagerTask(taskPath: String, projectDirectory: String, testDataPath: String): String {
    val runId = UUID.randomUUID().toString()
    val gradleUserHome = System.getenv("GRADLE_USER_HOME") ?: error("Missing 'GRADLE_USER_HOME' environment variable")
    val result = GradleRunner.create()
        .withProjectDir(File("").absoluteFile)
        .withTestKitDir(File(gradleUserHome))
        .withEnvironment(testEnvironment)
        .withArguments(
            taskPath,
            "-Porg.jetbrains.kotlin.testDataManager.options.testDataPath=$testDataPath",
            "-Porg.jetbrains.kotlin.testDataManager.options.runId=$runId",
            daemonIdleTimeoutArgument,
        )
        .forwardOutput()
        .build()

    val reportFile = File("$projectDirectory/build/test-data-manager/$runId.json")
    assertTrue(reportFile.exists(), "No report of the run in $reportFile\nOutput:\n${result.output}")
    return formatReport(JsonSlurper().parse(reportFile) as Map<*, *>)
}

/**
 * Runs `check` of the wrapper of the test data manager, the `test-data-manager` launcher, on [testDataPaths] and returns
 * its exit code and its summary in a readable form.
 */
private fun runWrapperCheck(testDataPaths: List<String>): String {
    val launcher = if (System.getProperty("os.name").startsWith("Windows")) "test-data-manager.bat" else "test-data-manager"
    val process = ProcessBuilder(
        // Relative to the repository root, the working directory: `cmd` would split an absolute path with `&` in it
        File("analysis/test-data-manager/$launcher").path,
        "check",
        "--path",
        testDataPaths.joinToString(","),
        "--gradle-arg",
        daemonIdleTimeoutArgument,
        *environmentProjectProperties.flatMap { (name, value) -> listOf("--gradle-arg", "-P$name=$value") }.toTypedArray(),
        "--json",
    )
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .apply {
            environment().clear()
            environment().putAll(testEnvironment)
            // The Java of this test, which the task cases start Gradle with too
            environment()["JAVA_HOME"] = System.getProperty("java.home")
            // `--gradle-arg` reaches only the builds of the wrapper; the build of the launcher that installs it runs in a
            // single-use daemon, so that it leaves no daemon behind
            environment()["GRADLE_OPTS"] = listOfNotNull(
                testEnvironment["GRADLE_OPTS"],
                "-Dorg.gradle.daemon=false",
                *environmentProjectProperties.map { (name, value) -> "-Dorg.gradle.project.$name=$value" }.toTypedArray(),
            ).joinToString(" ")
        }
        .start()

    val output = process.inputStream.bufferedReader().readText()
    val exitCode = process.waitFor()
    val summary = runCatching { JsonSlurper().parseText(output) as Map<*, *> }
        .getOrElse { throw AssertionError("The wrapper printed no summary, exit code $exitCode\nOutput:\n$output", it) }

    return "exit code: $exitCode\n" + formatSummary(summary)
}

private fun formatReport(report: Map<*, *>): String = formatRun(report) {
    appendList("file actions", report["fileActions"] as List<*>) { it.toString() }
}

private fun formatSummary(summary: Map<*, *>): String = formatRun(summary) {
    appendList("gradle failures", summary["gradleFailures"] as List<*>) { it.toString() }
    appendList("compiler errors", summary["compilerErrors"] as List<*>) { it.toString() }
    // The other modules are skipped: they don't declare the test data of the paths
    val modules = (summary["modules"] as List<*>).filter { (it as Map<*, *>)["status"] != "SKIPPED" }
    appendList("modules that ran", modules) { module ->
        module as Map<*, *>
        "${module["project"]}: ${module["status"]}"
    }

    if (summary["status"] != "PASSED") appendLine("gradle log: ${summary["gradleLog"]}")
}

/** What a module report and the summary of the wrapper have in common, followed by the [details] of either. */
private fun formatRun(run: Map<*, *>, details: StringBuilder.() -> Unit): String = buildString {
    appendLine("mode: ${run["mode"]}")
    appendLine("status: ${run["status"]}")
    val tests = run["tests"] as Map<*, *>
    appendLine("tests: discovered ${tests["discovered"]}, passed ${tests["passed"]}, failed ${tests["failed"]}, skipped ${tests["skipped"]}")
    appendList("run errors", run["runErrors"] as List<*>) { it.toString().lineSequence().first() }
    details()
}.trimEnd()

private fun StringBuilder.appendList(title: String, entries: List<*>, render: (Any?) -> String) {
    if (entries.isEmpty()) return
    appendLine("$title:")
    for (entry in entries) {
        appendLine(render(entry).prependIndent("  "))
    }
}
