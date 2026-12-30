/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners

import org.jetbrains.kotlin.js.test.converters.Fir2IrCliWebFacade
import org.jetbrains.kotlin.js.test.converters.FirCliWebFacade
import org.jetbrains.kotlin.js.test.converters.FirKlibSerializerCliJsFacade
import org.jetbrains.kotlin.js.test.converters.JsIrPreSerializationLoweringFacade
import org.jetbrains.kotlin.test.builders.*
import org.jetbrains.kotlin.test.frontend.fir.FirCliMetadataFrontendFacade
import org.jetbrains.kotlin.test.frontend.fir.FirCliMetadataSerializerFacade
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.configuration.*
import org.jetbrains.kotlin.test.services.isLeafModuleInMppGraph

/**
 * Like [commonConfigurationForJsTest], but compiles the common modules of a test into metadata KLIBs,
 * and only its leaf module into a JS KLIB.
 */
fun TestConfigurationBuilder.commonConfigurationForJsSeparateKmpCompilationTest() {
    commonServicesConfigurationForJsCodegenTest(
        customConfigurators = listOf(
            ::CommonEnvironmentConfigurator,
            ::MetadataEnvironmentConfiguratorForSeparateKmpCompilation,
            ::JsFirstStageEnvironmentConfiguratorForSeparateKmpCompilation,
            ::JsSecondStageEnvironmentConfiguratorForSeparateKmpCompilation,
        )
    )
    facadeStep(::FirCliMetadataFrontendFacade)
    facadeStep(::FirCliWebFacade)
    firHandlersStep()
    facadeStep(::FirCliMetadataSerializerFacade)
    facadeStep(::Fir2IrCliWebFacade)
    irHandlersStep()
    facadeStep(::JsIrPreSerializationLoweringFacade)
    loweredIrHandlersStep()
    facadeStep(::FirKlibSerializerCliJsFacade)
    klibArtifactsHandlersStep()
}

class JsFirstStageEnvironmentConfiguratorForSeparateKmpCompilation(
    testServices: TestServices,
) : DelegatingEnvironmentConfiguratorForSeparateKmpCompilation(testServices, ::JsFirstStageEnvironmentConfigurator),
    KlibBasedEnvironmentConfigurator {
    override fun shouldApply(module: TestModule): Boolean {
        return module.isLeafModuleInMppGraph(testServices)
    }
}

class JsSecondStageEnvironmentConfiguratorForSeparateKmpCompilation(
    testServices: TestServices,
) : DelegatingEnvironmentConfiguratorForSeparateKmpCompilation(testServices, ::JsSecondStageEnvironmentConfigurator),
    KlibBasedEnvironmentConfigurator {
    override fun shouldApply(module: TestModule): Boolean {
        return module.isLeafModuleInMppGraph(testServices)
    }
}
