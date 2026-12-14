/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation.model

import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.FORCE_RECOMPILATION
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.MODULE_BUILD_DIR
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.ROOT_PROJECT_DIR
import org.jetbrains.kotlin.buildtools.api.CompilationResult
import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmArguments.Companion.IR_OUTPUT_NAME
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmArguments.Companion.LIBRARIES
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmArguments.Companion.NOPACK
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation
import org.jetbrains.kotlin.buildtools.api.wasm.IncrementalModule
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain.Companion.wasm
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation.Companion.INCREMENTAL_COMPILATION
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmLinkingOperation
import org.jetbrains.kotlin.buildtools.api.wasm.operations.historyBasedIcConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.operations.snapshotBasedIcConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.wasmKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.wasm.wasmLinkingOperation
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.pathString
import kotlin.io.path.walk
import kotlin.reflect.KClass

data class WasmModuleCacheKey(
    val moduleClass: KClass<*>,
    val moduleName: String,
    val dependencies: List<DependencyScenarioDslCacheKey>,
    val compilationArguments: (WasmKlibCompilationOperation.Builder) -> Unit,
    val icMode: KlibIcMode,
) : DependencyScenarioDslCacheKey

class WasmModule(
    private val kotlinToolchain: KotlinToolchains,
    val buildSession: KotlinToolchains.BuildSession,
    override val project: WasmProject,
    moduleName: String,
    moduleDirectory: Path,
    dependencies: List<Dependency>,
    defaultStrategyConfig: ExecutionPolicy,
    moduleCompilationConfigAction: (WasmKlibCompilationOperation.Builder) -> Unit = {},
    private val stdlibKlibLocation: List<Path>,
    private val registeredModules: Set<WasmModule> = mutableSetOf(),
    private val icMode: KlibIcMode = KlibIcMode.HISTORY,
    private val snapshotConfig: SnapshotConfig = SnapshotConfig(ClassSnapshotGranularity.CLASS_MEMBER_LEVEL, true),
) : AbstractModule<WasmKlibCompilationOperation, WasmKlibCompilationOperation.Builder, BaseIncrementalCompilationConfiguration.Builder>(
    project,
    moduleName,
    moduleDirectory,
    dependencies,
    defaultStrategyConfig,
    moduleCompilationConfigAction,
), LinkableModule<WasmLinkingOperation, WasmLinkingOperation.Builder> {

    override val scenarioDslCacheKey: DependencyScenarioDslCacheKey =
        WasmModuleCacheKey(
            this::class,
            moduleName,
            dependencies.map { it.scenarioDslCacheKey },
            moduleCompilationConfigAction,
            icMode,
        )

    /**
     * Returns this module with another incremental compilation mode. Both modules share the sources, the outputs and the
     * incremental compilation caches, so compiling one after the other switches the mode of the same module.
     */
    fun withIcMode(icMode: KlibIcMode): WasmModule = WasmModule(
        kotlinToolchain = kotlinToolchain,
        buildSession = buildSession,
        project = project,
        moduleName = moduleName,
        moduleDirectory = moduleDirectory,
        dependencies = dependencies,
        defaultStrategyConfig = defaultStrategyConfig,
        moduleCompilationConfigAction = moduleCompilationConfigAction,
        stdlibKlibLocation = stdlibKlibLocation,
        registeredModules = registeredModules,
        icMode = icMode,
        snapshotConfig = snapshotConfig,
    )

    var lastCompileProducedPackedKlib = false

    private val dependencyFiles: List<Path>
        get() = dependencies.map { it.location }.plus(stdlibKlibLocation)
    override val expectedOutputFileName: String
        get() = "$moduleName.wasm"

    val linkOutputDirectory: Path
        get() = buildDirectory.resolve("dist")

    override fun link(
        strategyConfig: ExecutionPolicy,
        forceOutput: LogLevel?,
        compilationConfigAction: (WasmLinkingOperation.Builder) -> Unit,
        compilationAction: (WasmLinkingOperation) -> Unit,
        assertions: context(ModuleContext) CompilationOutcome.() -> Unit,
    ): CompilationResult {
        val kotlinLogger = TestKotlinLogger()
        val compilationOperation = kotlinToolchain.wasm.wasmLinkingOperation(
            // handle both cases of NOPACK set to true and false
            if (lastCompileProducedPackedKlib) {
                outputDirectory.resolve("$moduleName.klib")
            } else {
                outputDirectory
            },
            linkOutputDirectory,
        ) {
            // both are set before the caller's action, so that a test is able to override them
            compilerArguments[IR_OUTPUT_NAME] = moduleName
            compilerArguments[LIBRARIES] = dependencyFiles
            compilationConfigAction(this)

            // TODO: workaround to be removed after KT-86169
            if (compilerArguments[IR_OUTPUT_NAME] == null) {
                compilerArguments[IR_OUTPUT_NAME] = moduleName
            }
            if (compilerArguments[LIBRARIES] == null) {
                compilerArguments[LIBRARIES] = dependencyFiles
            }
        }
        val result = compilationOperation.let {
            compilationAction(it)
            buildSession.executeOperation(it, strategyConfig, kotlinLogger)
        }

        // the assertions resolve files against outputDirectory, so point them at the linking output directory
        processOutcome(kotlinLogger, result, assertions, forceOutput, WasmLinkOutputContext(this, linkOutputDirectory))
        return result
    }

    override fun compileImpl(
        strategyConfig: ExecutionPolicy,
        compilationConfigAction: (WasmKlibCompilationOperation.Builder) -> Unit,
        compilationAction: (WasmKlibCompilationOperation) -> Unit,
        kotlinLogger: TestKotlinLogger,
    ): CompilationResult {
        val allowedExtensions = setOf("kt")

        val compilationOperation = kotlinToolchain.wasm.wasmKlibCompilationOperation(
            sourcesDirectory.walk()
                .filter { path -> path.pathString.run { allowedExtensions.any { endsWith(".$it") } } }
                .toList(),
            outputDirectory,
        ) {
            // both are set before the caller's action, so that a test is able to override them
            compilerArguments[NOPACK] = true
            compilerArguments[IR_OUTPUT_NAME] = moduleName
            moduleCompilationConfigAction(this)
            compilationConfigAction(this)
            compilerArguments[LIBRARIES] = dependencyFiles

            // TODO: workaround to be removed after KT-86169
            if (compilerArguments[IR_OUTPUT_NAME] == null) {
                compilerArguments[IR_OUTPUT_NAME] = moduleName
            }

            lastCompileProducedPackedKlib = !compilerArguments[NOPACK]
        }

        return compilationOperation.let {
            compilationAction(it)
            buildSession.executeOperation(it, strategyConfig, kotlinLogger)
        }
    }

    private fun generateKlibSnapshot(index: Int, dependency: Dependency): Path {
        val snapshotOperation = kotlinToolchain.wasm.wasmKlibSnapshottingOperationBuilder(dependency.location).apply {
            this[KlibSnapshottingOperation.GRANULARITY] = when (snapshotConfig.granularity) {
                ClassSnapshotGranularity.CLASS_LEVEL -> KlibSnapshotGranularity.FILE_LEVEL
                ClassSnapshotGranularity.CLASS_MEMBER_LEVEL -> KlibSnapshotGranularity.FILE_MEMBER_LEVEL
            }
        }.build()
        val snapshot = buildSession.executeOperation(snapshotOperation)
        val snapshotFile = icWorkingDir.resolve("dep-$index.snapshot")
        snapshotFile.createParentDirectories()
        snapshot.saveSnapshot(snapshotFile)
        return snapshotFile
    }

    override fun compileIncrementally(
        sourcesChanges: SourcesChanges,
        strategyConfig: ExecutionPolicy,
        forceOutput: LogLevel?,
        forceNonIncrementalCompilation: Boolean,
        compilationConfigAction: (WasmKlibCompilationOperation.Builder) -> Unit,
        compilationAction: (WasmKlibCompilationOperation) -> Unit,
        icOptionsConfigAction: (BaseIncrementalCompilationConfiguration.Builder) -> Unit,
        assertions: context(ModuleContext) CompilationOutcome.() -> Unit,
    ): CompilationResult {
        return compile(strategyConfig, forceOutput, { compilationOperation ->
            val icConfig = when (icMode) {
                KlibIcMode.HISTORY -> {
                    val modulesInfo = registeredModules.map {
                        IncrementalModule(
                            it.moduleName,
                            it.outputDirectory,
                            it.buildDirectory,
                            it.icCachesDir,
                        )
                    }

                    compilationOperation.historyBasedIcConfiguration(
                        project.projectDirectory,
                        icCachesDir,
                        sourcesChanges,
                        modulesInfo
                    ) {
                        this[MODULE_BUILD_DIR] = buildDirectory
                        this[FORCE_RECOMPILATION] = forceNonIncrementalCompilation

                        icOptionsConfigAction(this)
                    }
                }
                KlibIcMode.SNAPSHOT -> compilationOperation.snapshotBasedIcConfiguration(
                    icCachesDir,
                    sourcesChanges,
                    dependencies.mapIndexed(::generateKlibSnapshot),
                ) {
                    this[MODULE_BUILD_DIR] = buildDirectory
                    this[ROOT_PROJECT_DIR] = project.projectDirectory
                    this[FORCE_RECOMPILATION] = forceNonIncrementalCompilation

                    icOptionsConfigAction(this)
                }
            }

            compilationOperation[INCREMENTAL_COMPILATION] = icConfig
            compilationConfigAction(compilationOperation)
        }, compilationAction, assertions)
    }

    override fun prepareExecutionProcessBuilder(
        mainClassFqn: String,
    ): ProcessBuilder {
        // Wasm modules produce .klib files and cannot be executed directly like JVM classes.
        throw UnsupportedOperationException("Execution of compiled Wasm modules is not supported directly")
    }
}

private class WasmLinkOutputContext(
    target: WasmModule,
    override val outputDirectory: Path,
) : Module<WasmKlibCompilationOperation, WasmKlibCompilationOperation.Builder, BaseIncrementalCompilationConfiguration.Builder> by target
