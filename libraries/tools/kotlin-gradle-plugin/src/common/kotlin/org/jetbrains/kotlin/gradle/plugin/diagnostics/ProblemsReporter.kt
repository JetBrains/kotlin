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
import org.jetbrains.kotlin.gradle.utils.newInstance
import java.util.Locale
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
    problemId: ProblemId,
    fillSpec: (ProblemSpec, KotlinDiagnosticsException?) -> Unit,
) {
    try {
        when (renderedDiagnostic) {
            is ReportedDiagnostic.Message -> report(problemId) { fillSpec(it, null) }
            is ReportedDiagnostic.Throwable -> throwing(renderedDiagnostic.throwable, problemId) {
                fillSpec(it, renderedDiagnostic.throwable)
            }
        }
    } catch (e: NoSuchMethodError) {
        BaseProblemsReporter.logger.error("Can't invoke reporter method:", e)
    }
}

internal abstract class BaseProblemsReporter(
    protected val problems: Problems,
) : ProblemsReporter {

    protected abstract fun ToolingDiagnostic.problemId(): ProblemId

    override fun reportProblemDiagnostic(diagnostic: ToolingDiagnostic, options: ToolingDiagnosticRenderingOptions) {
        val renderedDiagnostic = diagnostic.renderReportedDiagnostic(logger, options) ?: return
        problems.reporter.report(renderedDiagnostic, diagnostic.problemId()) { spec, throwable ->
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

    internal companion object {
        val logger: Logger by lazy { Logging.getLogger(ProblemsReporter::class.java) }
    }
}

internal abstract class DefaultProblemsReporter @Inject constructor(
    problems: Problems
) : BaseProblemsReporter(problems) {

    override fun ToolingDiagnostic.problemId(): ProblemId {
        val name = predefinedProblemName
        val groups = problems.groups
        return when (identifier.problemGroup) {
            PredefinedProblemGroup.BUILD_DEFINITION -> groups.gradle.buildDefinition.problemId(name)
            PredefinedProblemGroup.BUILD_LOGIC -> groups.gradle.buildLogic.problemId(name)
            PredefinedProblemGroup.INVOCATION -> groups.gradle.invocation.problemId(name)
            PredefinedProblemGroup.COMPILATION_KOTLIN -> groups.compilation.kotlin.problemId(name)
            PredefinedProblemGroup.DEPENDENCIES_DECLARATION -> groups.dependencies.declaration.problemId(name)
            PredefinedProblemGroup.DEPENDENCIES_GRAPH_RESOLUTION -> groups.dependencies.graphResolution.problemId(name)
            PredefinedProblemGroup.DEPENDENCIES_ARTIFACT_RESOLUTION -> groups.dependencies.artifactResolution.problemId(name)
            PredefinedProblemGroup.DEPENDENCIES_LOCKING -> groups.dependencies.locking.problemId(name)
            PredefinedProblemGroup.DELIVERY_PUBLISHING -> groups.delivery.publishing.problemId(name)
            PredefinedProblemGroup.PACKAGING_SIGNING -> groups.packaging.signing.problemId(name)
            PredefinedProblemGroup.PACKAGING_NATIVE_LINKING -> groups.packaging.nativeLinking.problemId(name)
            PredefinedProblemGroup.PACKAGING_DISTRIBUTIONS -> groups.packaging.distributions.problemId(name)
            PredefinedProblemGroup.VERIFICATION_TESTING -> groups.verification.testing.problemId(name)
            PredefinedProblemGroup.VERIFICATION_CODE_QUALITY -> groups.verification.codeQuality.problemId(name)
            PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS -> groups.provisioning.toolsAndToolchains.problemId(name)
            PredefinedProblemGroup.OTHERS_XCODE -> groups.others.group(XCODE_GROUP_NAME).problemId(name)
            PredefinedProblemGroup.OTHERS_DEPRECATION -> groups.others.group(DEPRECATION_GROUP_NAME).problemId(name)
        }
    }

    class Factory : ProblemsReporter.Factory {
        override fun getInstance(objects: ObjectFactory): ProblemsReporter = objects.newInstance<DefaultProblemsReporter>()
    }

    internal companion object {
        const val XCODE_GROUP_NAME = "Xcode"
        const val DEPRECATION_GROUP_NAME = "Kotlin Gradle Plugin deprecations"
    }
}

internal val ToolingDiagnostic.predefinedProblemName: String
    get() = toPredefinedProblemName(name)

private val whitespaceRegex = "\\s+".toRegex()

internal fun toPredefinedProblemName(name: String): String =
    "kotlin-${name.trim()}".lowercase(Locale.ROOT).replace(whitespaceRegex, "-")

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
