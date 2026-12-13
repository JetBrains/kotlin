/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.runners.codegen

import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.backend.BlackBoxCodegenSuppressor
import org.jetbrains.kotlin.test.backend.handlers.SteppingDebugRunner
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.configureJvmArtifactsHandlersStep
import org.jetbrains.kotlin.test.configuration.commonHandlersForCodegenTest
import org.jetbrains.kotlin.test.configuration.configureDumpHandlersForCodegenTest
import org.jetbrains.kotlin.test.configuration.setupJvmPipelineSteps
import org.jetbrains.kotlin.test.directives.DiagnosticsDirectives.REPORT_ONLY_EXPLICITLY_DEFINED_DEBUG_INFO
import org.jetbrains.kotlin.test.directives.JvmCodegenDirectives.REQUIRES_SEPARATE_PROCESS
import org.jetbrains.kotlin.test.directives.configureFirParser
import org.jetbrains.kotlin.test.runners.AbstractKotlinCompilerJvmTest
import org.jetbrains.kotlin.test.services.sourceProviders.MainFunctionForDebugTestsSourceProvider

abstract class AbstractSteppingTestBase(val parser: FirParser) : AbstractKotlinCompilerJvmTest() {
    override fun configure(builder: TestConfigurationBuilder) = with(builder) {
        setupJvmPipelineSteps(parser)

        configureFirParser(parser)
        commonHandlersForCodegenTest()
        configureDumpHandlersForCodegenTest()
        configureJvmArtifactsHandlersStep {
            useHandlers(::SteppingDebugRunner)
        }

        useAdditionalSourceProviders(::MainFunctionForDebugTestsSourceProvider)
        useFailureSuppressors(::BlackBoxCodegenSuppressor)

        defaultDirectives {
            +REPORT_ONLY_EXPLICITLY_DEFINED_DEBUG_INFO
            +REQUIRES_SEPARATE_PROCESS
        }

        enableMetaInfoHandler()
    }
}

@FirKmpTreeCodegenTest
open class AbstractFirKmpTreeSteppingTest : AbstractSteppingTestBase(FirParser.KmpTree)
open class AbstractFirLightTreeSteppingTest : AbstractSteppingTestBase(FirParser.LightTree)
