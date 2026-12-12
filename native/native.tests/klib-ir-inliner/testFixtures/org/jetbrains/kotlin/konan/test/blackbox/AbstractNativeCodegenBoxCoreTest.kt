/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox

import org.jetbrains.kotlin.konan.test.KlibSerializerNativeCliFacade
import org.jetbrains.kotlin.konan.test.configuration.commonConfigurationForNativeCodegenTest
import org.jetbrains.kotlin.konan.test.configuration.commonConfigurationForNativeFirstStageUpToSerialization
import org.jetbrains.kotlin.konan.test.configuration.setupStepsForNativeFirstStageUpToSerialization
import org.jetbrains.kotlin.konan.test.handlers.FileCheckHandler
import org.jetbrains.kotlin.konan.test.handlers.NativeBoxRunnerGroupingStage
import org.jetbrains.kotlin.konan.test.klib.NativeCompilerSecondStageFacade
import org.jetbrains.kotlin.konan.test.klib.currentCustomNativeCompilerSettings
import org.jetbrains.kotlin.konan.test.services.CInteropTestSkipper
import org.jetbrains.kotlin.konan.test.services.DisabledNativeTestSkipper
import org.jetbrains.kotlin.konan.test.services.sourceProviders.NativeLauncherAdditionalSourceProvider
import org.jetbrains.kotlin.konan.test.suppressors.NativeTestsSuppressor
import org.jetbrains.kotlin.platform.konan.NativePlatforms
import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.backend.handlers.KlibBackendDiagnosticsHandler
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.configureIrHandlersStep
import org.jetbrains.kotlin.test.builders.configureLoweredIrHandlersStep
import org.jetbrains.kotlin.test.builders.klibArtifactsHandlersStep
import org.jetbrains.kotlin.test.configuration.commonIrHandlersForCodegenTest
import org.jetbrains.kotlin.test.directives.DiagnosticsDirectives.DIAGNOSTICS
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.OPT_IN
import org.jetbrains.kotlin.test.frontend.fir.FirMetaInfoDiffSuppressor
import org.jetbrains.kotlin.test.frontend.objcinterop.ObjCInteropFacade
import org.jetbrains.kotlin.test.model.ArtifactKinds
import org.jetbrains.kotlin.test.model.DependencyKind
import org.jetbrains.kotlin.test.model.FrontendKinds
import org.jetbrains.kotlin.test.services.CompilationStage
import org.jetbrains.kotlin.test.services.ReflectionPackageNameAnnotation
import org.jetbrains.kotlin.test.services.configuration.CommonEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.NativeFirstStageEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.NativeSecondStageEnvironmentConfigurator
import org.jetbrains.kotlin.utils.bind

abstract class AbstractNativeCodegenBoxCoreTest : AbstractTwoStageNativeCoreTest() {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(builder)
        commonConfiguration {
            globalDefaults {
                frontend = FrontendKinds.FIR
                targetPlatform = NativePlatforms.unspecifiedNativePlatform
                targetBackend = TargetBackend.NATIVE
                dependencyKind = DependencyKind.Binary
            }

            defaultDirectives {
                OPT_IN with listOf(
                    "kotlin.native.internal.InternalForKotlinNative",
                    "kotlin.experimental.ExperimentalNativeApi"
                )
            }

            useMetaTestConfigurators(::DisabledNativeTestSkipper, ::CInteropTestSkipper)
            useAdditionalService { ReflectionPackageNameAnnotation }
            useFailureSuppressors(
                ::FirMetaInfoDiffSuppressor,
                ::NativeTestsSuppressor,
            )
        }

        nonGroupingStage {
            useConfigurators(
                ::CommonEnvironmentConfigurator,
                ::NativeFirstStageEnvironmentConfigurator,
            )

            useGroupingTestIsolators(::NativeGroupingTestIsolator)

            // Because of package escaping various dumps for grouping mode would be different from
            // the regular one, so we don't want all the frontend handlers to be set up, only some specific ones.
            commonConfigurationForNativeFirstStageUpToSerialization(
                includeBasicFirHandlers = true,
                includeDumpFirHandlers = false
            )

            configureIrHandlersStep {
                commonIrHandlersForCodegenTest()
            }

            configureLoweredIrHandlersStep {
                commonIrHandlersForCodegenTest()
            }

            facadeStep(::KlibSerializerNativeCliFacade)
            klibArtifactsHandlersStep {
                // Report the diagnostics collected during KLIB serialization, for example, about clashing IR signatures.
                useHandlers(::KlibBackendDiagnosticsHandler)
            }

            /*
             * Both `KlibSerializerNativeCliFacade` and `ObjCInteropFacade` produce Klib artifact, which means that
             * the later one rewrites the first one inside the test infra. Modules with objc interop are expected to
             * have no kotlin files, so it's acceptable to just run the `ObjCInteropFacade` last so its output would
             * be used for compilation of other modules
             */
            facadeStep(::ObjCInteropFacade)

            useAdditionalSourceProviders(
                ::NativeLauncherAdditionalSourceProvider,
            )

            forTestsNotMatching(
                "compiler/testData/codegen/box/diagnostics/functions/tailRecursion/*" or
                        "compiler/testData/diagnostics/*"
            ) {
                defaultDirectives {
                    DIAGNOSTICS with "-warnings"
                }
            }
            enableMetaInfoHandler()
        }

        groupingStage {
            useConfigurators(::NativeSecondStageEnvironmentConfigurator)

            facadeStep(
                NativeCompilerSecondStageFacade::Grouping.bind(currentCustomNativeCompilerSettings, /*isCompatibilityTesting*/ false)
            )
            handlersStep(ArtifactKinds.Native, CompilationStage.SECOND) {
                useHandlers(::NativeBoxRunnerGroupingStage, ::FileCheckHandler)
            }
        }
    }
}
