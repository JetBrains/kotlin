/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import com.google.common.base.StandardSystemProperty
import org.jetbrains.kotlin.backend.common.KlibDAG
import llvm.LLVMRelocMode
import org.jetbrains.kotlin.backend.common.buildKlibDAG
import org.jetbrains.kotlin.backend.common.reportIrLinkerErrorAndInterruptCompilation
import org.jetbrains.kotlin.backend.konan.ir.BridgesPolicy
import org.jetbrains.kotlin.backend.konan.library.createSignatureExtractorForKotlinNative
import org.jetbrains.kotlin.backend.konan.library.deserialize
import org.jetbrains.kotlin.backend.konan.llvm.LlvmTargetSpec
import org.jetbrains.kotlin.backend.konan.objcexport.ObjCEntryPoints
import org.jetbrains.kotlin.backend.konan.objcexport.readObjCEntryPoints
import org.jetbrains.kotlin.backend.konan.serialization.PartialCacheInfo
import org.jetbrains.kotlin.backend.konan.serialization.PartialLinkageIssueCollector
import org.jetbrains.kotlin.backend.konan.serialization.loadNativeKlibs
import org.jetbrains.kotlin.backend.konan.util.reportCompilationErrorAndThrow
import org.jetbrains.kotlin.backend.konan.util.systemCacheRootDirectory
import org.jetbrains.kotlin.backend.konan.util.toObsoleteKind
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.config.nativeBinaryOptions.*
import org.jetbrains.kotlin.config.nativeBinaryOptions.SanitizerKind
import org.jetbrains.kotlin.config.nativeBinaryOptions.UnitSuspendFunctionObjCExport
import org.jetbrains.kotlin.io.readProperties
import org.jetbrains.kotlin.konan.config.*
import org.jetbrains.kotlin.konan.library.isExplicitlySpecifiedByUserInCLIArgument
import org.jetbrains.kotlin.konan.target.*
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.utils.KotlinNativePaths
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.*
import kotlin.io.path.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.name

private const val GENERIC_TARGET_CPU: String = "generic"

class NativeSecondStageCompilationConfig(override val configuration: CompilerConfiguration) : NativeCompilationConfig {
    /**
     * Determine if we compile for iOS target with Mac ABI (Catalyst).
     * Avoid using this property if possible. Instead, use [TargetTriple.isMacabi] as it is more direct.
     */
    val macabi: Boolean = run {
        val macabi = configuration.getBoolean(BinaryOptions.macabi)
        // We can't access `target` property due to circular dependency.
        val target = configuration.konanTarget
        if (macabi && target !in setOf("ios_simulator_arm64", "ios_x64")) {
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "macabi is only supported for iosArm64 target")
            false
        } else macabi
    }

    val llvmTargetTriple: String by lazy {
        val configurables = platform.configurables
        val triple = when {
            configurables is AppleConfigurables -> platform.targetTriple.withOSVersion(configurables.osVersionMin)
            else -> platform.targetTriple
        }
        triple.toString()
    }

    val llvmTargetSpec: LlvmTargetSpec by lazy {
        val cpuModel: String = run {
            val target = target
            val configurables = platform.configurables
            configurables.targetCpu ?: GENERIC_TARGET_CPU.also {
                configuration.report(
                        NativeBackendDiagnostics.LLVM_WARNING,
                        "targetCpu for target $target was not set. Targeting `$GENERIC_TARGET_CPU` cpu."
                )
            }
        }
        val cpuFeatures: String = platform.configurables.targetCpuFeatures.orEmpty()
        val relocMode: LLVMRelocMode = getCurrentRelocationModeFrom(platform.configurables).toLLVMRelocMode()
        LlvmTargetSpec(
                targetTriple = llvmTargetTriple,
                cpuModel = cpuModel,
                cpuFeatures = cpuFeatures,
                relocMode = relocMode,
        )
    }

    internal val linkerOutputKind: LinkerOutputKind by lazy {
        when (produce) {
            CompilerOutputKind.FRAMEWORK if produceStaticFramework -> LinkerOutputKind.STATIC_LIBRARY
            CompilerOutputKind.FRAMEWORK if !produceStaticFramework -> LinkerOutputKind.DYNAMIC_LIBRARY
            CompilerOutputKind.TEST_BUNDLE,
            CompilerOutputKind.DYNAMIC_CACHE,
            CompilerOutputKind.DYNAMIC -> LinkerOutputKind.DYNAMIC_LIBRARY
            CompilerOutputKind.STATIC_CACHE,
            CompilerOutputKind.STATIC -> LinkerOutputKind.STATIC_LIBRARY
            CompilerOutputKind.PROGRAM -> run {
                if (target.supportsNativeActivity()) {
                    val configuration = configuration
                    val androidProgramType = configuration[BinaryOptions.androidProgramType] ?: AndroidProgramType.Default
                    return@run when (androidProgramType) {
                        AndroidProgramType.Standalone -> LinkerOutputKind.EXECUTABLE
                        AndroidProgramType.NativeActivity -> LinkerOutputKind.DYNAMIC_LIBRARY
                    }
                }
                LinkerOutputKind.EXECUTABLE
            }
            else -> TODO("$produce should not reach native linker stage")
        }
    }

    internal val distribution = run {
        val overridenProperties = mutableMapOf<String, String>().apply {
            if (macabi) {
                val target = configuration.konanTarget
                // Overriding properties is a bit better alternative than
                // Tracking all usages of `configurables` in code and making adjustments on call-site.
                // Still ugly, of course.
                when (target) {
                    "ios_x64" -> {
                        put("targetTriple.$target", "x86_64-apple-ios-macabi")
                        put("targetSysRoot.$target", "\$targetSysRoot.macos_x64")
                    }
                    "ios_simulator_arm64" -> {
                        // macabi implies usage of macOS sysroot.
                        put("targetTriple.$target", "arm64-apple-ios-macabi")
                        put("targetSysRoot.$target", "\$targetSysRoot.macos_arm64")
                    }
                }
            }
            configuration[NativeConfigurationKeys.OVERRIDE_KONAN_PROPERTIES]?.let(this::putAll)
            configuration.llvmVariant?.getKonanPropertiesEntry()?.let { [key, value] ->
                put(key, value)
            }
        }

        Distribution(
                configuration.konanHome ?: KotlinNativePaths.homePath.absolutePath,
                false,
                configuration.runtimeFile,
                overridenProperties,
                configuration.konanDataDir,
                externalTargets = listOfNotNull(configuration.customSdk?.description),
        )
    }

    private val platformManager = PlatformManager(distribution)
    internal val targetManager = platformManager.targetManager(configuration.konanTarget)
    override val target = targetManager.target

    internal val phaseConfig = configuration.phaseConfig!!

    // See https://youtrack.jetbrains.com/issue/KT-67692.
    val useLlvmOpaquePointers = true

    /**
     * The instruction selector used when generating machine code from LLVM bitcode.
     */
    val instructionSelector: LlvmInstructionSelector by lazy {
        resolveInstructionSelector(
                requestedSelector = configuration.instructionSelector,
                target = target,
                targetTriple = platform.targetTriple,
                defaultSelectorName = platform.configurables.llvmInstructionSelector,
                onWarning = { message -> configuration.report(CliDiagnostics.KONAN_ARGUMENT_WARNING, message) },
        )
    }
    private val defaultInstructionSelector by lazy {
        resolveInstructionSelector(
                requestedSelector = null,
                target = target,
                targetTriple = platform.targetTriple,
                defaultSelectorName = platform.configurables.llvmInstructionSelector,
                onWarning = { },
        )
    }

    // TODO: debug info generation mode and debug/release variant selection probably requires some refactoring.
    val debug: Boolean get() = configuration.debug
    private val defaultLightDebug = target.family.isAppleFamily // Default is true for Apple targets.
    val lightDebug: Boolean = configuration[NativeConfigurationKeys.LIGHT_DEBUG] ?: defaultLightDebug
    val generateDebugTrampoline = debug && configuration.generateDebugTrampoline
    val optimizationsEnabled = configuration.optimization

    private val defaultSmallBinary = !debug && target.needSmallBinary()
    val smallBinary: Boolean = run {
        val explicit = configuration.get(BinaryOptions.smallBinary)
        if (debug) {
            if (explicit == true) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_WARNING, "smallBinary is not compatible with debug, and will be ignored")
            }
            return@run false
        }
        explicit ?: defaultSmallBinary
    }
    val inlineForPerformance get() = !debug && !smallBinary

    // The Gradle plugin enables assertions for debuggable binaries, and the distribution caches are built accordingly.
    val defaultAsserts = !optimizationsEnabled
    val assertsEnabled = configuration.enableAssertions

    val sanitizer = configuration.get(BinaryOptions.sanitizer)?.takeIf {
        when {
            it != SanitizerKind.THREAD -> "${it.name} sanitizer is not supported yet"
            produce == CompilerOutputKind.STATIC -> "${it.name} sanitizer is unsupported for static library"
            produce == CompilerOutputKind.FRAMEWORK && produceStaticFramework -> "${it.name} sanitizer is unsupported for static framework"
            it.toObsoleteKind() !in target.supportedSanitizers() -> "${it.name} sanitizer is unsupported on ${target.name}"
            else -> null
        }?.let { message ->
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, message)
            return@takeIf false
        }
        return@takeIf true
    }

    private val defaultGC get() = GC.CONCURRENT_MARK_AND_SWEEP
    val gc: GC
        get() = configuration.get(BinaryOptions.gc) ?: defaultGC
    val runtimeAssertsMode: RuntimeAssertsMode get() = configuration.get(BinaryOptions.runtimeAssertionsMode) ?: RuntimeAssertsMode.IGNORE
    val checkStateAtExternalCalls: Boolean get() = configuration.get(BinaryOptions.checkStateAtExternalCalls) ?: false
    private val defaultDisableMmap get() = !target.supportsMmap() || !pagedAllocator
    val disableMmap: Boolean by lazy {
        when (configuration.get(BinaryOptions.disableMmap)) {
            null -> defaultDisableMmap
            true -> true
            false -> {
                if (!target.supportsMmap()) {
                    configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "The target '$target' does not support mmap/munmap")
                    true
                } else {
                    false
                }
            }
        }
    }
    val mmapTag: UByte by lazy {
        configuration.get(BinaryOptions.mmapTag)?.let {
            if (it > 255U) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_ERROR, "mmap tag must be between 1 and 255")
            }
            it.toUByte()
        } ?: 246U // doesn't seem to be used in the wild.
    }
    val packFields: Boolean by lazy {
        configuration.get(BinaryOptions.packFields)?.let {
            if (!it) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "Disabling field packing optimization is deprecated.")
            }
            it
        } ?: true
    }

    val runtimeLogsEnabled: Boolean by lazy {
        configuration.runtimeLogs != null
    }

    val runtimeLogs: Map<LoggingTag, LoggingLevel> by lazy {
        val default = LoggingTag.entries.associateWith { LoggingLevel.None }

        val cfgString = configuration.runtimeLogs ?: return@lazy default

        fun <T> error(message: String): T? {
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "$message. No logging will be performed.")
            return null
        }

        fun parseSingleTagLevel(tagLevel: String): Pair<LoggingTag, LoggingLevel>? {
            val parts = tagLevel.split("=")
            val tagStr = parts[0]
            val tag = tagStr.let {
                LoggingTag.parse(it) ?: error("Failed to parse log tag at \"$tagStr\"")
            }
            val levelStr = parts.getOrNull(1) ?: error("Failed to parse log tag-level pair at \"$tagLevel\"")
            val level = parts.getOrNull(1)?.let {
                LoggingLevel.parse(it) ?: error("Failed to parse log level at \"$levelStr\"")
            }
            if (level == LoggingLevel.None) return error("Invalid log level: \"$levelStr\"")
            return tag?.let { t -> level?.let { l -> Pair(t, l) } }
        }

        val configured = cfgString.split(",").map { parseSingleTagLevel(it) ?: return@lazy default }
        default + configured
    }


    val suspendFunctionsFromAnyThreadFromObjC: Boolean by lazy {
        configuration.get(BinaryOptions.objcExportSuspendFunctionLaunchThreadRestriction) !=
                ObjCExportSuspendFunctionLaunchThreadRestriction.MAIN
    }

    val sourceInfoType: SourceInfoType
        get() = configuration.get(BinaryOptions.sourceInfoType)
                ?: SourceInfoType.CORESYMBOLICATION.takeIf { debug && target.supportsCoreSymbolication() }
                ?: SourceInfoType.NOOP

    val coreSymbolicationUseOnlyKotlinImage: Boolean
        get() = when (configuration.get(BinaryOptions.coreSymbolicationImageListType)) {
            null,
            CoreSymbolicationImageListType.ALL_LOADED -> false
            CoreSymbolicationImageListType.ONLY_KOTLIN -> true
        }

    val defaultGCSchedulerType
        get() =
            when (gc) {
                GC.NOOP -> GCSchedulerType.MANUAL
                else -> GCSchedulerType.ADAPTIVE
            }

    val gcSchedulerType: GCSchedulerType by lazy {
        val arg = configuration.get(BinaryOptions.gcSchedulerType) ?: defaultGCSchedulerType
        arg.deprecatedWithReplacement?.let { replacement ->
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_WARNING, "Binary option gcSchedulerType=$arg is deprecated. Use gcSchedulerType=$replacement instead")
            replacement
        } ?: arg
    }

    private val defaultGcMarkSingleThreaded get() = target.prefersSingleThreadedMark() && gc == GC.PARALLEL_MARK_CONCURRENT_SWEEP

    val gcMarkSingleThreaded: Boolean by lazy {
        configuration.get(BinaryOptions.gcMarkSingleThreaded) ?: defaultGcMarkSingleThreaded
    }

    private val defaultFixedBlockPageSize: UInt get() = 128u

    val fixedBlockPageSize: UInt
        get() = configuration.get(BinaryOptions.fixedBlockPageSize) ?: defaultFixedBlockPageSize

    private val defaultConcurrentWeakSweep = true
    val concurrentWeakSweep: Boolean
        get() = configuration.get(BinaryOptions.concurrentWeakSweep) ?: defaultConcurrentWeakSweep

    val concurrentMarkMaxIterations: UInt
        get() = configuration.get(BinaryOptions.concurrentMarkMaxIterations) ?: 100U

    val gcMutatorsCooperate: Boolean by lazy {
        val mutatorsCooperate = configuration.get(BinaryOptions.gcMutatorsCooperate)
        if (gcMarkSingleThreaded) {
            if (mutatorsCooperate == true) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING,
                        "Mutators cooperation is not supported during single threaded mark")
            }
            false
        } else if (gc == GC.CONCURRENT_MARK_AND_SWEEP) {
            if (mutatorsCooperate == true) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING,
                        "Mutators cooperation is not yet supported in CMS GC")
            }
            false
        } else {
            mutatorsCooperate ?: true
        }
    }

    val auxGCThreads: UInt by lazy {
        val auxGCThreads = configuration.get(BinaryOptions.auxGCThreads)
        if (gcMarkSingleThreaded) {
            if (auxGCThreads != null && auxGCThreads != 0U) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING,
                        "Auxiliary GC workers are not supported during single threaded mark")
            }
            0U
        } else {
            auxGCThreads ?: 0U
        }
    }

    val needCompilerVerification: Boolean
        get() = configuration[NativeConfigurationKeys.VERIFY_COMPILER]
                ?: (optimizationsEnabled || !KotlinCompilerVersion.VERSION.isRelease())

    val appStateTracking: AppStateTracking by lazy {
        configuration.get(BinaryOptions.appStateTracking) ?: AppStateTracking.DISABLED
    }

    val objcDisposeOnMain: Boolean by lazy {
        configuration.get(BinaryOptions.objcDisposeOnMain) ?: true
    }

    val objcDisposeWithRunLoop: Boolean by lazy {
        configuration.get(BinaryOptions.objcDisposeWithRunLoop) ?: true
    }

    val objcEntryPoints: ObjCEntryPoints by lazy {
        configuration
                .get(BinaryOptions.objcExportEntryPointsPath)
                ?.let { Path(it).readObjCEntryPoints() }
                ?: ObjCEntryPoints.ALL
    }

    /**
     * Path to store ObjC selector to Kotlin signature mapping
     */
    val dumpObjcSelectorToSignatureMapping: String? by lazy {
        configuration.get(BinaryOptions.dumpObjcSelectorToSignatureMapping)
    }

    val enableSafepointSignposts: Boolean = configuration.get(BinaryOptions.enableSafepointSignposts)?.also {
        if (it && !target.supportsSignposts) {
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "Signposts are not available on $target. The setting will have no effect.")
        }
    } ?: false // Disabled by default because of KT-68928

    val defaultForceNativeThreadStateForFunctions: Set<String> = setOf(
            "org_jetbrains_skia_DirectContext__1nFlushAndSubmit", // KT-75895, KT-79384
            "org_jetbrains_skia_Canvas__1nDrawPicture", // KT-84768, KT-79384
    )

    val forceNativeThreadStateForFunctions: Set<String> =
            configuration.get(BinaryOptions.forceNativeThreadStateForFunctions)?.toSet()
                    ?: defaultForceNativeThreadStateForFunctions

    private val defaultGenericSafeCasts = !optimizationsEnabled // For now disabled in -opt due to performance penalty.
    val genericSafeCasts: Boolean by lazy {
        configuration.get(BinaryOptions.genericSafeCasts)
                ?: defaultGenericSafeCasts
    }

    val canonicalizeNaNsInEquality: Boolean = configuration.get(BinaryOptions.canonicalizeNaNsInEquality) ?: true

    internal val defaultPagedAllocator: Boolean get() = sanitizer == null

    val pagedAllocator: Boolean by lazy {
        configuration.get(BinaryOptions.pagedAllocator) ?: defaultPagedAllocator
    }

    internal val bridgesPolicy: BridgesPolicy by lazy {
        if (genericSafeCasts) BridgesPolicy.BOX_UNBOX_CASTS else BridgesPolicy.BOX_UNBOX_ONLY
    }

    val llvmModulePasses: String? by lazy {
        configuration.llvmModulePasses
    }

    val llvmLTOPasses: String? by lazy {
        configuration.llvmLtoPasses
    }

    val preCodegenInlineThreshold: UInt by lazy {
        configuration.get(BinaryOptions.preCodegenInlineThreshold) ?: 0U
    }

    // Only supported for Apple targets.
    private val defaultEnableDebugTransparentStepping get() = target.family.isAppleFamily
    val enableDebugTransparentStepping: Boolean
        get() = defaultEnableDebugTransparentStepping && (configuration.get(BinaryOptions.enableDebugTransparentStepping) ?: true)

    private val defaultLatin1Strings = false
    val latin1Strings: Boolean
        get() = configuration.get(BinaryOptions.latin1Strings) ?: defaultLatin1Strings

    private val defaultPerFileCacheForStdlib = true
    val perFileCacheForStdlib: Boolean
        get() = configuration.get(BinaryOptions.perFileCacheForStdlib) ?: defaultPerFileCacheForStdlib

    val batchedCacheBuild: Boolean
        get() = configuration.get(BinaryOptions.batchedCacheBuild) ?: true

    init {
        platformManager.checkCanProduce(produce, target)
    }

    val platform by lazy {
        platformManager.platform(target).apply {
            if (configuration.checkDependencies) {
                downloadDependencies()
            }
        }
    }

    private val sdkExtension: NativeSdkExtension? by lazy { configuration.customSdk?.createExtension() }

    internal val sdkTargetAbi: TargetAbi? by lazy { sdkExtension?.createTargetAbi(configuration.customSdk!!) }

    internal val linker: LinkerFlags by lazy { sdkExtension?.createLinker(configuration.customSdk!!, platform) ?: platform.linker }

    internal val clang by lazy { platform.clang }

    val compileCStubsWithTargetSysRoot: Boolean
        get() = configuration.get(BinaryOptions.compileCStubsWithTargetSysRoot) ?: false

    internal val clangForCStubs: ClangArgs
        get() = if (compileCStubsWithTargetSysRoot) clang else platform.clangForCStubs

    internal val produceStaticFramework get() = configuration.staticFramework

    override val loadedKlibs = loadNativeKlibs(configuration, target)

    internal val klibDag: KlibDAG = run {
        configuration.serializedKlibDag?.deserialize(
                librariesUsedInCurrentCompilation = loadedKlibs.all,
                onError = configuration::reportIrLinkerErrorAndInterruptCompilation,
        ) ?: configuration.buildKlibDAG(
                libraries = loadedKlibs.all,
                createSignaturesExtractor = ::createSignatureExtractorForKotlinNative,
                isRoot = {
                    // SDK providers are referenced by their contract, not by a regular imported IR signature.
                    it.isExplicitlySpecifiedByUserInCLIArgument || (configuration.customSdk != null && it.hasSdkFunctions)
                },
        )
    }

    internal val externalDependenciesFile = configuration.externalDependencies?.let(::Path)

    val fullExportedNamePrefix: String
        get() = configuration.fullExportedNamePrefix ?: implicitModuleName

    override val moduleId: String
        get() = configuration.moduleName ?: implicitModuleName

    private val defaultAllocationMode
        get() = AllocationMode.CUSTOM

    val allocationMode by lazy {
        (configuration.allocationMode ?: defaultAllocationMode).also {
            if (it == AllocationMode.CUSTOM && sanitizer != null && pagedAllocator) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "Sanitizers are not useful with the paged allocator")
            }
        }
    }

    val minidumpLocation by lazy {
        configuration.get(BinaryOptions.minidumpLocation)
    }

    val minidumpOnSIGTERM by lazy {
        configuration.get(BinaryOptions.minidumpOnSIGTERM)?.let {
            if (it && minidumpLocation == null) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "Minidump location is not defined")
                false
            } else it
        } ?: false
    }

    val swiftExport by lazy {
        configuration.get(BinaryOptions.swiftExport)?.let {
            if (it && !target.supportsObjcInterop()) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "Swift Export cannot be enabled on $target that does not have objc interop")
                false
            } else it
        } ?: false
    }

    // Escape analysis can mark certain objects as non-escaping even if they can't e allocated on stack.
    // When this flag is set to `true`, such objects lifetime will be forced into "global", making them proper escaping heap objects.
    // When set to `false`, the objects will still be allocated on heap, but considered "local" othervise,
    // possibly creating heap->stack references.
    // Currently, disabling this safeguard is not compatible with CMS GC.
    // Moreover, it may lead to crashes in memory dumper due to similar reasons.
    // See:
    // KT-75317 Kotlin/Native: segfault in kotlin::gc::Mark
    // KT-85811 K/N: FirNativeGCTestGenerated.testMemoryDump fails
    // KT-69731 Kotlin/Native: handle heap-allocated non-escaping objects with CMS
    val escapeAnalysisPropagateExiledToHeapObjects by lazy {
        val propagateExiledToHeapObjects = configuration.get(BinaryOptions.escapeAnalysisPropagateExiledToHeapObjects)?.also {
            if (!it && gc == GC.CONCURRENT_MARK_AND_SWEEP) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "CMS GC requires escapeAnalysisPropagateExiledToHeapObjects=true")
            }
        } ?: true
        if (!propagateExiledToHeapObjects && compressedRefs) {
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "Compressed references require escapeAnalysisPropagateExiledToHeapObjects=true")
            true
        } else {
            propagateExiledToHeapObjects
        }
    }

    val compressedRefs: Boolean by lazy {
        val compressedRefs = configuration.get(BinaryOptions.compressedRefs) ?: false
        if (compressedRefs && (target.pointerBits() != 64 || !target.supportsMmap() || gc != GC.CONCURRENT_MARK_AND_SWEEP || allocationMode != AllocationMode.CUSTOM || produce == CompilerOutputKind.DYNAMIC_CACHE)) {
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "Compressed references require a 64-bit target with mmap, CMS GC and the custom allocator, and are not supported for dynamic caches")
            false
        } else if (compressedRefs && disableMmap) {
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "Compressed references require 'disableMmap=false'. The 'pagedAllocator=false' option disables mmap by default.")
            false
        } else {
            compressedRefs
        }
    }

    val enableReleaseBinaryCache: Boolean
        get() = configuration.get(BinaryOptions.enableReleaseBinaryCache) ?: false

    // Intentionally optimize in debug mode only. See `RuntimeLinkageStrategy`.
    private val defaultRuntimeLinkageStrategy
        get() = if (debug) RuntimeLinkageStrategy.Optimize else RuntimeLinkageStrategy.Raw
    internal val runtimeLinkageStrategy: RuntimeLinkageStrategy by lazy {
        configuration.get(BinaryOptions.linkRuntime) ?: defaultRuntimeLinkageStrategy
    }

    override val manifestProperties: Properties? = configuration.konanManifestAddend?.let {
        Path(it).readProperties()
    }

    private val defaultPropertyLazyInitialization = true
    internal val propertyLazyInitialization: Boolean
        get() = configuration[NativeConfigurationKeys.PROPERTY_LAZY_INITIALIZATION]?.also {
            if (!it) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING, "Eager property initialization is deprecated")
            }
        } ?: defaultPropertyLazyInitialization

    internal val entryPointName: String by lazy {
        if (target.supportsNativeActivity()) {
            val androidProgramType = configuration.get(BinaryOptions.androidProgramType)
                    ?: AndroidProgramType.Default
            val konanMainOverride = androidProgramType.konanMainOverride
            if (konanMainOverride != null) {
                return@lazy konanMainOverride
            }
        }
        "Konan_main"
    }

    internal val testDumpFile: Path? = configuration.testDumpOutputPath?.let(::Path)

    internal val useDebugInfoInNativeLibs = configuration.get(BinaryOptions.stripDebugInfoFromNativeLibs) == false

    /**
     * Accumulates the partial linkage issues reported during this compilation. When a cache is built, the issues
     * are stored in it, so that they can be replayed by the compilations that reuse the cached code (see KT-78253).
     */
    internal val partialLinkageIssues = PartialLinkageIssueCollector()

    internal val additionalCacheFlags by lazy { platformManager.loader(target).additionalCacheFlags }

    internal val threadsCount = configuration.get(CommonConfigurationKeys.PARALLEL_BACKEND_THREADS) ?: 1

    val stackProtectorMode = configuration.get(BinaryOptions.stackProtector)?.let {
        if (it != StackProtectorMode.NO && !target.supportsStackProtector()) {
            configuration.reportCompilationErrorAndThrow("The target '$target' does not support the stack protector")
            null
        } else it
    } ?: StackProtectorMode.NO

    // By default use the new C++ passes.
    val runLLVMPassesInCompiler = configuration.get(BinaryOptions.runLLVMPassesInCompiler) ?: false

    /**
     * The options passed to the cache builds, which also make up the cache flavor. [CacheBuildOptions] checks that each option
     * affecting the cache flavor is declared here. Every option is declared with its resulting and default values; the options
     * which are only propagated to the cache builds are passed as is and don't change the cache flavor.
     */
    internal val cacheBuildOptions = CacheBuildOptions(configuration, target, debug, optimizationsEnabled) {
        option(NativeConfigurationKeys.CUSTOM_SDK, configuration.customSdk, default = null) { it.cacheFingerprint }
        option(BinaryOptions.perFileCacheForStdlib, perFileCacheForStdlib, defaultPerFileCacheForStdlib)
        option(NativeConfigurationKeys.PROPERTY_LAZY_INITIALIZATION, propertyLazyInitialization, defaultPropertyLazyInitialization)
        option(BinaryOptions.sanitizer, sanitizer, default = null)
        option(BinaryOptions.checkStateAtExternalCalls, checkStateAtExternalCalls, default = false)
        option(BinaryOptions.stackProtector, stackProtectorMode, StackProtectorMode.NO)
        option(BinaryOptions.genericSafeCasts, genericSafeCasts, defaultGenericSafeCasts)
        option(BinaryOptions.canonicalizeNaNsInEquality, canonicalizeNaNsInEquality, default = true)
        option(BinaryOptions.macabi, macabi, default = false)
        option(BinaryOptions.cCallMode, cCallMode, defaultCCallMode)
        option(BinaryOptions.latin1Strings, latin1Strings, defaultLatin1Strings)
        option(NativeConfigurationKeys.ENABLE_ASSERTIONS, assertsEnabled, defaultAsserts)
        option(NativeConfigurationKeys.DEBUG_INFO_VERSION, configuration.debugInfoVersion ?: 1, default = 1)
        // The location debug info is generated anyway with the full debug info.
        option(NativeConfigurationKeys.LIGHT_DEBUG, lightDebug.takeIf { !debug }, defaultLightDebug)
        option(NativeConfigurationKeys.GENERATE_DEBUG_TRAMPOLINE, generateDebugTrampoline, default = false)
        option(BinaryOptions.enableDebugTransparentStepping, enableDebugTransparentStepping, defaultEnableDebugTransparentStepping)
        option(BinaryOptions.smallBinary, smallBinary, defaultSmallBinary)
        option(BinaryOptions.packFields, packFields, default = true)
        // The specified value is used as is: the resulting one only differs by reporting a warning.
        option(
                BinaryOptions.escapeAnalysisPropagateExiledToHeapObjects,
                configuration.get(BinaryOptions.escapeAnalysisPropagateExiledToHeapObjects),
                default = true,
        )
        option(BinaryOptions.runLLVMPassesInCompiler, runLLVMPassesInCompiler, default = false)
        option(NativeConfigurationKeys.LLVM_MODULE_PASSES, llvmModulePasses, default = null)
        option(NativeConfigurationKeys.LLVM_LTO_PASSES, llvmLTOPasses, default = null)
        option(NativeConfigurationKeys.INSTRUCTION_SELECTOR, instructionSelector, defaultInstructionSelector)
        // The empty list means the options aren't overridden.
        option(NativeConfigurationKeys.OVERRIDE_CLANG_OPTIONS, configuration.overrideClangOptions.takeIf { it.isNotEmpty() }, default = null)
        option(BinaryOptions.swiftExport, swiftExport, default = false)
        option(BinaryOptions.stripDebugInfoFromNativeLibs, !useDebugInfoInNativeLibs, default = true)
        option(NativeConfigurationKeys.ALLOCATION_MODE, allocationMode, defaultAllocationMode)
        option(NativeConfigurationKeys.RUNTIME_FILE, configuration.runtimeFile, default = null)
        option(BinaryOptions.linkRuntime, runtimeLinkageStrategy, defaultRuntimeLinkageStrategy)
        option(BinaryOptions.gc, gc, defaultGC)
        option(BinaryOptions.gcSchedulerType, gcSchedulerType, defaultGCSchedulerType)
        option(BinaryOptions.runtimeAssertionsMode, runtimeAssertsMode, RuntimeAssertsMode.IGNORE)
        option(BinaryOptions.disableMmap, disableMmap, defaultDisableMmap)
        option(BinaryOptions.gcMarkSingleThreaded, gcMarkSingleThreaded, defaultGcMarkSingleThreaded)
        option(BinaryOptions.fixedBlockPageSize, fixedBlockPageSize, defaultFixedBlockPageSize)
        option(BinaryOptions.pagedAllocator, pagedAllocator, defaultPagedAllocator)
        option(BinaryOptions.concurrentWeakSweep, concurrentWeakSweep, defaultConcurrentWeakSweep)
        // Only whether the crash dumps are enabled matters for the caches, the location is used by the final binary.
        option(BinaryOptions.minidumpLocation, minidumpLocation, default = null) { "enabled" }
        // Only whether the logging is enabled matters for the caches, the levels are used by the final binary.
        option(NativeConfigurationKeys.RUNTIME_LOGS, configuration.runtimeLogs, default = null) { "enabled" }
        option(BinaryOptions.compressedRefs, compressedRefs, default = false)
    }

    private val systemCacheFlavorString = cacheBuildOptions.flavor("system") { it.affectsSystemFlavor }

    private val userCacheFlavorString = cacheBuildOptions.flavor("user-pl") { it.affectsUserFlavor }

    internal val systemCacheDirectory = Path(distribution.systemCacheRootDirectory.absolutePath).resolve(systemCacheFlavorString)

    private val autoCacheRootDirectory = configuration.autoCacheDir?.let {
        Path(it).apply {
            if (!isDirectory()) configuration.reportCompilationErrorAndThrow("auto cache directory $this is not found or is not a directory")
        }
    } ?: Path(distribution.systemCacheRootDirectory.absolutePath)
    internal val autoCacheDirectory = autoCacheRootDirectory.resolve(userCacheFlavorString)
    private val incrementalCacheRootDirectory = configuration.incrementalCacheDir?.let {
        Path(it).apply {
            if (!isDirectory()) configuration.reportCompilationErrorAndThrow("incremental cache directory $this is not found or is not a directory")
        }
    }
    internal val incrementalCacheDirectory = incrementalCacheRootDirectory?.resolve(userCacheFlavorString)
    internal val dumpBuiltCachesTo = configuration.dumpBuiltCachesTo

    internal val ignoreCacheReason = when {
        optimizationsEnabled && !enableReleaseBinaryCache -> "with global optimizations"
        else -> configuration.findOptionIncompatibleWithCaches()?.let { "with $it" }
    }

    internal var cacheSupport: CacheSupport = createCacheSupport()
        private set

    private fun createCacheSupport() = CacheSupport(
            configuration = configuration,
            klibDag = klibDag,
            ignoreCacheReason = ignoreCacheReason,
            systemCacheDirectory = systemCacheDirectory,
            autoCacheDirectory = autoCacheDirectory,
            incrementalCacheDirectory = incrementalCacheDirectory,
            target = target,
            produce = produce
    )

    internal fun reloadCacheSupport() {
        // Reuse KlibDag, do not build it once again.
        cacheSupport = createCacheSupport()
    }

    internal val cachedLibraries: CachedLibraries
        get() = cacheSupport.cachedLibraries

    internal val librariesToCache: Map<KotlinLibrary, PartialCacheInfo>
        get() = cacheSupport.librariesToCache

    internal val producePerFileCache
        get() = configuration.makePerFileCache

    /**
     * Emit object files from the in-memory LLVM module with the in-process code generator,
     * instead of serializing bitcode and compiling it with an external clang process.
     *
     * Inherited by the cache compilations spawned from this one (see
     * `org.jetbrains.kotlin.config.keys.generator.NativeConfigurationKeysContainer`.IN_PROCESS_OBJ_EMISSION cache policy),
     * so that dependency caches are emitted the same way as the final binary.
     */
    internal val inProcessObjEmission: Boolean
        get() = configuration.inProcessObjEmission

    private val implicitModuleName: String
        get() = cacheSupport.librariesToCache.values.singleOrNull()?.let {
            if (producePerFileCache)
                CachedLibraries.getPerFileCachedLibraryName(it.klib)
            else
                CachedLibraries.getCachedLibraryName(it.klib)
        }
                ?: Path(outputPath).name

    /**
     * Do not compile binary when compiling framework.
     * This is useful when user care only about framework's interface.
     */
    internal val omitFrameworkBinary: Boolean by lazy {
        configuration.omitFrameworkBinary.also {
            if (it && produce != CompilerOutputKind.FRAMEWORK) {
                configuration.report(CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING,
                        "Trying to disable framework binary compilation when producing ${produce.name.lowercase()} is meaningless.")
            }
        }
    }

    /**
     * Continue from bitcode. Skips the frontend and codegen phase of the compiler
     * and instead reads the provided bitcode file.
     * This option can be used for continuing the compilation from a previous invocation.
     */
    internal val compileFromBitcode: String? by lazy {
        configuration.compileFromBitcode
    }

    /**
     * Path to serialized dependencies to use for bitcode compilation.
     */
    internal val readSerializedDependencies: String? by lazy {
        configuration.serializedDependencies
    }

    /**
     * Path to store backend dependency information.
     */
    internal val writeSerializedDependencies: String? by lazy {
        configuration.saveDependenciesPath
    }

    /**
     * Directory to store LLVM IR from -Xsave-llvm-ir-after.
     */
    internal val saveLlvmIrDirectory: java.io.File by lazy {
        val path = configuration.saveLlvmIrDirectory
        if (path == null) {
            val tempDir = Files.createTempDirectory(Paths.get(StandardSystemProperty.JAVA_IO_TMPDIR.value()!!), /* prefix= */ null).toFile()
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_WARNING,
                    "Temporary directory for LLVM IR is ${tempDir.canonicalPath}")
            tempDir
        } else {
            java.io.File(path)
        }
    }

    internal val cInterfaceGenerationMode: CInterfaceGenerationMode by lazy {
        val explicitMode = configuration.get(BinaryOptions.cInterfaceMode)
        when {
            explicitMode != null -> explicitMode
            produce == CompilerOutputKind.DYNAMIC || produce == CompilerOutputKind.STATIC -> CInterfaceGenerationMode.V1
            else -> CInterfaceGenerationMode.NONE
        }
    }

    internal val cExportUseIrDiscovery: Boolean
        get() = configuration.get(BinaryOptions.cExportUseIrDiscovery) ?: true

    private val defaultCCallMode get() = CCallMode.IndirectOrDirect
    val cCallMode get() = configuration.get(BinaryOptions.cCallMode) ?: defaultCCallMode

    val unitSuspendFunctionObjCExport: UnitSuspendFunctionObjCExport
        get() = configuration.get(BinaryOptions.unitSuspendFunctionObjCExport) ?: UnitSuspendFunctionObjCExport.DEFAULT

    val languageVersionSettings: LanguageVersionSettings
        get() = configuration.get(CommonConfigurationKeys.LANGUAGE_VERSION_SETTINGS)!!

    val isInteropStubs: Boolean
        get() = manifestProperties?.getProperty("interop") == "true"
}

private fun String.isRelease(): Boolean {
    // major.minor.patch-meta-build where patch, meta and build are optional.
    val versionPattern = "(\\d+)\\.(\\d+)(?:\\.(\\d+))?(?:-(\\p{Alpha}*\\p{Alnum}+(?:\\.\\p{Alnum}+)*|-[\\p{Alnum}.-]+))?(?:-(\\d+))?".toRegex()
    val [_, _, _, metaString, build] = versionPattern.matchEntire(this)?.destructured
            ?: throw IllegalStateException("Cannot parse Kotlin/Native version: $this")

    return metaString.isEmpty() && build.isEmpty()
}

internal fun NativeSecondStageCompilationConfig.getCurrentRelocationModeFrom(flags: RelocationModeFlags): RelocationModeFlags.Mode =
        when (linkerOutputKind) {
            LinkerOutputKind.DYNAMIC_LIBRARY -> flags.dynamicLibraryRelocationMode
            LinkerOutputKind.STATIC_LIBRARY -> flags.staticLibraryRelocationMode
            LinkerOutputKind.EXECUTABLE -> flags.executableRelocationMode
        }

private fun RelocationModeFlags.Mode.toLLVMRelocMode() = when (this) {
    RelocationModeFlags.Mode.PIC -> LLVMRelocMode.LLVMRelocPIC
    RelocationModeFlags.Mode.STATIC -> LLVMRelocMode.LLVMRelocStatic
    RelocationModeFlags.Mode.DEFAULT -> LLVMRelocMode.LLVMRelocDefault
}

/**
 * Must stay in sync with `isGlobalISelSupported` in `CAPIExtensions.cpp`.
 */
internal fun KonanTarget.isGlobalISelSupportedWith(targetTriple: TargetTriple): Boolean =
        architecture == Architecture.ARM64 && targetTriple.architecture != "arm64_32"

internal fun resolveInstructionSelector(
        requestedSelector: LlvmInstructionSelector?,
        target: KonanTarget,
        targetTriple: TargetTriple,
        defaultSelectorName: String?,
        onWarning: (String) -> Unit,
): LlvmInstructionSelector {
    val selector = requestedSelector
            ?: defaultSelectorName?.let { selectorName ->
                LlvmInstructionSelector.fromStringOrNull(selectorName)
                        ?: error("Unknown 'llvmInstructionSelector' value in konan.properties for target $target: $selectorName")
            } ?: error("Instruction selector cannot be null")
    if (selector == LlvmInstructionSelector.GLOBAL_ISEL && !target.isGlobalISelSupportedWith(targetTriple)) {
        onWarning("GlobalISel is not supported for target '$target'. Falling back to SelectionDAG.")
        return LlvmInstructionSelector.SELECTION_DAG
    }
    return selector
}
