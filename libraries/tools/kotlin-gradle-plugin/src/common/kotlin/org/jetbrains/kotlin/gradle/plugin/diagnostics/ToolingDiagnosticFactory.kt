/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

import java.net.URI

internal typealias ToolingDiagnosticConstructor<D> = (
    identifier: ToolingDiagnostic.ID,
    messageBuilder: () -> String,
    severity: KotlinToolingDiagnosticsSeverity,
    solutions: List<String>,
    documentation: ToolingDiagnostic.Documentation?,
    throwable: Throwable?,
) -> D

/**
 * Base class for diagnostic factories. Extend [ConfigurationTimeDiagnosticFactory] or [ExecutionTimeDiagnosticFactory],
 * depending on the Gradle phase in which the diagnostic is reported.
 */
internal abstract class ToolingDiagnosticFactory<out D : ToolingDiagnostic>(
    private val predefinedSeverity: KotlinToolingDiagnosticsSeverity,
    private val predefinedGroup: DiagnosticGroup,
    private val predefinedProblemGroup: PredefinedProblemGroup,
    private val createDiagnostic: ToolingDiagnosticConstructor<D>,
) {
    open val id: String = this::class.simpleName!!

    /**
     * Builds a diagnostic object with the specified severity, diagnostic group, throwable,
     * and a builder function for constructing additional diagnostic details.
     *
     * @param idSuffix An optional suffix to append to the diagnostic ID for uniqueness.
     *        When provided, the final ID becomes "${id}_${idSuffix}". This is useful when
     *        the same diagnostic factory needs to generate multiple distinct diagnostics
     *        based on parameters (e.g., different feature names, component types, etc.).
     * @param severity The severity level of the diagnostic (e.g., WARNING, ERROR, or FATAL).
     *        Defaults to `predefinedSeverity` if not specified.
     * @param group The diagnostic group to which the diagnostic belongs. Defaults to `predefinedGroup` if not specified.
     * @param throwable An optional `Throwable` associated with the diagnostic, providing further context or details.
     * @param builder A lambda function for building additional details of the diagnostic message, starting from the title step.
     */
    protected fun build(
        idSuffix: String = "",
        severity: KotlinToolingDiagnosticsSeverity? = null,
        group: DiagnosticGroup? = null,
        throwable: Throwable? = null,
        builder: ToolingDiagnostics.TitleStep.() -> ToolingDiagnostics.NoOpStep,
    ): D = ToolingDiagnostics.diagnostic(
        id = if (idSuffix.isNotBlank()) "${id}_$idSuffix" else id,
        group = group ?: predefinedGroup,
        severity = severity ?: predefinedSeverity,
        problemGroup = predefinedProblemGroup,
        throwable = throwable,
        createDiagnostic = createDiagnostic,
        builder = builder
    )

    /**
     * Builds a diagnostic object with the provided details and optional metadata.
     *
     * @param idSuffix An optional suffix to append to the diagnostic ID for uniqueness.
     * @param title The title of the diagnostic message, providing a concise summary of the issue.
     * @param description A detailed description of the diagnostic issue, explaining its nature and context.
     * @param solutions A list of potential solutions or actions to address the diagnostic issue.
     * @param documentationUrl An optional URI pointing to related documentation or resources for additional context.
     * @param documentationHint A lambda function that generates a hint string with the provided documentation URL.
     *                          Defaults to "See $it for more details."
     * @param severity The severity level of the diagnostic (e.g., WARNING, ERROR, or FATAL). Defaults to `predefinedSeverity` if not specified.
     * @param group The diagnostic group to which the diagnostic belongs. Defaults to `predefinedGroup` if not specified.
     * @param throwable An optional throwable providing further context or information about the diagnostic issue.
     */
    private fun buildDiagnostic(
        idSuffix: String = "",
        title: String,
        description: String,
        solutions: List<String>,
        documentationUrl: URI? = null,
        documentationHint: (String) -> String = { "See $it for more details." },
        severity: KotlinToolingDiagnosticsSeverity? = null,
        group: DiagnosticGroup? = null,
        throwable: Throwable? = null,
    ): D = build(idSuffix, severity, group, throwable) {
        title(title)
            .description(description)
            .solutions { solutions }
            .apply {
                documentationUrl?.let { documentationLink(it, documentationHint) }
            }
    }

    /**
     * Builds a diagnostic object with the provided title, description, a single solution, and optional metadata.
     *
     * @param idSuffix An optional suffix to append to the diagnostic ID for uniqueness.
     * @param title The title of the diagnostic message, providing a concise summary of the issue.
     * @param description A detailed description of the diagnostic issue, explaining its nature and context.
     * @param solution A single potential solution or action to address the diagnostic issue.
     * @param documentationUrl An optional URI pointing to related documentation or resources for additional context.
     * @param documentationHint A lambda function that generates a hint string with the provided documentation URL.
     *                          Defaults to "See $it for more details."
     * @param severity The severity level of the diagnostic (e.g., WARNING, ERROR, or FATAL).
     * @param group The diagnostic group to which the diagnostic belongs.
     * @param throwable An optional throwable providing further context or information about the diagnostic issue.
     */
    protected fun buildDiagnostic(
        idSuffix: String = "",
        title: String,
        description: String,
        solution: String,  // Single solution overload
        documentationUrl: URI? = null,
        documentationHint: (String) -> String = { "See $it for more details." },
        severity: KotlinToolingDiagnosticsSeverity? = null,
        group: DiagnosticGroup? = null,
        throwable: Throwable? = null,
    ): D = buildDiagnostic(
        idSuffix,
        title,
        description,
        listOf(solution),
        documentationUrl,
        documentationHint,
        severity,
        group,
        throwable
    )
}

/**
 * Base class for factories of diagnostics reported during the configuration phase.
 */
internal abstract class ConfigurationTimeDiagnosticFactory(
    predefinedSeverity: KotlinToolingDiagnosticsSeverity,
    predefinedGroup: DiagnosticGroup,
    predefinedProblemGroup: PredefinedProblemGroup = predefinedGroup.defaultPredefinedProblemGroup,
) : ToolingDiagnosticFactory<ConfigurationTimeDiagnostic>(
    predefinedSeverity,
    predefinedGroup,
    predefinedProblemGroup,
    ::ConfigurationTimeDiagnostic,
)

/**
 * Base class for factories of diagnostics reported during the execution phase.
 */
internal abstract class ExecutionTimeDiagnosticFactory(
    predefinedSeverity: KotlinToolingDiagnosticsSeverity,
    predefinedGroup: DiagnosticGroup,
    predefinedProblemGroup: PredefinedProblemGroup = predefinedGroup.defaultPredefinedProblemGroup,
) : ToolingDiagnosticFactory<ExecutionTimeDiagnostic>(
    predefinedSeverity,
    predefinedGroup,
    predefinedProblemGroup,
    ::ExecutionTimeDiagnostic,
)

/**
 * Interface for building tooling diagnostics in the Kotlin Gradle Plugin.
 *
 * This builder provides methods to set various attributes of a tooling diagnostic,
 * including its name, message, solutions, and documentation.
 */
internal object ToolingDiagnostics {
    interface TitleStep {
        fun title(value: String): DescriptionStep
        fun title(value: () -> String): DescriptionStep
    }

    interface DescriptionStep {
        fun description(value: String): SolutionStep
        fun description(value: () -> String): SolutionStep
        fun descriptionBuilder(value: () -> String): SolutionStep
    }

    interface SolutionStep {
        fun solution(value: String): OptionalStep
        fun solutions(vararg values: String): OptionalStep
        fun solution(value: () -> String): OptionalStep
        fun solutions(values: () -> List<String>): OptionalStep
    }

    interface OptionalStep : NoOpStep {
        fun documentationLink(
            url: URI,
            textWithUrl: (String) -> String = { "See $url for more details." },
        ): NoOpStep
    }

    interface NoOpStep

    private data class BuilderState(
        val id: String,
        val group: DiagnosticGroup,
        val severity: KotlinToolingDiagnosticsSeverity,
        val problemGroup: PredefinedProblemGroup,
        val throwable: Throwable?,
        val title: String? = null,
        val descriptionBuilder: (() -> String)? = null,
        val solutions: List<String> = emptyList(),
        val documentation: ToolingDiagnostic.Documentation? = null,
    ) {
        init {
            require(solutions.all { it.isNotBlank() }) { "Solutions cannot be blank" }
        }
    }

    private class BuilderImpl<D : ToolingDiagnostic>(
        id: String,
        group: DiagnosticGroup,
        severity: KotlinToolingDiagnosticsSeverity,
        problemGroup: PredefinedProblemGroup,
        throwable: Throwable?,
        private val createDiagnostic: ToolingDiagnosticConstructor<D>,
    ) : TitleStep, DescriptionStep, SolutionStep, OptionalStep, NoOpStep {
        private var state = BuilderState(
            id = id,
            group = group,
            severity = severity,
            problemGroup = problemGroup,
            throwable = throwable
        )

        override fun title(value: () -> String) = title(value())
        override fun title(value: String) = apply {
            require(value.isNotBlank()) { "Title cannot be blank" }
            state = state.copy(title = value)
        }

        override fun description(value: () -> String) = description(value())
        override fun description(value: String) = apply {
            state = state.copy(descriptionBuilder = { value })
        }

        override fun descriptionBuilder(value: () -> String) = apply {
            state = state.copy(descriptionBuilder = value)
        }

        override fun solution(value: () -> String) = solution(value())
        override fun solution(value: String) = apply {
            checkSolutionIsSingleLine(value)
            state = state.copy(solutions = state.solutions + value)
        }

        override fun solutions(values: () -> List<String>) = solutions(*values().toTypedArray())
        override fun solutions(vararg values: String) = apply {
            values.forEach { checkSolutionIsSingleLine(it) }
            state = state.copy(solutions = state.solutions + values)
        }

        override fun documentationLink(
            url: URI,
            textWithUrl: (String) -> String,
        ) = apply {
            require(state.documentation == null) { "Documentation link has already been set"}
            state = state.copy(
                documentation = ToolingDiagnostic.Documentation(url.toString(), textWithUrl(url.toString()))
            )
        }

        fun build(): D = createDiagnostic(
            ToolingDiagnostic.ID(
                state.id,
                checkNotNull(state.title) { "Title is required for diagnostic with ID ${state.id}" },
                state.group,
                state.problemGroup,
            ),
            checkNotNull(state.descriptionBuilder) { "Description is required for diagnostic with ID ${state.id}" },
            checkNotNull(state.severity) { "Severity is required for diagnostic with ID ${state.id}" },
            state.solutions,
            state.documentation,
            state.throwable,
        )

        override fun toString(): String = buildString {
            appendLine("DiagnosticBuilder(")
            appendLine(build().toString())
            appendLine(")")
        }

        private fun checkSolutionIsSingleLine(text: String) {
            require(text.lines().size == 1) { "Solution should not be multi-line: $text" }
        }
    }

    internal fun <D : ToolingDiagnostic> diagnostic(
        id: String,
        group: DiagnosticGroup,
        severity: KotlinToolingDiagnosticsSeverity,
        problemGroup: PredefinedProblemGroup = group.defaultPredefinedProblemGroup,
        throwable: Throwable? = null,
        createDiagnostic: ToolingDiagnosticConstructor<D>,
        builder: TitleStep.() -> NoOpStep,
    ): D = BuilderImpl(id, group, severity, problemGroup, throwable, createDiagnostic).apply { builder() }.build()
}
