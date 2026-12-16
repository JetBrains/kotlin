/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.test.base

import com.intellij.mock.MockApplication
import com.intellij.mock.MockProject
import com.intellij.openapi.Disposable
import org.jetbrains.kotlin.analysis.api.platform.KotlinDeserializedDeclarationsOrigin
import org.jetbrains.kotlin.analysis.api.platform.KotlinPlatformSettings
import org.jetbrains.kotlin.analysis.api.platform.declarations.KotlinAnnotationsResolverFactory
import org.jetbrains.kotlin.analysis.api.platform.declarations.KotlinDeclarationProviderFactory
import org.jetbrains.kotlin.analysis.api.platform.declarations.KotlinDeclarationProviderMerger
import org.jetbrains.kotlin.analysis.api.platform.modification.KotlinModificationTrackerFactory
import org.jetbrains.kotlin.analysis.api.platform.packages.KotlinPackageProviderFactory
import org.jetbrains.kotlin.analysis.api.platform.packages.KotlinPackageProviderMerger
import org.jetbrains.kotlin.analysis.api.platform.scripting.KaScriptAnalysisConfigurationFactory
import org.jetbrains.kotlin.analysis.api.platform.scripting.KotlinScriptAnalysisConfiguration
import org.jetbrains.kotlin.analysis.api.platform.scripting.KotlinScriptAnalysisConfigurationProvider
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.api.standalone.fir.declarations.KotlinStandaloneAnnotationsResolverFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.declarations.KotlinStandaloneDeclarationProviderFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.declarations.KotlinStandaloneDeclarationProviderMerger
import org.jetbrains.kotlin.analysis.api.standalone.fir.modification.KotlinStandaloneModificationTrackerFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.packages.KotlinStandalonePackageProviderFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.packages.KotlinStandalonePackageProviderMerger
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.StandaloneProjectFactory
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.createForAnalysisApi
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.ktTestModuleStructure
import org.jetbrains.kotlin.analysis.test.framework.services.configuration.AnalysisApiBinaryLibraryIndexingMode
import org.jetbrains.kotlin.analysis.test.framework.services.configuration.libraryIndexingConfiguration
import org.jetbrains.kotlin.analysis.test.framework.services.environmentManager
import org.jetbrains.kotlin.analysis.test.framework.test.configurators.AnalysisApiTestServiceRegistrar
import org.jetbrains.kotlin.analysis.test.framework.test.configurators.TestModuleKind
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.scriptingHostConfiguration
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.CliScriptDefinitionProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.ScriptCompilationConfigurationProviderOverDefinitionProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.ScriptRefinedCompilationConfigurationCacheImpl
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptCompilationConfigurationProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinitionProvider
import org.jetbrains.kotlin.scripting.resolve.KtFileScriptSource
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.NO_RUNTIME
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.moduleStructure
import kotlin.script.experimental.host.with
import kotlin.script.experimental.host.withDefaultsFrom
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration

object AnalysisApiBaseTestServiceRegistrar : AnalysisApiTestServiceRegistrar() {
    override fun registerProjectServices(project: MockProject, testServices: TestServices) {
        project.apply {
            registerPlatformSettings(testServices)

            registerService(KotlinModificationTrackerFactory::class.java, KotlinStandaloneModificationTrackerFactory::class.java)

            val scriptDefinitionProvider = CliScriptDefinitionProvider()
            registerService(ScriptDefinitionProvider::class.java, scriptDefinitionProvider)
            registerService(TestScriptAnalysisState::class.java, TestScriptAnalysisState(scriptDefinitionProvider))
        }
    }

    private fun MockProject.registerPlatformSettings(testServices: TestServices) {
        val deserializedDeclarationsOrigin = when (testServices.libraryIndexingConfiguration.binaryLibraryIndexingMode) {
            AnalysisApiBinaryLibraryIndexingMode.INDEX_STUBS -> KotlinDeserializedDeclarationsOrigin.STUBS
            AnalysisApiBinaryLibraryIndexingMode.NO_INDEXING -> KotlinDeserializedDeclarationsOrigin.BINARIES
        }

        val settings = object : KotlinPlatformSettings {
            override val deserializedDeclarationsOrigin: KotlinDeserializedDeclarationsOrigin = deserializedDeclarationsOrigin
        }

        registerService(KotlinPlatformSettings::class.java, settings)
    }

    override fun registerProjectModelServices(project: MockProject, disposable: Disposable, testServices: TestServices) {
        val moduleStructure = testServices.ktTestModuleStructure
        val testKtFiles = moduleStructure.mainModules.flatMap { it.ktFiles }

        // We explicitly exclude decompiled libraries. Their decompiled PSI files are indexed by the declaration provider, so it shouldn't
        // additionally build and index stubs for the library.
        val mainBinaryModules = moduleStructure.mainModules
            .filter { it.moduleKind == TestModuleKind.LibraryBinary }
            .mapNotNull {
                // Builtins have `TestModuleKind.LibraryBinary` but `KaBuiltinsModule`
                // See KT-69367, builtins should probably be handled another way
                it.ktModule as? KaLibraryModule
            }

        val sharedBinaryDependencies = moduleStructure.binaryModules.toMutableSet()
        for (mainModule in moduleStructure.mainModules) {
            val ktModule = mainModule.ktModule
            if (ktModule !is KaLibraryModule) continue
            sharedBinaryDependencies -= ktModule
        }

        val mainBinaryRoots = StandaloneProjectFactory.getVirtualFilesForLibraryRoots(
            mainBinaryModules.flatMap { it.binaryRoots },
            testServices.environmentManager.getApplicationEnvironment(),
        ).distinct()

        val mainBinaryVirtualFiles = mainBinaryModules.flatMap { it.binaryVirtualFiles }.distinct()

        val sharedBinaryRoots = StandaloneProjectFactory.getVirtualFilesForLibraryRoots(
            sharedBinaryDependencies.flatMap { binary -> binary.binaryRoots },
            testServices.environmentManager.getApplicationEnvironment()
        ).distinct()

        val sharedBinaryVirtualFiles = sharedBinaryDependencies.flatMap { it.binaryVirtualFiles }.distinct()

        project.apply {
            registerService(KotlinAnnotationsResolverFactory::class.java, KotlinStandaloneAnnotationsResolverFactory(project, testKtFiles))

            val shouldBuildStubsForBinaryLibraries =
                testServices.libraryIndexingConfiguration.binaryLibraryIndexingMode == AnalysisApiBinaryLibraryIndexingMode.INDEX_STUBS

            val declarationProviderFactory = KotlinStandaloneDeclarationProviderFactory(
                project,
                testServices.environmentManager.getApplicationEnvironment(),
                testKtFiles,
                binaryRoots = mainBinaryRoots + mainBinaryVirtualFiles,
                sharedBinaryRoots = sharedBinaryRoots + sharedBinaryVirtualFiles,
                skipBuiltins = testServices.moduleStructure.allDirectives.contains(NO_RUNTIME),
                shouldBuildStubsForBinaryLibraries = shouldBuildStubsForBinaryLibraries,
                shouldComputeBinaryLibraryPackageSets = true,
                postponeIndexing = true,
            )

            registerService(
                KotlinDeclarationProviderFactory::class.java, declarationProviderFactory
            )
            registerService(KotlinDeclarationProviderMerger::class.java, KotlinStandaloneDeclarationProviderMerger(project))
            registerService(
                KotlinPackageProviderFactory::class.java,
                KotlinStandalonePackageProviderFactory(project, testKtFiles, declarationProviderFactory, sharedBinaryRoots),
            )
            registerService(KotlinPackageProviderMerger::class.java, KotlinStandalonePackageProviderMerger(project))
        }
    }

    override fun registerApplicationServices(application: MockApplication, disposable: Disposable, testServices: TestServices) {
        application.registerService(KotlinScriptAnalysisConfigurationProvider::class.java, TestScriptAnalysisConfigurationProvider())
    }
}

private class TestScriptAnalysisState(val definitionProvider: CliScriptDefinitionProvider) {
    val refinedConfigurationsCache = ScriptRefinedCompilationConfigurationCacheImpl()
}

private class TestScriptAnalysisConfigurationProvider : KotlinScriptAnalysisConfigurationProvider {
    override fun getConfiguration(module: KaScriptModule): KotlinScriptAnalysisConfiguration? {
        val state = module.project.getService(TestScriptAnalysisState::class.java)
        val definitionProvider = state.definitionProvider
        val definition = definitionProvider.findDefinition(KtFileScriptSource(module.file)) ?: definitionProvider.getDefaultDefinition()
        val hostConfiguration = definition.hostConfiguration.withDefaultsFrom(defaultJvmScriptingHostConfiguration).with {
            scriptCompilationConfigurationProvider(ScriptCompilationConfigurationProviderOverDefinitionProvider(definitionProvider))
            scriptRefinedCompilationConfigurationsCache(state.refinedConfigurationsCache)
        }
        val compilerConfiguration = CompilerConfiguration.createForAnalysisApi().apply { scriptingHostConfiguration = hostConfiguration }
        return KaScriptAnalysisConfigurationFactory.getInstance()?.create(compilerConfiguration)
    }
}
