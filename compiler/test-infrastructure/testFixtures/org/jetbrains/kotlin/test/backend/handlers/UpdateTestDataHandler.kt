/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.backend.handlers

import org.jetbrains.kotlin.analysis.test.data.manager.TestDataManagerMode
import org.jetbrains.kotlin.test.WrappedException
import org.jetbrains.kotlin.test.model.TestFailureSuppressor
import org.jetbrains.kotlin.test.services.ManagedTestData
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.managedTestData
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler
import org.opentest4j.AssertionFailedError
import org.opentest4j.FileInfo
import org.opentest4j.MultipleFailuresError
import java.io.File

private val enabled = false
private val updateTestData = enabled || System.getProperty("kotlin.test.update.test.data") == "true"

/**
 * Those two helpers do nothing normally.
 *
 * They have the same functionality, but for different test frameworks:
 * if change [enabled] to true or set system property `kotlin.test.update.test.data` to true,
 * then all text dump related files would be rewritten on test failures.
 *
 * This is useful to update test data after change of dump format.
 *
 * This mechanism is meant for "simple" changes - it will just override a file with an expected content.
 * If some other change in test data is required, like adding/removing/renaming files, it should be done manually.
 *
 * No rewrite happens on muted tests.
 *
 * Test data files of managed tests that their managed assertions write (see
 * [ManagedTestData.isWriteTarget][org.jetbrains.kotlin.test.services.ManagedTestData.isWriteTarget]) are left to `updateTestData`: outside
 * the test data manager, a failure of such a file that reaches this handler says so.
 *
 * For example, if you want to update IR text test data by K2 with the JVM backend, you need to run:
 * ```
 * ./gradlew :compiler:fir:fir2ir:test --tests "org.jetbrains.kotlin.test.runners.ir.FirPsiJvmIrTextTestGenerated" --continue -Pkotlin.test.update.test.data=true
 * ```
 */

class UpdateTestDataSupport : TestExecutionExceptionHandler {
    override fun handleTestExecutionException(context: ExtensionContext, throwable: Throwable) {
        if (updateTestData) {
            throwable.tryUpdateTestData()
        }
        throw throwable
    }
}

class UpdateTestDataHandler(
    testServices: TestServices
) : TestFailureSuppressor(testServices) {
    override fun suppressIfNeeded(failedAssertions: List<WrappedException>): List<WrappedException> {
        if (!updateTestData) return failedAssertions
        val managedTestData = testServices.managedTestData
        return failedAssertions.map { failure ->
            failure.cause.tryUpdateTestData { file -> managedTestData?.isWriteTarget(file) != true }
            if (managedTestData == null) return@map failure
            val cause = failure.cause as? AssertionFailedError ?: return@map failure
            cause.withSkippedManagedFileNote(managedTestData)?.let(failure::withReplacedCause) ?: failure
        }
    }

    override fun checkIfTestShouldBeUnmuted() {}
}

/**
 * This failure with a note that `kotlin.test.update.test.data` didn't write its file, a test data file of a managed test, or `null` if the
 * flag skipped nothing: the file isn't managed or already has the actual content, e.g., a missing golden file that a plain run created.
 * The note goes into the failure itself, so that a later suppressor drops both. The test data manager reports such files itself, so its
 * runs get no note.
 */
private fun AssertionFailedError.withSkippedManagedFileNote(managedTestData: ManagedTestData): AssertionFailedError? {
    if (TestDataManagerMode.currentModeOrNull != null) return null
    val fileInfo = expected?.value as? FileInfo ?: return null
    val file = File(fileInfo.path)
    if (!managedTestData.isWriteTarget(file)) return null
    if (file.exists() && file.readText() == actual?.stringRepresentation) return null

    val note = "`kotlin.test.update.test.data` doesn't write the test data of managed tests: update `${file.name}` with " +
            "`python3 analysis/test-data-manager/test-data-manager.py update --path ${managedTestData.baseTestDataFile.absolutePath}`"

    return AssertionFailedError("$message\n$note", fileInfo, actual?.value, this)
}

private fun Throwable.tryUpdateTestData(isWritable: (File) -> Boolean = { true }) {
    when {
        this is AssertionFailedError -> tryUpdateTestData(isWritable)
        this is MultipleFailuresError -> this.failures.forEach { it.tryUpdateTestData(isWritable) }
    }
}

private fun AssertionFailedError.tryUpdateTestData(isWritable: (File) -> Boolean) {
    val path = (expected?.value as? FileInfo)?.path ?: return
    val file = File(path)
    if (!isWritable(file)) return
    file.writeText(actual.stringRepresentation)
}
