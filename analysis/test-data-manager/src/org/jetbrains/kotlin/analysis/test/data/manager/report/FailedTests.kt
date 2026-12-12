/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.test.data.manager.report

import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.readText

/**
 * What a rerun takes from a run: the [testDataPaths] of the tests that failed in it, with a problem or a test error,
 * and the [errors]: what failed there and can't be rerun.
 */
class FailedTests(val testDataPaths: List<String>, val errors: List<String>)

/**
 * The tests that failed in the run of this report. Its failures are unknown when the run failed with run errors, and a
 * test without a test data path can't be selected again: both are [errors][FailedTests.errors].
 */
fun ModuleReport.failedTests(): FailedTests {
    val errors = mutableListOf<String>()
    runErrors.firstOrNull()?.let {
        errors += "the run '$runId' failed with run errors, so its failures are unknown: $it"
    }

    val paths = sortedSetOf<String>()
    val failures = problems.map { (test, testDataPath) -> test to testDataPath } +
            testErrors.map { (test, testDataPath) -> test to testDataPath }
    for ([test, testDataPath] in failures) {
        if (!testDataPath.isNullOrEmpty()) {
            paths += testDataPath
        } else {
            errors += "$test failed without a test data path, so it can't be rerun"
        }
    }

    return FailedTests(paths.toList(), errors)
}

/** The module report in [file]; `null` if it can't be read. */
fun readModuleReport(file: Path): ModuleReport? = try {
    TEST_DATA_MANAGER_JSON.decodeFromString<ModuleReport>(file.readText())
} catch (_: IOException) {
    null
} catch (_: IllegalArgumentException) {
    // Not JSON, or not a report
    null
}
