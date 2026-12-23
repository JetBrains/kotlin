/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.configuration

import org.jetbrains.kotlin.konan.test.Fir2IrCliNativeFacade
import org.jetbrains.kotlin.konan.test.FirCliNativeFacade
import org.jetbrains.kotlin.konan.test.NativePreSerializationLoweringCliFacade
import org.jetbrains.kotlin.konan.test.klib.NativeAuxiliaryKlibCompiler
import org.jetbrains.kotlin.konan.test.klib.currentCustomNativeCompilerSettings
import org.jetbrains.kotlin.platform.konan.NativePlatforms
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.backend.BlackBoxCodegenSuppressor
import org.jetbrains.kotlin.test.backend.ir.IrDiagnosticsHandler
import org.jetbrains.kotlin.test.builders.*
import org.jetbrains.kotlin.test.configuration.commonCodegenConfiguration
import org.jetbrains.kotlin.test.configuration.commonFirHandlersForCodegenTest
import org.jetbrains.kotlin.test.configuration.commonIrHandlersForCodegenTest
import org.jetbrains.kotlin.test.directives.ConfigurationDirectives
import org.jetbrains.kotlin.test.directives.DiagnosticsDirectives
import org.jetbrains.kotlin.test.directives.configureFirParser
import org.jetbrains.kotlin.test.directives.model.ValueDirective
import org.jetbrains.kotlin.test.frontend.fir.handlers.*
import org.jetbrains.kotlin.test.klib.AuxiliaryKlibCompiler
import org.jetbrains.kotlin.test.model.DependencyKind
import org.jetbrains.kotlin.test.model.FrontendKinds
import org.jetbrains.kotlin.test.services.sourceProviders.AdditionalDiagnosticsSourceFilesProvider
import org.jetbrains.kotlin.test.services.sourceProviders.CoroutineHelpersLibraryProvider
import org.jetbrains.kotlin.utils.bind


fun TestConfigurationBuilder.commonConfigurationForNativeFirstStageUpToSerialization(
    customIgnoreDirective: ValueDirective<TargetBackend>? = null,
    includeBasicFirHandlers: Boolean = true,
    includeDumpFirHandlers: Boolean = true
) {
    commonConfigurationForNativeCodegenTest()
    setupStepsForNativeFirstStageUpToSerialization(customIgnoreDirective, includeBasicFirHandlers, includeDumpFirHandlers)
}

/**
 * Sets up directives and services which are applicable for both stages of
 * any native codegen test.
 */
fun TestConfigurationBuilder.commonConfigurationForNativeCodegenTest(
    firParser: FirParser = FirParser.LightTree,
) {
    commonCodegenConfiguration()

    globalDefaults {
        frontend = FrontendKinds.FIR
        targetPlatform = NativePlatforms.unspecifiedNativePlatform
        targetBackend = TargetBackend.NATIVE
        dependencyKind = DependencyKind.Binary
    }

    defaultDirectives {
        +DiagnosticsDirectives.REPORT_ONLY_EXPLICITLY_DEFINED_DEBUG_INFO
        +ConfigurationDirectives.WITH_STDLIB
    }
    configureFirParser(firParser)

    facadeStep(::FirCliNativeFacade)
    firHandlersStep { }

    facadeStep(::Fir2IrCliNativeFacade)
    irHandlersStep { }

    facadeStep(::NativePreSerializationLoweringCliFacade)
    loweredIrHandlersStep { }

    useAdditionalService<AuxiliaryKlibCompiler>(::NativeAuxiliaryKlibCompiler.bind(currentCustomNativeCompilerSettings))

    useAdditionalSourceProviders(
        ::AdditionalDiagnosticsSourceFilesProvider,
    )

    // The coroutine helpers are the same for all modules and tests, so they are compiled once, apart from the tests.
    useAuxiliaryLibraryProviders(::CoroutineHelpersLibraryProvider)
}

/**
 * Sets up all first-stage steps from frontend till pre-serialization lowerings (included).
 * Also, sets up corresponding handlers steps for each facade step.
 */
fun TestConfigurationBuilder.setupStepsForNativeFirstStageUpToSerialization(
    customIgnoreDirective: ValueDirective<TargetBackend>? = null,
    includeBasicFirHandlers: Boolean = true,
    includeDumpFirHandlers: Boolean = true
) {
    configureFirHandlersStep {
        commonFirHandlersForCodegenTest()
        if (includeBasicFirHandlers) {
            useHandlers(
                ::FirCfgConsistencyHandler,
                ::FirResolvedTypesVerifier,
                ::FirDiagnosticsHandler,
            )
        }
        if (includeDumpFirHandlers) {
            useHandlers(
                ::FirDumpHandler,
                ::FirCfgDumpHandler,
            )
        }
    }

    configureIrHandlersStep {
        commonIrHandlersForCodegenTest()
    }

    configureLoweredIrHandlersStep {
        useHandlers(::IrDiagnosticsHandler)
    }

    useFailureSuppressors(
        ::BlackBoxCodegenSuppressor.bind(customIgnoreDirective, null),
    )
}
