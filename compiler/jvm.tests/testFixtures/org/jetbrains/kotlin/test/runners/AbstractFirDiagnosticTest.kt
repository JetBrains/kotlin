/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.runners

import org.jetbrains.kotlin.analysis.test.data.manager.ManagedTest
import org.jetbrains.kotlin.analysis.test.data.manager.TestVariantChain
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.TestInfrastructureInternals
import org.jetbrains.kotlin.test.backend.ir.IrDiagnosticsHandler
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.firHandlersStep
import org.jetbrains.kotlin.test.builders.irHandlersStep
import org.jetbrains.kotlin.test.configuration.*
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives
import org.jetbrains.kotlin.test.directives.ConfigurationDirectives.DISABLE_TYPEALIAS_EXPANSION
import org.jetbrains.kotlin.test.directives.ConfigurationDirectives.PARALLEL_FRONTEND
import org.jetbrains.kotlin.test.directives.configureFirParser
import org.jetbrains.kotlin.test.frontend.fir.DeprecatedTestFacade
import org.jetbrains.kotlin.test.frontend.fir.Fir2IrJvmResultsConverter
import org.jetbrains.kotlin.test.frontend.fir.FirFrontendFacade
import org.jetbrains.kotlin.test.services.PlatformModuleProvider
import org.jetbrains.kotlin.test.services.fir.FirSpecificParserSuppressor
import org.jetbrains.kotlin.test.services.fir.FirWithoutAliasExpansionTestSuppressor
import org.jetbrains.kotlin.test.services.fir.OnlyTestsWithTypeAliasesMetaConfigurator

abstract class AbstractFirDiagnosticTestBase(val parser: FirParser) : AbstractKotlinCompilerTest() {
    override fun configure(builder: TestConfigurationBuilder) = with(builder) {
        @OptIn(DeprecatedTestFacade::class)
        jvmTestConfigurationWithSingleFrontendFacade(frontendFacade = ::FirFrontendFacade)
        enableLazyResolvePhaseChecking()
        configureFirParser(parser)
        useMetaTestConfigurators(::FirSpecificParserSuppressor)
    }
}

/**
 * A variant of the compiler diagnostic test data with the latest language version: `.latestLV.kt` if it differs from the test data,
 * marked with `LATEST_LV_DIFFERENCE`, see
 * [LatestLVDifferenceChecker][org.jetbrains.kotlin.test.frontend.fir.handlers.LatestLVDifferenceChecker].
 */
abstract class AbstractFirLightTreeDiagnosticsWithLatestLanguageVersionTest :
    AbstractFirPhasedDiagnosticTest(FirParser.LightTree), ManagedTest {
    override val variantChain: TestVariantChain
        get() = DiagnosticsVariantChains.LATEST_LV

    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.configurationForTestWithLatestLanguageVersion()
    }
}

/**
 * A variant of the compiler diagnostic test data with the language feature of `LANGUAGE_FEATURE_TOGGLED` disabled: `.disabled.kt` if it
 * differs from the test data, which is analyzed with the feature enabled.
 */
abstract class AbstractFirLightTreeDiagnosticsWithLanguageFeatureDisabledTest :
    AbstractFirPhasedDiagnosticTest(FirParser.LightTree), ManagedTest {
    override val variantChain: TestVariantChain
        get() = DiagnosticsVariantChains.LF_DISABLED

    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.configurationForTestWithLanguageFeatureDisabled()
    }
}

/**
 * Runs the light-tree diagnostic tests with `-Xparallel-frontend-threads`.
 */
open class AbstractFirLightTreeDiagnosticsWithParallelFrontendTest : AbstractFirPhasedDiagnosticTest(FirParser.LightTree) {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.defaultDirectives {
            +PARALLEL_FRONTEND
        }
    }
}

/**
 * A variant of the compiler diagnostic test data with type aliases without their expansion: `.noAliasExpansion.kt` if it differs from the
 * test data.
 */
open class AbstractFirLightTreeDiagnosticsWithoutAliasExpansionTest : AbstractFirPhasedDiagnosticTest(FirParser.LightTree), ManagedTest {
    override val variantChain: TestVariantChain
        get() = DiagnosticsVariantChains.NO_ALIAS_EXPANSION

    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        with(builder) {
            defaultDirectives {
                +DISABLE_TYPEALIAS_EXPANSION
            }

            useFailureSuppressors(::FirWithoutAliasExpansionTestSuppressor)
            useMetaTestConfigurators(::OnlyTestsWithTypeAliasesMetaConfigurator)
        }
    }
}

/**
 * A variant of the multiplatform compiler diagnostic test data with the latest language version, see
 * [AbstractFirLightTreeDiagnosticsWithLatestLanguageVersionTest].
 */
open class AbstractFirLightTreeWithActualizerDiagnosticsWithLatestLanguageVersionTest : AbstractKotlinCompilerJvmTest(), ManagedTest {
    override val variantChain: TestVariantChain
        get() = DiagnosticsVariantChains.LATEST_LV

    override fun configure(builder: TestConfigurationBuilder) = with(builder) {
        defaultDirectives {
            +CodegenTestDirectives.IGNORE_FIR2IR_EXCEPTIONS_IF_FIR_CONTAINS_ERRORS
        }

        configureFirParser(FirParser.LightTree)
        @OptIn(DeprecatedTestFacade::class)
        jvmTestConfigurationWithSingleFrontendFacade(frontendFacade = ::FirFrontendFacade)

        firHandlersStep {
            commonFirHandlersForCodegenTest()
        }

        facadeStep(::Fir2IrJvmResultsConverter)

        @OptIn(TestInfrastructureInternals::class)
        useModuleStructureTransformers(PlatformModuleProvider)

        irHandlersStep {
            useHandlers(::IrDiagnosticsHandler)
        }
        @OptIn(TestInfrastructureInternals::class)
        (useModuleStructureTransformers(DuplicateFileNameChecker))
        configurationForTestWithLatestLanguageVersion()
    }
}
