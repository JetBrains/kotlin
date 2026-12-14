/*
 * Copyright 2010-2016 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.daemon.report

import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.daemon.KotlinCompileDaemon.log
import org.jetbrains.kotlin.daemon.common.*

internal class CompileServicesFacadeMessageCollector(
    private val servicesFacade: CompilerServicesFacadeBase,
    compilationOptions: CompilationOptions,
    private val warningsAsErrors: Boolean,
) : MessageCollectorWithDiagnosticId {
    private val mySeverity = compilationOptions.reportSeverity
    private var hasErrors = false

    override fun clear() {
        hasErrors = false
    }

    override fun report(
        severity: CompilerMessageSeverity,
        message: String,
        location: CompilerMessageSourceLocation?,
        diagnosticId: String?,
    ) {
        log.info("Message: " + MessageRenderer.WITHOUT_PATHS.render(severity, message, location))
        when (severity) {
            CompilerMessageSeverity.OUTPUT -> {
                servicesFacade.report(ReportCategory.OUTPUT_MESSAGE, ReportSeverity.ERROR, message)
            }
            CompilerMessageSeverity.EXCEPTION -> {
                servicesFacade.report(ReportCategory.EXCEPTION, ReportSeverity.ERROR, message)
            }
            else -> {
                val reportSeverity = when (severity) {
                    CompilerMessageSeverity.WARNING if warningsAsErrors -> ReportSeverity.ERROR
                    CompilerMessageSeverity.STRONG_WARNING if warningsAsErrors -> ReportSeverity.ERROR
                    CompilerMessageSeverity.ERROR -> ReportSeverity.ERROR

                    CompilerMessageSeverity.WARNING,
                    CompilerMessageSeverity.STRONG_WARNING,
                    CompilerMessageSeverity.FIXED_WARNING,
                    CompilerMessageSeverity.FIXED_STRONG_WARNING,
                        -> ReportSeverity.WARNING

                    CompilerMessageSeverity.INFO -> ReportSeverity.INFO

                    CompilerMessageSeverity.LOGGING,
                        -> ReportSeverity.DEBUG
                }

                if (reportSeverity.code <= mySeverity) {
                    val attachment = if (location != null || diagnosticId != null)
                        CompilerMessageAttachment(location, diagnosticId)
                    else
                        null
                    servicesFacade.report(ReportCategory.COMPILER_MESSAGE, reportSeverity, message, attachment)
                }
            }
        }

        hasErrors = hasErrors || severity.isError
    }

    override fun hasErrors(): Boolean = hasErrors
}
