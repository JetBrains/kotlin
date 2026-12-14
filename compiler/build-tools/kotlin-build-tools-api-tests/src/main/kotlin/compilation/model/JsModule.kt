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
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmCompilerLinkingArguments.Companion.X_GENERATE_DTS
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.js.IncrementalModule
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain.Companion.js
import org.jetbrains.kotlin.buildtools.api.js.jsKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.js.jsLinkingOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.JsDtsGenerationOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.JsKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.JsKlibCompilationOperation.Companion.INCREMENTAL_COMPILATION
import org.jetbrains.kotlin.buildtools.api.js.operations.JsLinkingOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.historyBasedIcConfiguration
import org.jetbrains.kotlin.buildtools.api.js.operations.snapshotBasedIcConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.pathString
import kotlin.reflect.KClass
import kotlin.io.path.walk

data class JsModuleCacheKey(
    val moduleClass: KClass<*>,
    val moduleName: String,
    val dependencies: List<DependencyScenarioDslCacheKey>,
    val compilationArguments: (JsKlibCompilationOperation.Builder) -> Unit,
    val icMode: KlibIcMode,
) : DependencyScenarioDslCacheKey

@OptIn(ExperimentalCompilerArgument::class)
class JsModule(
    private val kotlinToolchain: KotlinToolchains,
    val buildSession: KotlinToolchains.BuildSession,
    override val project: JsProject,
    moduleName: String,
    moduleDirectory: Path,
    dependencies: List<Dependency>,
    defaultStrategyConfig: ExecutionPolicy,
    moduleCompilationConfigAction: (JsKlibCompilationOperation.Builder) -> Unit = {},
    private val stdlibKlibLocation: List<Path>,
    private val registeredModules: Set<JsModule> = mutableSetOf(),
    private val useRichDtsGenerator: Boolean = false,
    private val icMode: KlibIcMode = KlibIcMode.HISTORY,
    private val snapshotConfig: SnapshotConfig = SnapshotConfig(ClassSnapshotGranularity.CLASS_MEMBER_LEVEL, true),
) : AbstractModule<JsKlibCompilationOperation, JsKlibCompilationOperation.Builder, BaseIncrementalCompilationConfiguration.Builder>(
    project,
    moduleName,
    moduleDirectory,
    dependencies,
    defaultStrategyConfig,
    moduleCompilationConfigAction,
), LinkableModule<JsLinkingOperation, JsLinkingOperation.Builder> {

    override val scenarioDslCacheKey: DependencyScenarioDslCacheKey =
        JsModuleCacheKey(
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
    fun withIcMode(icMode: KlibIcMode): JsModule = JsModule(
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
        useRichDtsGenerator = useRichDtsGenerator,
        icMode = icMode,
        snapshotConfig = snapshotConfig,
    )

    var lastCompileProducedPackedKlib = false

    private val dependencyFiles: List<Path>
        get() = dependencies.map { it.location }.plus(stdlibKlibLocation)
    override val expectedOutputFileName: String
        get() = "$moduleName.js"

    /**
     * The output name the last compilation actually used. It defines the file name of the produced klib, so the linking
     * operation has to resolve the packed klib through it rather than through [moduleName], which a test may override.
     */
    var lastCompileIrOutputName: String = moduleName
        private set

    private val klibLocation: Path
        get() = if (lastCompileProducedPackedKlib) {
            outputDirectory.resolve("$lastCompileIrOutputName.klib")
        } else {
            outputDirectory
        }

    /**
     * The directory the linking operation writes the `.js` artifact into. It is intentionally separate from
     * [outputDirectory] (which holds the input klib), mirroring the KGP, where the klib and the linked
     * `.js` live in different directories. Keeping them separate also prevents the linking operation from deleting its
     * own input klib (the JS output writer removes everything it did not write from its destination directory).
     */
    val linkOutputDirectory: Path
        get() = buildDirectory.resolve("dist")

    fun generateDts(
        outputDirectory: Path = buildDirectory.resolve("dts"),
        klibs: List<Path> = dependencyFiles.plusElement(klibLocation),
        strategyConfig: ExecutionPolicy = defaultStrategyConfig,
        forceOutput: LogLevel? = null,
        compilationConfigAction: (JsDtsGenerationOperation.Builder) -> Unit = {},
        compilationAction: (JsDtsGenerationOperation) -> Unit = {},
        assertions: context(ModuleContext) CompilationOutcome.() -> Unit = {},
    ): CompilationResult {
        val kotlinLogger = TestKotlinLogger()
        val operation = kotlinToolchain.js.jsDtsGenerationOperationBuilder(klibs, outputDirectory)
            .apply(compilationConfigAction)
            .build()

        val result = operation.let {
            compilationAction(it)
            buildSession.executeOperation(it, strategyConfig, kotlinLogger)
        }

        processOutcome(kotlinLogger, result, assertions, forceOutput, LinkOutputContext(this, outputDirectory))
        return result
    }

    // TODO (KT-89200): move it to the common test infra
    fun link(
        destinationDirectory: Path,
        strategyConfig: ExecutionPolicy = defaultStrategyConfig,
        forceOutput: LogLevel? = null,
        compilationConfigAction: (JsLinkingOperation.Builder) -> Unit = {},
        compilationAction: (JsLinkingOperation) -> Unit = {},
        assertions: context(ModuleContext) CompilationOutcome.() -> Unit = {},
    ): CompilationResult {
        val kotlinLogger = TestKotlinLogger()
        val compilationOperation = kotlinToolchain.js.jsLinkingOperation(
            sources = klibLocation,
            destinationDirectory = destinationDirectory
        ) {
            // both are set before the caller's action, so that a test is able to override them
            compilerArguments[IR_OUTPUT_NAME] = moduleName
            compilerArguments[LIBRARIES] = dependencyFiles
            compilationConfigAction(this)
            compilerArguments[X_GENERATE_DTS] = compilerArguments[X_GENERATE_DTS] && !useRichDtsGenerator

            // TODO: workaround to be removed after KT-86169
            if (compilerArguments[IR_OUTPUT_NAME] == null) {
                compilerArguments[IR_OUTPUT_NAME] = moduleName
            }
            if (compilerArguments[LIBRARIES] == null) {
                compilerArguments[LIBRARIES] = dependencyFiles
            }
        }

        val linkingResult = compilationOperation.let {
            compilationAction(it)
            buildSession.executeOperation(it, strategyConfig, kotlinLogger)
        }

        val result = if (useRichDtsGenerator && linkingResult == CompilationResult.COMPILATION_SUCCESS) {
            val dtsOperation = kotlinToolchain.js.jsDtsGenerationOperationBuilder(
                dependencyFiles + listOf(klibLocation),
                destinationDirectory,
            )
                .apply { configureFrom(compilationOperation) }
                .build()

            buildSession.executeOperation(dtsOperation, strategyConfig, kotlinLogger)
        } else {
            linkingResult
        }


        // the assertions resolve files against outputDirectory, so point them at the linking output directory
        processOutcome(kotlinLogger, result, assertions, forceOutput, LinkOutputContext(this, destinationDirectory))
        return result
    }

    override fun link(
        strategyConfig: ExecutionPolicy,
        forceOutput: LogLevel?,
        compilationConfigAction: (JsLinkingOperation.Builder) -> Unit,
        compilationAction: (JsLinkingOperation) -> Unit,
        assertions: context(ModuleContext) CompilationOutcome.() -> Unit,
    ): CompilationResult =
        link(
            linkOutputDirectory,
            strategyConfig,
            forceOutput,
            compilationConfigAction,
            compilationAction,
            assertions,
        )

    override fun compileImpl(
        strategyConfig: ExecutionPolicy,
        compilationConfigAction: (JsKlibCompilationOperation.Builder) -> Unit,
        compilationAction: (JsKlibCompilationOperation) -> Unit,
        kotlinLogger: TestKotlinLogger,
    ): CompilationResult {
        val allowedExtensions = setOf("kt")

        val compilationOperation = kotlinToolchain.js.jsKlibCompilationOperation(
            sourcesDirectory.walk()
                .filter { path -> path.pathString.run { allowedExtensions.any { endsWith(".$it") } } }
                .toList(),
            outputDirectory,
        ) {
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
            lastCompileIrOutputName = compilerArguments[IR_OUTPUT_NAME] ?: moduleName
        }

        return compilationOperation.let {
            compilationAction(it)
            buildSession.executeOperation(it, strategyConfig, kotlinLogger)
        }
    }

    private fun generateKlibSnapshot(index: Int, dependency: Dependency): Path {
        val snapshotOperation = kotlinToolchain.js.jsKlibSnapshottingOperationBuilder(dependency.location).apply {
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
        compilationConfigAction: (JsKlibCompilationOperation.Builder) -> Unit,
        compilationAction: (JsKlibCompilationOperation) -> Unit,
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
        // JS modules produce .klib files and cannot be executed directly like JVM classes.
        throw UnsupportedOperationException("Execution of compiled JS modules is not supported directly")
    }
}

/**
 * A [ModuleContext] view over [target] that only overrides [outputDirectory]. It is used to run the linking and the d.ts
 * generation assertions against their destination directory instead of the module's own [JsModule.outputDirectory].
 */
private class LinkOutputContext(
    target: JsModule,
    override val outputDirectory: Path,
) : Module<JsKlibCompilationOperation, JsKlibCompilationOperation.Builder, BaseIncrementalCompilationConfiguration.Builder> by target
