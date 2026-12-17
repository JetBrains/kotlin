/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.wasm.operations

import org.jetbrains.kotlin.buildtools.api.CompilationResult
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmLinkingOperation
import org.jetbrains.kotlin.buildtools.internal.*
import org.jetbrains.kotlin.buildtools.internal.arguments.CompilerPhase
import org.jetbrains.kotlin.buildtools.internal.arguments.WasmArgumentsImpl
import org.jetbrains.kotlin.buildtools.internal.arguments.absolutePathStringOrThrow
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments
import org.jetbrains.kotlin.cli.common.createPerformanceManagerFor
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.cli.pipeline.AbstractCliPipeline
import org.jetbrains.kotlin.cli.pipeline.web.WasmCliPipeline
import org.jetbrains.kotlin.daemon.common.CompileService
import org.jetbrains.kotlin.daemon.common.IncrementalCompilationOptions
import org.jetbrains.kotlin.platform.wasm.WasmPlatforms
import java.nio.file.Path

internal class WasmLinkingOperationImpl : BaseCompilationOperationImpl<WasmArgumentsImpl, KotlinWasmCompilerArguments>,
    WasmLinkingOperation, WasmLinkingOperation.Builder,
    DeepCopyable<WasmLinkingOperationImpl> {
    override val options: Options
    override val klib: Path
    override val destination: Path
    override val compilerArguments: WasmArgumentsImpl

    constructor(
        klib: Path,
        destination: Path,
        compilerArguments: WasmArgumentsImpl = WasmArgumentsImpl()
    ) : super() {
        this.options = Options(WasmLinkingOperation::class)
        this.klib = klib
        this.destination = destination
        this.compilerArguments = compilerArguments
        initializeOptions(this::class, options)
    }

    private constructor(other: WasmLinkingOperationImpl) : super(other) {
        this.options = other.options.deepCopy()
        this.klib = other.klib
        this.destination = other.destination
        this.compilerArguments = other.compilerArguments.deepCopy()
    }

    override fun toBuilder(): WasmLinkingOperation.Builder = deepCopy()

    override fun deepCopy(): WasmLinkingOperationImpl = WasmLinkingOperationImpl(this)

    @UseFromImplModuleRestricted
    override fun <V> get(key: WasmLinkingOperation.Option<V>): V = options[key]

    @UseFromImplModuleRestricted
    override fun <V> set(key: WasmLinkingOperation.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        options[key] = value
    }

    override fun build(): WasmLinkingOperation = deepCopy()

    private operator fun <V> get(key: Option<V>): V = options[key]

    private operator fun <V> set(key: Option<V>, value: V) {
        options[key] = value
    }

    class Option<V>(id: String, default: V) : BaseOptionWithDefault<V>(id, defaultValue = default)

    override fun getRootProjectDir(): Path? {
        return null
    }

    override val compilerPhase: CompilerPhase get() = CompilerPhase.BACKEND_COMPILATION

    override fun createAndPrepareCompilerArguments(): KotlinWasmCompilerArguments =
        compilerArguments.toCompilerArguments().also { compilerArguments ->
            compilerArguments.outputDir = destination.absolutePathStringOrThrow()
            compilerArguments.includes = klib.absolutePathStringOrThrow()
            compilerArguments.irProduceJs = true
        }

    override val targetPlatform: CompileService.TargetPlatform = CompileService.TargetPlatform.WASM

    override fun getIcOptionsOrNull(
        reportCategories: Array<Int>,
        reportSeverity: Int,
        requestedCompilationResults: Array<Int>,
        arguments: KotlinWasmCompilerArguments,
    ): IncrementalCompilationOptions? {
        return null
    }

    override fun shouldCompileIncrementally(): Boolean {
        return false
    }

    override fun createCompiler(): AbstractCliPipeline<KotlinWasmCompilerArguments> {
        return WasmCliPipeline(createPerformanceManagerFor(WasmPlatforms.unspecifiedWasmPlatform))
    }

    override fun KotlinWasmCompilerArguments.addSources() {}

    override fun compileIncrementallyInProcess(
        arguments: KotlinWasmCompilerArguments,
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
        executionContext: ExecutionContext
    ): CompilationResult {
        error("Linking doesn't support incremental compilation")
    }
}
