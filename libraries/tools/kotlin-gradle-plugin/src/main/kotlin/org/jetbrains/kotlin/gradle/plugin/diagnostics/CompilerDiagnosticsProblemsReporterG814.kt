/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.problems.Problems
import org.gradle.api.problems.Severity
import org.jetbrains.kotlin.buildtools.api.CompilerMessageRenderer
import org.jetbrains.kotlin.gradle.utils.newInstance
import javax.inject.Inject

internal abstract class CompilerDiagnosticsProblemsReporterG814 @Inject constructor(
    private val problems: Problems,
) : CompilerDiagnosticsProblemsReporter {
    private val logger: Logger = Logging.getLogger(this.javaClass)

    override fun reportCompilerMessages(diagnostics: Collection<CompilerDiagnostic>) {
        diagnostics.forEach { reportCompilerMessage(it) }
    }

    private fun reportCompilerMessage(diagnostic: CompilerDiagnostic) {
        val gradleSeverity = diagnostic.severity.toGradleSeverity() ?: return

        try {
            problems.reporter.report(diagnostic.gradle96ProblemId) {
                it
                    .contextualLabel(diagnostic.severity.toDisplayName())
                    .details(diagnostic.message)
                    .severity(gradleSeverity)
                    .applySourceLocation(diagnostic.location)
            }
        } catch (e: NoSuchMethodError) {
            logger.error("Can't invoke reporter method:", e)
        }
    }

    private fun CompilerMessageRenderer.Severity.toGradleSeverity(): Severity? = when (this) {
        CompilerMessageRenderer.Severity.ERROR -> Severity.ERROR
        CompilerMessageRenderer.Severity.WARNING -> Severity.WARNING
        CompilerMessageRenderer.Severity.INFO, CompilerMessageRenderer.Severity.DEBUG -> null
    }

    class Factory : CompilerDiagnosticsProblemsReporter.Factory {
        override fun getInstance(objects: ObjectFactory): CompilerDiagnosticsProblemsReporter {
            return objects.newInstance<CompilerDiagnosticsProblemsReporterG814>()
        }
    }
}
