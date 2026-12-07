/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.config

object AnalysisFlags {
    @JvmStatic
    val skipMetadataVersionCheck by AnalysisFlag.Delegates.Boolean

    /**
     * Metadata compilation is run for every non-platform fragment (for common and intermediate fragments).
     *
     * The initial purpose of the metadata compilation is to produce metadata artifacts for non-platform source sets.
     * These metadata artifacts are needed only for IDE.
     *
     * But metadata compilation is also used to report diagnostics when regular compilation can't do that for whatever reason (My opinion,
     * that the reason is broken design of `expect`/`actual` KT-64130).
     * E.g. `ABSTRACT_NOT_IMPLEMENTED` (KT-66205)
     *
     * This flag is true in two case:
     * 1. Metadata compilation (`:compile*KotlinMetadata` Gradle task)
     * 2. IDE analysis
     *
     * Known metadata compilation problems: KT-66382
     */
    @JvmStatic
    val metadataCompilation by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val skipPrereleaseCheck by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val skipExpectedActualDeclarationChecker by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val optIn by AnalysisFlag.Delegates.ListOfStrings

    @JvmStatic
    val escapingFunctionsList by AnalysisFlag.Delegates.ListOfStrings

    @JvmStatic
    val explicitApiVersion by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val ignoreDataFlowInAssert by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val explicitApiMode by AnalysisFlag.Delegates.ApiModeDisabledByDefault

    @JvmStatic
    val explicitReturnTypes by AnalysisFlag.Delegates.ApiModeDisabledByDefault

    @JvmStatic
    val ideMode by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val allowUnstableDependencies by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val libraryToSourceAnalysis by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val allowKotlinPackage by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val muteExpectActualClassesWarning by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val allowFullyQualifiedNameInKClass by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val eagerResolveOfLightClasses by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val dontWarnOnErrorSuppression by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val stdlibCompilation by AnalysisFlag.Delegates.Boolean

    /**
     * Setting this flag to `false` disable automatic expansion of aliased types during type resolution,
     *   which was added in scope of KT-65038 (see commit 156a51b7 and its neighbors).
     * Should be used only for testing purposes
     */
    @JvmStatic
    val expandTypeAliasesInTypeResolution by AnalysisFlag.Delegates.Boolean(defaultValue = true)

    val warningLevels by AnalysisFlag.Delegates.WarningLevelMap

    @JvmStatic
    val returnValueCheckerMode by AnalysisFlag.Delegates.ReturnValueCheckerDisabledByDefault

    val lenientMode by AnalysisFlag.Delegates.Boolean

    val hierarchicalMultiplatformCompilation by AnalysisFlag.Delegates.Boolean(defaultValue = false)
    val kmpJvmIncrementalCompilationEnabled by AnalysisFlag.Delegates.Boolean(defaultValue = false)

    val headerMode by AnalysisFlag.Delegates.Boolean

    val headerModeType by AnalysisFlag.Delegates.HeaderModeTypeAnyByDefault

    /** In [headerMode], keep property initializers and accessor bodies. Used by KAPT. */
    val headerModeKeepPropertyBodies by AnalysisFlag.Delegates.Boolean

    val firAggressivePruning by AnalysisFlag.Delegates.Boolean

    /**
     * The number of threads, which the K2 frontend uses to process different files of a module at the same time.
     * `1` means that the frontend is sequential.
     */
    val parallelFrontendThreads by AnalysisFlag.Delegates.IntOneByDefault

    /** The stages of the K2 frontend, which run in parallel if [parallelFrontendThreads] is greater than one. */
    val parallelFrontendStages by AnalysisFlag.Delegates.AllParallelFrontendStagesByDefault
}

val LanguageVersionSettings.hmppProvidersEnabled: Boolean
    get() = getFlag(AnalysisFlags.hierarchicalMultiplatformCompilation) || getFlag(AnalysisFlags.kmpJvmIncrementalCompilationEnabled)

fun LanguageVersionSettings.parallelFrontendThreadsFor(stage: ParallelFrontendStage): Int {
    val threads = getFlag(AnalysisFlags.parallelFrontendThreads)
    return if (threads > 1 && stage in getFlag(AnalysisFlags.parallelFrontendStages)) threads else 1
}

val LanguageVersionSettings.isParallelFrontendEnabled: Boolean
    get() = getFlag(AnalysisFlags.parallelFrontendThreads) > 1 && getFlag(AnalysisFlags.parallelFrontendStages).isNotEmpty()
