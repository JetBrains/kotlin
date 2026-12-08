/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.gradle.testkit.runner.BuildResult
import java.io.IOException
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * Directory to record the outcome of every task of every test build to, set by the
 * `kotlin.gradle.it.taskOutcomesDir` Gradle property of the integration tests build.
 *
 * Used to measure how many tasks the build cache saves. Not set by default.
 */
private val taskOutcomesDirectory: Path? = System.getProperty("kotlin.gradle.it.taskOutcomesDir")?.let(::Path)

/**
 * Each test JVM writes its own file, so parallel test JVMs don't write to the same file.
 */
private val taskOutcomesFile: Path? by lazy {
    try {
        taskOutcomesDirectory?.createDirectories()?.resolve("task-outcomes-${ProcessHandle.current().pid()}.tsv")
    } catch (e: IOException) {
        println("Could not create the task outcomes directory $taskOutcomesDirectory: $e")
        null
    }
}

private val taskOutcomesFileLock = Any()

/**
 * Appends the outcomes of the tasks of [buildResult] to the task outcomes file, if it is configured.
 */
internal fun TestProject.recordTaskOutcomes(buildResult: BuildResult, buildOptions: BuildOptions) {
    val file = taskOutcomesFile ?: return
    val lines = taskOutcomeLines(projectName, gradleVersion.version, buildOptions.buildCacheEnabled, buildResult)
    // Recording is only for measurements, so it must never fail a test.
    try {
        synchronized(taskOutcomesFileLock) {
            appendCreatingFile(file, lines)
        }
    } catch (e: IOException) {
        println("Could not record task outcomes to $file: $e")
    }
}

/**
 * Appends [text] to [file], creating the file if it doesn't exist. Unlike [kotlin.io.path.appendText], which needs an existing file.
 */
internal fun appendCreatingFile(file: Path, text: String) {
    file.writeText(text, options = arrayOf(StandardOpenOption.CREATE, StandardOpenOption.APPEND))
}

internal fun taskOutcomeLines(
    projectName: String,
    gradleVersion: String,
    buildCacheEnabled: Boolean,
    buildResult: BuildResult,
): String = buildResult.tasks.joinToString(separator = "") { task ->
    "$projectName\t$gradleVersion\t$buildCacheEnabled\t${task.path}\t${task.outcome}\n"
}
