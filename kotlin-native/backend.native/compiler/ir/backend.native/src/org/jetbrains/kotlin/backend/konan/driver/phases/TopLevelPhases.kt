/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.driver.phases

import llvm.LLVMModuleRef
import org.jetbrains.kotlin.backend.common.ModuleLoweringPass
import org.jetbrains.kotlin.backend.common.lower.RedundantCastsRemoverLowering
import org.jetbrains.kotlin.backend.common.lower.inline.InlineCallCycleCheckerLowering
import org.jetbrains.kotlin.backend.common.lower.optimizations.PropertyAccessorInlineLowering
import org.jetbrains.kotlin.backend.common.phaser.*
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.konan.*
import org.jetbrains.kotlin.backend.konan.driver.BasicNativeBackendPhaseContext
import org.jetbrains.kotlin.backend.konan.driver.NativeBackendPhaseContext
import org.jetbrains.kotlin.backend.konan.driver.PerformanceManagerContext
import org.jetbrains.kotlin.backend.konan.driver.utilities.CExportFiles
import org.jetbrains.kotlin.backend.konan.driver.utilities.createTempFiles
import org.jetbrains.kotlin.backend.konan.ir.FunctionsWithoutBoundCheckGenerator
import org.jetbrains.kotlin.backend.konan.lower.*
import org.jetbrains.kotlin.backend.konan.serialization.CacheDeserializationStrategy
import org.jetbrains.kotlin.backend.konan.serialization.PartialCacheInfo
import org.jetbrains.kotlin.cli.common.config.kotlinSourceRoots
import org.jetbrains.kotlin.config.LoggingContext
import org.jetbrains.kotlin.config.phaser.NamedCompilerPhase
import org.jetbrains.kotlin.ir.IrBasedFunctionFactory.Companion.isFunctionInterfaceFile
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.copyAttributes
import org.jetbrains.kotlin.ir.declarations.impl.IrFileImpl
import org.jetbrains.kotlin.ir.declarations.impl.IrModuleFragmentImpl
import org.jetbrains.kotlin.ir.declarations.path
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.konan.TempFiles
import org.jetbrains.kotlin.konan.config.nomain
import org.jetbrains.kotlin.konan.config.verifyBitcode
import org.jetbrains.kotlin.konan.target.CompilerOutputKind
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.isCache
import org.jetbrains.kotlin.konan.target.isFullCache
import org.jetbrains.kotlin.konan.target.isHeaderCache
import org.jetbrains.kotlin.library.isNativeStdlib
import org.jetbrains.kotlin.util.*
import org.jetbrains.kotlin.utils.atMostOne
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.Path
import kotlin.io.path.createFile
import kotlin.io.path.name
import kotlin.io.path.writeLines

private fun TempFiles.createBitcodeFile(fileName: String) = create(fileName, ".bc").toFile()

internal fun PhaseEngine<NativeBackendPhaseContext>.runK1Frontend(config: NativeSecondStageCompilationConfig): K1FrontendPhaseOutput? {
    val languageVersion = config.languageVersionSettings.languageVersion
    val kotlinSourceRoots = config.configuration.kotlinSourceRoots
    if (languageVersion.usesK2 && kotlinSourceRoots.isNotEmpty()) {
        throw Error("Attempt to run K1 from unsupported LV=${languageVersion}")
    }

    return useContext(BasicNativeBackendPhaseContext(config)) { it.runPhase(K1FrontendPhase, input = null) }
}

internal fun PhaseEngine<NativeBackendPhaseContext>.linkKlibs(frontendOutput: K1FrontendPhaseOutput): LinkKlibsOutput {
    return linkKlibs(frontendOutput, {}).first
}

internal fun <T> PhaseEngine<NativeBackendPhaseContext>.linkKlibs(
    frontendOutput: K1FrontendPhaseOutput,
    produceAdditionalOutput: (PhaseEngine<out LinkKlibsContext>) -> T
): Pair<LinkKlibsOutput, T> {
    val config = this.context.config
    val psiToIrContext = LinkKlibsContextImpl(config)
    val [linkKlibsOutput, additionalOutput] = useContext(psiToIrContext) { psiToIrEngine ->
        val additionalOutput = produceAdditionalOutput(psiToIrEngine)
        val linkKlibsInput = LinkKlibsInput(
                frontendOutput.moduleDescriptor,
                frontendOutput.klibModuleDescriptors,
                frontendOutput.forwardDeclarationsModule,
        )
        val output = psiToIrEngine.runAndMeasurePhase(LinkKlibsPhase, linkKlibsInput)
        output.irModulesToCompile.forEach { module ->
            psiToIrEngine.runSpecialBackendChecks(module, output.irBuiltIns, output.symbols)
        }
        output to additionalOutput
    }
    return linkKlibsOutput to additionalOutput
}

internal fun <C : NativeBackendPhaseContext> PhaseEngine<C>.runBackend(backendContext: NativeBackendContext, irModules: List<IrModuleFragment>, performanceManager: PerformanceManager?) {
    val config = context.config
    useContext(backendContext) { backendEngine ->
        // This phase adds declarations to the shared built-ins, independently of the input module.
        backendEngine.runModuleWisePhase(createModulePhases(::FunctionsWithoutBoundCheckGenerator).first(), listOf(irModules.first()))

        fun List<BackendJobFragment>.runEngineForLowerings(block: PhaseEngine<NativeGenerationState>.(IrModuleFragment) -> Unit) =
                forEach { [irModule, generationState] ->
                    try {
                        newEngine(generationState) { generationStateEngine ->
                            generationStateEngine.block(irModule)
                        }
                    } catch (t: Throwable) {
                        generationState.dispose()
                        throw t
                    }
                }

        fun List<BackendJobFragment>.runSpecifiedLowerings(loweringsToLaunch: LoweringList) =
                runEngineForLowerings { module ->
                    partiallyLowerModuleWithDependencies(module, loweringsToLaunch)
                }

        fun List<BackendJobFragment>.runSpecifiedLowering(phase: (NativeGenerationState) -> ModuleLoweringPass) =
                runEngineForLowerings { module ->
                    partiallyLowerModuleWithDependencies(module, createModulePhases(phase).first())
                }

        fun List<BackendJobFragment>.finalizeLowerings() =
                runEngineForLowerings { module ->
                    val dependenciesToCompile = findDependenciesToCompile()
                    mergeDependencies(module, dependenciesToCompile)
                }

        fun List<BackendJobFragment>.cacheInfoPreLowerings() = runEngineForLowerings { module ->
            runAndMeasurePhase(BuildAdditionalPreLoweringsCacheInfoPhase, module)
        }

        fun List<BackendJobFragment>.cacheInfoPostLowerings() = runEngineForLowerings { module ->
            runAndMeasurePhase(BuildAdditionalPostLoweringsCacheInfoPhase, module)
        }

        fun List<BackendJobFragment>.runAllLowerings() {
            // KODEE in-compiler glue (kodee-native/docs/ARCHITECTURE.md §5): generate the ext-table
            // glue wrappers and patch the kodee.native.CompilerGlue stubs BEFORE any lowering,
            // so the whole second-stage pipeline (inliner, default-args, coroutine and
            // value-class lowerings) processes the generated IR like ordinary code. Env-gated
            // like the post-inline dump hook; absent env = behavior unchanged.
            if (System.getenv("KODEE_GLUE_GEN") != null) {
                System.setProperty("kodee.glue.hook", "true")
                try {
                    runGlueIrGenerationExtensions(config.configuration, backendContext, backendContext.irModules)
                } finally {
                    System.clearProperty("kodee.glue.hook")
                }
            }

            if (context.config.produce == CompilerOutputKind.PROGRAM) {
                // Cannot use `runSpecifiedLowering`, because we really need to run this lowering on a single module, not on the module
                // and all of its dependencies.
                runEngineForLowerings { module ->
                    runModuleWisePhase(createModulePhases(::EntryPointLowering).first(), listOf(module))
                }
            }

            // In Kotlin/Native, lowerings are run not over modules, but over individual files.
            // This means that there is no guarantee that after running a lowering in file A, the same lowering has already been run in file B,
            // and vice versa.
            // However, in order to validate IR after inlining, we have to make sure that all the modules being compiled are lowered to the same
            // stage, because otherwise we may be actually validating a partially lowered IR that may not pass certain checks
            // (like IR visibility checks).
            // This is what we call a 'lowering synchronization point'.
            runSpecifiedLowering(::IrValidationBeforeLoweringsKlibSecondStagePhase)
            runSpecifiedLowering(::InlineCallCycleCheckerLowering)

            run {
                // This is a so-called "KLIB Common Lowerings Prefix".
                //
                // Note: All lowerings up to but excluding "InlineAllFunctions" are supposed to modify only the lowered file.
                // By contrast, "InlineAllFunctions" may mutate multiple files at the same time, and some files can be even
                // mutated several times by little pieces. Which is a completely different behavior as compared to other lowerings.
                // "InlineAllFunctions" expects that for an inlined function all preceding lowerings (including generation of
                // synthetic accessors) have been already applied.
                // To avoid overcomplicating things and to keep running the preceding lowerings with "modify-only-lowered-file"
                // invariant, we would like to put a synchronization point immediately before "InlineAllFunctions".
                runSpecifiedLowerings(getLoweringsUpToAndIncludingSyntheticAccessors())
                runSpecifiedLowering(::IrValidationAfterInliningPrivateFunctionsKlibPhase)
                runSpecifiedLowerings(createFilePhases(::NativeAllFunctionInlining))
                runSpecifiedLowerings(
                        createFilePhases(::SpecialObjCValidationLowering, ::RedundantCastsRemoverLowering)
                )
            }

            runSpecifiedLowering(::IrValidationAfterInliningAllFunctionsKlibSecondStagePhase)

            // KODEE hot-dump, Architecture II: invoke IrGenerationExtensions here — PAST the
            // cross-module inliner — when the dump pipeline opts in (KODEE_DUMP_AFTER_INLINE=1;
            // the kodee dump plugin no-ops its FRONTEND invocation then). The system property
            // marks THIS invocation so the plugin can tell it apart from the frontend one
            // (the env var alone cannot — both are generate() calls). See PostInlineExtensions.kt.
            if (System.getenv("KODEE_DUMP_AFTER_INLINE") != null) {
                System.setProperty("kodee.dump.postInlineHook", "true")
                try {
                    // For PROGRAM compiles the job fragments wrap an EMPTY synthetic main
                    // module — the app's files live among the LINKER's fragments
                    // (backendContext.irModules) and merge only at finalizeLowerings,
                    // which runs after this point. The dump plugin records the app's files
                    // at its no-op frontend invocation and filters to exactly those, so
                    // iterating all linked fragments dumps precisely the compiled module.
                    runPostInlineIrGenerationExtensions(
                            config.configuration, backendContext, backendContext.irModules)
                } finally {
                    System.clearProperty("kodee.dump.postInlineHook")
                }
            }

            runSpecifiedLowerings(context.config.getLoweringsAfterInlining())
            runSpecifiedLowering(::StaticInitializersCleanup)
            runSpecifiedLowering(::IrValidationAfterLoweringsSecondStagePhase)
        }

        fun BackendJobFragment.runAfterLowerings() {
            val tempFiles = createTempFiles(config, generationState.cacheInfo)
            val outputFiles = generationState.outputFiles
            if (context.config.produce.isHeaderCache) {
                newEngine(generationState) { generationStateEngine ->
                    generationStateEngine.runAndMeasurePhase(SaveAdditionalCacheInfoPhase)
                    Path(outputFiles.nativeBinaryFile).createFile()
                    generationStateEngine.runAndMeasurePhase(FinalizeCachePhase, outputFiles)
                }
                return
            }
            try {
                generationState.performanceManager?.notifyPhaseStarted(PhaseType.Backend)
                backendEngine.useContext(generationState, copyState = true) { generationStateEngine ->
                    val bitcodeFile = tempFiles.createBitcodeFile(generationState.llvmModuleName)
                    val cExportFiles = if (config.produceCInterface) {
                        CExportFiles(
                                cppAdapter = tempFiles.create("api", ".cpp").toFile(),
                                bitcodeAdapter = tempFiles.createBitcodeFile("api"),
                                header = outputFiles.cAdapterHeader.toFile(),
                                def = if (config.target.family == Family.MINGW) outputFiles.cAdapterDef.toFile() else null,
                        )
                    } else null
                    // TODO: Make this work if we first compile all the fragments and only after that run the link phases.
                    generationStateEngine.compileModule(irModule, backendContext.irBuiltIns, bitcodeFile, cExportFiles)
                    // Split here
                    val dependenciesTrackingResult = generationStateEngine.collectAndMaybeSerializeDependencies()
                    val moduleCompilationOutput = ModuleCompilationOutput(bitcodeFile, dependenciesTrackingResult)
                    generationStateEngine.compileAndLink(
                            moduleCompilationOutput,
                            outputFiles.mainFileName,
                            outputFiles,
                            tempFiles,
                            generationState.cacheInfo,
                    )
                }
            } finally {
                tempFiles.dispose()
                generationState.performanceManager?.notifyPhaseFinished(PhaseType.Backend)
            }
        }

        val fragmentsList = irModules.flatMap { backendEngine.splitIntoFragments(it, performanceManager).toList() }
        performanceManager.tryMeasurePhaseTime(PhaseType.IrLowering) {
            if (context.config.produce.isCache) {
                fragmentsList.cacheInfoPreLowerings()
            }
            fragmentsList.runAllLowerings()
            if (context.config.produce.isCache) {
                fragmentsList.cacheInfoPostLowerings()
            }
            fragmentsList.finalizeLowerings()
        }

        val threadsCount = context.config.threadsCount
        if (threadsCount == 1) {
            fragmentsList.forEach { fragment ->
                fragment.runAfterLowerings()
            }
        } else {
            if (fragmentsList.size == 1) {
                fragmentsList.first().runAfterLowerings()
            } else {
                // We'd love to run entire pipeline in parallel, but it's difficult (mainly because of the lowerings,
                // which need cross-file access all the time and it's not easy to overcome this). So, for now,
                // we split the pipeline into two parts - everything before lowerings (including them)
                // which is run sequentially, and everything else which is run in parallel.
                val executor = Executors.newFixedThreadPool(threadsCount)
                val thrownFromThread = AtomicReference<Throwable?>(null)
                val tasks = fragmentsList.map { fragment ->
                    Callable {
                        try {
                            // Currently, it's not possible to initialize the correct thread on `PerformanceManager` creation
                            // because new threads are spawned here when `fragment` with its `PerformanceManager` is already initialized.
                            fragment.generationState.performanceManager?.initializeCurrentThread()
                            fragment.runAfterLowerings()
                        } catch (t: Throwable) {
                            thrownFromThread.set(t)
                        }
                    }
                }
                executor.invokeAll(tasks.toList())
                executor.shutdown()
                executor.awaitTermination(1, TimeUnit.DAYS)
                thrownFromThread.get()?.let { throw it }
            }
        }

        if (performanceManager != null) {
            fragmentsList.forEach { fragment ->
                performanceManager.addOtherUnitStats(fragment.generationState.performanceManager?.unitStats)
            }
        }
    }
}

internal fun <C : NativeBackendPhaseContext> PhaseEngine<C>.runBitcodeBackend(
        context: BitcodePostProcessingContext, dependencies: DependenciesTrackingResult,
) {
    useContext(context) { bitcodeEngine ->
        val tempFiles = createTempFiles(context.config, null)
        val bitcodeFile = tempFiles.createBitcodeFile(context.config.shortModuleName ?: "out")
        val outputPath = context.config.outputPath
        val outputFiles = OutputFiles(outputPath, context.config.target, context.config.produce)
        bitcodeEngine.runBitcodePostProcessing()
        runInsertEntryPointAliasPhaseIfNeededTo(context.llvm.module)
        runAndMeasurePhase(WriteBitcodeFilePhase, WriteBitcodeFileInput(context.llvm.module, bitcodeFile))
        val moduleCompilationOutput = ModuleCompilationOutput(bitcodeFile, dependencies)
        // This is the bitcode-to-binary path of a two-stage compilation, so there is no batch:
        // at most the single library from -Xadd-cache is being cached.
        val cacheInfo = context.config.librariesToCache.values.atMostOne()
        compileAndLink(moduleCompilationOutput, outputFiles.mainFileName, outputFiles, tempFiles, cacheInfo)
    }
}

private fun PhaseEngine<NativeGenerationState>.collectAndMaybeSerializeDependencies(): DependenciesTrackingResult {
    val deps = context.dependenciesTracker.collectResult()
    val depsFilePath = context.config.writeSerializedDependencies ?: return deps

    if (depsFilePath.isNotEmpty()) {
        Path(depsFilePath).writeLines(DependenciesTrackingResult.serialize(deps))
    }

    return deps
}

private fun isReferencedByNativeRuntime(declarations: List<IrDeclaration>): Boolean =
        declarations.any {
            it.hasAnnotation(RuntimeNames.exportTypeInfoAnnotation)
                    || it.hasAnnotation(RuntimeNames.exportForCppRuntime)
        } || declarations.any {
            it is IrClass && isReferencedByNativeRuntime(it.declarations)
        }

private data class BackendJobFragment(
        val irModule: IrModuleFragment,
        val generationState: NativeGenerationState,
) {
    constructor(
            context: NativeBackendContext,
            irModule: IrModuleFragment,
            cacheInfo: PartialCacheInfo?,
            dependenciesTracker: DependenciesTracker,
            llvmModuleSpecification: LlvmModuleSpecification,
            parentPerformanceManager: PerformanceManager?,
    ) : this(
            irModule,
            NativeGenerationState(
                    context.config,
                    context,
                    cacheInfo,
                    dependenciesTracker,
                    llvmModuleSpecification,
                    OutputFiles(
                            context.config.cacheSupport.tryGetImplicitOutput(cacheInfo) ?: context.config.outputPath,
                            context.config.target,
                            context.config.produce,
                    ),
                    llvmModuleName = "out", // TODO: Currently, all llvm modules are named as "out" which might lead to collisions.
                    PerformanceManagerImpl.createChildIfNeeded(parentPerformanceManager, start = false),
            )
    )
}

private fun PhaseEngine<out NativeBackendContext>.splitIntoFragments(
        input: IrModuleFragment,
        parentPerformanceManager: PerformanceManager?,
): Sequence<BackendJobFragment> {
    val config = context.config
    return if (config.producePerFileCache) {
        val files = input.files.toList()
        val library = input.kotlinLibrary!!
        val containsStdlib = library.isNativeStdlib

        files.asSequence().filter { !it.isFunctionInterfaceFile }.map { file ->
            val cacheDeserializationStrategy = CacheDeserializationStrategy.SingleFile(file.path, file.packageFqName.asString())
            val cacheInfo = PartialCacheInfo(library, cacheDeserializationStrategy)
            val llvmModuleSpecification = CacheLlvmModuleSpecification(
                    config.cachedLibraries,
                    cacheInfo,
            )
            val dependenciesTracker = DependenciesTrackerImpl(llvmModuleSpecification, config, context, config.librariesToCache.getValue(library))
            val fragment = IrModuleFragmentImpl(input.descriptor)
            fragment.copyAttributes(input)
            fragment.files += file
            if (containsStdlib && cacheDeserializationStrategy.containsKFunctionImpl)
                fragment.files += files.filter { it.isFunctionInterfaceFile }

            if (containsStdlib && cacheDeserializationStrategy.containsRuntime) {
                files.filter { isReferencedByNativeRuntime(it.declarations) }
                        .forEach { dependenciesTracker.add(it) }
            }

            fragment.files.filterIsInstance<IrFileImpl>().forEach {
                it.module = fragment
            }
            BackendJobFragment(
                    context,
                    fragment,
                    cacheInfo,
                    dependenciesTracker,
                    llvmModuleSpecification,
                    parentPerformanceManager,
            )
        }
    } else {
        val cacheInfo = config.librariesToCache.values.atMostOne()
        val llvmModuleSpecification = if (config.produce.isCache) {
            CacheLlvmModuleSpecification(config.cachedLibraries, cacheInfo!!)
        } else {
            DefaultLlvmModuleSpecification(config.cachedLibraries)
        }
        sequenceOf(
                BackendJobFragment(
                        context,
                        input,
                        cacheInfo,
                        DependenciesTrackerImpl(llvmModuleSpecification, context.config, context, cacheInfo),
                        llvmModuleSpecification,
                        parentPerformanceManager,
                )
        )
    }
}

/**
 * Runs the [InsertEntryPointAliasPhase] when the compiler produces a program, unless `nomain` is set.
 */
private fun <C : NativeBackendPhaseContext> PhaseEngine<C>.runInsertEntryPointAliasPhaseIfNeededTo(llvmModule: LLVMModuleRef) {
    val config = context.config
    if (config.produce != CompilerOutputKind.PROGRAM || config.configuration.nomain) return
    val entryPointName = config.entryPointName
    runAndMeasurePhase(InsertEntryPointAliasPhase, InsertEntryPointAliasInput(llvmModule, entryPointName))
}

internal data class ModuleCompilationOutput(
        val bitcodeFile: java.io.File,
        val dependenciesTrackingResult: DependenciesTrackingResult,
)

/**
 * 1. Runs IR lowerings
 * 2. Runs LTO.
 * 3. Translates IR to LLVM IR.
 * 4. Optimizes it.
 * 5. Serializes it to a bitcode file.
 */
internal fun PhaseEngine<NativeGenerationState>.compileModule(
        module: IrModuleFragment,
        irBuiltIns: IrBuiltIns,
        bitcodeFile: java.io.File,
        cExportFiles: CExportFiles?,
) {
    runBackendCodegen(module, irBuiltIns, cExportFiles)
    runPostCodegen()
    runInsertEntryPointAliasPhaseIfNeededTo(context.llvm.module)
    runAndMeasurePhase(WriteBitcodeFilePhase, WriteBitcodeFileInput(context.llvm.module, bitcodeFile))
}

internal fun PhaseEngine<NativeGenerationState>.runPostCodegen() {
    newEngine(context as BitcodePostProcessingContext) { it.runBitcodePostProcessing() }
    if (context.config.produce.isFullCache) {
        runAndMeasurePhase(SaveAdditionalCacheInfoPhase)
    }
}

internal fun <C : NativeBackendPhaseContext> PhaseEngine<C>.compileAndLink(
        moduleCompilationOutput: ModuleCompilationOutput,
        linkerOutputFile: String,
        outputFiles: OutputFiles,
        temporaryFiles: TempFiles,
        cacheInfo: PartialCacheInfo?,
) {
    val compilationResult = temporaryFiles.create(Path(outputFiles.nativeBinaryFile).name, ".o").toFile()
    runAndMeasurePhase(ObjectFilesPhase, ObjectFilesPhaseInput(moduleCompilationOutput.bitcodeFile, compilationResult))
    val linkerOutputKind = determineLinkerOutput(context)
    val [linkerInput, cacheBinaries] = run {
        val resolvedCacheBinaries by lazy { resolveCacheBinaries(context.config.cachedLibraries, moduleCompilationOutput.dependenciesTrackingResult) }
        when {
            context.config.produce == CompilerOutputKind.STATIC_CACHE -> {
                compilationResult to ResolvedCacheBinaries(emptyList(), emptyList())
            }
            shouldPerformPreLink(context.config, resolvedCacheBinaries, linkerOutputKind) -> {
                val prelinkResult = temporaryFiles.create("withStaticCaches", ".o").toFile()
                runAndMeasurePhase(PreLinkCachesPhase, PreLinkCachesInput(listOf(compilationResult), resolvedCacheBinaries, prelinkResult))
                // Static caches are linked into binary, so we don't need to pass them.
                prelinkResult to ResolvedCacheBinaries(emptyList(), resolvedCacheBinaries.dynamic)
            }
            else -> {
                compilationResult to resolvedCacheBinaries
            }
        }
    }
    val linkerPhaseInput = LinkerPhaseInput(
            linkerOutputFile,
            linkerOutputKind,
            listOf(linkerInput.canonicalPath),
            moduleCompilationOutput.dependenciesTrackingResult,
            outputFiles,
            temporaryFiles,
            cacheBinaries,
            cacheInfo,
    )
    runAndMeasurePhase(LinkerPhase, linkerPhaseInput)
    if (context.config.produce.isCache) {
        runAndMeasurePhase(FinalizeCachePhase, outputFiles)
    }
}

internal fun PhaseEngine<NativeGenerationState>.partiallyLowerModuleWithDependencies(
        module: IrModuleFragment,
        loweringList: LoweringList,
) {
    val dependenciesToCompile = findDependenciesToCompile()
    // TODO: KonanLibraryResolver.TopologicalLibraryOrder actually returns libraries in the reverse topological order.
    // TODO: Does the order of files really matter with the new MM? (and with lazy top-levels initialization?)
    val allModulesToLower = listOf(module) + dependenciesToCompile.reversed()

    runLowerings(loweringList, allModulesToLower)
}

internal fun PhaseEngine<NativeGenerationState>.partiallyLowerModuleWithDependencies(
        module: IrModuleFragment,
        lowering: ModuleLowering,
) {
    val dependenciesToCompile = findDependenciesToCompile()
    // TODO: KonanLibraryResolver.TopologicalLibraryOrder actually returns libraries in the reverse topological order.
    // TODO: Does the order of files really matter with the new MM? (and with lazy top-levels initialization?)
    val allModulesToLower = listOf(module) + dependenciesToCompile.reversed()

    runModuleWisePhase(lowering, allModulesToLower)
}

internal fun PhaseEngine<NativeGenerationState>.runBackendCodegen(module: IrModuleFragment, irBuiltIns: IrBuiltIns, cExportFiles: CExportFiles?) {
    runCodegen(module, irBuiltIns)
    val generatedBitcodeFiles = if (context.config.produceCInterface) {
        require(cExportFiles != null)
        val input = CExportGenerateApiInput(
                context.context.cAdapterExportedElements!!,
                headerFile = cExportFiles.header,
                defFile = cExportFiles.def,
                cppAdapterFile = cExportFiles.cppAdapter
        )
        runAndMeasurePhase(CExportGenerateApiPhase, input)
        runAndMeasurePhase(CExportCompileAdapterPhase, CExportCompileAdapterInput(cExportFiles.cppAdapter, cExportFiles.bitcodeAdapter))
        listOf(cExportFiles.bitcodeAdapter)
    } else {
        emptyList()
    }
    runAndMeasurePhase(CStubsPhase)
    // TODO: Consider extracting llvmModule and friends from nativeGenerationState and pass them explicitly.
    //  Motivation: possibility to run LTO on bitcode level after separate IR compilation.
    val llvmModule = context.llvm.module
    // TODO: Consider dropping these in favor of proper phases dumping and validation.
    if (context.config.needCompilerVerification || context.config.configuration.verifyBitcode) {
        runAndMeasurePhase(VerifyBitcodePhase, llvmModule)
    }
    if (context.shouldPrintBitCode()) {
        runAndMeasurePhase(PrintBitcodePhase, llvmModule)
    }
    runAndMeasurePhase(LinkBitcodeDependenciesPhase, generatedBitcodeFiles)
}

internal fun <Context, Input, Output, P> PhaseEngine<Context>.runAndMeasurePhase(phase: P, input: Input, disable: Boolean = false): Output
        where Context : LoggingContext, Context : PerformanceManagerContext, P : NamedCompilerPhase<Context, Input, Output> {
    val perfManager = context.performanceManager.takeUnless { disable }
    return perfManager.tryMeasureDynamicPhaseTime(phase.name, PhaseType.Backend) {
        runPhase(phase, input, disable)
    }
}

internal fun <Context, Output, P> PhaseEngine<Context>.runAndMeasurePhase(phase: P, disable: Boolean = false): Output
        where Context : LoggingContext, Context : PerformanceManagerContext, P : NamedCompilerPhase<Context, Unit, Output> {
    return runAndMeasurePhase(phase, Unit, disable)
}

/**
 * Compile lowered [module] to object file.
 * @return absolute path to object file.
 */
private fun PhaseEngine<NativeGenerationState>.runCodegen(module: IrModuleFragment, irBuiltIns: IrBuiltIns) {
    val optimize = context.shouldOptimize()
    // It's ok to run global optimizations on a cache as long as it doesn't have other dependencies (stdlib)
    val runGlobalOptimizations = optimize && !context.config.cachedLibraries.hasStaticCaches
    val enablePreCodegenInliner = context.config.preCodegenInlineThreshold != 0U && runGlobalOptimizations
    runLowerings(
            // Have to run after link dependencies phase, because fields from dependencies can be changed during lowerings.
            // Inline accessors only in optimized builds due to separate compilation and possibility to get broken debug information.
            createFilePhases(
                    ::PropertyAccessorInlineLowering.takeIf { optimize },
                    ::InlineClassPropertyAccessorsLowering.takeIf { optimize },
            ),
            module,
    )
    val moduleDFG = runAndMeasurePhase(BuildDFGPhase, module, disable = !runGlobalOptimizations)
    runAndMeasurePhase(RemoveRedundantCallsToStaticInitializersPhase, RedundantCallsInput(moduleDFG, module), disable = !enablePreCodegenInliner)
    runAndMeasurePhase(PreCodegenInlinerPhase, PreCodegenInlinerInput(module, moduleDFG), disable = !enablePreCodegenInliner)
    runAndMeasurePhase(DevirtualizationAnalysisPhase, DevirtualizationAnalysisInput(module, moduleDFG), disable = !runGlobalOptimizations)
    // KT-72336: This is more optimal but contradicts with the pre-codegen inliner.
    runAndMeasurePhase(RemoveRedundantCallsToStaticInitializersPhase, RedundantCallsInput(moduleDFG, module), disable = enablePreCodegenInliner || !runGlobalOptimizations)
    runAndMeasurePhase(DevirtualizationPhase, DevirtualizationInput(module, moduleDFG), disable = !runGlobalOptimizations)
    runLowerings(
            createFilePhases(
                    ::RedundantCoercionsCleaner,
                    ::UnboxInlineLowering.takeIf { optimize },
            ),
            module,
    )
    runAndMeasurePhase(PreCodegenInlinerPhase, PreCodegenInlinerInput(module, moduleDFG), disable = !enablePreCodegenInliner)
    val dceResult = runAndMeasurePhase(DCEPhase, DCEInput(module, moduleDFG), disable = !runGlobalOptimizations)
    runLowerings(
            createFilePhases(
                    ::CoroutinesVarSpillingLowering,
            ),
            module,
    )
    runAndMeasurePhase(CreateLLVMDeclarationsPhase, module)
    runAndMeasurePhase(GHAPhase, module, disable = !runGlobalOptimizations || context.config.produce.isCache)
    runAndMeasurePhase(BuildClassHierarchyCacheInfoPhase, module, disable = !optimize || !context.config.produce.isCache)
    runAndMeasurePhase(RTTIPhase, RTTIInput(module, dceResult))
    val lifetimes = runAndMeasurePhase(EscapeAnalysisPhase, EscapeAnalysisInput(module, moduleDFG), disable = !runGlobalOptimizations)
    runAndMeasurePhase(CodegenPhase, CodegenInput(module, irBuiltIns, lifetimes))
}

private fun PhaseEngine<NativeGenerationState>.findDependenciesToCompile(): List<IrModuleFragment> {
    return context.context.irModules.filter { context.llvmModuleSpecification.containsModule(it) }
}

// Save all files for codegen in reverse topological order.
// This guarantees that libraries initializers are emitted in correct order.
private fun mergeDependencies(targetModule: IrModuleFragment, dependencies: List<IrModuleFragment>) {
    targetModule.files.addAll(0, dependencies.flatMap { it.files })
}
