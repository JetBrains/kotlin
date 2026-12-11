/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome
import org.jetbrains.kotlin.gradle.util.isTeamCityRun
import org.jetbrains.kotlin.test.util.convertLineSeparators
import org.jetbrains.kotlin.test.util.trimTrailingWhitespaces
import org.jetbrains.kotlin.test.util.trimTrailingWhitespacesAndAddNewlineAtEOF
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.fail

internal fun BuildResult.printBuildOutput() {
    println(failedAssertionOutput())
}
internal fun BuildResult.failedAssertionOutput() = """
        |Failed assertion build output:
        |#######################
        |$output
        |#######################
        |
        """.trimMargin()

/**
 * Names the tasks loaded from the build cache, for failure messages of assertions on the build output.
 * Such tasks did not run and printed nothing, which is a likely reason for missing output.
 */
internal fun BuildResult.fromCacheTasksHint(): String {
    val fromCacheTasks = taskPaths(TaskOutcome.FROM_CACHE)
    if (fromCacheTasks.isEmpty()) return ""
    return """
        |
        |Tasks that did not run and printed nothing because they were loaded from the build cache: $fromCacheTasks
        |If the expected output comes from one of them, use `BuildOptions.disableBuildCache(TEST_READS_TASK_OUTPUT)`.
        """.trimMargin()
}

internal fun String.normalizeLineEndings(): String = replace("\n", System.lineSeparator())
