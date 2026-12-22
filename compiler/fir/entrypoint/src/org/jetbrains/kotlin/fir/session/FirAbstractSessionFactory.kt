/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.session

import org.jetbrains.kotlin.cli.diagnosticFactoriesStorage
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.checkers.registerCommonCheckers
import org.jetbrains.kotlin.fir.deserialization.ModuleDataProvider
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.fir.extensions.FirSwitchableExtensionDeclarationsSymbolProvider
import org.jetbrains.kotlin.fir.java.FirCliSession
import org.jetbrains.kotlin.fir.pipeline.registerSyntaxComponent
import org.jetbrains.kotlin.fir.resolve.inference.FirInferenceLogger
import org.jetbrains.kotlin.fir.resolve.providers.DEPENDENCIES_SYMBOL_PROVIDER_QUALIFIED_KEY
import org.jetbrains.kotlin.fir.resolve.providers.FirProvider
import org.jetbrains.kotlin.fir.resolve.providers.FirSymbolProvider
import org.jetbrains.kotlin.fir.resolve.providers.impl.*
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.scopes.FirKotlinScopeProvider
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.syntax.NoParseTreeKind
import org.jetbrains.kotlin.utils.addIfNotNull

/**
 * Describes the role of a source module for which a session is created, used to choose
 * the proper layout of dependency symbol providers (see [FirAbstractSessionFactory]).
 */
enum class KmpModuleKind {
    SingleModule, // used for modules without KMP (pure jvm compilation, for example)
    NonLeafRegularModule, // non-leaf module in KMP compilation when hmpp is disabled
    LeafRegularModule, // leaf module in KMP compilation when hmpp is disabled
    NonLeafHmppModule, // non-leaf module in KMP compilation when hmpp is enabled
    LeafHmppModule; // leaf module in KMP compilation when hmpp is enabled

    companion object {
        fun leafModule(isHmppEnabled: Boolean): KmpModuleKind {
            return if (isHmppEnabled) LeafHmppModule else LeafRegularModule
        }

        fun nonLeafModule(isHmppEnabled: Boolean): KmpModuleKind {
            return if (isHmppEnabled) NonLeafHmppModule else NonLeafRegularModule
        }
    }
}

/**
 * This is the base class for factories, which create various sessions for compilation.
 * Some details are different between platforms, but the main session structure is the same
 * for all platforms and looks like the following:
 *
 * There are three different kinds of sessions:
 * - Source session contains sources which are going to be analyzed with all corresponding components.
 * - Library session contains regular dependencies of the compilation (classpath)
 * - Shared library session contains some special dependencies, like builtins, synthetic kotlin.FunctionN interfaces, etc
 *
 * These three kinds of sessions are used in different schemes, depending on the compilation scheme.
 * There are also three different compilation schemes:
 *
 * ### Regular non-mpp compilation
 *
 * In this scheme all sources are compiled together against fixed dependencies.
 * Sessions layout is the following:
 *
 *
 *  Source session ───────────► Libraries session ───────────► Shared libraries session
 *
 *
 * ### Old mpp compilation
 *
 * This is the MPP compilation scheme, which was used from 2.0 to 2.2.
 * In this scheme all sources are split by source sets, but all sources depend on the same dependencies
 *
 *
 *  Source session (common)   ─────┐
 *            ▲                    │
 *            │                    ├─────► Libraries session ───────────► Shared libraries session
 *            │                    │
 *  Source session (platform) ─────┘
 *
 *
 * ### Hierarchical mpp compilation
 *
 * This is the new MPP compilation scheme, in which each source set depend on it's own set of dependencies
 *
 *
 *  Source session (common)   ───────────────►  Libraries session (common)  ─────────┐
 *            ▲                                                                      │
 *            │                                                                      ├─────► Common shared libraries session
 *            │                                                                      │
 *  Source session (intermediate) ───────────► Libraries session (intermediate) ─────┘
 *            ▲
 *            │
 *            │
 *  Source session (platform) ───────────────► Libraries session (platform) [regular dependencies + shared providers]
 */
@OptIn(PrivateSessionConstructor::class, SessionConfiguration::class)
abstract class FirAbstractSessionFactory<CONTEXT> {

    // ==================================== Shared library session ====================================

    /**
     * Creates session which contains synthetic symbol providers, like builtins provider, synthetic function interface provider, etc.
     *
     * For more information see KDoc to [FirAbstractSessionFactory]
     */
    protected fun createSharedLibrarySession(
        mainModuleName: Name,
        context: CONTEXT,
        languageVersionSettings: LanguageVersionSettings,
        extensionRegistrars: List<FirExtensionRegistrar>,
    ): FirSession {
        return FirCliSession(FirSession.Kind.Library).apply session@{
            registerCliCompilerAndCommonComponents(languageVersionSettings, isFactoryForMetadataCompilation, NoParseTreeKind)
            registerLibrarySessionComponents(context)

            val kotlinScopeProvider = createKotlinScopeProviderForLibrarySession()
            register(FirKotlinScopeProvider::class, kotlinScopeProvider)

            val moduleData = FirBinaryDependenciesModuleData(
                Name.special("<shared dependencies of ${mainModuleName.asString()}>")
            )
            moduleData.bindSession(this)
            register(FirModuleData::class, moduleData)

            FirSessionConfigurator(this).apply {
                for (extensionRegistrar in extensionRegistrars) {
                    registerExtensions(extensionRegistrar.configure())
                }
            }.configure()
            registerCommonComponentsAfterExtensionsAreConfigured()

            val providers = createSharedProviders(this, moduleData, kotlinScopeProvider, context)
            val symbolProvider = FirCachingCompositeSymbolProvider(this, providers)
            register(FirSymbolProvider::class, symbolProvider)
            register(FirProvider::class, FirLibrarySessionProvider(symbolProvider))
        }
    }

    private fun createSharedProviders(
        session: FirSession,
        moduleData: FirModuleData,
        scopeProvider: FirKotlinScopeProvider,
        context: CONTEXT,
    ): List<FirSymbolProvider> {
        return buildList {
            add(FirBuiltinSyntheticFunctionInterfaceProvider(session, moduleData, scopeProvider))
            addIfNotNull(FirExtensionSyntheticFunctionInterfaceProvider.createIfNeeded(session, moduleData, scopeProvider))
            addAll(createPlatformSpecificSharedProviders(session, moduleData, scopeProvider, context))
        }
    }

    protected abstract fun createPlatformSpecificSharedProviders(
        session: FirSession,
        moduleData: FirModuleData,
        scopeProvider: FirKotlinScopeProvider,
        context: CONTEXT,
    ): List<FirSymbolProvider>

    // ==================================== Library session ====================================

    /**
     * Creates session which contains symbol providers for regular dependencies (classpath)
     *
     * For more information see KDoc to [FirAbstractSessionFactory]
     */
    protected fun createLibrarySession(
        context: CONTEXT,
        sharedLibrarySession: FirSession,
        moduleDataProvider: ModuleDataProvider,
        languageVersionSettings: LanguageVersionSettings,
        extensionRegistrars: List<FirExtensionRegistrar>,
        createSeparateSharedProvidersInHmppCompilation: Boolean,
        createProviders: (FirSession, FirKotlinScopeProvider) -> List<FirSymbolProvider>,
    ): FirSession {
        return FirCliSession(FirSession.Kind.Library).apply session@{
            moduleDataProvider.allModuleData.forEach {
                it.bindSession(this)
            }

            registerCliCompilerAndCommonComponents(languageVersionSettings, isFactoryForMetadataCompilation, NoParseTreeKind)
            registerLibrarySessionComponents(context)
            register(FirBuiltinSyntheticFunctionInterfaceProvider::class, sharedLibrarySession.syntheticFunctionInterfacesSymbolProvider)

            val kotlinScopeProvider = createKotlinScopeProviderForLibrarySession()
            register(FirKotlinScopeProvider::class, kotlinScopeProvider)

            FirSessionConfigurator(this).apply {
                for (extensionRegistrar in extensionRegistrars) {
                    registerExtensions(extensionRegistrar.configure())
                }
            }.configure()
            registerCommonComponentsAfterExtensionsAreConfigured()

            val createSeparateSharedProviders =
                languageVersionSettings.getFlag(AnalysisFlags.hierarchicalMultiplatformCompilation) && createSeparateSharedProvidersInHmppCompilation

            val providers = buildList {
                addAll(createProviders(this@session, kotlinScopeProvider))
                // Leaf module should have its own shared providers to create properly actualized lazy IR, which
                // will actualize declarations from shared providers of common sessions
                if (createSeparateSharedProviders) {
                    val sharedProviders = createSharedProviders(
                        this@session,
                        moduleDataProvider.regularDependenciesModuleData,
                        kotlinScopeProvider,
                        context
                    )
                    addAll(sharedProviders)
                }
            }
            register(
                StructuredProviders::class,
                StructuredProviders(
                    sourceProviders = emptyList(),
                    incrementalProvider = null,
                    dependencyProviders = providers,
                    sharedProvider = when {
                        createSeparateSharedProviders -> FirEmptySymbolProvider(this)
                        else -> sharedLibrarySession.symbolProvider
                    },
                )
            )

            val providersWithShared = when {
                createSeparateSharedProviders -> providers
                else -> providers + sharedLibrarySession.symbolProvider.flattenAndFilterOwnProviders()
            }

            val symbolProvider = FirCachingCompositeSymbolProvider(this, providersWithShared)
            register(FirSymbolProvider::class, symbolProvider)
            register(FirProvider::class, FirLibrarySessionProvider(symbolProvider))
        }
    }

    protected abstract fun createKotlinScopeProviderForLibrarySession(): FirKotlinScopeProvider
    abstract fun FirSession.registerLibrarySessionComponents(c: CONTEXT)

    // ==================================== Platform session ====================================

    /**
     * Creates session for source files
     *
     * For more information see KDoc to [FirAbstractSessionFactory]
     */
    protected fun createSourceSession(
        moduleData: FirModuleData,
        context: CONTEXT,
        extensionRegistrars: List<FirExtensionRegistrar>,
        configuration: CompilerConfiguration,
        kmpModuleKind: KmpModuleKind,
        init: FirSessionConfigurator.() -> Unit,
        createProviders: (
            FirSession, FirKotlinScopeProvider, FirSymbolProvider,
            FirSwitchableExtensionDeclarationsSymbolProvider?,
        ) -> SourceProviders,
    ): FirSession {
        val languageVersionSettings = configuration.languageVersionSettings
        return FirCliSession(FirSession.Kind.Source).apply session@{
            moduleData.bindSession(this@session)
            registerModuleData(moduleData)
            if (configuration.dumpInferenceLogs) register(FirInferenceLogger::class, FirInferenceLogger())
            registerCliCompilerAndCommonComponents(languageVersionSettings, isFactoryForMetadataCompilation, configuration.parseTreeKind)
            registerResolveComponents(
                configuration.parseTreeKind,
                configuration.lookupTracker,
                configuration.enumWhenTracker,
                configuration.importTracker,
                configuration.fileMappingTracker,
            )
            registerCliCompilerOnlyResolveComponents(
                configuration.diagnosticFactoriesStorage ?: error("diagnosticFactoriesStorage is not registered in the configuration"),
            )
            registerSyntaxComponent(configuration.parseTreeKind)

            registerSourceSessionComponents(context)

            val kotlinScopeProvider = createKotlinScopeProviderForSourceSession(moduleData, languageVersionSettings)
            register(FirKotlinScopeProvider::class, kotlinScopeProvider)

            val firProvider = FirProviderImpl(this, kotlinScopeProvider)
            register(FirProvider::class, firProvider)

            FirSessionConfigurator(this).apply {
                registerCommonCheckers()
                registerPlatformCheckers()
                if (configuration.useFirExtraCheckers) {
                    registerExtraPlatformCheckers()
                }

                for (extensionRegistrar in extensionRegistrars) {
                    registerExtensions(extensionRegistrar.configure())
                }
                init()
            }.configure()
            registerCommonComponentsAfterExtensionsAreConfigured()

            val structuredDependencyProvidersWithoutSource = computeDependencyProviderList(
                this,
                moduleData,
                languageVersionSettings,
                kmpModuleKind,
            )
            val generatedSymbolsProvider = FirSwitchableExtensionDeclarationsSymbolProvider.createIfNeeded(this)

            val (sourceProviders, incrementalProvider, additionalOptionalAnnotationsProvider) = createProviders(
                this,
                kotlinScopeProvider,
                firProvider.symbolProvider,
                generatedSymbolsProvider,
            )

            val allLibrariesProviders = buildList {
                addAll(structuredDependencyProvidersWithoutSource.dependencyProviders)
                // metadata klibs for specific source sets contain declarations only from exactly this source set
                // so to see declarations from previous source sets (e.g. common, if we are in jvmAndJs module) we need to
                // propagate binary dependencies from our source dependsOn modules
                if (kmpModuleKind != KmpModuleKind.LeafHmppModule) {
                    moduleData.dependsOnDependencies.flatMapTo(this) { it.session.structuredProviders.dependencyProviders }
                }
                addIfNotNull(additionalOptionalAnnotationsProvider)
            }

            val incrementalProviderCommonsMapping = computeIncrementalSymbolProvider(
                session = this,
                moduleData,
                incrementalProviderOfCurrentModule = incrementalProvider,
                properKmpIcIsEnabled = configuration.languageVersionSettings.getFlag(AnalysisFlags.kmpJvmIncrementalCompilationEnabled),
            )

            val structuredProvidersForModule = StructuredProviders(
                sourceProviders = sourceProviders,
                incrementalProvider = incrementalProviderCommonsMapping,
                dependencyProviders = allLibrariesProviders,
                sharedProvider = structuredDependencyProvidersWithoutSource.sharedProvider,
            ).also {
                register(StructuredProviders::class, it)
            }

            val providersListWithoutSources = buildList {
                structuredProvidersForModule.dependencyProviders.flatMapTo(this) { it.flattenAndFilterOwnProviders() }
                addAll(structuredProvidersForModule.sharedProvider.flattenAndFilterOwnProviders())
            }.distinct()

            val providersList = buildList {
                addAll(structuredProvidersForModule.sourceProviders)
                addIfNotNull(incrementalProviderCommonsMapping)
                addAll(providersListWithoutSources)
            }

            register(
                FirSymbolProvider::class,
                FirCachingCompositeSymbolProvider(
                    this, providersList,
                    expectedCachesToBeCleanedOnce = generatedSymbolsProvider != null
                )
            )

            generatedSymbolsProvider?.let { register(FirSwitchableExtensionDeclarationsSymbolProvider::class, it) }
            register(
                DEPENDENCIES_SYMBOL_PROVIDER_QUALIFIED_KEY,
                FirCachingCompositeSymbolProvider(this, providersListWithoutSources)
            )

            configuration[TEST_ONLY_SESSION_COMPONENT_CALLBACK]?.invoke(this)
        }
    }

    protected data class SourceProviders(
        val sourceProviders: List<FirSymbolProvider>,
        val incrementalProvider: FirSymbolProvider?,
        val additionalOptionalAnnotationsProvider: FirSymbolProvider? = null,
    )

    protected abstract fun createKotlinScopeProviderForSourceSession(
        moduleData: FirModuleData, languageVersionSettings: LanguageVersionSettings,
    ): FirKotlinScopeProvider

    abstract fun FirSessionConfigurator.registerPlatformCheckers()
    abstract fun FirSessionConfigurator.registerExtraPlatformCheckers()
    abstract fun FirSession.registerSourceSessionComponents(c: CONTEXT)

    protected abstract val requiresSpecialSetupOfSourceProvidersInHmppCompilation: Boolean
    protected abstract val isFactoryForMetadataCompilation: Boolean

    // ==================================== Common parts ====================================

    // ==================================== Utilities ====================================

    private fun computeDependencyProviderList(
        session: FirSession,
        moduleData: FirModuleData,
        languageVersionSettings: LanguageVersionSettings,
        kmpModuleKind: KmpModuleKind,
    ): StructuredProviders {
        // dependsOnDependencies can actualize declarations from their dependencies. Because actual declarations can be more specific
        // (e.g. have additional supertypes), the modules must be ordered from most specific (i.e. actual) to most generic (i.e. expect)
        // to prevent false positive resolution errors (see KT-57369 for an example).

        val providersFromDependencies = (moduleData.dependencies + moduleData.friendDependencies + moduleData.allDependsOnDependencies)
            .distinctBy { it.session } // In Native there could be two binary dependency module data due to interop libraries
            .sortedBy { it.session.kind }
            .map { it to it.session.structuredProviders }

        val dependencyProviders: List<FirSymbolProvider>
        val sharedProvider: FirSymbolProvider
        when {
            languageVersionSettings.getFlag(AnalysisFlags.hierarchicalMultiplatformCompilation) && requiresSpecialSetupOfSourceProvidersInHmppCompilation -> {
                /**
                 * In HMPP compilation, the order of providers is following:
                 * - source providers of all dependency modules (in the given mpp modules hierarchy);
                 * - common declarations tracking provider for dependencies from the current module and all dependencies from all
                 *   dependency modules (transitively);
                 * - no shared providers
                 *
                 * For more information see KDoc for [FirCommonDeclarationsMappingCollectingSymbolProvider]
                 */
                val binaryProvidersFromCommonModules = mutableListOf<FirSymbolProvider>()
                val binaryProvidersFromPlatformModule = mutableListOf<FirSymbolProvider>()
                val sourceProvidersFromCommonModules = mutableListOf<FirSymbolProvider>()
                for ([dependencyModuleData, providers] in providersFromDependencies) {
                    when (dependencyModuleData.session.kind) {
                        // dependency session of the current module
                        FirSession.Kind.Library -> {
                            binaryProvidersFromPlatformModule += providers.dependencyProviders
                                .also { check(providers.sourceProviders.isEmpty()) }
                        }

                        // source session of one of dependency modules
                        FirSession.Kind.Source -> {
                            sourceProvidersFromCommonModules += providers.sourceProviders
                            // for intermediate module, there might be a source provider of the common module in the list of
                            // dependency providers, so it's necessary to leave only actual binary providers
                            binaryProvidersFromCommonModules += providers.dependencyProviders.flatMap {
                                when {
                                    it.session.kind == FirSession.Kind.Library -> listOf(it)
                                    it is FirCommonDeclarationsMappingCollectingSymbolProvider -> it.platformSymbolProvider.flatten()
                                    else -> emptyList()
                                }
                            }
                        }
                    }
                }
                /*
                 * common-stdlib.klib from the root common module should win over the fallback builtins from the intermediate
                 * module, so for common modules we create fallback provider **only** for the root common module and
                 * for the platform module (as it has its own stdlib in dependencies)
                 */
                if (binaryProvidersFromCommonModules.any { it is FirFallbackBuiltinSymbolProvider } && kmpModuleKind != KmpModuleKind.LeafHmppModule) {
                    binaryProvidersFromPlatformModule.removeAll { it is FirFallbackBuiltinSymbolProvider }
                }

                val commonDeclarationsMappingProvider = FirCommonDeclarationsMappingCollectingSymbolProvider(
                    session,
                    commonSymbolProvider = createCachingCompositeProviderIfNeeded(session, binaryProvidersFromCommonModules.distinct()),
                    platformSymbolProvider = createCachingCompositeProviderIfNeeded(session, binaryProvidersFromPlatformModule)
                )
                dependencyProviders = buildList {
                    addAll(sourceProvidersFromCommonModules)
                    add(commonDeclarationsMappingProvider)
                }
                sharedProvider = FirEmptySymbolProvider(session)
            }

            else -> {
                dependencyProviders = providersFromDependencies.flatMap { [dependencyModuleData, providers] ->
                    when (dependencyModuleData.session.kind) {
                        FirSession.Kind.Library -> providers.dependencyProviders.also { check(providers.sourceProviders.isEmpty()) }
                        // Dependency providers for common and platform modules are basically the same, so there is no need in duplicating them.
                        FirSession.Kind.Source -> providers.sourceProviders
                    }
                }
                // Here we are looking for the first binary dependency to support source-source dependency between
                // regular modules.
                // TODO(KT-75896): Such dependencies might occur only in old tests, which are not migrated to CLI facades yet.
                sharedProvider = providersFromDependencies
                    .first { [moduleData, _] -> moduleData.session.kind == FirSession.Kind.Library }
                    .second.sharedProvider
            }
        }

        return StructuredProviders(
            sourceProviders = emptyList(),
            incrementalProvider = null,
            dependencyProviders,
            sharedProvider
        )
    }

    private fun computeIncrementalSymbolProvider(
        session: FirSession,
        moduleData: FirModuleData,
        incrementalProviderOfCurrentModule: FirSymbolProvider?,
        properKmpIcIsEnabled: Boolean,
    ): FirSymbolProvider? {
        if (!properKmpIcIsEnabled) return incrementalProviderOfCurrentModule

        val structuredProvidersFromDependsOnFragments = moduleData.dependsOnDependencies
            .filter { it.session.kind == FirSession.Kind.Source }
            .mapNotNull { it.session.structuredProviders.incrementalProvider }
            .distinct()

        return when {
            structuredProvidersFromDependsOnFragments.isEmpty() -> {
                incrementalProviderOfCurrentModule
            }
            // Nothing precompiled in this fragment, so there is nothing to map: just pass the parent providers to keep the chain
            incrementalProviderOfCurrentModule == null -> {
                createCachingCompositeProviderIfNeeded(
                    session,
                    structuredProvidersFromDependsOnFragments
                )
            }
            else -> {
                FirCommonDeclarationsMappingCollectingSymbolProvider(
                    session,
                    commonSymbolProvider = createCachingCompositeProviderIfNeeded(session, structuredProvidersFromDependsOnFragments),
                    platformSymbolProvider = incrementalProviderOfCurrentModule
                )
            }
        }
    }

    /* It eliminates dependency and composite providers since the current dependency provider is composite in fact.
    *  To prevent duplications and resolving errors, library or source providers from other modules should be filtered out during flattening.
    *  It depends on the session's kind of the top-level provider */
    fun FirSymbolProvider.flattenAndFilterOwnProviders(): List<FirSymbolProvider> {
        val originalSession = session.takeIf { it.kind == FirSession.Kind.Source }
        return flatten { provider ->
            // Make sure only source symbol providers from the same session as the original symbol provider are flattened. A composite
            // symbol provider can contain source symbol providers from multiple sessions that may represent dependency symbol providers
            // which should not be propagated transitively.
            originalSession != null && provider.session.kind == FirSession.Kind.Source && provider.session == originalSession ||
                    originalSession == null && provider.session.kind == FirSession.Kind.Library
        }
    }

    private fun FirSymbolProvider.flatten(): List<FirSymbolProvider> {
        return flatten { true }
    }

    private fun FirSymbolProvider.flatten(predicate: (FirSymbolProvider) -> Boolean): List<FirSymbolProvider> {
        val result = mutableListOf<FirSymbolProvider>()

        fun FirSymbolProvider.collectProviders() {
            when {
                // When provider is composite, unwrap all contained providers and recurse.
                this is FirCachingCompositeSymbolProvider -> {
                    for (provider in providers) {
                        provider.collectProviders()
                    }
                }

                // Make sure only source symbol providers from the same session as the original symbol provider are flattened. A composite
                // symbol provider can contain source symbol providers from multiple sessions that may represent dependency symbol providers
                // which should not be propagated transitively.
                predicate(this) -> {
                    result.add(this)
                }
            }
        }

        collectProviders()

        return result
    }

    private fun createCachingCompositeProviderIfNeeded(session: FirSession, providers: List<FirSymbolProvider>): FirSymbolProvider {
        return when (providers.size) {
            0 -> FirEmptySymbolProvider(session)
            1 -> providers.single()
            else -> FirCachingCompositeSymbolProvider(session, providers)
        }
    }

    companion object {
        /**
         * This configuration key is used to provide a way to programmatically register additional session components.
         *
         * This key is allowed to be used ONLY in tests.
         */
        val TEST_ONLY_SESSION_COMPONENT_CALLBACK: CompilerConfigurationKey<(FirSession) -> Unit> =
            CompilerConfigurationKey.create("TEST_ONLY_SESSION_COMPONENT_CALLBACK")
    }
}

