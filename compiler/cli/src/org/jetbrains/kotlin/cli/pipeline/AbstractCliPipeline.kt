/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.pipeline

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.analyzer.CompilationErrorException
import org.jetbrains.kotlin.cli.common.*
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.environment.setIdeaIoUseFallback
import org.jetbrains.kotlin.cli.common.fir.FirDiagnosticsCompilerResultsReporter
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity.WARNING
import org.jetbrains.kotlin.cli.common.messages.FilteringMessageCollector
import org.jetbrains.kotlin.cli.common.messages.GroupingMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorUtil
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors.CheckDiagnosticCollector
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.config.phaser.CompilerPhase
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.invokeToplevel
import org.jetbrains.kotlin.progress.CompilationCanceledException
import org.jetbrains.kotlin.progress.CompilationCanceledStatus
import org.jetbrains.kotlin.progress.ProgressIndicatorAndCompilationCanceledStatus
import org.jetbrains.kotlin.util.CompilerType
import org.jetbrains.kotlin.util.PerformanceManager
import org.jetbrains.kotlin.util.forEachStringMeasurement
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled
import java.net.URL
import java.net.URLConnection
import java.util.function.Predicate

abstract class AbstractCliPipeline<A : CommonCompilerArguments> {
    fun execute(
        arguments: A,
        services: Services,
        originalMessageCollector: MessageCollector,
    ): ExitCode {
        disableURLConnectionCaches()

        val fixedMessageCollector = wrapInFilterCollectorIfNeeded(arguments, originalMessageCollector)

        return executeAndReturnPipeLineArtifact(arguments, services, fixedMessageCollector).exitCode
    }

    /**
     * Executes the pipeline and returns the artifact of the last phase if successful. Returns an `ExitCodeArtifact` with an appropriate
     * `ExitCode` if an error occurs or compilation is cancelled.
     *
     * The caller can pass its own disposable through the `providedDisposable` parameter. In this case, it's the caller's responsibility to
     * dispose of its disposable.
     */
    fun executeAndReturnPipeLineArtifact(
        arguments: A,
        services: Services,
        originalMessageCollector: MessageCollector,
        providedDisposable: Disposable? = null,
    ): PipelineArtifactWithExitCode {
        val canceledStatus = services[CompilationCanceledStatus::class.java]
        ProgressIndicatorAndCompilationCanceledStatus.setCompilationCanceledStatus(canceledStatus)
        val rootDisposable = providedDisposable ?: Disposer.newDisposable("Disposable for ${CLICompiler::class.simpleName}.execImpl")
        setIdeaIoUseFallback() // TODO (KT-73573): probably could be removed
        val performanceManager = createPerformanceManager(arguments, services).apply { compilerType = CompilerType.K2 }
        if (arguments.reportPerf || arguments.dumpPerf != null) {
            performanceManager.enableExtendedStats()
        }

        val messageCollector = GroupingMessageCollector(
            originalMessageCollector,
            arguments.allWarningsAsErrors,
            arguments.reportAllWarnings
        )
        val argumentsInput = ArgumentsPipelineArtifact(
            arguments,
            services,
            rootDisposable,
            messageCollector,
            performanceManager
        )

        fun reportException(e: Throwable): ExitCodeArtifact {
            MessageCollectorUtil.reportException(messageCollector, e) // TODO (KT-73575): investigate reporting in case of OOM
            val code = if (e is OutOfMemoryError || e.hasOOMCause()) ExitCode.OOM_ERROR else ExitCode.INTERNAL_ERROR
            return ExitCodeArtifact(code)
        }

        fun reportCompilationCanceled(e: CompilationCanceledException): ExitCodeArtifact {
            messageCollector.reportCompilationCancelled(e)
            return ExitCodeArtifact(ExitCode.OK)
        }

        return try {
            val result = runPhasedPipeline(argumentsInput)
            // In the case of one-stage compilation, the performance manager is shared between
            // 2 pipelines: src -> klib (this one) and klib -> binary (subsequent).
            // In this case we are not yet finished with the performance measurement and will finalize it
            // after the subsequent pipeline finishes.
            if (!isNativeOneStage) {
                performanceManager.notifyCompilationFinished()
                if (arguments.reportPerf) {
                    messageCollector.report(CompilerMessageSeverity.LOGGING, "PERF: " + performanceManager.getTargetInfo())
                    performanceManager.forEachStringMeasurement {
                        messageCollector.report(CompilerMessageSeverity.LOGGING, "PERF: $it", null)
                    }
                }

                if (arguments.dumpPerf != null) {
                    performanceManager.dumpPerformanceReport(arguments.dumpPerf!!)
                }
            }
            if (messageCollector.hasErrors()) ExitCodeArtifact(ExitCode.COMPILATION_ERROR) else result
        } catch (_: CompilationErrorException) {
            ExitCodeArtifact(ExitCode.COMPILATION_ERROR)
        } catch (e: RuntimeException) {
            when (val cause = e.cause) {
                is CompilationCanceledException -> reportCompilationCanceled(cause)
                else -> reportException(e)
            }
        } catch (t: Throwable) {
            reportException(t)
        } finally {
            messageCollector.flush()
            if (providedDisposable == null) {
                // Dispose the rootDisposable only if it has been created by this function.
                disposeRootInWriteAction(rootDisposable)
            }
        }
    }

    private fun runPhasedPipeline(input: ArgumentsPipelineArtifact<A>): PipelineArtifactWithExitCode {
        val compoundPhase = createCompoundPhase(input.arguments)

        val phaseConfig = PhaseConfig()
        val context = PipelineContext(
            input.performanceManager,
            kaptMode = isKaptMode(input.arguments)
        )
        return try {
            val result = compoundPhase.invokeToplevel(
                phaseConfig,
                context,
                input
            )
            when (result) {
                is PipelineArtifactWithExitCode -> result
                else -> ExitCodeArtifact(ExitCode.OK)
            }
        } catch (e: PipelineStepException) {
            /**
             * There might be a case when the pipeline is not executed fully, but it's not considered as a compilation error:
             *   if `-version` flag was passed
             */
            val configuration = input.configuration
            if (e.definitelyCompilationError || CheckDiagnosticCollector.checkHasErrors(configuration)) {
                ExitCodeArtifact(ExitCode.COMPILATION_ERROR)
            } else {
                ExitCodeArtifact(ExitCode.OK)
            }
        } catch (_: SuccessfulPipelineExecutionException) {
            ExitCodeArtifact(ExitCode.OK)
        } finally {
            val configuration = input.configuration
            FirDiagnosticsCompilerResultsReporter.reportToMessageCollector(configuration.diagnosticsCollector, configuration)
        }
    }

    data class ExitCodeArtifact(override val exitCode: ExitCode) : PipelineArtifactWithExitCode() {
        override val configuration: CompilerConfiguration
            get() = shouldNotBeCalled("No Configuration available from this artifact.")

        @CliPipelineInternals(OPT_IN_MESSAGE)
        override fun withCompilerConfiguration(newConfiguration: CompilerConfiguration): PipelineArtifact {
            return this
        }
    }

    abstract fun createCompoundPhase(arguments: A): CompilerPhase<PipelineContext, ArgumentsPipelineArtifact<A>, *>
    abstract val defaultPerformanceManager: PerformanceManager

    /**
     * Some CLIs might support non-standard performance managers, so this method is needed to be able to create such a manager if needed.
     */
    protected open fun createPerformanceManager(arguments: A, services: Services): PerformanceManager {
        return defaultPerformanceManager.apply {
            detailedPerf = arguments.detailedPerf
        }
    }

    protected open fun isKaptMode(arguments: A): Boolean = false

    /**
     * In Native CLI there is a one-stage compilation mode, which is used when producing a binary from sources directly.
     */
    protected open val isNativeOneStage = false
}

fun disableURLConnectionCaches() {
    // We disable caches to avoid problems with compiler under daemon, see https://youtrack.jetbrains.com/issue/KT-22513
    // For some inexplicable reason, URLConnection.setDefaultUseCaches is an instance method modifying a static field,
    // so we have to create a dummy instance to call that method

    object : URLConnection(URL("file:.")) {
        override fun connect() = throw UnsupportedOperationException()
    }.defaultUseCaches = false
}

fun <A : CommonCompilerArguments> wrapInFilterCollectorIfNeeded(
    arguments: A,
    messageCollector: MessageCollector,
): MessageCollector {
    val fixedMessageCollector = if (arguments.suppressWarnings && !arguments.allWarningsAsErrors) {
        FilteringMessageCollector(messageCollector, Predicate.isEqual(WARNING))
    } else {
        messageCollector
    }
    return fixedMessageCollector
}
