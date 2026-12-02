/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.artifacts.*
import org.jetbrains.kotlin.gradle.dsl.*
import org.jetbrains.kotlin.gradle.internal.CustomizeKotlinDependenciesSetupAction
import org.jetbrains.kotlin.gradle.plugin.abi.internal.AbiValidationSetupAction
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinGradleProjectChecker
import org.jetbrains.kotlin.gradle.plugin.diagnostics.BlankFreeCompilerArgsSetupAction
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsSetupAction
import org.jetbrains.kotlin.gradle.plugin.diagnostics.checkers.*
import org.jetbrains.kotlin.gradle.plugin.ide.IdeMultiplatformImportActionSetupAction
import org.jetbrains.kotlin.gradle.plugin.ide.IdeMultiplatformImportSetupAction
import org.jetbrains.kotlin.gradle.plugin.ide.IdeResolveDependenciesTaskSetupAction
import org.jetbrains.kotlin.gradle.plugin.importmodel.KotlinImportModelBuilderSetupAction
import org.jetbrains.kotlin.gradle.plugin.importmodel.KotlinImportModelsDumpTaskSetupAction
import org.jetbrains.kotlin.gradle.plugin.internal.buildNeededDependentTasksWiringProvider
import org.jetbrains.kotlin.gradle.plugin.mpp.*
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.AddBuildListenerForXcodeSetupAction
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.CheckXcodeTargetsConfigurationSetupAction
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XcodeVersionSetupAction
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.SetUpSwiftExportAction
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftimport.SwiftImportSetupAction
import org.jetbrains.kotlin.gradle.plugin.mpp.archive.SetupKotlinArchiveAction
import org.jetbrains.kotlin.gradle.plugin.mpp.compilationImpl.*
import org.jetbrains.kotlin.gradle.plugin.mpp.internal.DeprecatedMppGradlePropertiesMigrationSetupAction
import org.jetbrains.kotlin.gradle.plugin.mpp.internal.ProjectStructureMetadataForKMPSetupAction
import org.jetbrains.kotlin.gradle.plugin.mpp.publishing.ExportRootModuleCoordinates
import org.jetbrains.kotlin.gradle.plugin.mpp.publishing.ExportTargetPublicationCoordinates
import org.jetbrains.kotlin.gradle.plugin.mpp.publishing.MultiplatformPublishingSetupAction
import org.jetbrains.kotlin.gradle.plugin.mpp.publishing.SetupRootPublicationAction
import org.jetbrains.kotlin.gradle.plugin.mpp.resources.RegisterMultiplatformResourcesPublicationExtensionAction
import org.jetbrains.kotlin.gradle.plugin.mpp.resources.publication.SetUpMultiplatformAndroidAssetsAndResourcesPublicationAction
import org.jetbrains.kotlin.gradle.plugin.mpp.resources.publication.SetUpMultiplatformJvmResourcesPublicationAction
import org.jetbrains.kotlin.gradle.plugin.mpp.uklibs.consumption.UklibConsumptionSetupAction
import org.jetbrains.kotlin.gradle.plugin.mpp.uklibs.publication.UklibPublicationSetupAction
import org.jetbrains.kotlin.gradle.plugin.sources.KotlinMultiplatformSourceSetSetupAction
import org.jetbrains.kotlin.gradle.plugin.sources.LanguageSettingsSetupAction
import org.jetbrains.kotlin.gradle.plugin.statistics.ConfigurationTimeFusMetricsCollectorAction
import org.jetbrains.kotlin.gradle.plugin.statistics.FinalizeConfigurationFusMetricAction
import org.jetbrains.kotlin.gradle.plugin.statistics.MultiplatformBuildStatsReportSetupAction
import org.jetbrains.kotlin.gradle.scripting.internal.ScriptingGradleSubpluginSetupAction
import org.jetbrains.kotlin.gradle.targets.*
import org.jetbrains.kotlin.gradle.targets.js.ir.ConfigureKotlinPlaywrightTestRunner
import org.jetbrains.kotlin.gradle.targets.js.npm.AddNpmDependencyExtensionProjectSetupAction
import org.jetbrains.kotlin.gradle.targets.jvm.ConfigureJavaTestFixturesSideEffect
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmCompilationWireJavaSourcesSideEffect
import org.jetbrains.kotlin.gradle.targets.metadata.KotlinMetadataTargetSetupAction
import org.jetbrains.kotlin.gradle.targets.native.ConfigureFrameworkExportSideEffect
import org.jetbrains.kotlin.gradle.targets.native.KotlinNativeConfigureBinariesSideEffect
import org.jetbrains.kotlin.gradle.targets.native.SetupEmbedAndSignAppleFrameworkTaskSideEffect
import org.jetbrains.kotlin.gradle.targets.native.internal.*
import org.jetbrains.kotlin.gradle.targets.native.toolchain.NativeToolchainProjectSetupAction
import org.jetbrains.kotlin.gradle.targets.wasm.WasmBinaryPreparationSetupAction
import org.jetbrains.kotlin.gradle.targets.wasm.WasmBinaryTransformRegisteringSetupAction
import org.jetbrains.kotlin.gradle.targets.wasm.component.internal.WitPreparationSetupAction
import org.jetbrains.kotlin.gradle.targets.wasm.component.internal.WitTransformRegisteringSetupAction
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.NodeJsToolchainExtension
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.SetupNpmDependencyReportSideEffect
import org.jetbrains.kotlin.gradle.toolchains.binaryen.BinaryenToolchainExtension
import org.jetbrains.kotlin.gradle.tooling.RegisterBuildKotlinToolingMetadataTask
import org.jetbrains.kotlin.gradle.utils.RegisterIsAllGradleProjectsEvaluatedListener
import org.jetbrains.kotlin.internal.compilerRunner.native.KotlinNativeToolParallelismLimitSetupAction

/**
 * Active Extensions (using the [KotlinGradlePluginExtensionPoint] infrastructure) will be registered here by the Kotlin Gradle Plugin.
 */
internal fun Project.registerKotlinPluginExtensions() {
    KotlinProjectSetupAction.extensionPoint.apply {
        register(project, RegisterIsAllGradleProjectsEvaluatedListener)
        register(project, @Suppress("DEPRECATION") AddNpmDependencyExtensionProjectSetupAction)
        register(project, RegisterBuildKotlinToolingMetadataTask)
        register(project, KotlinToolingDiagnosticsSetupAction)
        register(project, BlankFreeCompilerArgsSetupAction)
        register(project, SyncLanguageSettingsWithKotlinExtensionSetupAction)
        register(project, UserDefinedAttributesSetupAction)
        register(project, CustomizeKotlinDependenciesSetupAction)
        register(project, AddKotlinPlatformIntegersSupportLibrary)
        register(project, ConfigurationTimeFusMetricsCollectorAction)
        register(project, FinalizeConfigurationFusMetricAction)

        register(project, AbiValidationSetupAction)
        register(project, BinaryenToolchainExtension)
        register(project, NodeJsToolchainExtension)

        register(project, KotlinImportModelsDumpTaskSetupAction)

        if (isJvm) {
            register(project, KotlinImportModelBuilderSetupAction)
        }

        if (isJvm || isMultiplatform) {
            register(project, ScriptingGradleSubpluginSetupAction)
        }

        if (isMultiplatform) {
            register(project, CountKotlinMultiplatformPluginApplicationsSetupAction)
            register(project, ApplyJavaBasePluginSetupAction)
            register(project, DeprecateJavaPluginsApplicationSetupAction)
            register(project, DeprecatedMppGradlePropertiesMigrationSetupAction)
            register(project, KotlinMultiplatformTargetPresetAction)
            register(project, KotlinMultiplatformSourceSetSetupAction)
            register(project, MultiplatformBuildStatsReportSetupAction)
            register(project, KotlinMetadataTargetSetupAction)

            register(project, MultiplatformPublishingSetupAction)
            register(project, LanguageSettingsSetupAction)
            register(project, IdeMultiplatformImportSetupAction)
            register(project, IdeResolveDependenciesTaskSetupAction)
            register(project, CInteropCommonizedCInteropApiElementsConfigurationsSetupAction)
            register(project, XcodeVersionSetupAction)
            register(project, CheckXcodeTargetsConfigurationSetupAction)
            register(project, AddBuildListenerForXcodeSetupAction)
            register(project, KotlinRegisterCompilationArchiveTasksExtension)
            register(project, IdeMultiplatformImportActionSetupAction)
            register(project, KotlinLLDBScriptSetupAction)
            register(project, SetupKotlinNativePlatformDependenciesAndStdlib)
            register(project, SetupConsistentMetadataDependenciesResolution)
            register(project, RegisterMultiplatformResourcesPublicationExtensionAction)
            register(project, SetUpMultiplatformJvmResourcesPublicationAction)
            register(project, SetUpMultiplatformAndroidAssetsAndResourcesPublicationAction)
            register(project, SetupRootPublicationAction)
            register(project, SetUpSwiftExportAction)
            register(project, ConfigureKotlinTopLevelDependenciesDSL)
            register(project, SwiftImportSetupAction)

            register(project, ProjectStructureMetadataForKMPSetupAction)
            register(project, ExportCommonSourceSetsMetadataLocations)
            register(project, ExportCrossCompilationMetadata)
            register(project, ExportRootModuleCoordinates)
            register(project, ExportTargetPublicationCoordinates)

            register(project, NativeToolchainProjectSetupAction)
            register(project, UklibPublicationSetupAction)
            register(project, UklibConsumptionSetupAction)
            register(project, KotlinMetadataCompilationTargetPlatformConfiguration)
            register(project, SetupKotlinArchiveAction)
            register(project, KotlinNativeToolParallelismLimitSetupAction)
        }

    }

    KotlinTargetSideEffect.extensionPoint.apply {
        register(project, CreateDefaultCompilationsSideEffect)
        register(project, CreateTargetConfigurationsSideEffect)
        register(project, NativeForwardImplementationToApiElementsSideEffect)
        register(project, CreateArtifactsSideEffect)
        register(project, project.buildNeededDependentTasksWiringProvider.wireSideEffect())
        register(project, KotlinNativeConfigureBinariesSideEffect)
        register(project, CreateDefaultTestRunSideEffect)
        register(project, ConfigureFrameworkExportSideEffect)
        register(project, SetupCInteropApiElementsConfigurationSideEffect)
        register(project, SetupEmbedAndSignAppleFrameworkTaskSideEffect)
        register(project, ConfigureJavaTestFixturesSideEffect)
        register(project, MaybeAddWorkaroundForSecondaryVariantsBug)
        register(project, CreateNonPackedKlibVariantsSideEffect)
        register(project, ConfigureNonPackedKlibConsumingSideEffect)
        register(project, WasmBinaryPreparationSetupAction)
        register(project, ConfigureKotlinPlaywrightTestRunner)
        register(project, WitTransformRegisteringSetupAction)
        register(project, WitPreparationSetupAction)
        register(project, SetupNpmDependencyReportSideEffect)
    }

    KotlinCompilationSideEffect.extensionPoint.apply {
        register(project, KotlinCreateSourcesJarTaskSideEffect)
        register(project, KotlinCreateResourcesTaskSideEffect)
        register(project, KotlinCreateLifecycleTasksSideEffect)
        register(project, KotlinCreateNativeCompileTasksSideEffect)
        register(project, KotlinCompilationProcessorSideEffect)
        register(project, KotlinCreateNativeCInteropTasksSideEffect)
        register(project, KotlinCreateCompilationArchivesTask)
        register(project, KotlinJvmCompilationWireJavaSourcesSideEffect)
        register(project, WasmBinaryTransformRegisteringSetupAction)
    }

    KotlinTargetArtifact.extensionPoint.apply {
        register(project, KotlinMetadataArtifact)
        register(project, KotlinJvmJarArtifact)
        register(project, KotlinJsKlibArtifact)
        register(project, KotlinNativeKlibArtifact)
        register(project, KotlinNativeHostSpecificMetadataArtifact)
    }

    KotlinGradleProjectChecker.extensionPoint.apply {
        register(project, CommonMainOrTestWithDependsOnChecker)
        register(project, DeprecatedKotlinNativeTargetsChecker)
        register(project, MissingNativeStdlibChecker)
        register(project, UnusedSourceSetsChecker)
        register(project, AndroidPluginWithoutAndroidTargetChecker)
        register(project, NoKotlinTargetsDeclaredChecker)
        register(project, DisabledCinteropCommonizationInHmppProjectChecker)
        register(project, DisabledNativeTargetsChecker)
        register(project, JsEnvironmentChecker)
        register(project, WasmJsEnvironmentChecker)
        register(project, WasmWasiEnvironmentChecker)
        register(project, PreHmppDependenciesUsageChecker)
        register(project, ExperimentalTryNextUsageChecker)
        register(project, KotlinSourceSetTreeDependsOnMismatchChecker)
        register(project, PlatformSourceSetConventionsChecker)
        register(project, AndroidMainSourceSetConventionsChecker)
        register(project, IosSourceSetConventionChecker)
        register(project, KotlinTargetAlreadyDeclaredChecker)
        register(project, InternalGradlePropertiesUsageChecker)
        register(project, WasmSourceSetsNotFoundChecker)
        register(project, DuplicateSourceSetChecker)
        register(project, CInteropInputChecker)
        register(project, IncorrectCompileOnlyDependenciesChecker)
        register(project, GradleDeprecatedPropertyChecker)
        register(project, OverriddenKotlinNativeHomeChecker)
        register(project, ComposePluginSuggestApplyChecker)
        register(project, AndroidPublicationNotConfiguredChecker)
        register(project, KonanHomeConflictDeclarationChecker)
        register(project, KmpPartiallyResolvedDependenciesChecker)
        register(project, TestApiDependenciesChecker)
        register(project, ConfigurationOnDemandSupportChecker)
        register(project, NpmDependencyInGradleScopeChecker)
        register(project, KotlinCompilerVersionWithKotlinDslChecker)
        if (isMultiplatform) {
            register(project, NativeVersionChecker)
            register(project, SupportedNativeHostChecker)
            register(project, DeprecatedNativeHostChecker)
            register(project, MultipleSourceSetRootsInCompilationChecker)
            register(project, SwiftExportModuleNameChecker)
            register(project, SwiftExportDslDeprecationChecker)
            register(project, CinteropCrossCompilationChecker)
            register(project, NativeBinaryConfigurationChecker)
            register(project, KotlinCompilerVersionTargetsChecker)
        }
    }
}


/* Helper functions to make configuration code above easier to read */

private val Project.isMultiplatform get() = multiplatformExtensionOrNull != null

private val Project.isJvm get() = kotlinJvmExtensionOrNull != null

private val Project.isAndroid get() = kotlinExtension is KotlinAndroidProjectExtension
