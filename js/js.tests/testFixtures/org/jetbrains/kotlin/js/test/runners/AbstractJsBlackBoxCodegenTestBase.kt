/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners

import org.jetbrains.kotlin.js.test.JsAdditionalSourceProvider
import org.jetbrains.kotlin.js.test.converters.*
import org.jetbrains.kotlin.js.test.handlers.*
import org.jetbrains.kotlin.platform.js.JsPlatforms
import org.jetbrains.kotlin.test.Constructor
import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.backend.BlackBoxCodegenSuppressor
import org.jetbrains.kotlin.test.backend.handlers.*
import org.jetbrains.kotlin.test.backend.ir.IrDiagnosticsHandler
import org.jetbrains.kotlin.test.builders.*
import org.jetbrains.kotlin.test.configuration.commonCodegenConfiguration
import org.jetbrains.kotlin.test.configuration.commonIrHandlersForCodegenTest
import org.jetbrains.kotlin.test.configuration.defaultDiagnosticsDirectivesForCodegenTest
import org.jetbrains.kotlin.test.directives.DiagnosticsDirectives
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.test.directives.model.ValueDirective
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirDiagnosticsHandler
import org.jetbrains.kotlin.test.model.*
import org.jetbrains.kotlin.test.runners.AbstractKotlinCompilerJsTest
import org.jetbrains.kotlin.test.services.AbstractEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.CommonEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.JsFirstStageEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.JsSecondStageEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.sourceProviders.AdditionalDiagnosticsSourceFilesProvider
import org.jetbrains.kotlin.test.services.sourceProviders.CoroutineHelpersSourceFilesProvider
import org.jetbrains.kotlin.utils.bind
import java.lang.Boolean.getBoolean

abstract class AbstractJsBlackBoxCodegenTestBase(
    targetBackend: TargetBackend,
    private val pathToTestDir: String,
    private val testGroupOutputDirPrefix: String,
) : AbstractKotlinCompilerJsTest(targetBackend) {
    protected open val customIgnoreDirective: ValueDirective<TargetBackend>?
        get() = null

    protected open val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>?
        get() = null

    override fun configure(builder: TestConfigurationBuilder) = with(builder) {
        commonCodegenConfiguration()
        commonConfigurationForJsBackendFirstStageTest(
            customIgnoreDirective = customIgnoreDirective,
            additionalIgnoreDirectives = additionalIgnoreDirectives,
        )
        commonConfigurationForJsBackendSecondStageTest(
            pathToTestDir,
            testGroupOutputDirPrefix,
        )
        defaultDiagnosticsDirectivesForCodegenTest()
    }
}

/**
 * Sets up full configuration for the JS tests for the first compilation phase (compilation to KLib).
 * The configuration includes all minimally required services, handlers and defaults for such tests.
 */
fun TestConfigurationBuilder.commonConfigurationForJsBackendFirstStageTest(
    customIgnoreDirective: ValueDirective<TargetBackend>? = null,
    additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>? = null,
) {
    commonConfigurationForJsTest()
    setupCommonHandlersForJsTest(customIgnoreDirective, additionalIgnoreDirectives)
}

/**
 * Sets up the second phase of the IR deserialization tests: the IR is deserialized from the KLib and compared with
 * the IR before serialization. No JS code is generated.
 * First compilation phase should be set up separately with [commonConfigurationForJsBackendFirstStageTest].
 * The configuration includes all minimally required services, handlers and defaults for such tests.
 */
fun <FO : ResultingArtifact.FrontendOutput<FO>> TestConfigurationBuilder.commonConfigurationForJsBackendSecondStageTest(
    pathToTestDir: String,
    testGroupOutputDirPrefix: String,
) {
    defaultDirectivesForJsBackendSecondStageTest(pathToTestDir, testGroupOutputDirPrefix)

    configureLoweredIrHandlersStep {
        useHandlers({ SerializedIrDumpHandler(it, isAfterDeserialization = false) })
    }
    facadeStep(::JsIrDeserializerFacade)
    deserializedIrHandlersStep {
        useHandlers({ SerializedIrDumpHandler(it, isAfterDeserialization = true) })
        useHandlers(::SignatureAndKindHandler)
    }

    useFailureSuppressors(JsArtifactsDumpHandler::Suppressor)
    useAfterAnalysisCheckers(JsArtifactsDumpHandler::Checker)
}

fun TestConfigurationBuilder.defaultDirectivesForJsBackendSecondStageTest(
    pathToTestDir: String,
    testGroupOutputDirPrefix: String,
) {
    val pathToRootOutputDir = System.getProperty("kotlin.js.test.root.out.dir") ?: error("'kotlin.js.test.root.out.dir' is not set")
    defaultDirectives {
        JsEnvironmentConfigurationDirectives.PATH_TO_ROOT_OUTPUT_DIR with pathToRootOutputDir
        JsEnvironmentConfigurationDirectives.PATH_TO_TEST_DIR with pathToTestDir
        JsEnvironmentConfigurationDirectives.TEST_GROUP_OUTPUT_DIR_PREFIX with testGroupOutputDirPrefix
        +JsEnvironmentConfigurationDirectives.GENERATE_NODE_JS_RUNNER
        if (getBoolean("kotlin.js.ir.skipRegularMode")) +JsEnvironmentConfigurationDirectives.SKIP_REGULAR_MODE
    }
}

/**
 * Sets up the base configuration shared by JS tests with different pipelines:
 * - global defaults: the FIR frontend, the JS platform and binary dependencies between modules
 * - environment configurators: [customConfigurators], or by default the ones for both compilation stages
 * - additional source providers
 *
 * It adds no facades and no handlers.
 */
fun TestConfigurationBuilder.commonServicesConfigurationForJsCodegenTest(
    customConfigurators: List<Constructor<AbstractEnvironmentConfigurator>>? = null,
) {
    globalDefaults {
        frontend = FrontendKinds.FIR
        targetPlatform = JsPlatforms.defaultJsPlatform
        dependencyKind = DependencyKind.Binary
    }

    defaultDirectives {
        +DiagnosticsDirectives.REPORT_ONLY_EXPLICITLY_DEFINED_DEBUG_INFO
    }

    if (customConfigurators == null) {
        useConfigurators(
            ::CommonEnvironmentConfigurator,
            ::JsFirstStageEnvironmentConfigurator,
            ::JsSecondStageEnvironmentConfigurator,
        )
    } else {
        useConfigurators(*customConfigurators.toTypedArray())
    }

    useAdditionalSourceProviders(
        ::JsAdditionalSourceProvider,
        ::CoroutineHelpersSourceFilesProvider,
        ::AdditionalDiagnosticsSourceFilesProvider,
    )
}

/**
 * Sets up the pipeline for all JS backend tests
 *
 * Steps:
 * - FIR frontend
 * - FIR2IR
 * - JS pre-serialization lowerings
 * - IR serialization
 *
 * There are handler steps after each facade step.
 */
fun TestConfigurationBuilder.commonConfigurationForJsTest() {
    commonServicesConfigurationForJsCodegenTest()
    facadeStep(::FirCliWebFacade)
    firHandlersStep()

    facadeStep(::Fir2IrCliWebFacade)
    irHandlersStep()

    facadeStep(::JsIrPreSerializationLoweringFacade)
    loweredIrHandlersStep()

    facadeStep(::FirKlibSerializerCliJsFacade)
    klibArtifactsHandlersStep()
}

fun TestConfigurationBuilder.setupCommonHandlersForJsTest(
    customIgnoreDirective: ValueDirective<TargetBackend>? = null,
    additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>? = null
) {
    setupCommonFirstStageHandlersForJsTest()

    useFailureSuppressors(
        ::BlackBoxCodegenSuppressor.bind(customIgnoreDirective, additionalIgnoreDirectives),
    )

    enableMetaInfoHandler()
}

fun TestConfigurationBuilder.setupCommonFirstStageHandlersForJsTest() {
    configureFirHandlersStep {
        useHandlers(::FirDiagnosticsHandler)
    }

    configureIrHandlersStep {
        commonIrHandlersForCodegenTest()
        useHandlers(::FirJsKlibAbiDumpBeforeInliningSavingHandler)
        useHandlers(::IrDiagnosticsHandler)
    }

    configureLoweredIrHandlersStep {
        commonIrHandlersForCodegenTest()
        useHandlers(::IrDiagnosticsHandler)
    }

    configureKlibArtifactsHandlersStep {
        useHandlers(::KlibBackendDiagnosticsHandler, ::KlibAbiDumpAfterInliningVerifyingHandler, ::KlibAbiDumpHandler)
    }
}
