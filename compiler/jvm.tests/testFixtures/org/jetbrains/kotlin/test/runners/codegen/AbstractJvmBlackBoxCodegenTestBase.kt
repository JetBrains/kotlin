/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.runners.codegen

import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.backend.BlackBoxCodegenSuppressor
import org.jetbrains.kotlin.test.backend.ir.IrConstCheckerHandler
import org.jetbrains.kotlin.test.backend.ir.IrDiagnosticsHandler
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.configureFirHandlersStep
import org.jetbrains.kotlin.test.builders.configureIrHandlersStep
import org.jetbrains.kotlin.test.builders.configureLoweredIrHandlersStep
import org.jetbrains.kotlin.test.configuration.*
import org.jetbrains.kotlin.test.frontend.fir.handlers.*
import org.jetbrains.kotlin.test.runners.AbstractKotlinCompilerJvmTest
import org.jetbrains.kotlin.test.services.jvm.JdkKindBoxTestChecker
import org.jetbrains.kotlin.test.services.jvm.PureJvmCodegenBoxTestChecker
import org.jetbrains.kotlin.test.services.sourceProviders.JvmMainFunctionForBlackBoxTestsSourceProvider
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInJvm

@MustRunOnChangesInJvm
abstract class AbstractJvmBlackBoxCodegenTestBase(val parser: FirParser) : AbstractKotlinCompilerJvmTest() {

    override fun configure(builder: TestConfigurationBuilder): Unit = with(builder) {
        setupJvmPipelineSteps(parser)

        configureFirHandlersStep {
            useHandlersAtFirst(
                ::FirDumpHandler,
                ::FirCfgDumpHandler,
                ::FirResolvedTypesVerifier,
                ::FirScopeDumpHandler,
                ::FirDiagnosticsHandler
            )
        }

        configureIrHandlersStep {
            useHandlers(
                ::IrDiagnosticsHandler,
                ::IrConstCheckerHandler
            )
        }
        configureLoweredIrHandlersStep {
            useHandlers(
                IrDiagnosticsHandler.forLoweredIr,
            )
        }

        forTestsMatching("compiler/testData/codegen/*") {
            useAfterAnalysisCheckers(::PureJvmCodegenBoxTestChecker)
            useAfterAnalysisCheckers(::JdkKindBoxTestChecker)
        }

        configureCommonHandlersForBoxTest()
        configureDumpHandlersForCodegenTest()
        configureBlackBoxTestSettings()

        useAdditionalSourceProviders(::JvmMainFunctionForBlackBoxTestsSourceProvider)
        useFailureSuppressors(::BlackBoxCodegenSuppressor)

        configureJvmBoxCodegenSettings(includeAllDumpHandlers = true)
        enableMetaInfoHandler()
    }
}

open class AbstractFirLightTreeBlackBoxCodegenTest : AbstractJvmBlackBoxCodegenTestBase(FirParser.LightTree)

/*
 * PSI codegen tests are left here despite the fact that PSI mode is removed from the CLI compiler
 * to test the compiler in IDE debugger environment. Yes, there are tests for debugger in AA modules,
 * but their coverage is much less than `compiler/testData/codegen`.
 *
 * Later this test could be moved to AA tests.
 */
@FirPsiCodegenTest
open class AbstractFirPsiBlackBoxCodegenTest : AbstractJvmBlackBoxCodegenTestBase(FirParser.Psi)

/**
 * Checks that the code built from the KMP parse tree behaves the same as the code built from the light tree.
 * The suite is as large as the LightTree one, so it's run only nightly.
 */
@FirKmpTreeCodegenTest
open class AbstractFirKmpTreeBlackBoxCodegenTest : AbstractJvmBlackBoxCodegenTestBase(FirParser.KmpTree)
