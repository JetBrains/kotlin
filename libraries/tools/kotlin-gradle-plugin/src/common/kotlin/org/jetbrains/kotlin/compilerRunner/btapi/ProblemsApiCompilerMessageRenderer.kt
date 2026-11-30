/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi

import org.jetbrains.kotlin.buildtools.api.CompilerMessageRenderer
import org.jetbrains.kotlin.buildtools.api.CompilerMessageRendererWithDiagnosticId
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageLocation
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.gradle.plugin.diagnostics.CompilerDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.CompilerDiagnosticsProblemsReporter
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Collects compiler diagnostics emitted by the Build Tools API and replays them to the Gradle Problems API later.
 *
 * This indirection is required because `CompilerMessageRenderer.render` is not invoked on the Gradle worker thread.
 * Build Tools API executes in-process compilations on its own thread pool (see KT-81414), and daemon compilations
 * deliver messages on RMI dispatch threads. Gradle's `DefaultProblemReporter.report(Problem)` resolves the current
 * operation from `CurrentBuildOperationRef` (thread-local) and silently skips reporting when the thread has no
 * operation context (see https://github.com/gradle/gradle/issues/31274).
 *
 * To preserve reporting, diagnostics are buffered here and replayed on the Gradle worker thread after the
 * compilation operation completes.
 */
internal class ProblemsApiCompilerMessageRenderer(
    private val suppressLogForProblemsApi: Boolean = false,
    /**
     * Renders messages in the format recognized by Xcode. Such messages are never suppressed, as Xcode parses them from the build log.
     */
    private val useXcodeMessageStyle: Boolean = false,
) : CompilerMessageRendererWithDiagnosticId {
    private val bufferedDiagnostics = ConcurrentLinkedQueue<CompilerDiagnostic>()

    /**
     * Changes for all already received diagnostics error severity to warning.
     */
    @Synchronized
    fun lowerErrorSeveritiesToWarning() {
        val errors = bufferedDiagnostics.toList()

        bufferedDiagnostics.clear()
        bufferedDiagnostics.addAll(errors.map {
            if (it.severity == CompilerMessageRenderer.Severity.ERROR) {
                it.copy(severity = CompilerMessageRenderer.Severity.WARNING)
            } else {
                it
            }
        })
    }

    fun hasRenderedErrors(): Boolean = bufferedDiagnostics.any { it.severity == CompilerMessageRenderer.Severity.ERROR }

    override fun render(
        severity: CompilerMessageRenderer.Severity,
        message: String,
        location: CompilerMessageRenderer.SourceLocation?,
        diagnosticId: String?,
    ): String {
        bufferedDiagnostics.add(CompilerDiagnostic(severity, message, location, diagnosticId))

        if (useXcodeMessageStyle) {
            return MessageRenderer.XCODE_STYLE.render(
                severity.toCompilerMessageSeverity(),
                message,
                location?.let { CompilerMessageLocation.create(it.path, it.line, it.column, it.lineContent) },
            )
        }

        // When --warning-mode=all is active, Gradle's ConsoleProblemEmitter renders Problems API entries
        // as "Problem found:" blocks in the console. Returning an empty string here avoids duplicating
        // the warning that will already be rendered by Gradle via the Problems API replay (see replayTo).
        if (suppressLogForProblemsApi &&
            (severity == CompilerMessageRenderer.Severity.WARNING || severity == CompilerMessageRenderer.Severity.ERROR)
        ) {
            return ""
        }

        return buildString {
            location?.apply {
                val fileUri = File(path).toPath().toUri()
                append(fileUri)
                if (line > 0 && column > 0) {
                    append(":$line:$column")
                }
                append(' ')
            }
            append(message)
        }
    }

    /**
     * Drains all buffered diagnostics and reports them to [problemsReporter] as a single batch.
     *
     * May throw if the buffered diagnostics contain errors.
     */
    fun replayTo(problemsReporter: CompilerDiagnosticsProblemsReporter) {
        val diagnostics = buildList {
            while (true) {
                add(bufferedDiagnostics.poll() ?: break)
            }
        }
        if (diagnostics.isNotEmpty()) problemsReporter.reportCompilerMessages(diagnostics)
    }
}

private fun CompilerMessageRenderer.Severity.toCompilerMessageSeverity(): CompilerMessageSeverity = when (this) {
    CompilerMessageRenderer.Severity.ERROR -> CompilerMessageSeverity.ERROR
    CompilerMessageRenderer.Severity.WARNING -> CompilerMessageSeverity.WARNING
    CompilerMessageRenderer.Severity.INFO -> CompilerMessageSeverity.INFO
    CompilerMessageRenderer.Severity.DEBUG -> CompilerMessageSeverity.LOGGING
}
