/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.gradle.testkit.runner.TaskOutcome
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.test.assertEquals

@OtherGradlePluginTests
@MustRunOnChangesInGradle
@DisplayName("Task outcomes recorder")
class TaskOutcomesRecorderTest {

    @DisplayName("One tab-separated line per task with project, Gradle version, build cache flag, task path and outcome")
    @Test
    fun formatsOneLinePerTask() {
        val result = fakeBuildResult(":compileKotlin" to TaskOutcome.FROM_CACHE, ":jar" to TaskOutcome.SUCCESS)

        assertEquals(
            """
            |simpleProject	9.9.2	true	:compileKotlin	FROM_CACHE
            |simpleProject	9.9.2	true	:jar	SUCCESS
            |""".trimMargin(),
            taskOutcomeLines(projectName = "simpleProject", gradleVersion = "9.9.2", buildCacheEnabled = true, buildResult = result),
        )
    }

    @DisplayName("Appending creates the file on the first write and appends on the next ones")
    @Test
    fun appendCreatesFile(@TempDir tempDir: Path) {
        val file = tempDir.resolve("task-outcomes.tsv")

        appendCreatingFile(file, "first\n")
        appendCreatingFile(file, "second\n")

        assertEquals("first\nsecond\n", file.readText())
    }
}
