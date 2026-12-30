/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("PackageDirectoryMismatch") // Old package for compatibility
package org.jetbrains.kotlin.gradle.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.result.DependencyResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.file.*
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault
import org.gradle.work.NormalizeLineEndings
import org.gradle.workers.WorkerExecutor
import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.cli.common.arguments.CommonToolArguments
import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.commonizer.KonanDistribution
import org.jetbrains.kotlin.commonizer.platformLibsDir
import org.jetbrains.kotlin.compilerRunner.ArgumentUtils
import org.jetbrains.kotlin.compilerRunner.CompilerExecutionSettings
import org.jetbrains.kotlin.compilerRunner.GradleCompilerEnvironment
import org.jetbrains.kotlin.compilerRunner.KotlinCompilerArgumentsLogLevel
import org.jetbrains.kotlin.compilerRunner.OutputItemsCollectorImpl
import org.jetbrains.kotlin.compilerRunner.addBuildMetricsForTaskAction
import org.jetbrains.kotlin.compilerRunner.btapi.GradleBuildToolsApiCompilerRunner
import org.jetbrains.kotlin.compilerRunner.btapi.UsesBuildSessionService
import org.jetbrains.kotlin.gradle.dsl.*
import org.jetbrains.kotlin.gradle.incremental.IncrementalModuleInfoProvider
import org.jetbrains.kotlin.gradle.internal.UsesClassLoadersCachingBuildService
import org.jetbrains.kotlin.gradle.internal.isInIdeaSync
import org.jetbrains.kotlin.gradle.internal.properties.nativeProperties
import org.jetbrains.kotlin.gradle.internal.tasks.ProducesKlib
import org.jetbrains.kotlin.gradle.logging.GradleErrorMessageCollector
import org.jetbrains.kotlin.gradle.logging.GradlePrintingMessageCollector
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilationInfo
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext.Companion.create
import org.jetbrains.kotlin.gradle.plugin.UsesBuildFinishedListenerService
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.filterAndReportUnsupportedKotlinArchiveLibraries
import org.jetbrains.kotlin.gradle.plugin.internal.UsesBuildIdProviderService
import org.jetbrains.kotlin.gradle.plugin.mpp.*
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.useXcodeMessageStyle
import org.jetbrains.kotlin.gradle.plugin.statistics.CompilerArgumentMetrics
import org.jetbrains.kotlin.gradle.plugin.statistics.UsesBuildFusService
import org.jetbrains.kotlin.gradle.plugin.tcs
import org.jetbrains.kotlin.gradle.report.GradleBuildMetricsReporter
import org.jetbrains.kotlin.gradle.report.ReportingSettings
import org.jetbrains.kotlin.gradle.report.UsesBuildMetricsService
import org.jetbrains.kotlin.gradle.targets.native.UsesKonanPropertiesBuildService
import org.jetbrains.kotlin.gradle.targets.native.internal.listLibraryFiles
import org.jetbrains.kotlin.gradle.targets.native.tasks.CInteropWorkAction
import org.jetbrains.kotlin.gradle.targets.native.tasks.CompilerPluginData
import org.jetbrains.kotlin.gradle.targets.native.tasks.SharedCompilationData
import org.jetbrains.kotlin.gradle.targets.native.tasks.readHeaderHashes
import org.jetbrains.kotlin.gradle.targets.native.toolchain.KotlinNativeProvider
import org.jetbrains.kotlin.gradle.targets.native.toolchain.NoopKotlinNativeProvider
import org.jetbrains.kotlin.gradle.targets.native.toolchain.UsesKotlinNativeBundleBuildService
import org.jetbrains.kotlin.gradle.utils.*
import org.jetbrains.kotlin.internal.compilerRunner.native.KotlinNativeCompilerRunner
import org.jetbrains.kotlin.internal.compilerRunner.native.KotlinNativeToolRunner
import org.jetbrains.kotlin.internal.compilerRunner.native.UsesKotlinNativeToolParallelismProbe
import org.jetbrains.kotlin.konan.target.CompilerOutputKind
import org.jetbrains.kotlin.konan.target.CompilerOutputKind.*
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.util.DefFile
import org.jetbrains.kotlin.util.capitalizeDecapitalize.toLowerCaseAsciiOnly
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import javax.inject.Inject
import org.jetbrains.kotlin.gradle.tasks.ResolvedDependencies as KResolvedDependencies
import org.jetbrains.kotlin.gradle.tasks.ResolvedDependenciesSupport as KResolvedDependenciesSupport
import org.jetbrains.kotlin.gradle.tasks.ResolvedDependency as KResolvedDependency
import org.jetbrains.kotlin.gradle.tasks.ResolvedDependencyArtifactPath as KResolvedDependencyArtifactPath
import org.jetbrains.kotlin.gradle.tasks.ResolvedDependencyId as KResolvedDependencyId
import org.jetbrains.kotlin.gradle.tasks.ResolvedDependencyVersion as KResolvedDependencyVersion

// region Useful extensions
internal fun MutableList<String>.addArg(parameter: String, value: String) {
    add(parameter)
    add(value)
}

internal fun MutableList<String>.addArgs(parameter: String, values: Iterable<String>) {
    values.forEach {
        addArg(parameter, it)
    }
}

internal fun MutableList<String>.addArgIfNotNull(parameter: String, value: String?) {
    if (value != null) {
        addArg(parameter, value)
    }
}

internal fun MutableList<String>.addFileArgs(parameter: String, values: FileCollection) {
    values.files.forEach {
        addArg(parameter, it.absolutePath)
    }
}

/**
 * We pass to the compiler:
 *
 *    - Only *.klib files and directories (normally containing an unpackaged klib).
 *      A dependency configuration may contain jar files
 *      (e.g. when a common artifact was directly added to commonMain source set).
 *      So, we need to filter out such artifacts.
 *
 *    - Only existing files. We don't compile a klib if there are no sources
 *      for it (NO-SOURCE check). So we need to take this case into account
 *      and skip libraries that were not compiled. See also: GH-2617 (K/N repo).
 */
private val File.canKlibBePassedToCompiler get() = (extension == "klib" || isDirectory) && exists()

/**
 * [File.exists] is called on files, it could leads to issues with configuration cache
 */
internal fun Collection<File>.filterKlibsPassedToCompiler(diagnostics: UsesKotlinToolingDiagnostics): List<File> {
    return filterAndReportUnsupportedKotlinArchiveLibraries(diagnostics)
        .filter(File::canKlibBePassedToCompiler)
}

// endregion
@Suppress("DEPRECATION_ERROR")
@DisableCachingByDefault(because = "Abstract super-class, not to be instantiated directly")
abstract class AbstractKotlinNativeCompile<
        T : KotlinCommonToolOptions,
        M : CommonToolArguments,
        >
@Inject constructor(
    private val objectFactory: ObjectFactory,
    private val providerFactory: ProviderFactory,
) : AbstractKotlinCompileTool<M>(objectFactory), ProducesKlib {
    @get:Internal
    internal abstract val compilation: KotlinCompilationInfo

    // region inputs/outputs
    @get:Input
    abstract val outputKind: CompilerOutputKind

    @get:Input
    abstract val optimized: Boolean

    @get:Input
    abstract val debuggable: Boolean

    @get:Internal
    abstract val baseName: String

    @get:Input
    @get:Optional
    internal abstract val explicitApiMode: Property<ExplicitApiMode>

    @get:Input
    @get:Optional
    abstract val returnValueCheckerMode: Property<ReturnValueCheckerMode>

    @get:Internal
    internal val konanTarget by providerFactory.provider {
        (compilation.tcs.compilation as AbstractKotlinNativeCompilation).konanTarget
    }

    @get:Internal
    internal val konanDistribution = project.nativeProperties.actualNativeHomeDirectory

    @get:Classpath
    @get:NormalizeLineEndings
    override val libraries: ConfigurableFileCollection by providerFactory.provider {
        val nativeCompilation = compilation.tcs.compilation as AbstractKotlinNativeCompilation
        if (nativeCompilation.crossCompilationOnCurrentHostSupported) {
            objectFactory.fileCollection().from({ compilation.compileDependencyFiles })
        } else {
            objectFactory.fileCollection()
        }
    }

    @get:Classpath
    @get:NormalizeLineEndings
    internal val friendModule: FileCollection = objectFactory.fileCollection().from({ compilation.friendPaths })

    @get:Classpath
    @get:NormalizeLineEndings
    internal val refinesModule: FileCollection = objectFactory.fileCollection().from({ compilation.refinesPaths })

    @get:Input
    val target: String by providerFactory.provider { konanTarget.name }

    // region Compiler options.
    @Deprecated(
        message = "AbstractKotlinNativeCompile will not provide access to kotlinOptions." +
                " Implementations should provide access to compilerOptions",
        level = DeprecationLevel.ERROR
    )
    @get:Internal
    abstract val kotlinOptions: T
    // endregion.

    @get:Input
    val kotlinNativeVersion: String = project.nativeProperties.kotlinNativeVersion.get()

    @get:Internal
    open val outputFile: Provider<File>
        get() = destinationDirectory.flatMap {
            val prefix = outputKind.prefix(konanTarget)
            val filename = "$prefix${baseName}".let {
                when {
                    outputKind == FRAMEWORK ->
                        it.asValidFrameworkName

                    outputKind in listOf(STATIC, DYNAMIC) ->
                        it.replace('-', '_')

                    else -> it
                }
            }

            objectFactory.property(it.file(filename).asFile)
        }

    // endregion
    @Internal
    val compilerPluginOptions = CompilerPluginOptions()

    @get:Input
    val compilerPluginCommandLine
        get() = compilerPluginOptions.arguments

    @Optional
    @Classpath
    @NormalizeLineEndings
    open var compilerPluginClasspath: FileCollection? = null

    /**
     * Plugin Data provided by [KpmCompilerPlugin]
     */
    @get:Optional
    @get:Nested
    var kotlinPluginData: Provider<KotlinCompilerPluginData>? = null

    @get:Input
    internal abstract val separateKmpCompilation: Property<Boolean>
}

/**
 * A task producing a klibrary from a compilation.
 */
@Suppress("DEPRECATION_ERROR")
@CacheableTask
abstract class KotlinNativeCompile
@Inject
internal constructor(
    @get:Internal
    @Transient  // can't be serialized for Gradle configuration cache
    final override val compilation: KotlinCompilationInfo,
    override val compilerOptions: KotlinNativeCompilerOptions,
    private val objectFactory: ObjectFactory,
    providerFactory: ProviderFactory,
) : AbstractKotlinNativeCompile<KotlinCommonOptions, K2NativeCompilerArguments>(objectFactory, providerFactory),
    KotlinNativeCompileTask,
    K2MultiplatformCompilationTask,
    UsesBuildMetricsService,
    UsesBuildFusService,
    UsesKotlinNativeBundleBuildService,
    UsesKotlinNativeToolParallelismProbe,
    UsesClassLoadersCachingBuildService,
    UsesKonanPropertiesBuildService,
    UsesBuildFinishedListenerService,
    UsesBuildIdProviderService,
    UsesBuildSessionService,
    UsesKotlinToolingDiagnostics {

    @get:Input
    override val outputKind = LIBRARY

    @get:Input
    override val optimized = false

    @get:Input
    override val debuggable = true

    @get:Input
    val exportKdoc: Property<Boolean> = objectFactory.property(true)

    @get:Internal
    override val baseName: String by lazy {
        if (compilation.isMain) project.name
        else "${project.name}_${compilation.compilationName}"
    }

    @get:Input
    val shortModuleName: String by providerFactory.provider { baseName }

    // Inputs and outputs.
    // region Sources.

    @get:Internal // these sources are normally a subset of `source` ones which are already tracked
    val commonSources: ConfigurableFileCollection = project.files()

    @Suppress("unused")
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    @get:IgnoreEmptyDirectories
    @get:NormalizeLineEndings
    internal val crossCompilationMetadata: ConfigurableFileCollection = project.files()

    @get:Nested
    internal val kotlinNativeProvider: Property<KotlinNativeProvider> =
        project.objects.propertyWithConvention<KotlinNativeProvider>(
            // For KT-66452 we need to get rid of invocation of 'Task.project'.
            // That is why we moved setting this property to task registration
            // and added convention for backwards compatibility.
            NoopKotlinNativeProvider(project)
        )

    @get:Nested
    override val multiplatformStructure: K2MultiplatformStructure = objectFactory.newInstance()

    private val commonSourcesTree: FileTree
        get() = commonSources.asFileTree

    // endregion.

    // region Kotlin options

    @Suppress("DEPRECATION")
    @Deprecated(
        message = KOTLIN_OPTIONS_DEPRECATION_MESSAGE,
        level = DeprecationLevel.ERROR,
    )
    override val kotlinOptions: KotlinCommonOptions = object : KotlinCommonOptions {
        @OptIn(org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi::class)
        @Deprecated(
            message = org.jetbrains.kotlin.gradle.dsl.KOTLIN_OPTIONS_DEPRECATION_MESSAGE,
            level = DeprecationLevel.ERROR,
        )
        override val options: KotlinCommonCompilerOptions
            get() = compilerOptions
    }

    @get:Internal
    internal val kotlinCompilerArgumentsLogLevel: Property<KotlinCompilerArgumentsLogLevel> = objectFactory
        .propertyWithConvention(KotlinCompilerArgumentsLogLevel.DEFAULT)

    private val actualNativeHomeDirectory = project.nativeProperties.actualNativeHomeDirectory
    private val runnerJvmArgs = project.nativeProperties.jvmArgs
    private val forceDisableRunningInProcess = project.nativeProperties.forceDisableRunningInProcess
    private val useXcodeMessageStyle = project.useXcodeMessageStyle
    private val simpleKotlinNativeVersion = project.nativeProperties.kotlinNativeVersion

    @get:Internal
    internal val nativeCompilerRunner
        get() = objectFactory.KotlinNativeCompilerRunner(
            metrics,
            classLoadersCachingService,
            forceDisableRunningInProcess,
            useXcodeMessageStyle,
            actualNativeHomeDirectory,
            runnerJvmArgs,
            konanPropertiesService,
            buildFusService,
            simpleKotlinNativeVersion
        )

    @get:Inject
    internal abstract val workerExecutor: WorkerExecutor

    private val gradleCompileTaskProvider: GradleCompileTaskProvider = objectFactory.newInstance(
        this,
        project,
        // K/N klib compilation is never incremental yet, so the incremental module info is not needed
        objectFactory.property<IncrementalModuleInfoProvider>(),
    )

    // endregion.

    override val klibOutput: Provider<File>
        get() = outputFile

    override fun createCompilerArguments(context: CreateCompilerArgumentsContext) = context.create<K2NativeCompilerArguments> {
        val sharedCompilationData = createSharedCompilationDataOrNull()

        val compilerPlugins = listOfNotNull(
            compilerPluginClasspath?.let { CompilerPluginData(it, compilerPluginOptions) },
            kotlinPluginData?.orNull?.let { CompilerPluginData(it.classpath, it.options) }
        )

        primitive { args ->
            args.moduleName = compilerOptions.moduleName.get()
            args.shortModuleName = shortModuleName
            args.multiPlatform = true
            args.outputName = outputFile.get().absolutePath
            args.optimization = optimized
            args.debug = debuggable
            args.enableAssertions = debuggable
            args.target = konanTarget.name
            args.produce = outputKind.name.toLowerCaseAsciiOnly()
            args.metadataKlib = sharedCompilationData != null
            args.nodefaultlibs = sharedCompilationData != null
            args.nostdlib = true
            args.exportKDoc = exportKdoc.get()
            args.nopack = true

            args.pluginOptions = compilerPlugins.flatMap { it.options.arguments }.toTypedArray()

            /* Shared native compilations in K2 still use -Xcommon-sources and klib dependencies */
            if (compilerOptions.usesK2.get() && sharedCompilationData == null) {
                args.fragments = multiplatformStructure.fragmentsCompilerArgs
                args.fragmentRefines = multiplatformStructure.fragmentRefinesCompilerArgs
            }

            KotlinNativeCompilerOptionsHelper.fillCompilerArguments(compilerOptions, args)

            explicitApiMode.orNull?.run { args.explicitApi = toCompilerValue() }
            returnValueCheckerMode.orNull?.run { args.returnValueChecker = toCompilerValue() }
            kotlinNativeProvider.get().konanDataDir.orNull?.let {
                args.konanDataDir = it
            }
            args.separateKmpCompilationScheme = separateKmpCompilation.get()
        }

        pluginClasspath { args ->
            args.pluginClasspaths = compilerPlugins.flatMap { classpath -> runSafe { classpath.files } ?: emptySet() }.toPathsArray()
        }

        dependencyClasspath { args ->
            args.libraries = runSafe {
                //filterKlibsPassedToCompiler call exists on files
                val filteredLibraries = libraries.exclude(originalPlatformLibraries()).files
                    .filterKlibsPassedToCompiler(this@KotlinNativeCompile).toMutableList()

                filteredLibraries.toPathsArray()
            } ?: emptyArray()
            args.friendModules = runSafe {
                friendModule.files.takeIf { it.isNotEmpty() }
                    ?.filterKlibsPassedToCompiler(this@KotlinNativeCompile)
                    ?.map { it.absolutePath }
                    ?.joinToString(File.pathSeparator)
            }
            args.refinesPaths = runSafe {
                sharedCompilationData?.refinesPaths?.files?.takeIf { it.isNotEmpty() }?.toPathsArray()
            } ?: emptyArray()
        }

        sources { args ->
            /* Shared native compilations in K2 still use -Xcommon-sources and klib dependencies */
            if (compilerOptions.usesK2.get() && sharedCompilationData == null) {
                args.fragmentSources = multiplatformStructure.fragmentSourcesCompilerArgs(sources.files, sourceFileFilter)
                if (separateKmpCompilation.get()) {
                    args.fragmentDependencies = multiplatformStructure.fragmentDependenciesCompilerArgs
                    args.fragmentFriendDependencies = multiplatformStructure.fragmentFriendsCompilerArgs
                } else {
                    args.fragmentDependencies = emptyArray()
                    args.fragmentFriendDependencies = emptyArray()
                }
            } else {
                args.commonSources = commonSourcesTree.files.toPathsArray()
            }

            args.freeArgs += sources.asFileTree.map { it.absolutePath }
        }
    }

    @get:Internal
    internal val isMetadataCompilation: Boolean = when (compilation) {
        is KotlinCompilationInfo.TCS -> compilation.compilation is KotlinMetadataCompilation<*>
    }

    /**
     * Retuns list of native platform dependencies that are present in [compileDependencyFiles]
     * but should be excluded from actual classpath because they are included by default by Kotlin Native Compiler.
     * this behaviour will be fixed as part of KT-65232
     */
    internal fun originalPlatformLibraries() =
        if (isMetadataCompilation) {
            null
        } else {
            objectFactory.fileCollection()
                .from(kotlinNativeProvider.flatMap { it.bundleDirectory }
                          .map { KonanDistribution(it).platformLibsDir.absoluteFile.resolve(konanTarget.name).listLibraryFiles() })
        }

    private fun createSharedCompilationDataOrNull(): SharedCompilationData? {
        if (!isMetadataCompilation) return null

        return SharedCompilationData(refinesModule)
    }

    @TaskAction
    fun compile() {
        val buildMetrics = metrics.get()
        addBuildMetricsForTaskAction(
            metricsReporter = buildMetrics,
            languageVersion = compilerOptions.languageVersionFromFreeArgsOrOptions()
        ) {
            val arguments = createCompilerArguments()
            outputFile.get().parentFile.mkdirs()
            if (runViaBuildToolsApi.get()) {
                compileViaBuildToolsApi(arguments, buildMetrics)
            } else {
                compileViaNativeToolRunner(arguments, buildMetrics)
            }
        }
    }

    private fun compileViaNativeToolRunner(
        arguments: K2NativeCompilerArguments,
        buildMetrics: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>,
    ) {
        val buildArguments = buildMetrics.measure(OUT_OF_WORKER_TASK_ACTION) {
            val buildArguments = ArgumentUtils.convertArgumentsToStringList(arguments)

            buildFusService.orNull?.reportFusMetrics {
                CompilerArgumentMetrics.collectMetrics(arguments, buildArguments.toTypedArray(), logger, it)
            }

            buildArguments
        }

        nativeCompilerRunner.runToolWithWorkers(
            KotlinNativeToolRunner.ToolArguments(
                shouldRunInProcessMode = !forceDisableRunningInProcess.get(),
                compilerArgumentsLogLevel = kotlinCompilerArgumentsLogLevel.get(),
                arguments = buildArguments,
            ),
            taskPath = path,
            parallelismProbe = kotlinNativeToolParallelismProbe,
        )
    }

    private fun compileViaBuildToolsApi(
        arguments: K2NativeCompilerArguments,
        buildMetrics: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>,
    ) {
        buildMetrics.measure(OUT_OF_WORKER_TASK_ACTION) {
            submitBuildToolsApiCompilation(arguments, buildMetrics)
        }
    }

    private fun submitBuildToolsApiCompilation(
        arguments: K2NativeCompilerArguments,
        buildMetrics: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>,
    ) {
        validateCompilerClasspath()
        // The compiler is not loaded from the K/N distribution, so it's not able to locate the distribution on its own
        arguments.kotlinHome = actualNativeHomeDirectory.get().absolutePath

        val messageCollector = GradleErrorMessageCollector(logger, GradlePrintingMessageCollector(logger, arguments.allWarningsAsErrors))
        val environment = GradleCompilerEnvironment(
            defaultCompilerClasspath,
            messageCollector,
            OutputItemsCollectorImpl(),
            outputFiles = listOf(outputFile.get()),
            reportingSettings = buildMetricsService.orNull?.parameters?.reportingSettings?.orNull ?: ReportingSettings(),
            icEventReport = false,
            compilerArgumentsLogLevel = kotlinCompilerArgumentsLogLevel.get(),
            toolingDiagnosticsCollector = toolingDiagnosticsCollector,
            toolingDiagnosticsContext = toolingDiagnosticsContext,
        )
        GradleBuildToolsApiCompilerRunner(
            gradleCompileTaskProvider,
            jdkToolsJar = null,
            CompilerExecutionSettings(
                daemonJvmArgs = null,
                // Kotlin daemon is not yet supported for K/N, so `kotlin.compiler.execution.strategy` is not considered here
                strategy = KotlinCompilerExecutionStrategy.IN_PROCESS,
                useDaemonFallbackStrategy = false,
                generateCompilerRefIndex = generateCompilerRefIndex.get(),
            ),
            buildMetrics,
            workerExecutor,
            classLoadersCachingService,
            buildFinishedListenerService,
            buildIdService,
            buildSessionService,
            buildFusService.map { it.getFusMetricsConsumer() },
            useXcodeMessageStyle,
            kotlinNativeToolParallelismProbe,
        ).runNativeCompilerAsync(arguments, environment)
    }
}

internal class ExternalDependenciesBuilder(
    val project: Project,
    val compilation: KotlinCompilation<*>,
    intermediateLibraryName: String?,
) {
    constructor(project: Project, compilation: KotlinNativeCompilation) : this(
        project, compilation, compilation.compileTaskProvider.get().compilerOptions.moduleName.get()
    )

    private val compileDependencyConfiguration: Configuration
        get() = project.configurations.getByName(compilation.compileDependencyConfigurationName)

    private val sourceCodeModuleId: KResolvedDependencyId =
        intermediateLibraryName?.let { KResolvedDependencyId(it) } ?: KResolvedDependencyId.DEFAULT_SOURCE_CODE_MODULE_ID

    fun buildCompilerArgs(): List<String> {
        val dependenciesFile = writeDependenciesFile(buildDependencies(), deleteOnExit = true)
        return if (dependenciesFile != null)
            listOf("-Xexternal-dependencies=${dependenciesFile.path}")
        else
            emptyList()
    }

    private fun buildDependencies(): Collection<KResolvedDependency> {
        // Collect all artifacts.
        val moduleNameToArtifactPaths: MutableMap</* unique name*/ String, MutableSet<KResolvedDependencyArtifactPath>> = mutableMapOf()
        compileDependencyConfiguration.incoming.artifacts.artifacts.mapNotNull { resolvedArtifact ->
            val uniqueName = (resolvedArtifact.id.componentIdentifier as? ModuleComponentIdentifier)?.uniqueName ?: return@mapNotNull null
            val artifactPath = resolvedArtifact.file.absolutePath

            moduleNameToArtifactPaths.getOrPut(uniqueName) { mutableSetOf() } += KResolvedDependencyArtifactPath(artifactPath)
        }

        // The build system may express the single module as two modules where the first one is a common
        // module without artifacts and the second one is a platform-specific module with mandatory artifact.
        // Example: "org.jetbrains.kotlinx:atomicfu" (common) and "org.jetbrains.kotlinx:atomicfu-macosx64" (platform-specific).
        // Both such modules should be merged into a single module with just two names:
        // "org.jetbrains.kotlinx:atomicfu (org.jetbrains.kotlinx:atomicfu-macosx64)".
        val moduleIdsToMerge: MutableMap</* platform-specific */ KResolvedDependencyId, /* common */ KResolvedDependencyId> = mutableMapOf()

        // Collect plain modules.
        val plainModules: MutableMap<KResolvedDependencyId, KResolvedDependency> = mutableMapOf()
        val processedDependencies = hashSetOf<ResolvedDependencyResult>()
        fun processModule(resolvedDependency: DependencyResult, incomingDependencyId: KResolvedDependencyId) {
            if (resolvedDependency !is ResolvedDependencyResult) return
            if (resolvedDependency.isConstraint) return
            if (!processedDependencies.add(resolvedDependency)) return

            val requestedModule = resolvedDependency.requested as? ModuleComponentSelector ?: return
            val selectedModule = resolvedDependency.selected
            val selectedModuleId = selectedModule.id as? ModuleComponentIdentifier ?: return

            val moduleId = KResolvedDependencyId(selectedModuleId.uniqueName)
            val module = plainModules.getOrPut(moduleId) {
                val artifactPaths = moduleId.uniqueNames.asSequence()
                    .mapNotNull { uniqueName -> moduleNameToArtifactPaths[uniqueName] }
                    .firstOrNull()
                    .orEmpty()

                KResolvedDependency(
                    id = moduleId,
                    selectedVersion = KResolvedDependencyVersion(selectedModuleId.version),
                    requestedVersionsByIncomingDependencies = mutableMapOf(), // To be filled in just below.
                    artifactPaths = artifactPaths.toMutableSet()
                )
            }

            // Record the requested version of the module by the current incoming dependency.
            module.requestedVersionsByIncomingDependencies[incomingDependencyId] = KResolvedDependencyVersion(requestedModule.version)

            // TODO: Use [ResolvedDependencyResult.resolvedVariant.externalVariant] to find a connection between platform-specific
            //  and common modules when "resolvedVariant" and "externalVariant" graduate from incubating state.
            if (module.artifactPaths.isNotEmpty()) {
                val originModuleId = resolvedDependency.from.id as? ModuleComponentIdentifier
                if (originModuleId != null
                    && selectedModuleId.group == originModuleId.group
                    && selectedModuleId.module.startsWith(originModuleId.module)
                    && selectedModuleId.version == originModuleId.version
                ) {
                    // These two modules should be merged.
                    moduleIdsToMerge[moduleId] = KResolvedDependencyId(originModuleId.uniqueName)
                }
            }

            selectedModule.dependencies.forEach { processModule(it, incomingDependencyId = moduleId) }
        }

        compileDependencyConfiguration.incoming.resolutionResult.root.dependencies.forEach { dependencyResult ->
            processModule(dependencyResult, incomingDependencyId = sourceCodeModuleId)
        }

        if (moduleIdsToMerge.isEmpty())
            return plainModules.values

        // Do merge.
        val replacedModules: MutableMap</* old module ID */ KResolvedDependencyId, /* new module */ KResolvedDependency> = mutableMapOf()
        moduleIdsToMerge.forEach { (platformSpecificModuleId, commonModuleId) ->
            val platformSpecificModule = plainModules.getValue(platformSpecificModuleId)
            val commonModule = plainModules.getValue(commonModuleId)

            val replacementModuleId = KResolvedDependencyId(platformSpecificModuleId.uniqueNames + commonModuleId.uniqueNames)
            val replacementModule = KResolvedDependency(
                id = replacementModuleId,
                visibleAsFirstLevelDependency = commonModule.visibleAsFirstLevelDependency,
                selectedVersion = commonModule.selectedVersion,
                requestedVersionsByIncomingDependencies = mutableMapOf<KResolvedDependencyId, KResolvedDependencyVersion>().apply {
                    this += commonModule.requestedVersionsByIncomingDependencies
                    this += platformSpecificModule.requestedVersionsByIncomingDependencies - commonModuleId
                },
                artifactPaths = mutableSetOf<KResolvedDependencyArtifactPath>().apply {
                    this += commonModule.artifactPaths
                    this += platformSpecificModule.artifactPaths
                }
            )

            replacedModules[platformSpecificModuleId] = replacementModule
            replacedModules[commonModuleId] = replacementModule
        }

        // Assemble new modules together (without "replaced" and with "replacements").
        val mergedModules: MutableMap<KResolvedDependencyId, KResolvedDependency> = mutableMapOf()
        mergedModules += plainModules - replacedModules.keys
        replacedModules.values.forEach { replacementModule -> mergedModules[replacementModule.id] = replacementModule }

        // Fix references to point to "replacement" modules instead of "replaced" modules.
        mergedModules.values.forEach { module ->
            module.requestedVersionsByIncomingDependencies.mapNotNull { (replacedModuleId, requestedVersion) ->
                val replacementModuleId = replacedModules[replacedModuleId]?.id ?: return@mapNotNull null
                Triple(replacedModuleId, replacementModuleId, requestedVersion)
            }.forEach { (replacedModuleId, replacementModuleId, requestedVersion) ->
                module.requestedVersionsByIncomingDependencies.remove(replacedModuleId)
                module.requestedVersionsByIncomingDependencies[replacementModuleId] = requestedVersion
            }
        }

        return mergedModules.values
    }

    private fun writeDependenciesFile(dependencies: Collection<KResolvedDependency>, deleteOnExit: Boolean): File? {
        if (dependencies.isEmpty()) return null

        val dependenciesFile = Files.createTempFile("kotlin-native-external-dependencies", ".deps").toAbsolutePath().toFile()
        if (deleteOnExit) dependenciesFile.deleteOnExit()
        dependenciesFile.writeText(KResolvedDependenciesSupport.serialize(KResolvedDependencies(dependencies, sourceCodeModuleId)))
        return dependenciesFile
    }

    private val ModuleComponentIdentifier.uniqueName: String
        get() = "$group:$module"

    companion object {
        @Suppress("unused") // Used for tests only. Accessed via reflection.
        @JvmStatic
        fun buildExternalDependenciesFileForTests(project: Project): File? {
            val compilation = project.tasks.asSequence()
                .filterIsInstance<KotlinNativeLink>()
                .map { it.binary }
                .filterIsInstance<Executable>() // Not TestExecutable or any other kind of NativeBinary. Strictly Executable!
                .firstOrNull()
                ?.compilation
                ?: return null

            return with(ExternalDependenciesBuilder(project, compilation)) {
                val dependencies = buildDependencies().sortedBy { it.id.toString() }
                writeDependenciesFile(dependencies, deleteOnExit = false)
            }
        }
    }
}

@DisableCachingByDefault(because = "CInterop task uses custom Up-To-Date check for content of headers instead of Gradle mechanisms.")
abstract class CInteropProcess @Inject internal constructor(params: Params) :
    DefaultTask(),
    UsesBuildMetricsService,
    UsesKotlinNativeBundleBuildService,
    UsesClassLoadersCachingBuildService,
    UsesKonanPropertiesBuildService,
    UsesKotlinToolingDiagnostics,
    ProducesKlib {

    internal class Params(
        val settings: DefaultCInteropSettings,
        val targetName: String,
        val compilationName: String,
        val konanTarget: KonanTarget,
        val baseKlibName: String,
        val services: Services,
    ) {
        internal open class Services @Inject constructor(
            val objectFactory: ObjectFactory,
        )
    }

    private val objectFactory: ObjectFactory = params.services.objectFactory

    @get:Inject
    abstract val providerFactory: ProviderFactory

    @get:Internal
    internal val targetName: String = params.targetName

    @get:Internal
    internal val compilationName: String = params.compilationName

    @Internal
    val settings: DefaultCInteropSettings = params.settings

    @get:Internal
    abstract val destinationDirectory: DirectoryProperty

    @get:Input
    val konanTarget: KonanTarget = params.konanTarget

    @Suppress("unused")
    @get:Internal
    @Deprecated("Unused property. Scheduled for removal in Kotlin 2.7.0.")
    val libraryVersion = project.version.toString()

    @Suppress("unused")
    @get:Input
    val interopName: String = params.settings.name

    @get:Input
    val baseKlibName: String = params.baseKlibName


    @get:Internal
    val outputFileName: String
        get() = baseKlibName

    @get:Input
    val moduleName: String = project.moduleName(baseKlibName)

    @get:Internal
    internal var isGeneratedCinterop: Boolean = false

    @get:Nested
    internal val kotlinNativeProvider: Property<KotlinNativeProvider> =
        project.objects.propertyWithConvention<KotlinNativeProvider>(
            // For KT-66452 we need to get rid of invocation of 'Task.project'.
            // That is why we moved setting this property to task registration
            // and added convention for backwards compatibility.
            NoopKotlinNativeProvider(project)
        )

    private val actualNativeHomeDirectory = project.nativeProperties.actualNativeHomeDirectory
    private val runnerJvmArgs = project.nativeProperties.jvmArgs
    private val useXcodeMessageStyle = project.useXcodeMessageStyle

    @get:Inject
    internal abstract val workerExecutor: WorkerExecutor

    // Inputs and outputs.

    @Internal // registered as Input with proper type in task configuration action based on `produceUnpackagedKlib`
    val outputFileProvider: Provider<File> = destinationDirectory.map { it.asFile.resolve(outputFileName) }

    override val klibOutput: Provider<File>
        get() = outputFileProvider

    // Error file will be written only for errors during a project sync because for the sync task mustn't fail.
    // See IDE sync error handling in CInteropWorkAction.
    @get:OutputFile
    internal val errorFileProvider: Provider<File> = destinationDirectory.map { it.asFile.resolve("cinterop_error.out") }

    init {
        //KTIJ-25563:
        //Failed CInterop task is successful if it was run during import to have properly imported project.
        //But successful task is up-to-date for next invocations.
        //We have to check up-to-date-ness only if CInterop didn't generate an error file
        outputs.upToDateWhen { !errorFileProvider.get().exists() }
    }

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    @get:NormalizeLineEndings
    @get:Optional
    abstract val definitionFile: RegularFileProperty

    @get:Optional
    @get:Input
    val packageName: String? get() = settings.packageName

    @get:Input
    val compilerOpts: List<String> get() = settings.compilerOpts

    @get:Input
    val linkerOpts: List<String> get() = settings.linkerOpts

    @get:IgnoreEmptyDirectories
    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val headers: FileCollection get() = settings.headers

    @get:IgnoreEmptyDirectories
    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val allHeadersDirs: Set<File> get() = settings.includeDirs.allHeadersDirs.files

    @get:IgnoreEmptyDirectories
    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val headerFilterDirs: Set<File> get() = settings.includeDirs.headerFilterDirs.files

    @get:IgnoreEmptyDirectories
    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val libraries: FileCollection get() = settings.dependencyFiles

    @get:Input
    val extraOpts: List<String> get() = settings.extraOpts

    /**
     * Static libraries that cinterop embeds into the klib: `staticLibraries` resolved against `libraryPaths`
     * from the .def file, plus `-staticLibrary` and `-libraryPath` from [extraOpts].
     * Tracked so that rebuilding a library reruns cinterop (KT-89558).
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    internal val staticLibraryFiles: Provider<List<File>>
        get() = definitionFiles.elements.map { resolveStaticLibraries() }

    /**
     * `<Module>.apinotes` files that cinterop reads when the .def file sets `apiNotesSwiftName = true` (KT-92210).
     * cinterop finds them next to the module headers, which are known only after the run,
     * so this checks the -I and -F directories from `compilerOpts`.
     */
    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    internal val apiNotesFiles: Provider<List<File>>
        get() = definitionFiles.elements.map { resolveApiNotesFiles() }

    // FileCollection.elements lets Gradle infer task dependencies without resolving generated files (KT-92873).
    private val definitionFiles: FileCollection
        get() = objectFactory.fileCollection().from(definitionFile.map { listOf(it) }.orElse(emptyList()))

    // The cinterop tool runs with the project directory as its working directory.
    private val projectDirectory: Directory = project.layout.projectDirectory

    internal enum class MacroNamesCollectingMode {
        LEGACY,
        LIBCLANGEXT,
        LIBCLANGEXT_PARALLEL;

        val value: String
            get() = when (this) {
                LEGACY -> "legacy"
                LIBCLANGEXT -> "libclangext"
                LIBCLANGEXT_PARALLEL -> "libclangext_parallel"
            }

        companion object {
            val OPTION = "-Xmacro-collection-impl"
        }
    }

    @get:Optional
    @get:Input
    internal abstract val macroNamesCollectingMode: Property<MacroNamesCollectingMode>

    @get:Internal
    val metrics: Property<BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>> = project.objects
        .property(GradleBuildMetricsReporter())

    private val isInIdeaSync = project.isInIdeaSync

    @get:Internal
    internal abstract val kotlinCompilerArgumentsLogLevel: Property<KotlinCompilerArgumentsLogLevel>

    private val allHeadersHashesFile: Provider<RegularFile> =
        destinationDirectory.dir(interopName).map { it.file("cinterop-headers-hash.json") }

    init {
        outputs.upToDateWhen {
            checkHeadersChanged()
        }
    }

    // Task action.
    @TaskAction
    fun processInterop() {
        val buildMetrics = metrics.get()

        val args = buildList<String> {
            addArg("-o", outputFileProvider.get().absolutePath)

            addArgIfNotNull("-target", konanTarget.visibleName)
            if (definitionFile.isPresent) {
                addArgIfNotNull("-def", definitionFile.getFile().absolutePath)
            }
            addArgIfNotNull("-pkg", packageName)

            addFileArgs("-header", headers)

            compilerOpts.forEach {
                addArg("-compiler-option", it)
            }

            linkerOpts.forEach {
                addArg("-linker-option", it)
            }

            libraries.files.filterKlibsPassedToCompiler(this@CInteropProcess).forEach { library ->
                addArg("-library", library.absolutePath)
            }

            addArgs("-compiler-option", allHeadersDirs.map { "-I${it.absolutePath}" })
            addArgs("-headerFilterAdditionalSearchPrefix", headerFilterDirs.map { it.absolutePath })
            addArg("-Xmodule-name", moduleName)
            addArgIfNotNull("-Xkonan-data-dir", kotlinNativeProvider.get().konanDataDir.orNull)
            add("-nopack")
            if (macroNamesCollectingMode.isPresent) {
                addArg(MacroNamesCollectingMode.OPTION, macroNamesCollectingMode.get().value)
            }

            addAll(extraOpts)
        }

        // Pre-compute header hashes while we have access to task state
        val headerHashes = createHeadersHashByPathMap()

        addBuildMetricsForTaskAction(buildMetrics, languageVersion = null) {
            workerExecutor.noIsolation().submit(CInteropWorkAction::class.java) { params ->
                params.arguments.set(args)
                params.outputFile.set(outputFileProvider.get())
                params.errorFile.set(errorFileProvider.get())
                params.ideaSyncEnabled.set(isInIdeaSync.get())
                params.taskPath.set(path)
                params.compilerArgumentsLogLevel.set(kotlinCompilerArgumentsLogLevel.get())
                params.allHeadersHashesFile.set(allHeadersHashesFile)
                params.headerHashMap.set(headerHashes)
                params.metricsReporter.set(metrics)
                params.classLoadersCachingService.set(classLoadersCachingService)
                params.konanPropertiesService.set(konanPropertiesService)
                params.actualNativeHomeDirectory.set(actualNativeHomeDirectory.get())
                params.runnerJvmArgs.set(runnerJvmArgs.get())
                params.useXcodeMessageStyle.set(useXcodeMessageStyle.get())
            }
        }
    }


    private fun checkHeadersChanged(): Boolean {
        if (!allHeadersHashesFile.get().asFile.exists()) {
            return false
        }
        val previousBuildHeaders = allHeadersHashesFile.get().asFile.readHeaderHashes()

        val currentBuildHeaders = createHeadersHashByPathMap()

        return previousBuildHeaders.keys == currentBuildHeaders.keys &&
                previousBuildHeaders.all {
                    currentBuildHeaders[it.key] == it.value
                }
    }

    private fun createHeadersHashByPathMap(messageDigest: MessageDigest = MessageDigest.getInstance("MD5")) =
        collectExistingHeaders().files.associate { header ->
            header.absolutePath to String(messageDigest.digest(header.readBytes()), Charsets.UTF_8)
        }

    private fun collectExistingHeaders(): FileCollection {
        val (headersFromDefFile, includedDirectoriesFromDefFile) = extractHeadersFromDefFile()

        val includedDirectories = allHeadersDirs.map { dir -> dir.absolutePath }

        return collectExistingHeaders(headersFromDefFile, includedDirectoriesFromDefFile + includedDirectories)
    }

    private fun extractHeadersFromDefFile(): Pair<List<String>, List<String>> {
        val defFileConfig = readDefFileConfig() ?: return Pair(emptyList(), emptyList())
        return Pair(defFileConfig.headers, defFileConfig.compilerOpts.optionPaths("-I"))
    }

    private fun collectExistingHeaders(declaredHeaders: List<String>, includedDirectories: List<String>) = objectFactory
        .fileCollection()
        .from(
            *declaredHeaders
                .flatMap { header -> includedDirectories.map { dir -> dir + File.separator + header } }
                .toTypedArray())
        .filter { file -> file.exists() }

    // Mirrors the cinterop tool (main.kt and resolveLibraries): relative library paths are based on -Xproject-dir
    // when it is passed, the first `<libraryPath>/<library>` that exists wins, and a path that is still relative is
    // based on the tool's working directory. Only a regular file is tracked, so an empty segment never adds a directory.
    private fun resolveStaticLibraries(): List<File> {
        val defFileConfig = readDefFileConfig()
        val staticLibraries = defFileConfig?.staticLibraries.orEmpty() + extraOpts.listOptionValues("-staticLibrary")
        // The tool rejects a repeated -Xproject-dir, so a successful run has at most one.
        val projectDir = extraOpts.optionValues("-Xproject-dir").singleOrNull()
        val libraryPaths = (defFileConfig?.libraryPaths.orEmpty() + extraOpts.listOptionValues("-libraryPath")).map { path ->
            if (projectDir == null || File(path).isAbsolute) path else File(projectDir, path).path
        }
        val workingDir = projectDirectory.asFile
        return staticLibraries.mapNotNull { library ->
            libraryPaths.map { workingDir.resolve("$it/$library") }.firstOrNull { it.exists() }?.takeIf { it.isFile }
        }
    }

    private fun List<String>.optionValues(option: String): List<String> =
        zipWithNext().filter { (name, _) -> name == option }.map { (_, value) -> value }

    // The tool accepts both repeated options and comma-separated values for -staticLibrary and -libraryPath,
    // and keeps empty segments.
    private fun List<String>.listOptionValues(option: String): List<String> =
        optionValues(option).flatMap { it.split(',') }

    private fun resolveApiNotesFiles(): List<File> {
        val defFileConfig = readDefFileConfig()
        if (defFileConfig == null || !defFileConfig.apiNotesSwiftName) return emptyList()

        // includeDirs are tracked as a whole by allHeadersDirs
        val options = defFileConfig.compilerOpts + compilerOpts
        return defFileConfig.modules.flatMap { module ->
            options.optionPaths("-I").map { "$it/$module.apinotes" } +
                    options.optionPaths("-F").map { "$it/$module.framework/Headers/$module.apinotes" }
        }.map { projectDirectory.asFile.resolve(it) }.filter { it.isFile }
    }

    // Only the `-Idir` form, which is what KGP itself generates
    private fun List<String>.optionPaths(option: String): List<String> =
        filter { it.startsWith(option) }.map { it.removePrefix(option) }

    // Null when there is no .def file or it doesn't exist yet
    private fun readDefFileConfig(): DefFile.DefFileConfig? =
        definitionFile.orNull?.asFile?.takeIf { it.exists() }?.let { DefFile(it, konanTarget).config }

}
