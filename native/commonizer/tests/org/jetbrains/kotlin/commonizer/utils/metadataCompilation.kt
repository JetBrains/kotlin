/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.commonizer.utils

import com.intellij.openapi.Disposable
import org.jetbrains.kotlin.backend.common.eliminateLibrariesWithDuplicatedUniqueNames
import org.jetbrains.kotlin.backend.common.phaser.then
import org.jetbrains.kotlin.backend.common.reportLoadingProblemsIfAny
import org.jetbrains.kotlin.cli.common.*
import org.jetbrains.kotlin.cli.common.config.ContentRoot
import org.jetbrains.kotlin.cli.common.config.KotlinSourceRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.K2MetadataConfigurationKeys
import org.jetbrains.kotlin.cli.pipeline.ConfigurationPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.PipelineContext
import org.jetbrains.kotlin.cli.pipeline.PipelinePhase
import org.jetbrains.kotlin.cli.pipeline.metadata.*
import org.jetbrains.kotlin.commonizer.CommonizerLogLevel
import org.jetbrains.kotlin.commonizer.CompiledDependency
import org.jetbrains.kotlin.commonizer.cli.CliLogger
import org.jetbrains.kotlin.commonizer.konan.DefaultModulesProvider
import org.jetbrains.kotlin.commonizer.konan.NativeLibrary
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.config.phaser.CompilerPhase
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.invokeToplevel
import org.jetbrains.kotlin.ir.backend.js.moduleName
import org.jetbrains.kotlin.library.KotlinAbiVersion
import org.jetbrains.kotlin.library.KotlinAbiVersion.Companion.FIRST_SUPPORTED_COMPILER_VERSION
import org.jetbrains.kotlin.library.SerializedMetadata
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.platform.CommonPlatforms
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.platform.jvm.isJvm
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.jetbrains.kotlin.utils.FileUtilKt
import java.io.File

data class NamedMetadata(
    val name: Name,
    val metadata: SerializedMetadata,
) {
    constructor(name: String, metadata: SerializedMetadata) : this(Name.special("<${name}>"), metadata)
}

infix fun SerializedMetadata.named(name: String) = NamedMetadata(name, this)

internal fun nativeDistributionPath(): File =
    System.getProperty("kotlin.internal.native.test.nativeHome")?.let(::File)
        ?: error("Missing 'kotlin.internal.native.test.nativeHome' system property")

private fun nativeDistributionKlibPath(): File = nativeDistributionPath().resolve("klib")

private fun stdlibPath(): File = nativeDistributionKlibPath().resolve("common").resolve("stdlib")

private fun mockJdk(): File = KtTestUtil.findMockJdkRtJar()

/**
 * NB: the stdlib is supposed to come first.
 * See [org.jetbrains.kotlin.library.loader.KlibLoaderResult] (KT-65837).
 */
fun loadStdlibMetadata() = loadStdlibMetadata(KotlinTestUtils.newConfiguration())

fun loadStdlibMetadata(configuration: CompilerConfiguration): NamedMetadata {
    val kotlinLoaderResult = KlibLoader {
        libraryPaths(stdlibPath())
        minPermittedAbiVersion(KotlinAbiVersion.FIRST_SUPPORTED, FIRST_SUPPORTED_COMPILER_VERSION)
        maxPermittedAbiVersion(KotlinAbiVersion.CURRENT)
    }.load()
        .apply { reportLoadingProblemsIfAny(configuration, allAsErrors = true) }
        // TODO (KT-76785): Handling of duplicated names is a workaround that needs to be removed in the future.
        .eliminateLibrariesWithDuplicatedUniqueNames(configuration)

    val stdlib = kotlinLoaderResult.librariesStdlibFirst.firstOrNull() ?: error("No stdlib found")
    val dummyLogger = CliLogger(CommonizerLogLevel.Quiet, 2)
    val stdlibModuleProvider = DefaultModulesProvider.forDependencies(listOf(NativeLibrary(stdlib)), dummyLogger)

    return NamedMetadata(stdlib.moduleName, stdlibModuleProvider.loadModuleMetadata(stdlib.moduleName))
}

fun createEmptyModule(name: String, disposable: Disposable): SerializedMetadata =
    createModule(createEmptyInlineSourceModule(name), disposable).second.metadata

fun createModule(
    module: InlineSourceBuilder.Module,
    disposable: Disposable,
): Pair<CompilerConfiguration, MetadataInMemorySerializationArtifact> {
    val moduleRoot = FileUtilKt.createTempDirectory(module.name, suffix = null)
    module.sourceFiles.forEach { sourceFile ->
        moduleRoot.resolve(sourceFile.name).writeText(sourceFile.content)
    }

    val dependencyToMetadata = mutableMapOf<InlineSourceBuilder.Module, CompiledDependency>()
    val compiledDependenciesRoot = FileUtilKt.createTempDirectory(module.name, suffix = null)

    // TODO: avoid recompiling the same dependencies of dependencies multiple times, see use sites of `createModule()`
    return serializeModuleAndAllDependenciesToMetadata(module, disposable, dependencyToMetadata, compiledDependenciesRoot)
}

fun serializeModuleAndAllDependenciesToMetadata(
    module: InlineSourceBuilder.Module,
    disposable: Disposable,
    dependencyToMetadata: MutableMap<InlineSourceBuilder.Module, CompiledDependency>,
    compiledDependenciesRoot: File,
): Pair<CompilerConfiguration, MetadataInMemorySerializationArtifact> {
    val moduleRoot = FileUtilKt.createTempDirectory(module.name, suffix = null)

    module.sourceFiles.forEach { sourceFile ->
        moduleRoot.resolve(sourceFile.name).writeText(sourceFile.content)
    }

    for (dependency in module.dependencies + module.refinesDependencies) {
        if (dependency !in dependencyToMetadata) {
            if (dependency.precompiledArtifact != null) {
                // NB: ignores transitive pre-compiled dependencies.
                dependencyToMetadata[dependency] = dependency.precompiledArtifact
                continue
            }

            val [configuration, dependencyArtifact] = serializeModuleAndAllDependenciesToMetadata(
                dependency, disposable, dependencyToMetadata, compiledDependenciesRoot,
            )
            configuration.metadataDestinationDirectory = File(compiledDependenciesRoot.path + File.pathSeparator + dependency.name)
            dependencyToMetadata[dependency] = CompiledDependency(
                namedMetadata = dependencyArtifact.metadata named dependency.name,
                destination = MetadataKlibFileWriterPhase.executePhase(dependencyArtifact).destination,
            )
        }
    }

    return serializeModuleToMetadata(
        module.name, moduleRoot, CommonPlatforms.defaultCommonPlatform, disposable,
        regularDependencies = module.dependencies.map { dependency ->
            dependencyToMetadata[dependency]?.let { JvmClasspathRoot(File(it.destination)) }
                ?: error("Missing dependency metadata for ${dependency.name}")
        },
        refinesDependencies = module.refinesDependencies.map { dependency ->
            dependencyToMetadata[dependency]?.destination
                ?: error("Missing dependency metadata for ${dependency.name}")
        },
    )
}

fun serializeModuleToMetadata(
    moduleName: String,
    moduleRoot: File,
    targetPlatform: TargetPlatform,
    disposable: Disposable,
    regularDependencies: List<ContentRoot> = emptyList(),
    refinesDependencies: List<String> = emptyList(),
    isCommon: Boolean = false,
    firTransformationPhase: PipelinePhase<MetadataFrontendPipelineArtifact, MetadataFrontendPipelineArtifact>? = null,
): Pair<CompilerConfiguration, MetadataInMemorySerializationArtifact> {
    check(Name.isValidIdentifier(moduleName))

    val configuration = KotlinTestUtils.newConfiguration()
    configuration.put(CommonConfigurationKeys.MODULE_NAME, moduleName)
    configuration.allowKotlinPackage = true

    configuration.languageVersionSettings = LanguageVersionSettingsImpl(
        LanguageVersion.LATEST_STABLE, ApiVersion.LATEST_STABLE,
        specificFeatures = mapOf(
            LanguageFeature.MultiPlatformProjects to LanguageFeature.State.ENABLED,
            LanguageFeature.AllowExpectValueClassesWithNoPrimaryConstructor to LanguageFeature.State.ENABLED,
            LanguageFeature.AllowMultipleExpectsForSingleActual to LanguageFeature.State.ENABLED,
        ),
        analysisFlags = mapOf(AnalysisFlags.allowKotlinPackage to true)
    )

    configuration.targetPlatform = targetPlatform
    configuration.renderDiagnosticInternalName = true

    configuration.contentRoots += regularDependencies + refinesDependencies.map { JvmClasspathRoot(File(it)) }
    configuration.putIfNotNull(K2MetadataConfigurationKeys.REFINES_PATHS, refinesDependencies.takeIf { it.isNotEmpty() })
    configuration.contentRoots += moduleRoot.walkTopDown()
        .filter { it.isFile }
        .map { KotlinSourceRoot(it.path, isCommon, hmppModuleName = null) }
        .toList()
    configuration.contentRoots += JvmClasspathRoot(stdlibPath())
    if (targetPlatform.isJvm()) {
        configuration.contentRoots += JvmClasspathRoot(mockJdk())
    }

    val performanceManager = createPerformanceManagerFor(JvmPlatforms.unspecifiedJvmPlatform)

    val phaseConfig = PhaseConfig()
    val context = PipelineContext(
        performanceManager,
        kaptMode = false,
    )

    val configurationArtifact = ConfigurationPipelineArtifact(configuration, disposable)
    val serializationPipeline = MetadataFrontendPipelinePhase thenMaybe firTransformationPhase then MetadataKlibInMemorySerializerPhase
    return configuration to serializationPipeline.invokeToplevel(phaseConfig, context, configurationArtifact)
}

private infix fun <Context : LoggingContext, Input, Output> CompilerPhase<Context, Input, Output>.thenMaybe(
    other: CompilerPhase<Context, Output, Output>?
): CompilerPhase<Context, Input, Output> = when (other) {
    null -> this
    else -> this then other
}
