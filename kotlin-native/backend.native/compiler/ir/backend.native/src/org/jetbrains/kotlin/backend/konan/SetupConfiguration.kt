/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import com.intellij.openapi.Disposable
import org.jetbrains.kotlin.backend.common.linkage.partial.partialLinkageConfig
import org.jetbrains.kotlin.backend.common.linkage.partial.setupPartialLinkageConfig
import org.jetbrains.kotlin.cli.CliDiagnostics.KONAN_ARGUMENT_ERROR
import org.jetbrains.kotlin.cli.CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING
import org.jetbrains.kotlin.cli.CliDiagnostics.KONAN_ARGUMENT_WARNING
import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.cli.reportLog
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.nativeBinaryOptions.*
import org.jetbrains.kotlin.config.phaseConfig
import org.jetbrains.kotlin.konan.config.*
import org.jetbrains.kotlin.konan.target.CompilerOutputKind
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.util.visibleName
import org.jetbrains.kotlin.native.pipeline.NativeKlibConfigurationUpdater
import kotlin.io.path.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.exists

fun CompilerConfiguration.setupFromArguments(arguments: K2NativeCompilerArguments, rootDisposable: Disposable) = with(NativeConfigurationKeys) {
    NativeKlibConfigurationUpdater.fillConfiguration(arguments, rootDisposable, this@setupFromArguments)

    // Can be overwritten by explicit arguments below.
    parseBinaryOptions(arguments, this@setupFromArguments).forEach { optionWithValue ->
        put(optionWithValue)
    }

    put(NOMAIN, arguments.nomain)
    put(LINKER_ARGS, arguments.linkerArguments.toNonNullList() +
            arguments.singleLinkerArguments.toNonNullList())

    // TODO: allow overriding the prefix directly.
    // With Swift Export, exported prefix must be Kotlin.
    ("Kotlin".takeIf { get(BinaryOptions.swiftExport) == true } ?: arguments.moduleName)?.let { put(FULL_EXPORTED_NAME_PREFIX, it) }

    // TODO: Collect all the explicit file names into an object
    // and teach the compiler to work with temporaries and -save-temps.

    arguments.mainPackage?.let { konanEntryPoint = it }
    arguments.runtimeFile?.let { put(RUNTIME_FILE, it) }
    arguments.temporaryFilesDir?.let { put(TEMPORARY_FILES_DIR, it) }
    put(SAVE_LLVM_IR, arguments.saveLlvmIrAfter.toList())

    if (arguments.optimization && arguments.debug) {
        report(KONAN_ARGUMENT_ERROR, "Unsupported combination of flags: -opt and -g. Please pick one.")
    }

    val outputKind = konanProducedArtifactKind!!

    put(LIST_TARGETS, arguments.listTargets)
    put(OPTIMIZATION, arguments.optimization)
    put(DEBUG, arguments.debug)
    putIfNotNull(LIGHT_DEBUG, when (val it = arguments.lightDebugString) {
        "enable" -> true
        "disable" -> false
        null -> null
        else -> {
            report(KONAN_ARGUMENT_ERROR, "Unsupported -Xadd-light-debug= value: $it. Possible values are 'enable'/'disable'")
            null
        }
    })
    putIfNotNull(GENERATE_DEBUG_TRAMPOLINE, when (val it = arguments.generateDebugTrampolineString) {
        "enable" -> true
        "disable" -> false
        null -> null
        else -> {
            report(KONAN_ARGUMENT_ERROR, "Unsupported -Xg-generate-debug-tramboline= value: $it. Possible values are 'enable'/'disable'")
            null
        }
    })
    put(STATIC_FRAMEWORK, selectFrameworkType(this@setupFromArguments, arguments, outputKind))
    put(OVERRIDE_CLANG_OPTIONS, arguments.clangOptions.toNonNullList())

    put(ENABLE_ASSERTIONS, arguments.enableAssertions)

    @Suppress("DEPRECATION")
    val memoryModelArgument = arguments.memoryModel
    val memoryModelFromArgument = when (memoryModelArgument) {
        "relaxed" -> MemoryModel.RELAXED
        "strict" -> MemoryModel.STRICT
        "experimental" -> MemoryModel.EXPERIMENTAL
        null -> null
        else -> {
            report(KONAN_ARGUMENT_ERROR, "Unsupported memory model $memoryModelArgument")
            null
        }
    }

    // TODO: revise priority and/or report conflicting values.
    if (get(BinaryOptions.memoryModel) == null) {
        putIfNotNull(BinaryOptions.memoryModel, memoryModelFromArgument)
    }

    get(BinaryOptions.memoryModel)?.also {
        if (it != MemoryModel.EXPERIMENTAL) {
            report(KONAN_ARGUMENT_ERROR, "Legacy MM is deprecated and no longer works.")
        } else {
            report(KONAN_ARGUMENT_STRONG_WARNING, "-memory-model and memoryModel switches are deprecated and will be removed in a future release.")
        }
    }

    get(BinaryOptions.freezing)?.also {
        if (it != Freezing.Disabled) {
            report(
                    KONAN_ARGUMENT_ERROR,
                    "`freezing` is not supported with the new MM. Freezing API is deprecated since 1.7.20. See https://kotlinlang.org/docs/native-migration-guide.html for details"
            )
        } else {
            report(KONAN_ARGUMENT_STRONG_WARNING, "freezing switch is deprecated and will be removed in a future release.")
        }
    }

    when {
        @Suppress("DEPRECATION")
        arguments.generateWorkerTestRunner -> put(GENERATE_TEST_RUNNER, TestRunnerKind.WORKER)
        arguments.generateTestRunner -> put(GENERATE_TEST_RUNNER, TestRunnerKind.MAIN_THREAD)
        arguments.generateNoExitTestRunner -> put(GENERATE_TEST_RUNNER, TestRunnerKind.MAIN_THREAD_NO_EXIT)
        else -> put(GENERATE_TEST_RUNNER, TestRunnerKind.NONE)
    }

    put(FRAMEWORK_IMPORT_HEADERS, arguments.frameworkImportHeaders.toNonNullList())
    arguments.emitLazyObjCHeader?.let { put(EMIT_LAZY_OBJC_HEADER_FILE, it) }

    put(DEBUG_INFO_VERSION, arguments.debugInfoFormatVersion.toInt())
    put(OBJC_GENERICS, !arguments.noObjcGenerics)
    put(DEBUG_PREFIX_MAP, parseDebugPrefixMap(arguments, this@setupFromArguments))

    put(CACHED_LIBRARIES, parseCachedLibraries(arguments, this@setupFromArguments))
    put(CACHE_DIRECTORIES, arguments.cacheDirectories.toNonNullList())
    put(AUTO_CACHEABLE_FROM, arguments.autoCacheableFrom.toNonNullList())
    arguments.autoCacheDir?.let { put(AUTO_CACHE_DIR, it) }
    val incrementalCacheDir = arguments.incrementalCacheDir
    if ((incrementalCacheDir != null) xor (arguments.incrementalCompilation == true))
        report(KONAN_ARGUMENT_ERROR, "For incremental compilation both flags should be supplied: " +
                "-Xenable-incremental-compilation and ${K2NativeCompilerArguments::incrementalCacheDir.cliArgument}")
    incrementalCacheDir?.let { put(INCREMENTAL_CACHE_DIR, it) }
    arguments.dumpBuiltCachesTo?.let { put(DUMP_BUILT_CACHES_TO, it) }
    put(FILES_TO_CACHE, arguments.filesToCache.toList())
    put(MAKE_PER_FILE_CACHE, arguments.makePerFileCache)
    val nThreadsRaw = parseBackendThreads(arguments.backendThreads)
    val availableProcessors = Runtime.getRuntime().availableProcessors()
    val nThreads = if (nThreadsRaw == 0) availableProcessors else nThreadsRaw
    if (nThreads > 1) {
        reportLog("Running backend in parallel with $nThreads threads")
    }
    if (nThreads > availableProcessors) {
        report(KONAN_ARGUMENT_WARNING, "The number of threads $nThreads is more than the number of processors $availableProcessors")
    }
    put(CommonConfigurationKeys.PARALLEL_BACKEND_THREADS, nThreads)

    putIfNotNull(PRE_LINK_CACHES, parsePreLinkCachesValue(this@setupFromArguments, arguments.preLinkCaches))
    putIfNotNull(OVERRIDE_KONAN_PROPERTIES, parseOverrideKonanProperties(arguments, this@setupFromArguments))

    @Suppress("DEPRECATION")
    val gcArgument = arguments.gc
    val gcFromArgument = when (gcArgument) {
        null -> null
        "noop" -> GC.NOOP
        "stms" -> GC.STOP_THE_WORLD_MARK_AND_SWEEP
        "cms" -> GC.PARALLEL_MARK_CONCURRENT_SWEEP
        else -> {
            val validValues = enumValues<GC>().joinToString("|") {
                val fullName = "$it".lowercase()
                it.shortcut.let { short ->
                    "$fullName (or: $short)"
                }
            }
            report(KONAN_ARGUMENT_ERROR, "Unsupported argument -Xgc=$gcArgument. Use -Xbinary=gc= with values ${validValues}")
            null
        }
    }
    if (gcFromArgument != null) {
        val newValue = gcFromArgument.shortcut
        report(KONAN_ARGUMENT_WARNING, "-Xgc=$gcArgument compiler argument is deprecated. Use -Xbinary=gc=${newValue} instead")
    }
    // TODO: revise priority and/or report conflicting values.
    if (get(BinaryOptions.gc) == null) {
        putIfNotNull(BinaryOptions.gc, gcFromArgument)
    }

    if (arguments.checkExternalCalls) {
        report(KONAN_ARGUMENT_WARNING, "-Xcheck-state-at-external-calls compiler argument is deprecated. Use -Xbinary=checkStateAtExternalCalls=true instead")
    }
    // TODO: revise priority and/or report conflicting values.
    if (get(BinaryOptions.checkStateAtExternalCalls) == null) {
        putIfNotNull(BinaryOptions.checkStateAtExternalCalls, arguments.checkExternalCalls)
    }

    putIfNotNull(PROPERTY_LAZY_INITIALIZATION, when (arguments.propertyLazyInitialization) {
        null -> null
        "enable" -> true
        "disable" -> false
        else -> {
            report(KONAN_ARGUMENT_ERROR, "Expected 'enable' or 'disable' for lazy property initialization")
            false
        }
    })
    putIfNotNull(ALLOCATION_MODE, when (arguments.allocator) {
        null -> null
        "std" -> {
            report(KONAN_ARGUMENT_STRONG_WARNING, "Std allocator is deprecated in Kotlin/Native compiler and will be removed in the future. Please consider using -Xbinary=pagedAllocator=false compiler flag instead.")
            AllocationMode.STD
        }
        "mimalloc" -> {
            report(KONAN_ARGUMENT_ERROR, "Usage of mimalloc in Kotlin/Native compiler is deprecated. Please remove -Xallocator=mimalloc compiler flag.")
            AllocationMode.CUSTOM
        }
        "custom" -> AllocationMode.CUSTOM
        else -> {
            report(KONAN_ARGUMENT_ERROR, "Expected 'std', or 'custom' for allocator")
            AllocationMode.CUSTOM
        }
    })

    val compilationScheme = when (arguments.compilationScheme) {
        null, "closed" -> CompilationScheme.CLOSED
        "split" -> CompilationScheme.SPLIT_HOST
        else -> {
            report(KONAN_ARGUMENT_ERROR, "Expected 'closed' or 'split' as compilation scheme. The default will be used.")
            CompilationScheme.CLOSED
        }
    }

    if (compilationScheme != CompilationScheme.CLOSED) {
        // Split-Compilation requires debug enabled (to disable some aggressive optimizations, and for symbol resolution).
        // In addition to that, symbol names should be stable across the host's bootstrap object and cached objects.
        // To do so, we need incremental cache enabled in split-compilation.

        reportSplitCompilationAvailability(HostManager().targetManager(arguments.target).target)

        if (!getBoolean(NativeConfigurationKeys.DEBUG)) {
            report(KONAN_ARGUMENT_ERROR, "Split compilation requires debugging information enabled. Please compile by passing '-g' as argument.")
        }

        if (outputKind != CompilerOutputKind.PROGRAM && outputKind != CompilerOutputKind.FRAMEWORK) {
            report(
                    KONAN_ARGUMENT_ERROR,
                    "Split compilation only supports '-produce program' and '-produce framework'. " +
                            "Got: '${outputKind.name.lowercase()}'."
            )
        }

        get(BinaryOptions.perFileCacheForStdlib).let { perFileCacheForStdlib ->
            if (perFileCacheForStdlib == null || perFileCacheForStdlib) {
                report(KONAN_ARGUMENT_ERROR, "Split compilation requires the Standard Library compiled as monolithic cache." +
                        "Please pass '-Xbinary=perFileCacheForStdlib=false' as argument.")
            }
        }

        if (incrementalCacheDir.isNullOrEmpty()) {
            report(
                    KONAN_ARGUMENT_ERROR,
                    "Split compilation requires incremental compilation. " +
                            "Please pass '${K2NativeCompilerArguments::incrementalCompilation.cliArgument}' " +
                            "and '${K2NativeCompilerArguments::incrementalCacheDir.cliArgument}=<directory>'."
            )
        }
    }
    put(COMPILATION_SCHEME, compilationScheme)
    put(SPLIT_FORCE_LINK_CACHE_PACKAGES, arguments.splitForceLinkCachePackages.toList())

    arguments.externalDependencies?.let { put(EXTERNAL_DEPENDENCIES, it) }
    putIfNotNull(LLVM_VARIANT, when (val variant = arguments.llvmVariant) {
        "user" -> LlvmVariant.User
        "dev" -> LlvmVariant.Dev
        "dev-with-asserts" -> LlvmVariant.DevWithAsserts
        null -> null
        else -> {
            val file = Path(variant)
            if (!file.exists()) {
                report(KONAN_ARGUMENT_ERROR, "`-Xllvm-variant` should be `user`, `dev` or an absolute path. Got: $variant")
                null
            } else {
                LlvmVariant.Custom(file)
            }
        }
    })
    putIfNotNull(RUNTIME_LOGS, arguments.runtimeLogs)
    arguments.testDumpOutputPath?.let { put(TEST_DUMP_OUTPUT_PATH, it) }

    setupPartialLinkageConfig(arguments, KONAN_ARGUMENT_ERROR)

    put(OMIT_FRAMEWORK_BINARY, arguments.omitFrameworkBinary)
    putIfNotNull(COMPILE_FROM_BITCODE, parseCompileFromBitcode(arguments, this@setupFromArguments, outputKind))
    putIfNotNull(SERIALIZED_DEPENDENCIES, parseSerializedDependencies(arguments, this@setupFromArguments))
    putIfNotNull(SAVE_DEPENDENCIES_PATH, arguments.saveDependenciesPath)
    putIfNotNull(SAVE_LLVM_IR_DIRECTORY, arguments.saveLlvmIrDirectory)

    putIfNotNull(LLVM_MODULE_PASSES, arguments.llvmModulePasses)
    putIfNotNull(LLVM_LTO_PASSES, arguments.llvmLTOPasses)

    get(BinaryOptions.globalDataLazyInit)?.let {
        if (!it) {
            report(KONAN_ARGUMENT_ERROR, "Eager Global Data initialization is no longer supported")
        } else {
            report(KONAN_ARGUMENT_STRONG_WARNING, "Binary option globalDataLazyInit is deprecated and will be removed in a future release")
        }
    }
}

private fun CompilerConfiguration.reportSplitCompilationAvailability(target: KonanTarget) {
    if (target.family.isAppleFamily) {
        report(KONAN_ARGUMENT_WARNING, "Split compilation is an experimental feature, available only on Darwin platforms, the final artifact may not work as expected.")
    } else {
        report(KONAN_ARGUMENT_ERROR, "Split compilation is an experimental feature available only on Darwin platforms.")
    }
}

internal fun CompilerConfiguration.setupCommonOptionsForCaches(config: NativeSecondStageCompilationConfig) = with(NativeConfigurationKeys) {
    konanTarget = config.target.toString()
    put(DEBUG, config.debug)
    put(OPTIMIZATION, config.optimizationsEnabled)
    put(ENABLE_ASSERTIONS, config.assertsEnabled)
    put(BinaryOptions.enableReleaseBinaryCache, config.enableReleaseBinaryCache)
    config.configuration.phaseConfig?.let { phaseConfig = it }
    put(COMPILATION_SCHEME, config.compilationScheme)
    setupPartialLinkageConfig(config.configuration.partialLinkageConfig)
    putIfNotNull(EXTERNAL_DEPENDENCIES, config.externalDependenciesFile?.absolutePathString())
    put(PROPERTY_LAZY_INITIALIZATION, config.propertyLazyInitialization)
    put(BinaryOptions.genericSafeCasts, config.genericSafeCasts)
    put(BinaryOptions.stripDebugInfoFromNativeLibs, !config.useDebugInfoInNativeLibs)
    put(ALLOCATION_MODE, config.allocationMode)
    put(BinaryOptions.gc, config.gc)
    put(BinaryOptions.gcSchedulerType, config.gcSchedulerType)
    put(BinaryOptions.runtimeAssertionsMode, config.runtimeAssertsMode)
    put(BinaryOptions.swiftExport, config.swiftExport)
    put(CommonConfigurationKeys.PARALLEL_BACKEND_THREADS, config.threadsCount)
    putIfNotNull(KONAN_DATA_DIR, config.distribution.localKonanDir.absolutePath)
    putIfNotNull(BinaryOptions.minidumpLocation, config.minidumpLocation)
    putIfNotNull(BinaryOptions.macabi, config.macabi)
    putIfNotNull(BinaryOptions.cCallMode, config.cCallMode)
    put(BinaryOptions.latin1Strings, config.latin1Strings)
    put(BinaryOptions.stackProtector, config.stackProtectorMode)
    putIfNotNull(BinaryOptions.sanitizer, config.sanitizer)
    put(BinaryOptions.disableMmap, config.disableMmap)
    put(BinaryOptions.gcMarkSingleThreaded, config.gcMarkSingleThreaded)
    put(BinaryOptions.fixedBlockPageSize, config.fixedBlockPageSize)
    put(BinaryOptions.pagedAllocator, config.pagedAllocator)
    put(BinaryOptions.concurrentWeakSweep, config.concurrentWeakSweep)
    put(BinaryOptions.checkStateAtExternalCalls, config.checkStateAtExternalCalls)
    putIfNotNull(RUNTIME_LOGS, config.configuration.runtimeLogs)
    putIfNotNull(COMPILATION_SCHEME, config.configuration.compilationScheme)
}

private fun Array<String>?.toNonNullList() = this?.asList().orEmpty()

private fun selectFrameworkType(
        configuration: CompilerConfiguration,
        arguments: K2NativeCompilerArguments,
        outputKind: CompilerOutputKind
): Boolean {
    return if (outputKind != CompilerOutputKind.FRAMEWORK && arguments.staticFramework) {
        configuration.report(
                KONAN_ARGUMENT_STRONG_WARNING,
                "'${K2NativeCompilerArguments::staticFramework.cliArgument}' is only supported when producing frameworks, " +
                        "but the compiler is producing ${outputKind.name.lowercase()}"
        )
        false
    } else {
        arguments.staticFramework
    }
}

private fun parsePreLinkCachesValue(
        configuration: CompilerConfiguration,
        value: String?
): Boolean? = when (value) {
    "enable" -> true
    "disable" -> false
    null -> null
    else -> {
        configuration.report(KONAN_ARGUMENT_ERROR, "Unsupported `-Xpre-link-caches` value: $value. Possible values are 'enable'/'disable'")
        null
    }
}

private fun parseCachedLibraries(
        arguments: K2NativeCompilerArguments,
        configuration: CompilerConfiguration
): Map<String, String> = arguments.cachedLibraries.asList().mapNotNull {
    val libraryAndCache = it.split(",")
    if (libraryAndCache.size != 2) {
        configuration.report(
                KONAN_ARGUMENT_ERROR,
                "incorrect ${K2NativeCompilerArguments::cachedLibraries.cliArgument} format: expected '<library>,<cache>', got '$it'"
        )
        null
    } else {
        libraryAndCache[0] to libraryAndCache[1]
    }
}.toMap()

private fun parseBackendThreads(stringValue: String): Int {
    val value = stringValue.toIntOrNull()
            ?: throw KonanCompilationException("Cannot parse -Xbackend-threads value: \"$stringValue\". Please use an integer number")
    if (value < 0)
        throw KonanCompilationException("-Xbackend-threads value cannot be negative")
    return value
}

private fun parseDebugPrefixMap(
        arguments: K2NativeCompilerArguments,
        configuration: CompilerConfiguration
): Map<String, String> = arguments.debugPrefixMap.asList().mapNotNull {
    val libraryAndCache = it.split("=")
    if (libraryAndCache.size != 2) {
        configuration.report(KONAN_ARGUMENT_ERROR, "incorrect debug prefix map format: expected '<old>=<new>', got '$it'")
        null
    } else {
        libraryAndCache[0] to libraryAndCache[1]
    }
}.toMap()

private fun <T : Any> CompilerConfiguration.put(binaryOptionWithValue: BinaryOptionWithValue<T>) {
    this.put(binaryOptionWithValue.compilerConfigurationKey, binaryOptionWithValue.value)
}

fun parseBinaryOptions(
        arguments: K2NativeCompilerArguments,
        configuration: CompilerConfiguration
): List<BinaryOptionWithValue<*>> = parseBinaryOptions(
        arguments.binaryOptions,
        reportWarning = { configuration.report(KONAN_ARGUMENT_STRONG_WARNING, it) },
        reportError = { configuration.report(KONAN_ARGUMENT_ERROR, it) },
)

private fun parseOverrideKonanProperties(
        arguments: K2NativeCompilerArguments,
        configuration: CompilerConfiguration
): Map<String, String>? = parseKeyValuePairs(arguments.overrideKonanProperties, configuration)

private fun parseKeyValuePairs(
        argumentValue: Array<String>?,
        configuration: CompilerConfiguration
): Map<String, String>? = argumentValue?.mapNotNull {
    val keyValueSeparatorIndex = it.indexOf('=')
    if (keyValueSeparatorIndex > 0) {
        it.substringBefore('=') to it.substringAfter('=')
    } else {
        configuration.report(KONAN_ARGUMENT_ERROR, "incorrect property format: expected '<key>=<value>', got '$it'")
        null
    }
}?.toMap()

private fun parseSerializedDependencies(
        arguments: K2NativeCompilerArguments,
        configuration: CompilerConfiguration
): String? {
    if (!arguments.serializedDependencies.isNullOrEmpty() && arguments.compileFromBitcode.isNullOrEmpty()) {
        configuration.report(KONAN_ARGUMENT_STRONG_WARNING,
                "Providing serialized dependencies only works in conjunction with a bitcode file to compile.")
    }
    return arguments.serializedDependencies
}

private fun parseCompileFromBitcode(
        arguments: K2NativeCompilerArguments,
        configuration: CompilerConfiguration,
        outputKind: CompilerOutputKind,
): String? {
    if (!arguments.compileFromBitcode.isNullOrEmpty() && !outputKind.involvesBitcodeGeneration) {
        configuration.report(KONAN_ARGUMENT_ERROR,
                "Compilation from bitcode is not available when producing ${outputKind.visibleName}")
    }
    return arguments.compileFromBitcode
}
