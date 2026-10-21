/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:UseSerializers(AbsolutePathAsStringSerializer::class)

package org.jetbrains.kotlin.buildtools.internal.wasm.operations

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import org.jetbrains.kotlin.buildtools.api.CompilationResult
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmLinkingOperation
import org.jetbrains.kotlin.buildtools.internal.*
import org.jetbrains.kotlin.buildtools.internal.arguments.CompilerPhase
import org.jetbrains.kotlin.buildtools.internal.arguments.WasmArgumentsImpl
import org.jetbrains.kotlin.buildtools.internal.arguments.absolutePathStringOrThrow
import org.jetbrains.kotlin.buildtools.internal.daemon.throwPropertyNotFound
import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.cli.js.KotlinWasmCompiler
import org.jetbrains.kotlin.daemon.common.CompileService
import org.jetbrains.kotlin.daemon.common.IncrementalCompilationOptions
import org.jetbrains.kotlin.daemon.common.serialization.AbsolutePathAsStringSerializer
import java.nio.file.Path

@Serializable
internal class WasmLinkingOperationImpl : BaseCompilationOperationImpl<WasmArgumentsImpl, @Contextual KotlinWasmCompilerArguments>,
    WasmLinkingOperation, WasmLinkingOperation.Builder,
    DeepCopyable<WasmLinkingOperationImpl> {
    override val klib: Path
    override val destination: Path
    override val compilerArguments: WasmArgumentsImpl

    constructor(
        klib: Path,
        destination: Path,
        compilerArguments: WasmArgumentsImpl = WasmArgumentsImpl()
    ) : super() {
        this.klib = klib
        this.destination = destination
        this.compilerArguments = compilerArguments
    }

    private constructor(other: WasmLinkingOperationImpl) : super(other) {
        this.klib = other.klib
        this.destination = other.destination
        this.compilerArguments = other.compilerArguments.deepCopy()
    }

    override fun toBuilder(): WasmLinkingOperation.Builder = deepCopy()

    override fun deepCopy(): WasmLinkingOperationImpl = WasmLinkingOperationImpl(this)

    @UseFromImplModuleRestricted
    override fun <V> get(key: WasmLinkingOperation.Option<V>): V = throwPropertyNotFound(key.id)

    @UseFromImplModuleRestricted
    override fun <V> set(key: WasmLinkingOperation.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        throwPropertyNotFound(key.id)
    }

    override fun build(): WasmLinkingOperation = deepCopy()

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

    override fun createCompiler(): CLICompiler<KotlinWasmCompilerArguments> {
        return KotlinWasmCompiler()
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
