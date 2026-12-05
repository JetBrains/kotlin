/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.gradle.testkit.runner.BuildResult
import org.jetbrains.kotlin.build.report.metrics.BuildAttribute
import org.jetbrains.kotlin.gradle.util.runProcess
import java.io.File
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.assertContains
import kotlin.test.assertTrue
import kotlin.test.asserter

private val kotlinSrcRegex by lazy { Regex("\\[KOTLIN] (v: )?compile iteration: ([^\\r\\n]*)") }

private val javaSrcRegex by lazy { Regex("\\[DEBUG] \\[[^]]*JavaCompiler] Compiler arguments: ([^\\r\\n]*)") }

/**
 * Extracts the list of compiled .kt files from the build output.
 *
 * The returned paths are relative to the project directory.
 *
 * Note: Log level of output must be set to [org.gradle.api.logging.LogLevel.DEBUG].
 */
fun extractCompiledKotlinFiles(output: String): List<Path> {
    return kotlinSrcRegex.findAll(output).asIterable()
        .flatMap { matchResult -> matchResult.groups[2]!!.value.split(", ") }
        .toPaths()
}

/**
 * Extracts the arguments of each javac invocation from the build output.
 *
 * Note: Log level of output must be set to [org.gradle.api.logging.LogLevel.DEBUG].
 */
fun extractJavacArguments(output: String): List<List<String>> {
    return javaSrcRegex.findAll(output).map { matchResult -> matchResult.groups[1]!!.value.split(" ") }.toList()
}

/**
 * Extracts the list of compiled .java files from the build output.
 *
 * The returned paths are relative to the project directory.
 *
 * Note: Log level of output must be set to [org.gradle.api.logging.LogLevel.DEBUG].
 */
fun extractCompiledJavaFiles(projectDir: File, output: String): List<Path> {
    return extractJavacArguments(output).flatten()
        .filter { filePath -> filePath.endsWith(".java", ignoreCase = true) }
        .map { javaFilePath -> projectDir.toPath().relativize(Paths.get(javaFilePath)) }
}

/**
 * Asserts all the .kt files from [expectedSources] and only they are compiled
 *
 * Note: log level of output should be set to [org.gradle.api.logging.LogLevel.DEBUG]
 */
fun assertCompiledKotlinSources(
    expectedSources: Iterable<Path>,
    output: String,
    errorMessageSuffix: String = "",
) {
    val actualSources = extractCompiledKotlinFiles(output)
    assertSameFiles(expectedSources, actualSources, "Compiled Kotlin files differ${errorMessageSuffix}:\n")
}

/**
 * Asserts all the .java files from [expectedSources] and only they are compiled
 *
 * Note: log level of output should be set to [org.gradle.api.logging.LogLevel.DEBUG]
 */
fun GradleProject.assertCompiledJavaSources(
    expectedSources: Iterable<Path>,
    output: String,
    errorMessageSuffix: String = "",
) {
    val actualSources = extractCompiledJavaFiles(projectPath.toRealPath().toFile(), output)
    assertSameFiles(expectedSources, actualSources, "Compiled Java files differ${errorMessageSuffix}:\n")
}

/**
 * Asserts that compilation was incremental and the set of compiled .kt files exactly match [expectedCompiledKotlinFiles].
 *
 * [expectedCompiledKotlinFiles] are relative to the project directory.
 *
 * Note: Log level of output must be set to [org.gradle.api.logging.LogLevel.DEBUG].
 */
fun BuildResult.assertIncrementalCompilation(expectedCompiledKotlinFiles: Iterable<Path>? = null) {
    assertOutputContains(INCREMENTAL_COMPILATION_COMPLETED)

    // Also check that the other cases didn't happen
    assertOutputDoesNotContain(NON_INCREMENTAL_COMPILATION_WILL_BE_PERFORMED)
    assertOutputDoesNotContain(FALLING_BACK_TO_NON_INCREMENTAL_COMPILATION)

    expectedCompiledKotlinFiles?.let {
        assertSameFiles(expected = it, actual = extractCompiledKotlinFiles(output), "Compiled Kotlin files differ:\n")
    }
}

/**
 * Asserts that the .kt files from [expectedSources] and only they are reported as compiled incrementally
 * in the Kotlin build report of this build.
 *
 * Note: the build must run with [BuildOptions.buildReport] containing `BuildReportType.FILE`.
 */
fun BuildResult.assertCompiledKotlinSourcesInBuildReport(expectedSources: Iterable<Path>) {
    assertSameFiles(
        expected = expectedSources,
        actual = extractKotlinBuildReportCompileIterations(kotlinBuildReport()).flatten(),
        "Compiled Kotlin files differ:\n",
    )
}

/**
 * Asserts that compilation was incremental and the set of compiled .kt files exactly match [expectedCompiledKotlinFiles],
 * according to the Kotlin build report of this build.
 *
 * [expectedCompiledKotlinFiles] are relative to the project directory.
 *
 * Note: the build must run with [BuildOptions.buildReport] containing `BuildReportType.FILE`.
 */
fun BuildResult.assertIncrementalCompilationInBuildReport(expectedCompiledKotlinFiles: Iterable<Path>? = null) {
    assertKotlinBuildReportOutcome(
        expected = INCREMENTAL_COMPILATION_COMPLETED,
        NON_INCREMENTAL_COMPILATION_WILL_BE_PERFORMED,
        FALLING_BACK_TO_NON_INCREMENTAL_COMPILATION,
    )

    expectedCompiledKotlinFiles?.let { assertCompiledKotlinSourcesInBuildReport(it) }
}

/**
 * Asserts that compilation was non-incremental, according to the Kotlin build report of this build.
 *
 * Note: the build must run with [BuildOptions.buildReport] containing `BuildReportType.FILE`.
 */
fun BuildResult.assertNonIncrementalCompilationInBuildReport(reason: BuildAttribute? = null) {
    assertKotlinBuildReportOutcome(
        expected = NON_INCREMENTAL_COMPILATION_WILL_BE_PERFORMED + reason?.let { ": ${it.readableString}" }.orEmpty(),
        INCREMENTAL_COMPILATION_COMPLETED,
        FALLING_BACK_TO_NON_INCREMENTAL_COMPILATION,
    )
}

/**
 * Asserts that incremental compilation was attempted, failed, and fell back to non-incremental compilation,
 * according to the Kotlin build report of this build.
 *
 * Note: the build must run with [BuildOptions.buildReport] containing `BuildReportType.FILE`.
 */
fun BuildResult.assertIncrementalCompilationFellBackToNonIncrementalInBuildReport(reason: BuildAttribute? = null) {
    assertKotlinBuildReportOutcome(
        expected = FALLING_BACK_TO_NON_INCREMENTAL_COMPILATION + reason?.let { " (reason = ${it.name})" }.orEmpty(),
        INCREMENTAL_COMPILATION_COMPLETED,
        NON_INCREMENTAL_COMPILATION_WILL_BE_PERFORMED,
    )
}

private fun BuildResult.assertKotlinBuildReportOutcome(expected: String, vararg unexpected: String) {
    val report = kotlinBuildReport()
    assertContains(report, expected)
    val unexpectedFound = unexpected.filter { it in report }
    assertTrue(unexpectedFound.isEmpty(), "Report unexpectedly contains $unexpectedFound:\n$report")
}

// Each of the following messages should uniquely correspond to a case in `IncrementalCompilerRunner.ICResult`
private const val INCREMENTAL_COMPILATION_COMPLETED = "Incremental compilation completed"
const val NON_INCREMENTAL_COMPILATION_WILL_BE_PERFORMED = "Non-incremental compilation will be performed"
private const val FALLING_BACK_TO_NON_INCREMENTAL_COMPILATION = "Falling back to non-incremental compilation"

private val latestSupportedJdkPath by lazy {
    val regex = "jdk(\\d+)Home".toRegex()
    System.getProperties()
        .mapKeys { regex.find(it.key.toString())?.groupValues?.get(1)?.toInt() }
        .filterKeys { it != null }
        .maxByOrNull { it.key as Int }?.value ?: error("No JDK found")
}

/**
 * Asserts that the class declarations of a given class contain the expected declarations. Uses `javap` to extract those.
 *
 * @param classesDir The path to the directory containing the compiled classes.
 * @param classFqn The fully qualified name of the class to inspect.
 * @param expectedDeclarations The set of expected class declarations.
 */
fun assertClassDeclarationsContain(classesDir: Path, classFqn: String, vararg expectedDeclarations: String) {
    assertClassDeclarationsContain(classesDir, classFqn, expectedDeclarations.toSet())
}

/**
 * Asserts that the class declarations of a given class contain the expected declarations. Uses `javap` to extract those.
 *
 * @param classesDir The path to the directory containing the compiled classes.
 * @param classFqn The fully qualified name of the class to inspect.
 * @param expectedDeclarations The set of expected class declarations.
 */
fun assertClassDeclarationsContain(classesDir: Path, classFqn: String, expectedDeclarations: Set<String>) {
    val javapPath = "$latestSupportedJdkPath/bin/javap"
    val result = runProcess(listOf(javapPath, classFqn), classesDir.toFile())
    assert(result.isSuccessful)
    val actualDeclarations = result.output.lines().drop(2).dropLast(1).map { it.trim() }.toSet()
    val diff = expectedDeclarations - actualDeclarations
    assert(diff.isEmpty()) {
        val expectedDeclarationsString = expectedDeclarations.joinToString(separator = "\n", prefix = "Expected declarations:\n")
        val actualDeclarationsString = actualDeclarations.joinToString(separator = "\n", prefix = "Actual declarations:\n")
        "$expectedDeclarationsString\n\n$actualDeclarationsString"
    }
}

/**
 * Asserts that the given .kt [sources] are compiled and processed by the KAPT.
 * @param taskPath The path to the Gradle task that invokes the compilation, optional.
 */
fun BuildResult.assertCompiledKotlinSourcesHandleKapt(
    sources: List<Path>,
    taskPath: String = "",
) {
    assertCompiledKotlinSources(
        sources,
        getOutputForTask("$taskPath:kaptGenerateStubsKotlin"),
        errorMessageSuffix = " in task 'kaptGenerateStubsKotlin"
    )

    assertCompiledKotlinSources(
        sources,
        getOutputForTask("$taskPath:compileKotlin"),
        errorMessageSuffix = " in task 'compileKotlin'"
    )
}

/**
 * Asserts that the given .kt test [sources] are compiled and processed by the KAPT.
 * @param taskPath The path to the Gradle task that invokes the compilation, optional.
 */
fun BuildResult.assertCompiledKotlinTestSourcesAreHandledByKapt(
    sources: List<Path>,
    taskPath: String = "",
) {
    assertCompiledKotlinSources(
        sources,
        getOutputForTask("$taskPath:kaptGenerateStubsTestKotlin"),
        errorMessageSuffix = " in task 'kaptGenerateStubsTestKotlin"
    )

    assertCompiledKotlinSources(
        sources,
        getOutputForTask("$taskPath:compileTestKotlin"),
        errorMessageSuffix = " in task 'compileTestKotlin'"
    )
}

/**
 * Asserts the contents of each incremental compilation step, according to the Kotlin build report of this build.
 * Each element of [sourcesPerStep] defines a single step.
 *
 * Example:
 * ```
 * val aKtPath = Path("a.kt")
 * val bKtPath = Path("b.kt")
 * assertKotlinCompilationStepsInBuildReport(listOf(aKtPath), listOf(aKtPath, bKtPath))
 * ```
 * Asserts that there were two compilation steps.
 * 1. The first one compiled `a.kt` (but not `b.kt`).
 * 2. The second one compiled `a.kt` and `b.kt`.
 *
 * Normal assertions such as [assertCompiledKotlinSourcesInBuildReport] flatMap all compiled sources into a single set,
 * and in some test scenarios it loses valuable information.
 *
 * Note: the build must run with [BuildOptions.buildReport] containing `BuildReportType.FILE`.
 */
fun BuildResult.assertKotlinCompilationStepsInBuildReport(
    vararg sourcesPerStep: Iterable<Path>,
) {
    val actualSourcesPerStep = extractKotlinBuildReportCompileIterations(kotlinBuildReport())

    asserter.assertEquals(
        "Logged compilation steps don't match the assertion: ",
        sourcesPerStep.count(),
        actualSourcesPerStep.count()
    )
    val zippedSteps = sourcesPerStep.zip(actualSourcesPerStep)
    for (i in zippedSteps.indices) {
        val (expected, actual) = zippedSteps[i]
        assertSameFiles(expected, actual, "Error in compilationStep[$i]:")
    }
}
