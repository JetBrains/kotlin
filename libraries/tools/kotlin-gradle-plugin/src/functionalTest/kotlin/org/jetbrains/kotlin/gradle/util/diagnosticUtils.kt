/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.util

import org.gradle.api.Project
import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.jetbrains.kotlin.gradle.plugin.diagnostics.*
import org.jetbrains.kotlin.gradle.utils.newInstance
import org.jetbrains.kotlin.test.TestDataAssertions
import java.io.File
import java.nio.file.Path
import kotlin.test.assertTrue
import kotlin.test.fail

internal fun checkDiagnosticsWithMppProject(expectedDiagnosticsFile: String, projectConfiguration: Project.() -> Unit) {
    val projectName = File(expectedDiagnosticsFile).name
    val project = buildProjectWithMPP(projectBuilder = { withName(projectName) })
    project.projectConfiguration()
    project.evaluate()
    project.checkDiagnostics(expectedDiagnosticsFile)
}

internal fun ToolingDiagnostic.equals(that: ToolingDiagnostic, ignoreThrowable: Boolean) = if (ignoreThrowable) {
    this.id == that.id && this.message == that.message && this.severity == that.severity
} else {
    this == that
}

private fun ToolingDiagnostic.isFilteredBy(filterDiagnosticIds: List<ToolingDiagnosticFactory<*>>): Boolean {
    // Some diagnostics use toIdSuffix() to append task-specific IDs (e.g. "<id>_<taskName>").
    return filterDiagnosticIds.any { idFilter -> id == idFilter.id || id.startsWith("${idFilter.id}_") }
}

/**
 * [compactRendering] == true will omit projects with no diagnostics from the report, as well as
 * name of the project if it's a single one with diagnostics (useful for small one-project tests)
 */
internal fun Project.checkDiagnostics(
    testDataName: String,
    compactRendering: Boolean = true,
    // An (KTI-1928) issue prevents us from using a snapshot version of Kotlin Native during testing. This results in a diagnostic warning.
    // Diagnostic warnings concern outdated Kotlin Native versions should be ignored in test environments.
    // For the same reason, the Kotlin Native version is incompatible with the Build Tools API compiler of the plugin.
    filterDiagnosticIds: List<ToolingDiagnosticFactory<*>> = listOf(
        KotlinToolingDiagnostics.OldNativeVersionDiagnostic,
        KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback,
        KotlinToolingDiagnostics.DisabledNativeTargetTaskWarning
    ),
) {
    val diagnosticsPerProject = rootProject.allprojects.mapNotNull {
        val diagnostics = it.kotlinToolingDiagnosticsCollector.getDiagnosticsForProject(it.path)
        if (diagnostics.isEmpty() && compactRendering)
            null
        else
            it.name to diagnostics
    }.toMap()
    val expectedDiagnostics = expectedDiagnosticsFile(testDataName)

    val filteredDiagnostics =
        diagnosticsPerProject.mapValues { (_, diagnostics) ->
            diagnostics.filterNot { diagnostic -> diagnostic.isFilteredBy(filterDiagnosticIds) }
        }

    if (filteredDiagnostics.all { (_, diagnostics) -> diagnostics.isEmpty() }) {
        if (expectedDiagnostics.exists())
            error("Expected to have some diagnostics in file://${expectedDiagnostics.absolutePath}, but none were actually reported")
        else
            return // do not create empty file
    }

    val actualRenderedText = if (filteredDiagnostics.size == 1 && compactRendering) {
        filteredDiagnostics.entries.single().value.render()
    } else {
        filteredDiagnostics
            .entries
            .joinToString(separator = "\n\n") { (projectName, diagnostics) ->
                val nameSanitized = if (projectName == "test") "<root>" else projectName
                "PROJECT: $nameSanitized\n" + diagnostics.render()
            }
    }

    val sanitizedTest = actualRenderedText.replace(rootDir.absolutePath, "<absolute_project_path>")
        .replace(File.separator, "/")

    TestDataAssertions.assertEqualsToFile(expectedDiagnostics, sanitizedTest)
}

// An (KTI-1928) issue prevents us from using a snapshot version of Kotlin Native during testing. This results in a diagnostic warning.
// Diagnostic warnings concern outdated Kotlin Native versions should be ignored in test environments.
internal val defaultFilteredDiagnostics = listOf(
    KotlinToolingDiagnostics.OldNativeVersionDiagnostic,
    KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback, // the plugin version differs from the Kotlin Native one
    KotlinToolingDiagnostics.DisabledNativeTargetTaskWarning,
    KotlinToolingDiagnostics.NonKmpAgpIsDeprecated, // triggered by AGP 9+ in runtime
)

internal fun Project.assertNoDiagnostics(filterDiagnosticIds: List<ToolingDiagnosticFactory<*>> = defaultFilteredDiagnostics) {
    val actualDiagnostics =
        kotlinToolingDiagnosticsCollector.getDiagnosticsForProject(path).filterNot { diagnostic ->
            diagnostic.isFilteredBy(filterDiagnosticIds)
        }
    assertTrue(
        actualDiagnostics.isEmpty(), "Expected to have no diagnostics, but some were reported:\n ${actualDiagnostics.render()}"
    )
}

/**
 * Checks that diagnostic with [factory.id] is reported. The exact parameters (if any)
 * are ignored. If you need to compare the parameters, refer to the overload accepting [ToolingDiagnostic]
 */
internal fun Project.assertContainsDiagnostic(factory: ToolingDiagnosticFactory<*>, idSuffix: String = "") {
    kotlinToolingDiagnosticsCollector.getDiagnosticsForProject(path).assertContainsDiagnostic(factory, idSuffix)
}

internal fun Project.assertContainsDiagnostic(diagnostic: ToolingDiagnostic, ignoreThrowable: Boolean = false) {
    kotlinToolingDiagnosticsCollector.getDiagnosticsForProject(path)
        .assertContainsDiagnostic(diagnostic, ignoreThrowable)
}

private fun Any.withIndent() = this.toString().prependIndent("    ")

internal fun Collection<ToolingDiagnostic>.assertContainsDiagnostic(
    factory: ToolingDiagnosticFactory<*>,
    idSuffix: String = "",
): ToolingDiagnostic {
    val found = firstOrNull { it.id == if (idSuffix.isNotBlank()) "${factory.id}_$idSuffix" else factory.id }
    if (found == null) {
        failDiagnosticNotFound("diagnostic with id ${factory.id} ", this)
    } else {
        return found
    }
}

internal fun Collection<ToolingDiagnostic>.assertContainsDiagnostic(diagnostic: ToolingDiagnostic, ignoreThrowable: Boolean = false) {
    if (none { it.equals(diagnostic, ignoreThrowable) }) failDiagnosticNotFound("diagnostic $diagnostic\n", this)
}

private fun failDiagnosticNotFound(
    diagnosticDescription: String,
    notFoundInCollection: Collection<ToolingDiagnostic>,
): Nothing {
    fail("Missing ${diagnosticDescription}in:\n${notFoundInCollection.render().withIndent()}")
}

internal fun Collection<ToolingDiagnostic>.assertDiagnostics(vararg diagnostics: ToolingDiagnostic) {
    val expectedDiagnostics = diagnostics.toSet()
    val actualDiagnostic = this.toSet()
    if (expectedDiagnostics == actualDiagnostic) return

    val missingDiagnostics = this - expectedDiagnostics
    val unexpectedDiagnostics = expectedDiagnostics - this

    val errorMessage = buildString {
        if (missingDiagnostics.isNotEmpty()) {
            appendLine(missingDiagnostics.joinToString(prefix = "Missing diagnostic\n", separator = "\n") { it.withIndent() })
        }
        if (unexpectedDiagnostics.isNotEmpty()) {
            appendLine(unexpectedDiagnostics.joinToString(prefix = "Unexpected diagnostic\n", separator = "\n") { it.withIndent() })
        }
        appendLine("in: \n${actualDiagnostic.render().withIndent()}")
    }

    fail(errorMessage)
}

internal fun Project.assertNoDiagnostics(factory: ToolingDiagnosticFactory<*>) {
    kotlinToolingDiagnosticsCollector.getDiagnosticsForProject(path).assertNoDiagnostics(factory.id)
}

internal fun Collection<ToolingDiagnostic>.assertNoDiagnostics(id: String) {
    val unexpectedDiagnostics = filter { it.id == id }
    if (unexpectedDiagnostics.isNotEmpty()) {
        fail("Expected to have no diagnostics with id '$id', but ${unexpectedDiagnostics.size} were reported:\n${unexpectedDiagnostics.render()}")
    }
}

internal fun Collection<ToolingDiagnostic>.assertNoDiagnostics(factory: ToolingDiagnosticFactory<*>) {
    assertNoDiagnostics(factory.id)
}

/**
 * Asserts that [this] contains a single diagnostic that matches [factory]'s ID.
 * @returns the [ToolingDiagnostic] with the same ID as [factory].
 */
internal fun Collection<ToolingDiagnostic>.assertContainsSingleDiagnostic(
    factory: ToolingDiagnosticFactory<*>,
): ToolingDiagnostic {
    val matches = filter { it.id == factory.id }
    if (matches.size != 1) {
        fail("Expected to have 1 diagnostic with id '${factory.id}', but ${matches.size} were reported:\n${matches.render()}")
    }
    return matches.single()
}

/**
 * Creates a reporter for code that reports [ExecutionTimeDiagnostic]s through a lambda, to call it outside a task action.
 * The reporter adds each diagnostic to [into] and, like the execution-time reporting path, throws on a FATAL one.
 */
internal fun Project.recordingExecutionTimeDiagnosticReporter(
    into: MutableList<ExecutionTimeDiagnostic>,
): (ExecutionTimeDiagnostic) -> Unit {
    val renderingOptions = ToolingDiagnosticRenderingOptions.forProject(this)
    return { diagnostic ->
        into.add(diagnostic)
        if (diagnostic.severity == KotlinToolingDiagnosticsSeverity.FATAL) {
            throw diagnostic.createAnExceptionForFatalDiagnostic(renderingOptions)
        }
    }
}

internal abstract class TestsProblemsReporter : ProblemsReporter {
    private val logger: Logger by lazy { Logging.getLogger(this.javaClass) }

    override fun reportProblemDiagnostic(
        diagnostic: ToolingDiagnostic,
        options: ToolingDiagnosticRenderingOptions,
    ) {
        val renderedDiagnostic = diagnostic.renderReportedDiagnostic(logger, options) ?: return
        if (renderedDiagnostic.severity == KotlinToolingDiagnosticsSeverity.FATAL) {
            throw diagnostic.createAnExceptionForFatalDiagnostic(options)
        }
    }

    class Factory : ProblemsReporter.Factory {
        override fun getInstance(objects: ObjectFactory): ProblemsReporter = objects.newInstance<TestsProblemsReporter>()
    }
}

private fun Collection<ToolingDiagnostic>.render(): String = joinToString(separator = "\n----\n")

private val expectedDiagnosticsRoot: Path
    get() = resourcesRoot.resolve("expectedDiagnostics")

private fun expectedDiagnosticsFile(projectName: String): File = expectedDiagnosticsRoot.resolve("$projectName.txt").toFile()
