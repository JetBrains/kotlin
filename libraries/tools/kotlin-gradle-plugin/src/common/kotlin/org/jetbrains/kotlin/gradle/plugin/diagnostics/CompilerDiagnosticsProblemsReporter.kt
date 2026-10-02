/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.problems.Problem
import org.gradle.api.problems.ProblemId
import org.gradle.api.problems.ProblemReporter
import org.gradle.api.problems.ProblemSpec
import org.gradle.api.problems.Problems
import org.jetbrains.kotlin.buildtools.api.CompilerMessageRenderer
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageLocationWithRange
import org.jetbrains.kotlin.cli.common.messages.GradleStyleMessageRenderer
import org.jetbrains.kotlin.gradle.plugin.VariantImplementationFactories
import org.jetbrains.kotlin.gradle.tasks.CompilationErrorException
import org.jetbrains.kotlin.gradle.utils.newInstance
import javax.inject.Inject

internal data class CompilerDiagnostic(
    val severity: CompilerMessageRenderer.Severity,
    val message: String,
    val location: CompilerMessageRenderer.SourceLocation?,
    val diagnosticId: String?,
)

internal interface CompilerDiagnosticsProblemsReporter {
    /**
     * Reports all [diagnostics] of a single compilation to the Gradle Problems API.
     *
     * Diagnostics are reported as a batch, so an implementation that fails the build on errors
     * still reports every diagnostic before throwing.
     */
    fun reportCompilerMessages(diagnostics: Collection<CompilerDiagnostic>)

    interface Factory : VariantImplementationFactories.VariantImplementationFactory {
        fun getInstance(objects: ObjectFactory): CompilerDiagnosticsProblemsReporter
    }
}

internal abstract class DefaultCompilerDiagnosticsProblemsReporter @Inject constructor(
    private val problems: Problems,
) : CompilerDiagnosticsProblemsReporter {
    private val logger: Logger = Logging.getLogger(this.javaClass)

    override fun reportCompilerMessages(diagnostics: Collection<CompilerDiagnostic>) {
        try {
            val reporter = problems.reporter
            diagnostics
                .filter { it.severity == CompilerMessageRenderer.Severity.WARNING }
                .forEach { diagnostic -> reporter.report(diagnostic.problemId()) { it.populateSpec(diagnostic) } }

            val errors = diagnostics.filter { it.severity == CompilerMessageRenderer.Severity.ERROR }
            if (errors.isNotEmpty()) {
                // All errors are reported via a single 'throwing' call, as it throws and would otherwise drop the rest (KT-89618)
                throw reporter.throwing(
                    CompilationErrorException(compilationErrorMessage(errors)),
                    errors.map { reporter.createProblem(it) }
                )
            }
        } catch (e: NoSuchMethodError) {
            logger.error("Can't invoke reporter method:", e)
        }
    }

    private fun ProblemReporter.createProblem(diagnostic: CompilerDiagnostic): Problem =
        create(diagnostic.problemId()) { it.populateSpec(diagnostic) }

    private fun CompilerDiagnostic.problemId(): ProblemId = createProblemId(
        severity.resolvedProblemId(diagnosticId),
        severity.resolvedDisplayName(diagnosticId),
        severity.toDiagnosticGroup().toProblemGroup(),
    )

    private fun ProblemSpec.populateSpec(diagnostic: CompilerDiagnostic) = contextualLabel(diagnostic.severity.toDisplayName())
        .details(diagnostic.message + GradleStyleMessageRenderer().renderUseSitePreview(
            diagnostic.location?.let {
                CompilerMessageLocationWithRange.create(
                    it.path,
                    it.line, it.column,
                    it.lineEnd, it.columnEnd,
                    it.lineContent,
                )
            }
        ))
        .applySourceLocation(diagnostic.location)
        .additionalData(KotlinCompilerDiagnosticAdditionalData::class.java) { data ->
            data.severity.value(diagnostic.severity).finalizeValue()
        }

    class Factory : CompilerDiagnosticsProblemsReporter.Factory {
        override fun getInstance(objects: ObjectFactory): CompilerDiagnosticsProblemsReporter {
            return objects.newInstance<DefaultCompilerDiagnosticsProblemsReporter>()
        }
    }
}

internal fun compilationErrorMessage(errors: List<CompilerDiagnostic>): String =
    errors.singleOrNull()?.message
        ?: errors.joinToString(separator = "\n", prefix = "Multiple Kotlin compilation errors:\n") { it.message }

internal abstract class NoOpCompilerDiagnosticsProblemsReporter : CompilerDiagnosticsProblemsReporter {
    override fun reportCompilerMessages(diagnostics: Collection<CompilerDiagnostic>) {
    }

    class Factory : CompilerDiagnosticsProblemsReporter.Factory {
        override fun getInstance(objects: ObjectFactory): CompilerDiagnosticsProblemsReporter {
            return objects.newInstance<NoOpCompilerDiagnosticsProblemsReporter>()
        }
    }
}

internal val CompilerMessageRenderer.Severity.problemId: String
    get() = when (this) {
        CompilerMessageRenderer.Severity.ERROR -> "compiler-error"
        CompilerMessageRenderer.Severity.WARNING -> "compiler-warning"
        CompilerMessageRenderer.Severity.INFO -> "compiler-info"
        CompilerMessageRenderer.Severity.DEBUG -> "compiler-debug"
    }

internal fun CompilerMessageRenderer.Severity.toDiagnosticGroup(): DiagnosticGroup = when (this) {
    CompilerMessageRenderer.Severity.ERROR -> DiagnosticGroup.Compiler.Error
    CompilerMessageRenderer.Severity.WARNING -> DiagnosticGroup.Compiler.Warning
    CompilerMessageRenderer.Severity.INFO, CompilerMessageRenderer.Severity.DEBUG -> DiagnosticGroup.Compiler.Default
}

internal fun CompilerMessageRenderer.Severity.toDisplayName(): String = when (this) {
    CompilerMessageRenderer.Severity.ERROR -> "Kotlin compiler error"
    CompilerMessageRenderer.Severity.WARNING -> "Kotlin compiler warning"
    CompilerMessageRenderer.Severity.INFO -> "Kotlin compiler info"
    CompilerMessageRenderer.Severity.DEBUG -> "Kotlin compiler debug"
}

internal fun CompilerMessageRenderer.Severity.resolvedProblemId(diagnosticId: String?): String =
    diagnosticId ?: problemId

internal fun CompilerMessageRenderer.Severity.resolvedDisplayName(diagnosticId: String?): String =
    diagnosticId?.let { "Kotlin compiler: $it" } ?: toDisplayName()

internal fun ProblemSpec.applySourceLocation(location: CompilerMessageRenderer.SourceLocation?): ProblemSpec {
    if (location == null) return this
    val path = location.path
    val line = location.line
    val column = location.column

    return when {
        line > 0 && column > 0 -> lineInFileLocation(path, line, column, location.locationLength)
        line > 0 -> lineInFileLocation(path, line)
        else -> fileLocation(path)
    }
}

internal val CompilerMessageRenderer.SourceLocation.locationLength: Int
    get() {
        val length = if (line == lineEnd && columnEnd > column) {
            columnEnd - column
        } else {
            1
        }
        return length.coerceAtLeast(1)
    }
