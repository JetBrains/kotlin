/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("PackageDirectoryMismatch") // Old package for compatibility
package org.jetbrains.kotlin.gradle.tasks

import org.gradle.api.Action
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.*
import org.gradle.api.tasks.Optional
import org.gradle.work.NormalizeLineEndings
import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.commonizer.KonanDistribution
import org.jetbrains.kotlin.compilerRunner.*
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.*
import org.jetbrains.kotlin.gradle.internal.UsesClassLoadersCachingBuildService
import org.jetbrains.kotlin.gradle.internal.properties.nativeProperties
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext.Companion.create
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.mpp.*
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.useXcodeMessageStyle
import org.jetbrains.kotlin.gradle.plugin.statistics.CompilerArgumentMetrics
import org.jetbrains.kotlin.gradle.plugin.statistics.UsesBuildFusService
import org.jetbrains.kotlin.gradle.report.UsesBuildMetricsService
import org.jetbrains.kotlin.gradle.targets.native.DisableNativeCacheSettings
import org.jetbrains.kotlin.gradle.targets.native.UsesKonanPropertiesBuildService
import org.jetbrains.kotlin.gradle.targets.native.appliesTo
import org.jetbrains.kotlin.gradle.targets.native.internal.listLibraryFiles
import org.jetbrains.kotlin.gradle.targets.native.internal.getOriginalPlatformLibrariesForTargetWithKonanDistribution
import org.jetbrains.kotlin.gradle.targets.native.tasks.CompilerPluginData
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeLinkOutputs
import org.jetbrains.kotlin.gradle.targets.native.toolchain.KotlinNativeFromToolchainProvider
import org.jetbrains.kotlin.gradle.targets.native.toolchain.KotlinNativeProvider
import org.jetbrains.kotlin.gradle.targets.native.toolchain.NoopKotlinNativeProvider
import org.jetbrains.kotlin.gradle.targets.native.toolchain.UsesKotlinNativeBundleBuildService
import org.jetbrains.kotlin.gradle.utils.*
import org.jetbrains.kotlin.internal.compilerRunner.native.KotlinNativeCompilerRunner
import org.jetbrains.kotlin.internal.compilerRunner.native.KotlinNativeToolRunner
import org.jetbrains.kotlin.internal.compilerRunner.native.UsesKotlinNativeToolParallelismProbe
import org.jetbrains.kotlin.konan.target.CompilerOutputKind
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.jetbrains.kotlin.tooling.core.toKotlinVersion
import org.jetbrains.kotlin.util.capitalizeDecapitalize.toLowerCaseAsciiOnly
import java.io.File
import java.io.Serializable
import java.util.*
import javax.inject.Inject

/**
 * A task producing a final binary from a compilation.
 */
@CacheableTask
abstract class KotlinNativeLink
@Inject
constructor(
    @Internal
    @Transient // This property can't be accessed in the execution phase
    val binary: NativeBinary,
    private val objectFactory: ObjectFactory,
) : AbstractKotlinCompileTool<K2NativeCompilerArguments>(objectFactory),
    UsesKonanPropertiesBuildService,
    UsesBuildMetricsService,
    UsesClassLoadersCachingBuildService,
    KotlinToolTask<KotlinCommonCompilerToolOptions>,
    UsesKotlinNativeBundleBuildService,
    UsesKotlinNativeToolParallelismProbe,
    UsesKotlinToolingDiagnostics,
    UsesBuildFusService {

    init {
        outputs.upToDateWhen {
            // upToDateWhen executes after configuration phase, but before inputs are calculated,
            when (val kotlinNativeProvider = kotlinNativeProvider.get()) {
                is KotlinNativeFromToolchainProvider -> kotlinNativeProvider.konanDistributionProvider.get().root.exists()
                is NoopKotlinNativeProvider -> true
            }
        }
    }

    // Used by IDEA import, should be addressed via KTIJ-38346
    @Deprecated("Visibility will be lifted to private in future Kotlin releases", level = DeprecationLevel.ERROR)
    @get:Internal
    val compilation: KotlinNativeCompilation
        get() = binary.compilation

    final override val toolOptions: KotlinCommonCompilerToolOptions = objectFactory
        .newInstance<KotlinCommonCompilerToolOptionsDefault>()

    // Other tasks put files next to the binary (KT-89241), so the directory is not an
    // output. The task declares the files it writes, see linkOutputs.
    @get:Internal
    override val destinationDirectory: DirectoryProperty = binary.outputDirectoryProperty

    @Suppress("DEPRECATION_ERROR")
    @get:Internal
    internal val konanTarget = compilation.konanTarget

    @get:InputDirectory
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    internal val customSdkDirectory: File? = binary.compilation.target.customSdkPreset?.sdk?.root

    private val objects = project.objects
    private val simpleKotlinNativeVersion = project.nativeProperties.kotlinNativeVersion

    // FIXME: The reason we maintain this list of libraries to exclude is to support different use cases:
    //
    // - The Kotlin/Native compiler does not require stdlib or platform dependencies to be passed in for compilation, so we're
    //   filtering them out before passing the list of libraries to the compiler (see KT-61559).
    // - Tools like Dokka and KSP expect compilation.compileDependencyFiles to include all libraries.
    //
    // It would be great to simplify this logic in the future, as it's currently a source of inconsistency and confusion.
    @get:Internal
    internal val excludeDependencies
        get() = if (customSdkDirectory != null) {
            objects.fileCollection().from(customSdkDirectory.resolve("platformLibs").listLibraryFiles())
        } else {
            objects.getOriginalPlatformLibrariesForTargetWithKonanDistribution(actualNativeHomeDirectory.map {
                KonanDistribution(it)
            }, konanTarget)
        }

    @get:Classpath
    @get:NormalizeLineEndings
    override val libraries: ConfigurableFileCollection = objectFactory.fileCollection().from(
        {
            // Avoid resolving these dependencies during task graph construction when we can't build the target:
            @Suppress("DEPRECATION_ERROR")
            if (konanTarget.enabledOnCurrentHostForBinariesCompilation) compilation.compileDependencyFiles.exclude(excludeDependencies)
            else objectFactory.fileCollection()
        }
    )

    @get:Input
    val outputKind: CompilerOutputKind by lazyConvention { binary.outputKind.compilerOutputKind }

    @get:Input
    val optimized: Boolean by lazyConvention { binary.optimized }

    @get:Input
    val debuggable: Boolean by lazyConvention { binary.debuggable }

    @get:Input
    val baseName: String by lazyConvention { binary.baseName }

    @get:Internal
    internal val disableCacheSettings: ListProperty<DisableNativeCacheSettings> = objectFactory.listPropertyWithConvention(
        binary.disableCacheSettings
    )

    @get:Input
    internal val binaryName: Provider<String> = objectFactory.providerWithLazyConvention { binary.name }

    @get:Input
    internal val binaryBuildType: Provider<String> = objectFactory.providerWithLazyConvention {
        binary.buildType.name.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    @get:Internal
    internal val disableCache: Provider<Boolean> = objects.propertyWithConvention(
        simpleKotlinNativeVersion
            .map { KotlinToolingVersion(it) }
            .zip(disableCacheSettings) { version, settings ->
                customSdkDirectory != null || settings.any { it.appliesTo(version) }
            }
    )

    @get:Internal
    internal val konanCacheKind: Provider<NativeCacheKind> = konanPropertiesService.zip(disableCache) { service, isCacheDisabled ->
        if (isCacheDisabled) {
            NativeCacheKind.NONE
        } else {
            service.defaultCacheKindForTarget(konanTarget)
        }
    }

    @get:Input
    internal val effectiveCacheSettings: Provider<CacheSettingsInput> =
        konanPropertiesService.zip(disableCache) { service, isCacheDisabled ->
            if (service.cacheWorksFor(konanTarget)) {
                val cacheKind = if (isCacheDisabled) NativeCacheKind.NONE else service.defaultCacheKindForTarget(konanTarget)
                CacheSettingsInput.Configured(cacheKind)
            } else {
                CacheSettingsInput.NonCacheableTarget
            }
        }

    internal sealed interface CacheSettingsInput : Serializable {
        object NonCacheableTarget : CacheSettingsInput
        data class Configured(val kind: NativeCacheKind) : CacheSettingsInput
    }

    @Suppress("DEPRECATION_ERROR")
    @Deprecated(KOTLIN_OPTIONS_AS_TOOLS_DEPRECATION_MESSAGE)
    @get:Internal
    val kotlinOptions: KotlinCommonToolOptions = object : KotlinCommonToolOptions {
        @OptIn(InternalKotlinGradlePluginApi::class)
        @Deprecated(
            message = KOTLIN_OPTIONS_DEPRECATION_MESSAGE,
            level = DeprecationLevel.ERROR,
        )
        override val options: KotlinCommonCompilerToolOptions
            get() = toolOptions
    }

    @Deprecated(KOTLIN_OPTIONS_AS_TOOLS_DEPRECATION_MESSAGE)
    @Suppress("DEPRECATION_ERROR")
    fun kotlinOptions(fn: KotlinCommonToolOptions.() -> Unit) {
        @Suppress("DEPRECATION")
        kotlinOptions.fn()
    }

    @Deprecated(KOTLIN_OPTIONS_AS_TOOLS_DEPRECATION_MESSAGE)
    @Suppress("DEPRECATION_ERROR")
    fun kotlinOptions(fn: Action<KotlinCommonToolOptions>) {
        @Suppress("DEPRECATION")
        fn.execute(kotlinOptions)
    }

    // Binary-specific options.
    private val _entryPoint: String by lazyConvention { (binary as? Executable)?.entryPoint.orEmpty() }

    @get:Input
    @get:Optional
    val entryPoint: String?
        get() = _entryPoint.ifEmpty { null }

    @get:Input
    val linkerOpts: List<String> by lazyConvention { binary.linkerOpts }

    @get:PathSensitive(PathSensitivity.RELATIVE)
    @get:InputFiles
    internal val linkerOptsFiles: ConfigurableFileCollection = objectFactory.fileCollection().apply {
        val projectDirectory = project.layout.projectDirectory
        // linkerOpts is still an input itself. Register existing options that point to files
        // lazily so that files created after task initialization are also tracked.
        val linkerOptPaths = objectFactory.fileCollection()
        linkerOptPaths.from({
            linkerOpts.map { projectDirectory.file(it) }
        })
        from(linkerOptPaths.filter { it.isFile })
    }

    /**
     * FIXME: KT-85118 This @Input annotation is incorrect and will not be part of KotlinNativeLink fingerprint because it is now used to
     * pass linker options in doFirst
     */
    @get:Input
    internal val additionalLinkerOpts: MutableList<String> = mutableListOf()

    @get:PathSensitive(PathSensitivity.RELATIVE)
    @get:InputFiles
    @get:NormalizeLineEndings
    internal abstract val linkerOptionsProducerFingerprint: ConfigurableFileCollection

    @get:Input
    val binaryOptions: Map<String, String> by lazy { PropertiesProvider(project).nativeBinaryOptions + binary.binaryOptions }

    @get:Input
    val processTests: Boolean by lazyConvention { binary is TestExecutable }

    @get:Classpath
    @get:NormalizeLineEndings
    val exportLibraries: FileCollection get() = exportLibrariesResolvedConfiguration?.files ?: objectFactory.fileCollection()

    private val exportLibrariesResolvedConfiguration = if (binary is AbstractNativeLibrary) {
        LazyResolvedConfigurationWithArtifacts(project.configurations.maybeCreateResolvable(binary.exportConfigurationName))
    } else {
        null
    }

    @get:Input
    val isStaticFramework: Boolean by lazyConvention { binary.let { it is Framework && it.isStatic } }

    @get:Input
    val exportKdoc: Provider<Boolean> = when (binary) {
        is Framework -> binary.exportKdoc
        else -> objectFactory.property(false)
    }

    @Suppress("DEPRECATION_ERROR")
    @get:Input
    val target: String = compilation.konanTarget.name


    @get:Internal
    val apiFiles: ConfigurableFileCollection = objectFactory.fileCollection()

    @get:Internal
    internal val externalDependenciesBuildCompilerArgs: ListProperty<String> = objectFactory.listProperty<String>().empty()

    private class CacheSettings(
        val icEnabled: Boolean,
        val threads: Int,
        val gradleUserHomeDir: File,
        val gradleBuildDir: File,
        val enabledWithOptimizations: Boolean,
    )

    private val cacheSettings = CacheSettings(
        project.isKonanIncrementalCompilationEnabled(konanTarget),
        project.getKonanParallelThreads(),
        project.gradle.gradleUserHomeDir,
        project.layout.buildDirectory.get().asFile,
        PropertiesProvider(project).nativeEnableReleaseBinaryCache,
    )

    override fun createCompilerArguments(context: CreateCompilerArgumentsContext) = context.create<K2NativeCompilerArguments> {
        val compilerPlugins = listOfNotNull(
            compilerPluginClasspath?.let { CompilerPluginData(it, compilerPluginOptions) },
            kotlinPluginData?.orNull?.let { CompilerPluginData(it.classpath, it.options) }
        )

        primitive { args ->
            args.outputName = outputFile.get().absolutePath
            args.optimization = optimized
            args.debug = debuggable
            args.enableAssertions = debuggable
            args.target = target
            args.customSdk = customSdkDirectory?.path
            args.produce = outputKind.name.toLowerCaseAsciiOnly()
            args.multiPlatform = true
            args.nostdlib = true
            args.exportKDoc = exportKdoc.get()
            args.pluginOptions = compilerPlugins.flatMap { it.options.arguments }.toTypedArray()
            args.generateTestRunner = processTests
            args.mainPackage = entryPoint
            args.singleLinkerArguments = (linkerOpts + additionalLinkerOpts).toTypedArray()
            args.binaryOptions = binaryOptions.map { (key, value) -> "$key=$value" }.toTypedArray()
            args.staticFramework = isStaticFramework
            args.konanDataDir = kotlinNativeProvider.get().konanDataDir.orNull

            KotlinCommonCompilerToolOptionsHelper.fillCompilerArguments(toolOptions, args)
        }

        pluginClasspath { args ->
            args.pluginClasspaths = compilerPlugins.flatMap { classpath -> runSafe { classpath.files } ?: emptySet() }.toPathsArray()
        }

        dependencyClasspath { args ->
            args.libraries = runSafe {
                libraries.exclude(excludeDependencies).files.filterKlibsPassedToCompiler(this@KotlinNativeLink)
            }?.toPathsArray() ?: emptyArray()
            args.exportedLibraries = runSafe { exportLibraries.files.filterKlibsPassedToCompiler(this@KotlinNativeLink) }?.toPathsArray() ?: emptyArray()
            args.friendModules = runSafe { friendModule.files.toList().takeIf { it.isNotEmpty() } }
                ?.joinToString(File.pathSeparator) { it.absolutePath }
        }

        sources { args ->
            args.includes = sourceFiles.files.toPathsArray()
        }
    }

    private fun validatedExportedLibraries() {
        if (exportLibrariesResolvedConfiguration == null) return

        val failed = mutableSetOf<ResolvedDependencyResult>()
        exportLibrariesResolvedConfiguration
            .allDependencies
            .filterIsInstance<ResolvedDependencyResult>()
            .forEach {
                val dependencyFiles = exportLibrariesResolvedConfiguration.getArtifacts(it).map { it.file }
                    .filterKlibsPassedToCompiler(this@KotlinNativeLink)
                if (!apiFiles.files.containsAll(dependencyFiles)) {
                    failed.add(it)
                }
            }

        check(failed.isEmpty()) {
            val failedDependenciesList = failed.joinToString(separator = "\n") {
                val componentId = it.selected.id
                when (componentId) {
                    is ModuleComponentIdentifier -> "|Files: ${exportLibrariesResolvedConfiguration.getArtifacts(it).map { it.file }}"
                    is ProjectComponentIdentifier -> "|Project ${componentId.projectPath}"
                    else -> "|${componentId.displayName}"
                }
            }

            """
                |Following dependencies exported in the ${binaryName.get()} binary are not specified as API-dependencies of a corresponding source set:
                |
                $failedDependenciesList
                |
                |Please add them in the API-dependencies and rerun the build.
            """.trimMargin()
        }
    }

    private fun validateBinaryConfiguration() {
        if (hasIncompatibleConfiguration) {
            reportDiagnostic(
                KotlinToolingDiagnostics.IncompatibleBinaryTaskConfiguration(
                    path,
                    binaryName.get(),
                    debuggable,
                    optimized
                )
            )
        }
    }

    private fun validateDisabledNativeCache() {
        val settings = disableCacheSettings.get()
        if (settings.isEmpty()) return

        if (konanPropertiesService.get().defaultCacheKindForTarget(konanTarget) == NativeCacheKind.NONE) {
            // The target has no cache on this host, so the entry is redundant for any Kotlin/Native version.
            settings.forEach { _ ->
                reportDiagnostic(
                    KotlinToolingDiagnostics.NativeCacheRedundantDiagnostic(
                        binaryBuildType.get(),
                        binaryName.get(),
                        konanTarget.visibleName,
                        HostManager.platformName()
                    )
                )
            }
            return
        }

        val nativeVersion = KotlinToolingVersion(simpleKotlinNativeVersion.get())
        settings.filter { it.appliesTo(nativeVersion) }.forEach { disableCache ->
            reportDiagnostic(
                KotlinToolingDiagnostics.NativeCacheDisabledDiagnostic(
                    nativeVersion.toKotlinVersion(),
                    binaryBuildType.get(),
                    binaryName.get(),
                    konanTarget.visibleName,
                    disableCache.reason,
                    disableCache.issueUrl
                )
            )
        }
    }

    @Suppress("DEPRECATION_ERROR")
    @get:Classpath
    @get:NormalizeLineEndings
    protected val friendModule: FileCollection = objectFactory.fileCollection().from({ compilation.friendPaths })

    @get:Nested
    internal val linkOutputs = KotlinNativeLinkOutputs(
        destinationDirectory.map {
            KotlinNativeLinkOutputs.Layout(it.asFile, outputKind, konanTarget, baseName, debuggable, isStaticFramework)
        },
        toolOptions.freeCompilerArgs,
    )

    @get:Internal
    open val outputFile: Provider<File>
        get() = linkOutputs.mainOutput.builtBy(this, objectFactory)

    @Internal
    val compilerPluginOptions = CompilerPluginOptions()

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

    @get:Nested
    internal val kotlinNativeProvider: Property<KotlinNativeProvider> =
        project.objects.propertyWithConvention<KotlinNativeProvider>(
            // For KT-66452 we need to get rid of invocation of 'Task.project'.
            // That is why we moved setting this property to task registration
            // and added convention for backwards compatibility.
            NoopKotlinNativeProvider(project)
        )

    @get:Internal
    internal abstract val kotlinCompilerArgumentsLogLevel: Property<KotlinCompilerArgumentsLogLevel>

    private val actualNativeHomeDirectory = project.nativeProperties.actualNativeHomeDirectory
    private val runnerJvmArgs = project.nativeProperties.jvmArgs
    private val forceDisableRunningInProcess = project.nativeProperties.forceDisableRunningInProcess
    private val useXcodeMessageStyle = project.useXcodeMessageStyle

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

    @TaskAction
    fun compile() {
        val metricsReporter = metrics.get()

        addBuildMetricsForTaskAction(metricsReporter = metricsReporter, languageVersion = null) {
            validateBinaryConfiguration()
            validateDisabledNativeCache()
            validatedExportedLibraries()

            val output = outputFile.get()
            output.parentFile.mkdirs()

            val additionalOptions = mutableListOf<String>().apply {
                addAll(externalDependenciesBuildCompilerArgs.get())
                if (konanCacheKind.get() != NativeCacheKind.NONE
                    && (!optimized || cacheSettings.enabledWithOptimizations)
                    && konanPropertiesService.get().cacheWorksFor(konanTarget)
                ) {
                    add("-Xauto-cache-from=${cacheSettings.gradleUserHomeDir}")
                    add("-Xbackend-threads=${cacheSettings.threads}")
                    if (cacheSettings.icEnabled && !optimized) {
                        val icCacheDir = cacheSettings.gradleBuildDir
                            .resolve("kotlin-native-ic-cache")
                            .resolve(binaryName.get())
                        icCacheDir.mkdirs()
                        add("-Xenable-incremental-compilation")
                        add("-Xic-cache-dir=$icCacheDir")
                    }
                }
            }

            val arguments = createCompilerArguments()
            val buildArguments = ArgumentUtils.convertArgumentsToStringList(arguments) + additionalOptions

            // 'additionalOptions' is appended after serialization, so only the flat list is the complete picture.
            buildFusService.orNull?.reportFusMetrics {
                CompilerArgumentMetrics.collectMetrics(arguments, buildArguments.toTypedArray(), logger, it)
            }

            nativeCompilerRunner.runToolWithWorkers(
                KotlinNativeToolRunner.ToolArguments(
                    shouldRunInProcessMode = !forceDisableRunningInProcess.get(),
                    compilerArgumentsLogLevel = kotlinCompilerArgumentsLogLevel.get(),
                    arguments = buildArguments
                ),
                taskPath = path,
                parallelismProbe = kotlinNativeToolParallelismProbe,
            )
        }
    }

    private inline fun <reified T : Any> lazyConvention(noinline lazyConventionValue: () -> T): Provider<T> {
        return objectFactory.providerWithLazyConvention(lazyConventionValue)
    }
}

internal val String.asValidFrameworkName get() = replace('-', '_')

private val KotlinNativeLink.hasIncompatibleConfiguration get() = (debuggable && optimized) || (!debuggable && !optimized)
