/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.config

object AnalysisFlags {
    @JvmStatic
    val skipMetadataVersionCheck: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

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
    val metadataCompilation: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val skipPrereleaseCheck: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val skipExpectedActualDeclarationChecker: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val optIn: AnalysisFlag<List<String>> by AnalysisFlag.Delegates.ListOfStrings

    @JvmStatic
    val escapingFunctionsList: AnalysisFlag<List<String>> by AnalysisFlag.Delegates.ListOfStrings

    @JvmStatic
    val explicitApiVersion: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val ignoreDataFlowInAssert: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val explicitApiMode: AnalysisFlag<ExplicitApiMode> by AnalysisFlag.Delegates.ApiModeDisabledByDefault

    @JvmStatic
    val explicitReturnTypes: AnalysisFlag<ExplicitApiMode> by AnalysisFlag.Delegates.ApiModeDisabledByDefault

    @JvmStatic
    val ideMode: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val allowUnstableDependencies: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val libraryToSourceAnalysis: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val allowKotlinPackage: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val muteExpectActualClassesWarning: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val allowFullyQualifiedNameInKClass: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val eagerResolveOfLightClasses: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val dontWarnOnErrorSuppression: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val stdlibCompilation: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    /**
     * Setting this flag to `false` disable automatic expansion of aliased types during type resolution,
     *   which was added in scope of KT-65038 (see commit 156a51b7 and its neighbors).
     * Should be used only for testing purposes
     */
    @JvmStatic
    val expandTypeAliasesInTypeResolution: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean(defaultValue = true)

    val warningLevels: AnalysisFlag<Map<String, WarningLevel>> by AnalysisFlag.Delegates.WarningLevelMap

    @JvmStatic
    val returnValueCheckerMode: AnalysisFlag<ReturnValueCheckerMode> by AnalysisFlag.Delegates.ReturnValueCheckerDisabledByDefault

    val lenientMode: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    val hierarchicalMultiplatformCompilation: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean(defaultValue = false)
    val kmpJvmIncrementalCompilationEnabled: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean(defaultValue = false)

    val headerMode: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    val headerModeType: AnalysisFlag<HeaderMode> by AnalysisFlag.Delegates.HeaderModeTypeAnyByDefault

    /** In [headerMode], keep property initializers and accessor bodies. Used by KAPT. */
    val headerModeKeepPropertyBodies: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    val firAggressivePruning: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean
}

val LanguageVersionSettings.hmppProvidersEnabled: Boolean
    get() = getFlag(AnalysisFlags.hierarchicalMultiplatformCompilation) || getFlag(AnalysisFlags.kmpJvmIncrementalCompilationEnabled)
