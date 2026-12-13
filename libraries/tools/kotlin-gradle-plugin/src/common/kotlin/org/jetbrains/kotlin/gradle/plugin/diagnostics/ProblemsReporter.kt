/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.problems.*
import org.jetbrains.kotlin.gradle.plugin.VariantImplementationFactories
import org.jetbrains.kotlin.gradle.utils.decamelize
import org.jetbrains.kotlin.gradle.utils.newInstance
import org.jetbrains.kotlin.util.capitalizeDecapitalize.toLowerCaseAsciiOnly
import javax.inject.Inject

internal interface ProblemsReporter {
    fun reportProblemDiagnostic(diagnostic: ToolingDiagnostic, options: ToolingDiagnosticRenderingOptions)

    interface Factory : VariantImplementationFactories.VariantImplementationFactory {
        fun getInstance(objects: ObjectFactory): ProblemsReporter
    }
}

internal fun ToolingDiagnostic.reportProblem(
    reporter: ProblemsReporter,
    options: ToolingDiagnosticRenderingOptions,
) {
    reporter.reportProblemDiagnostic(this, options)
}

internal fun Collection<ToolingDiagnostic>.reportProblems(
    reporter: ProblemsReporter,
    options: ToolingDiagnosticRenderingOptions,
) {
    for (diagnostic in this) {
        diagnostic.reportProblem(reporter, options)
    }
}

internal fun ProblemReporter.report(
    renderedDiagnostic: ReportedDiagnostic,
    diagnostic: ToolingDiagnostic,
    fillSpec: (ProblemSpec, KotlinDiagnosticsException?) -> Unit,
) {
    try {
        when (renderedDiagnostic) {
            is ReportedDiagnostic.Message -> report(
                createProblemId(diagnostic.id.decamelize(), diagnostic.name, diagnostic.group.toProblemGroup())
            ) { fillSpec(it, null) }
            is ReportedDiagnostic.Throwable -> throwing(
                renderedDiagnostic.throwable,
                createProblemId(diagnostic.id.decamelize(), diagnostic.name, diagnostic.group.toProblemGroup())
            ) { fillSpec(it, renderedDiagnostic.throwable) }
        }
    } catch (e: NoSuchMethodError) {
        DefaultProblemsReporter.logger.error("Can't invoke reporter method:", e)
    }
}

internal abstract class DefaultProblemsReporter @Inject constructor(
    private val problems: Problems,
) : ProblemsReporter {
    override fun reportProblemDiagnostic(diagnostic: ToolingDiagnostic, options: ToolingDiagnosticRenderingOptions) {
        val renderedDiagnostic = diagnostic.renderReportedDiagnostic(logger, options) ?: return
        problems.reporter.report(renderedDiagnostic, diagnostic) { spec, throwable ->
            fillSpec(spec, diagnostic, renderedDiagnostic.severity, throwable)
        }
    }

    private fun fillSpec(
        spec: ProblemSpec,
        diagnostic: ToolingDiagnostic,
        severity: KotlinToolingDiagnosticsSeverity,
        throwable: KotlinDiagnosticsException?,
    ) {
        spec
            .contextualLabel(diagnostic.identifier.displayName)
            .defaultSpecConfiguration(diagnostic, severity)
            .apply {
                throwable?.let { spec.withException(it) }
            }
    }

    class Factory : ProblemsReporter.Factory {
        override fun getInstance(objects: ObjectFactory): ProblemsReporter = objects.newInstance<DefaultProblemsReporter>()
    }

    internal companion object {
        val logger: Logger by lazy { Logging.getLogger(DefaultProblemsReporter::class.java) }
    }
}

private fun ProblemSpec.defaultSpecConfiguration(
    diagnostic: ToolingDiagnostic,
    severity: KotlinToolingDiagnosticsSeverity,
): ProblemSpec {
    return details(diagnostic.message)
        .apply {
            diagnostic.solutions.forEach {
                solution(it)
            }

            diagnostic.documentation?.let {
                documentedAt(it.url)
            }
        }
        .additionalData(KotlinToolingDiagnosticsAdditionalData::class.java) {
            it.severity.value(severity).finalizeValue()
        }
}

// TODO: KT-91868
@Suppress("DEPRECATION")
internal fun createProblemId(name: String, displayName: String, group: ProblemGroup): ProblemId =
    ProblemId.create(name, displayName, group)

// TODO: KT-91868
@Suppress("DEPRECATION")
internal fun DiagnosticGroup.toProblemGroup(): ProblemGroup = ProblemGroup.create(
    groupId.toLowerCaseAsciiOnly(),
    displayName,
    parent?.toProblemGroup()
)
