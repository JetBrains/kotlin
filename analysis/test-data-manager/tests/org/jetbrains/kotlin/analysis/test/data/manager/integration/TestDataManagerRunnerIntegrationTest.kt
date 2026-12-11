/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.test.data.manager.integration

import org.jetbrains.kotlin.analysis.test.data.manager.*
import org.jetbrains.kotlin.analysis.test.data.manager.fakes.conflicts.FakeConflictingTestABGenerated
import org.jetbrains.kotlin.analysis.test.data.manager.fakes.runner.FakeRunnerScenario
import org.jetbrains.kotlin.analysis.test.data.manager.report.TestDataManagerReport
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.platform.engine.discovery.DiscoverySelectors
import org.junit.platform.launcher.core.LauncherConfig
import org.junit.platform.launcher.core.LauncherFactory
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import kotlin.io.path.*

/**
 * Runs the runner over the suites in the `fakes.runner` package, configured through [FakeRunnerScenario].
 *
 * The suites resolve `runner/<name>.kt` against [tempDir]; the golden one has `first`, `second` and `flaky` tests,
 * the `[js]` and `[knm, js]` ones have `first` (and `second`), and one suite has no `@TestMetadata`.
 */
internal class TestDataManagerRunnerIntegrationTest {
    @TempDir
    lateinit var tempDir: Path

    private val testDataDirectory: Path get() = tempDir.resolve("runner")

    private val reportDirectory: Path get() = tempDir.resolve("reports")

    @BeforeEach
    fun setUp() {
        FakeRunnerScenario.reset(tempDir)
        testDataDirectory.createDirectories()
        for (name in listOf("first", "second", "flaky", "noMetadata")) {
            testDataDirectory.resolve("$name.kt").writeText("// $name")
        }
    }

    @AfterEach
    fun tearDown() {
        System.clearProperty(TEST_DATA_MANAGER_OPTIONS_MODE)
        System.clearProperty(TEST_DATA_MANAGER_OPTIONS_ROOT_DIR)
    }

    private fun setupFiles(vararg files: Pair<String, String>) {
        for ([name, content] in files) {
            testDataDirectory.resolve(name).writeText("$content\n")
        }
    }

    /**
     * Runs the fake suites in [mode] and renders the outcome and the expected files afterwards. With [runId], it writes the
     * report of the run into [reportDirectory], where a run with [rerunId] reads the report of that run.
     */
    private fun run(
        mode: TestDataManagerMode,
        testDataPath: String? = null,
        testClassPattern: String? = null,
        incremental: Boolean = false,
        runId: String? = null,
        rerunId: String? = null,
    ): String {
        System.setProperty(TEST_DATA_MANAGER_OPTIONS_MODE, mode.name.lowercase())
        val config = LauncherConfig.builder().enablePostDiscoveryFilterAutoRegistration(false).build()
        val outcome = LauncherFactory.openSession(config).use { session ->
            TestDataManagerRunner.discoverAndRunTests(
                testClassPattern = testClassPattern,
                testDataPath = testDataPath,
                goldenOnly = false,
                incremental = incremental,
                selectors = listOf(DiscoverySelectors.selectPackage(FakeRunnerScenario::class.java.`package`.name)),
                rootDir = tempDir,
                rerunId = rerunId,
                reportDirectory = reportDirectory,
                launcherSession = session,
            )
        }

        if (runId != null) {
            val report = TestDataManagerReport(
                runId = runId,
                project = null,
                mode = mode,
                options = TestDataManagerReport.Options(
                    testDataPaths = null,
                    testClassPattern = testClassPattern,
                    goldenOnly = false,
                    incremental = incremental,
                ),
            )
            report.runErrors += outcome.runErrors
            report.problems += outcome.problems
            report.testErrors += outcome.errors
            report.write(reportDirectory, tempDir)
        }

        return buildList {
            add("tests: ${outcome.totalTests}, passed: ${outcome.passedTests}, failed: ${outcome.failedTests}, skipped: ${outcome.skippedTests}")
            add("executions: ${outcome.testExecutions}, successful: ${outcome.isSuccessful}")
            outcome.runErrors.forEach { add("run error: ${it.replace(tempDir.toString(), "<root>")}") }
            outcome.problems.map { "${it.kind} ${tempDir.relativize(it.file)} (${it.testName})" }.sorted().forEach(::add)
            outcome.errors.map { "error: ${it.testName} - ${it.exception}" }.sorted().forEach(::add)
            outcome.recoveredTests.map { test ->
                val failures = test.errors.map { it.exception } + test.problems.map { "${it.kind} ${tempDir.relativize(it.file)}" }
                "recovered in pass ${test.passedInPass}: ${test.testName} - ${failures.joinToString()}"
            }.sorted().forEach(::add)
            outcome.fileActions.map { "${it.kind} ${tempDir.relativize(it.file)}" }.sorted().forEach(::add)
            testDataDirectory.listDirectoryEntries("*.txt").sortedBy { it.name }.forEach { add("${it.name}: ${it.readText().trim()}") }
        }.joinToString("\n")
    }

    @Test
    fun `passing run`() {
        setupFiles("first.txt" to "first")
        FakeRunnerScenario.outputs["first"] = "first"

        assertEquals(
            """
                tests: 7, passed: 7, failed: 0, skipped: 0
                executions: 7, successful: true
                first.txt: first
            """.trimIndent(),
            run(TestDataManagerMode.CHECK),
        )
    }

    @Test
    fun `check reports mismatches without re-running the failing tests`() {
        setupFiles("first.txt" to "expected")
        FakeRunnerScenario.outputs["first"] = "actual"

        assertEquals(
            """
                tests: 7, passed: 4, failed: 3, skipped: 0
                executions: 7, successful: false
                MISMATCH runner/first.js.txt (FakeRunnerJsTestGenerated.testFirst)
                MISMATCH runner/first.js.txt (FakeRunnerKnmJsTestGenerated.testFirst)
                MISMATCH runner/first.txt (FakeRunnerGoldenTestGenerated.testFirst)
                first.txt: expected
            """.trimIndent(),
            run(TestDataManagerMode.CHECK),
        )
    }

    @Test
    fun `nonexistent test data path fails the run`() {
        assertEquals(
            """
                tests: 0, passed: 0, failed: 0, skipped: 0
                executions: 0, successful: false
                run error: testDataPath 'runner/nope' does not exist; paths are relative to the repository root <root>
            """.trimIndent(),
            run(TestDataManagerMode.CHECK, testDataPath = "runner/nope"),
        )
    }

    @Test
    fun `mismatch of a test without TestMetadata fails the run`() {
        setupFiles("noMetadata.txt" to "expected")
        FakeRunnerScenario.outputs["noMetadata"] = "actual"

        assertEquals(
            """
                tests: 7, passed: 6, failed: 1, skipped: 0
                executions: 7, successful: false
                MISMATCH runner/noMetadata.txt (FakeRunnerNoMetadataTestGenerated.testWithoutMetadata)
                noMetadata.txt: expected
            """.trimIndent(),
            run(TestDataManagerMode.CHECK),
        )
    }

    @Test
    fun `failure fixed by a re-run is reported as recovered`() {
        FakeRunnerScenario.flakyFailures.set(1)

        assertEquals(
            """
                tests: 7, passed: 7, failed: 0, skipped: 0
                executions: 8, successful: true
                recovered in pass 2: FakeRunnerGoldenTestGenerated.testFlaky - IllegalStateException: Flaky failure
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE),
        )
    }

    @Test
    fun `check does not re-run a failing test`() {
        FakeRunnerScenario.flakyFailures.set(1)

        assertEquals(
            """
                tests: 7, passed: 6, failed: 1, skipped: 0
                executions: 7, successful: false
                error: FakeRunnerGoldenTestGenerated.testFlaky - IllegalStateException: Flaky failure
            """.trimIndent(),
            run(TestDataManagerMode.CHECK),
        )
    }

    @Test
    fun `failure of a class setup in check`() {
        FakeRunnerScenario.classSetupFailures.set(1)

        assertEquals(
            """
                tests: 7, passed: 5, failed: 2, skipped: 0
                executions: 7, successful: false
                error: FakeRunnerJsTestGenerated.testFirst - IllegalStateException: Class setup failure
                error: FakeRunnerJsTestGenerated.testSecond - IllegalStateException: Class setup failure
            """.trimIndent(),
            run(TestDataManagerMode.CHECK),
        )
    }

    @Test
    fun `failure of a class setup in update`() {
        FakeRunnerScenario.classSetupFailures.set(1)

        assertEquals(
            """
                tests: 7, passed: 7, failed: 0, skipped: 0
                executions: 9, successful: true
                recovered in pass 2: FakeRunnerJsTestGenerated.testFirst - IllegalStateException: Class setup failure
                recovered in pass 2: FakeRunnerJsTestGenerated.testSecond - IllegalStateException: Class setup failure
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE),
        )
    }

    @Test
    fun `failure of a class teardown with a skipped test`() {
        FakeRunnerScenario.classTeardownFailures.set(1)
        FakeRunnerScenario.jsSecondDisabled = true

        assertEquals(
            """
                tests: 7, passed: 7, failed: 0, skipped: 0
                executions: 7, successful: false
                error: FakeRunnerJsTestGenerated - IllegalStateException: Class teardown failure
            """.trimIndent(),
            run(TestDataManagerMode.CHECK),
        )
    }

    @Test
    fun `failure of a test class constructor after discovery`() {
        FakeRunnerScenario.jsConstructionFailsAfterGolden = true

        assertEquals(
            """
                tests: 7, passed: 5, failed: 2, skipped: 0
                executions: 7, successful: false
                error: FakeRunnerJsTestGenerated.testFirst - IllegalStateException: Construction failure
                error: FakeRunnerJsTestGenerated.testSecond - IllegalStateException: Construction failure
            """.trimIndent(),
            run(TestDataManagerMode.CHECK),
        )
    }

    @Test
    fun `update writes golden and variant files`() {
        setupFiles("first.txt" to "old")
        FakeRunnerScenario.outputs["first"] = "new"
        FakeRunnerScenario.outputs["js:second"] = "js second"

        assertEquals(
            """
                tests: 7, passed: 7, failed: 0, skipped: 0
                executions: 7, successful: true
                CREATED runner/second.js.txt
                UPDATED runner/first.txt
                first.txt: new
                second.js.txt: js second
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE),
        )
    }

    @Test
    fun `incremental update runs variants only for changed golden paths`() {
        setupFiles("first.txt" to "old", "second.txt" to "second")
        FakeRunnerScenario.outputs["first"] = "new"
        FakeRunnerScenario.outputs["second"] = "second"

        assertEquals(
            """
                tests: 7, passed: 6, failed: 0, skipped: 1
                executions: 6, successful: true
                UPDATED runner/first.txt
                first.txt: new
                second.txt: second
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE, incremental = true),
        )
    }

    @Test
    fun `file written by two groups is listed once with its net effect`() {
        setupFiles("first.txt" to "golden")
        FakeRunnerScenario.outputs["first"] = "golden"
        FakeRunnerScenario.outputs["js:first"] = "js"
        FakeRunnerScenario.outputs["knmJs:first"] = "knm js"

        assertEquals(
            """
                tests: 7, passed: 7, failed: 0, skipped: 0
                executions: 7, successful: true
                CREATED runner/first.js.txt
                first.js.txt: knm js
                first.txt: golden
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE),
        )
    }

    @Test
    fun `file created by one group and deleted by another is not listed`() {
        setupFiles("first.txt" to "golden")
        FakeRunnerScenario.outputs["first"] = "golden"
        FakeRunnerScenario.outputs["js:first"] = "js"

        assertEquals(
            """
                tests: 7, passed: 7, failed: 0, skipped: 0
                executions: 7, successful: true
                first.txt: golden
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE),
        )
    }

    @Test
    fun `abort of a class setup retry`() {
        FakeRunnerScenario.classSetupFailures.set(1)
        FakeRunnerScenario.classSetupAborts.set(1)

        assertEquals(
            """
                tests: 7, passed: 5, failed: 2, skipped: 0
                executions: 9, successful: false
                error: FakeRunnerJsTestGenerated.testFirst - IllegalStateException: Class setup failure
                error: FakeRunnerJsTestGenerated.testSecond - IllegalStateException: Class setup failure
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE),
        )
    }

    @Test
    fun `abort of a test retry`() {
        FakeRunnerScenario.classSetupFailures.set(1)
        FakeRunnerScenario.jsFirstAborts.set(1)

        assertEquals(
            """
                tests: 7, passed: 6, failed: 1, skipped: 0
                executions: 9, successful: false
                error: FakeRunnerJsTestGenerated.testFirst - IllegalStateException: Class setup failure
                recovered in pass 2: FakeRunnerJsTestGenerated.testSecond - IllegalStateException: Class setup failure
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE),
        )
    }

    @Test
    fun `compact summary lists the first 50 changed files`() {
        System.setProperty(TEST_DATA_MANAGER_OPTIONS_ROOT_DIR, tempDir.toString())
        val fileActions = (0 until 120).map { index ->
            FileAction(testDataDirectory.resolve("first.kt"), testDataDirectory.resolve("%03d.txt".format(index)), FileActionKind.UPDATED)
        }

        val output = ByteArrayOutputStream()
        val originalOut = System.out
        System.setOut(PrintStream(output, true))
        try {
            TestDataManagerRunner.printSummary(emptySet(), emptySet(), fileActions, totalTests = 120, passedTests = 120, skippedTests = 0)
        } finally {
            System.setOut(originalOut)
        }

        val expected = buildList {
            add("120 tests completed, 120 passed, 0 failed")
            (0 until 50).mapTo(this) { "UPDATED runner/%03d.txt".format(it) }
            add("... and 70 more, see the report")
        }
        assertEquals(expected.joinToString("\n"), output.toString().trim().lines().joinToString("\n"))
    }

    @Test
    fun `rerun runs the test data files of the tests that failed in an earlier run`() {
        setupFiles("first.txt" to "expected")
        FakeRunnerScenario.outputs["first"] = "actual"
        FakeRunnerScenario.flakyFailures.set(1)
        run(TestDataManagerMode.CHECK, runId = "first")

        // All the variants of `first.kt` run, and `flaky.kt` of the test error
        assertEquals(
            """
                tests: 4, passed: 4, failed: 0, skipped: 0
                executions: 4, successful: true
                UPDATED runner/first.txt
                first.txt: actual
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE, rerunId = "first"),
        )
    }

    @Test
    fun `rerun of a run without failures runs nothing`() {
        assertEquals("tests: 7, passed: 7, failed: 0, skipped: 0", run(TestDataManagerMode.CHECK, runId = "first").lines().first())

        assertEquals(
            """
                tests: 0, passed: 0, failed: 0, skipped: 0
                executions: 0, successful: true
            """.trimIndent(),
            run(TestDataManagerMode.UPDATE, rerunId = "first"),
        )
    }

    @Test
    fun `rerun with test data paths runs these paths`() {
        setupFiles("first.txt" to "expected")
        FakeRunnerScenario.outputs["first"] = "actual"
        run(TestDataManagerMode.CHECK, runId = "first")

        // As the wrapper runs the paths of the failed tests: the run being rerun only keeps its report
        assertEquals(
            """
                tests: 2, passed: 2, failed: 0, skipped: 0
                executions: 2, successful: true
                first.txt: expected
            """.trimIndent(),
            run(TestDataManagerMode.CHECK, testDataPath = "runner/second.kt", rerunId = "first"),
        )
    }

    @Test
    fun `rerun fails on the failures it can't rerun`() {
        setupFiles("first.txt" to "expected", "noMetadata.txt" to "expected")
        FakeRunnerScenario.outputs["first"] = "actual"
        FakeRunnerScenario.outputs["noMetadata"] = "actual"
        run(TestDataManagerMode.CHECK, runId = "first")

        // The test data files of the other failures still run
        assertEquals(
            """
                tests: 3, passed: 0, failed: 3, skipped: 0
                executions: 3, successful: false
                run error: FakeRunnerNoMetadataTestGenerated.testWithoutMetadata failed without a test data path, so it can't be rerun
                MISMATCH runner/first.js.txt (FakeRunnerJsTestGenerated.testFirst)
                MISMATCH runner/first.js.txt (FakeRunnerKnmJsTestGenerated.testFirst)
                MISMATCH runner/first.txt (FakeRunnerGoldenTestGenerated.testFirst)
                first.txt: expected
                noMetadata.txt: expected
            """.trimIndent(),
            run(TestDataManagerMode.CHECK, rerunId = "first"),
        )

        assertEquals(
            """
                tests: 0, passed: 0, failed: 0, skipped: 0
                executions: 0, successful: false
                run error: FakeRunnerNoMetadataTestGenerated.testWithoutMetadata failed without a test data path, so it can't be rerun
                run error: testDataPath 'runner/first.kt' of a test that failed in the run 'first' matches no managed test of this module the other options select, so it can't be rerun
                first.txt: expected
                noMetadata.txt: expected
            """.trimIndent(),
            run(TestDataManagerMode.CHECK, testClassPattern = ".*NoMetadata.*", rerunId = "first"),
        )

        reportDirectory.resolve("first.json").copyTo(reportDirectory.resolve("other.json"))
        assertEquals(
            listOf(
                "run error: No report of the run 'nope' to rerun in this module: <root>/reports/nope.json; the module didn't " +
                        "run then, its run didn't finish, or the report is older than the 5 most recent ones",
                "run error: rerunId '../first' must consist of letters, digits, '.', '_' and '-', and not be '.' or '..'",
                "run error: rerunId '' must consist of letters, digits, '.', '_' and '-', and not be '.' or '..'",
                "run error: The report <root>/reports/other.json to rerun is of the run 'first', not of 'other'",
            ),
            listOf("nope", "../first", "", "other").flatMap { rerunId ->
                run(TestDataManagerMode.CHECK, rerunId = rerunId).lines().filter { it.startsWith("run error: ") }
            },
        )
    }

    @Test
    fun `variant chain conflicts fail the run`() {
        System.setProperty(TEST_DATA_MANAGER_OPTIONS_MODE, "check")
        val config = LauncherConfig.builder().enablePostDiscoveryFilterAutoRegistration(false).build()
        val outcome = LauncherFactory.openSession(config).use { session ->
            TestDataManagerRunner.discoverAndRunTests(
                testClassPattern = null,
                testDataPath = null,
                goldenOnly = false,
                incremental = false,
                selectors = listOf(DiscoverySelectors.selectPackage(FakeConflictingTestABGenerated::class.java.`package`.name)),
                launcherSession = session,
            )
        }

        // The order of the conflicts follows the discovery order
        assertEquals(
            listOf(
                "Variant chain conflict: [a, b] writes 'b' which [b, a] reads",
                "Variant chain conflict: [b, a] writes 'a' which [a, b] reads",
                "Variant chain conflict: [x, b] writes 'b' which [a, b] reads",
                "Variant chain conflict: [x, b] writes 'b' which [b, a] reads",
                "successful: false, executions: 0",
            ),
            outcome.runErrors.sorted() + "successful: ${outcome.isSuccessful}, executions: ${outcome.testExecutions}",
        )
    }
}
