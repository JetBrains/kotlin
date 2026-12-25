/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners

import org.jetbrains.kotlin.js.test.converters.Fir2IrCliWebFacade
import org.jetbrains.kotlin.js.test.converters.FirCliWebFacade
import org.jetbrains.kotlin.js.test.converters.FirKlibSerializerCliJsFacade
import org.jetbrains.kotlin.js.test.converters.JsIrPreSerializationLoweringFacade
import org.jetbrains.kotlin.js.test.handlers.JsArtifactsDumpHandler
import org.jetbrains.kotlin.js.test.handlers.JsAstHandler
import org.jetbrains.kotlin.js.test.handlers.JsBoxRunner
import org.jetbrains.kotlin.js.test.handlers.JsIrRecompiledArtifactsIdentityHandler
import org.jetbrains.kotlin.js.test.handlers.JsSizeHandler
import org.jetbrains.kotlin.js.test.handlers.JsSourceMapPathRewriter
import org.jetbrains.kotlin.js.test.handlers.JsSourceMapValidator
import org.jetbrains.kotlin.js.test.handlers.JsTypeScriptCompilationHandler
import org.jetbrains.kotlin.js.test.handlers.NodeJsGeneratorHandler
import org.jetbrains.kotlin.js.test.klib.JsGroupedTestHelpersModuleTransformer
import org.jetbrains.kotlin.js.test.klib.JsGroupedTestModuleOutputNameConfigurator
import org.jetbrains.kotlin.js.test.klib.JsGroupingStageArtifactsDumper
import org.jetbrains.kotlin.js.test.klib.JsGroupingStageBoxRunner
import org.jetbrains.kotlin.js.test.klib.JsGroupingTestIsolator
import org.jetbrains.kotlin.js.test.klib.JsInProcessSecondStageFacade
import org.jetbrains.kotlin.platform.js.JsPlatforms
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.TestInfrastructureInternals
import org.jetbrains.kotlin.test.backend.BlackBoxCodegenSuppressor
import org.jetbrains.kotlin.test.backend.handlers.IrTextDumpHandler
import org.jetbrains.kotlin.test.builders.NonGroupingStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.configureFirHandlersStep
import org.jetbrains.kotlin.test.builders.configureIrHandlersStep
import org.jetbrains.kotlin.test.builders.firHandlersStep
import org.jetbrains.kotlin.test.builders.irHandlersStep
import org.jetbrains.kotlin.test.builders.klibArtifactsHandlersStep
import org.jetbrains.kotlin.test.builders.loweredIrHandlersStep
import org.jetbrains.kotlin.test.configuration.commonCodegenConfiguration
import org.jetbrains.kotlin.test.configuration.commonFirHandlersForCodegenTest
import org.jetbrains.kotlin.test.configuration.defaultDiagnosticsDirectivesForCodegenTest
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives.DUMP_IR_AFTER_SPLITTING
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives.DUMP_IR_AFTER_SPLITTING_DIFFERENCE
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives.IGNORE_BACKEND_MULTI_MODULE
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives.IGNORE_HMPP
import org.jetbrains.kotlin.test.directives.ConfigurationDirectives.SEPARATE_KMP_COMPILATION
import org.jetbrains.kotlin.test.directives.ConfigurationDirectives.WITH_STDLIB
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.DISABLE_DOUBLE_CHECKING_COMMON_DIAGNOSTICS
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.DELEGATE_JS_TRANSPILATION
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.ES6_MODE
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.GENERATE_INLINE_ANONYMOUS_FUNCTIONS
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.IGNORE_WITH_INLINE_ANONYMOUS_FUNCTIONS
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.USE_CONST_AND_LET_FOR_VARIABLES
import org.jetbrains.kotlin.test.directives.KlibAbiConsistencyDirectives.CHECK_SAME_ABI_AFTER_INLINING
import org.jetbrains.kotlin.test.directives.model.ValueDirective
import org.jetbrains.kotlin.test.frontend.fir.FirCliMetadataFrontendFacade
import org.jetbrains.kotlin.test.frontend.fir.FirCliMetadataSerializerFacade
import org.jetbrains.kotlin.test.frontend.fir.FirMetaInfoDiffSuppressor
import org.jetbrains.kotlin.test.grouping.AbstractTwoStageKotlinCompilerJsTest
import org.jetbrains.kotlin.test.klib.KlibOnlyFirstStageStateReleaser
import org.jetbrains.kotlin.test.model.AfterAnalysisChecker
import org.jetbrains.kotlin.test.model.ArtifactKinds
import org.jetbrains.kotlin.test.model.DependencyKind
import org.jetbrains.kotlin.test.model.FrontendKinds
import org.jetbrains.kotlin.test.services.CompilationStage
import org.jetbrains.kotlin.test.services.SplittingModuleTransformerForBoxTests
import org.jetbrains.kotlin.test.services.SplittingTestConfigurator
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.configuration.CommonEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.JsEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.MetadataEnvironmentConfiguratorForSeparateKmpCompilation
import org.jetbrains.kotlin.utils.bind

abstract class AbstractJsTwoStageCodegenBoxTestBase(
    private val pathToTestDir: String,
    private val testGroupOutputDirPrefix: String,
    private val targetBackend: TargetBackend = TargetBackend.JS_IR,
) : AbstractTwoStageKotlinCompilerJsTest() {
    protected open val customIgnoreDirective: ValueDirective<TargetBackend>?
        get() = null

    protected open val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>?
        get() = null

    /**
     * Registers the module structure transformers that must run before `JsGroupedTestHelpersModuleTransformer`:
     * it moves the helpers of a test that is not isolated into a module of their own, so a transformer that
     * runs after it sees a multi-module test.
     */
    protected open fun NonGroupingStageTestConfigurationBuilder.configureModuleStructure() {}

    protected open fun NonGroupingStageTestConfigurationBuilder.configureFirstStagePipeline() {
        commonConfigurationForJsTest()
    }

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        commonConfiguration {
            globalDefaults {
                targetBackend = this@AbstractJsTwoStageCodegenBoxTestBase.targetBackend
                frontend = FrontendKinds.FIR
                targetPlatform = JsPlatforms.defaultJsPlatform
                dependencyKind = DependencyKind.Binary
            }
            useFailureSuppressors(
                ::BlackBoxCodegenSuppressor.bind(customIgnoreDirective, additionalIgnoreDirectives),
                ::FirMetaInfoDiffSuppressor,
            )
        }

        nonGroupingStage {
            useGroupingTestIsolators(::createGroupingTestIsolator)
            configureModuleStructure()
            @OptIn(TestInfrastructureInternals::class)
            useModuleStructureTransformers(::JsGroupedTestHelpersModuleTransformer)

            commonCodegenConfiguration()
            configureFirstStagePipeline()
            useConfigurators(::JsGroupedTestModuleOutputNameConfigurator)
            setupCommonFirstStageHandlersForJsTest()
            enableMetaInfoHandler()

            // Not in the grouping stage, though its handlers are the ones reading most of these directives: they read them
            // from the module structure of a test, which this stage builds.
            defaultDirectivesForJsBackendSecondStageTest(pathToTestDir, testGroupOutputDirPrefix)
            defaultDiagnosticsDirectivesForCodegenTest()
            setUpFirstStageForJsBoxTest(FirParser.LightTree)
            configureFirHandlersStep {
                commonFirHandlersForCodegenTest()
            }

            useFailureSuppressors(JsArtifactsDumpHandler::Suppressor)
            useAfterAnalysisCheckers(::NonIncrementalFirstStageStateReleaser)
        }

        groupingStage {
            facadeStep { JsInProcessSecondStageFacade.Grouping(it, recompile = true, linkPerModule = true) }
            handlersStep(ArtifactKinds.Js, CompilationStage.SECOND) {
                useHandlers(
                    { testServices ->
                        JsGroupingStageBoxRunner(
                            testServices,
                            isolatedTestHandlers = listOf(
                                ::JsSourceMapPathRewriter,
                                ::JsTypeScriptCompilationHandler,
                                ::NodeJsGeneratorHandler,
                                ::JsBoxRunner,
                                ::JsAstHandler,
                                ::JsSourceMapValidator,
                                ::JsIrRecompiledArtifactsIdentityHandler,
                                ::JsSizeHandler,
                            ),
                            groupedBatchHandlers = listOf(
                                ::JsAstHandler,
                                ::JsSourceMapValidator,
                            ),
                            artifactsAreDumped = true,
                        )
                    },
                    ::JsGroupingStageArtifactsDumper,
                )
            }
        }
    }

    private fun createGroupingTestIsolator(testServices: TestServices): JsGroupingTestIsolator =
        JsGroupingTestIsolator(
            testServices,
            customCompilerStage = null,
            isolateMultiModuleTests = true,
            isolateTestsWithDumps = true,
            isolateTestsWithJsAstChecks = true,
            additionalIgnoreDirectives = listOfNotNull(customIgnoreDirective) + additionalIgnoreDirectives.orEmpty(),
        )
}

/** `RecompileModuleJsIrBackendFacade` starts from the first-stage IR, so the state of an incremental test is kept. */
private class NonIncrementalFirstStageStateReleaser(testServices: TestServices) : AfterAnalysisChecker(testServices) {
    private val releaser = KlibOnlyFirstStageStateReleaser(testServices)

    override fun check(thereWereFailures: Boolean) {
        if (JsEnvironmentConfigurator.incrementalEnabled(testServices)) return
        releaser.check(thereWereFailures)
    }
}

abstract class AbstractJsCodegenBoxTest(
    testGroupOutputDirPrefix: String = "codegen/box/",
    pathToTestDir: String = "compiler/testData/codegen/box",
    targetBackend: TargetBackend = TargetBackend.JS_IR,
) : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = pathToTestDir,
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
    targetBackend = targetBackend,
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            configureLoweredIrDumpHandlers()
        }
    }
}

abstract class AbstractJsCodegenBoxWithInlineAnonymousFunctionsTest(
    testGroupOutputDirPrefix: String = "codegen/boxWithInlineAnonymousFunctions/",
) : AbstractJsCodegenBoxTest(testGroupOutputDirPrefix) {
    override val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>
        get() = listOf(IGNORE_WITH_INLINE_ANONYMOUS_FUNCTIONS)

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        commonConfiguration {
            defaultDirectives {
                +GENERATE_INLINE_ANONYMOUS_FUNCTIONS
            }
        }
    }
}

abstract class AbstractJsLightTreeBlackBoxCodegenWithSeparateKmpCompilationTest : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "compiler/testData/codegen/box/multiplatform/k2",
    testGroupOutputDirPrefix = "codegen/irBoxHmpp/lightTree/",
) {
    override val customIgnoreDirective: ValueDirective<TargetBackend>
        get() = IGNORE_HMPP

    override fun NonGroupingStageTestConfigurationBuilder.configureFirstStagePipeline() {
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

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        commonConfiguration {
            defaultDirectives {
                +SEPARATE_KMP_COMPILATION
                +DISABLE_DOUBLE_CHECKING_COMMON_DIAGNOSTICS
                +WITH_STDLIB
            }
        }
        nonGroupingStage {
            defaultDirectives {
                // The metadata KLIB of a common module has no IR to read the ABI of.
                -CHECK_SAME_ABI_AFTER_INLINING
            }
        }
    }
}

abstract class AbstractJsES6CodegenBoxTest(
    testGroupOutputDirPrefix: String = "codegen/es6Box/",
) : AbstractJsCodegenBoxTest(
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
    pathToTestDir = "compiler/testData/codegen/box/",
    targetBackend = TargetBackend.JS_IR_ES6,
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useEs6()
    }
}

abstract class AbstractJsES6CodegenBoxWithInlineAnonymousFunctionsTest : AbstractJsES6CodegenBoxTest(
    testGroupOutputDirPrefix = "codegen/es6BoxWithInlineAnonymousFunctions/",
) {
    override val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>
        get() = listOf(IGNORE_WITH_INLINE_ANONYMOUS_FUNCTIONS)

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        commonConfiguration {
            defaultDirectives {
                +GENERATE_INLINE_ANONYMOUS_FUNCTIONS
            }
        }
    }
}

abstract class AbstractJsES6WithConstLetCodegenBoxTest : AbstractJsES6CodegenBoxTest(
    testGroupOutputDirPrefix = "codegen/es6WithConstLet/",
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useConstLet()
    }
}

private fun TwoStageTestConfigurationBuilder.useEs6() = commonConfiguration {
    defaultDirectives {
        +ES6_MODE
    }
}

private fun TwoStageTestConfigurationBuilder.useConstLet() = commonConfiguration {
    defaultDirectives {
        +USE_CONST_AND_LET_FOR_VARIABLES
    }
}

private fun TwoStageTestConfigurationBuilder.useSwc() = commonConfiguration {
    defaultDirectives {
        +DELEGATE_JS_TRANSPILATION
    }
}

abstract class AbstractJsSwcCodegenBoxTest(
    testGroupOutputDirPrefix: String = "codegen/swcBox/",
    pathToTestDir: String = "compiler/testData/codegen/box/",
) : AbstractJsCodegenBoxTest(
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
    pathToTestDir = pathToTestDir,
    targetBackend = TargetBackend.JS_IR_ES6,
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useSwc()
    }
}

abstract class AbstractJsSwcCodegenBoxInlineTest : AbstractJsSwcCodegenBoxTest(
    testGroupOutputDirPrefix = "codegen/swcBoxInline/",
    pathToTestDir = "compiler/testData/codegen/boxInline",
)

abstract class AbstractJsCodegenBoxInlineTest(
    testGroupOutputDirPrefix: String = "codegen/boxInline/",
) : AbstractJsCodegenBoxTest(
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
    pathToTestDir = "compiler/testData/codegen/boxInline",
)

abstract class AbstractJsCodegenBoxInlineWithInlineAnonymousFunctionsTest(
    testGroupOutputDirPrefix: String = "codegen/boxInlineWithInlineAnonymousFunctions/",
) : AbstractJsCodegenBoxInlineTest(testGroupOutputDirPrefix) {
    override val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>
        get() = listOf(IGNORE_WITH_INLINE_ANONYMOUS_FUNCTIONS)

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        commonConfiguration {
            defaultDirectives {
                +GENERATE_INLINE_ANONYMOUS_FUNCTIONS
            }
        }
    }
}

abstract class AbstractJsES6CodegenInlineTest(
    testGroupOutputDirPrefix: String = "codegen/es6BoxInline/",
) : AbstractJsCodegenBoxTest(
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
    pathToTestDir = "compiler/testData/codegen/boxInline/",
    targetBackend = TargetBackend.JS_IR_ES6,
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useEs6()
    }
}

abstract class AbstractJsES6CodegenBoxInlineWithInlineAnonymousFunctionsTest : AbstractJsES6CodegenInlineTest(
    testGroupOutputDirPrefix = "codegen/es6BoxInlineWithInlineAnonymousFunctions/",
) {
    override val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>
        get() = listOf(IGNORE_WITH_INLINE_ANONYMOUS_FUNCTIONS)

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        commonConfiguration {
            defaultDirectives {
                +GENERATE_INLINE_ANONYMOUS_FUNCTIONS
            }
        }
    }
}

abstract class AbstractJsES6WithConstLetCodegenInlineTest : AbstractJsES6CodegenInlineTest(
    testGroupOutputDirPrefix = "codegen/es6BoxWithConstLetInline/",
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useConstLet()
    }
}

abstract class AbstractJsKlibSyntheticAccessorsBoxTest : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "compiler/testData/klib/syntheticAccessors/",
    testGroupOutputDirPrefix = "klib/syntheticAccessors/",
)

abstract class AbstractJsCodegenWasmJsInteropTest(
    testGroupOutputDirPrefix: String = "codegen/boxWasmJsInteropJs/",
) : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "compiler/testData/codegen/boxWasmJsInterop/",
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
)

abstract class AbstractJsES6CodegenWasmJsInteropTest : AbstractJsCodegenBoxTest(
    testGroupOutputDirPrefix = "codegen/boxWasmJsInteropEs6",
    pathToTestDir = "compiler/testData/codegen/boxWasmJsInterop",
    targetBackend = TargetBackend.JS_IR_ES6,
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useEs6()
    }
}

abstract class AbstractLightTreeJsBoxTest(
    testGroupOutputDirPrefix: String = "lightTreeBox/",
    targetBackend: TargetBackend = TargetBackend.JS_IR,
) : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "${JsEnvironmentConfigurator.TEST_DATA_DIR_PATH}/box/",
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
    targetBackend = targetBackend,
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        commonConfiguration {
            forTestsMatching("${JsEnvironmentConfigurator.TEST_DATA_DIR_PATH}/box/closure/inlineAnonymousFunctions/*") {
                defaultDirectives {
                    +GENERATE_INLINE_ANONYMOUS_FUNCTIONS
                }
            }
        }
    }
}

abstract class AbstractJsBoxWithInlineAnonymousFunctionsTest(
    testGroupOutputDirPrefix: String = "boxWithInlineAnonymousFunctions/",
) : AbstractLightTreeJsBoxTest(testGroupOutputDirPrefix) {
    override val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>
        get() = listOf(IGNORE_WITH_INLINE_ANONYMOUS_FUNCTIONS)

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        commonConfiguration {
            defaultDirectives {
                +GENERATE_INLINE_ANONYMOUS_FUNCTIONS
            }
        }
    }
}

abstract class AbstractJsES6BoxTest(
    testGroupOutputDirPrefix: String = "es6Box/",
) : AbstractLightTreeJsBoxTest(testGroupOutputDirPrefix, TargetBackend.JS_IR_ES6) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useEs6()
        nonGroupingStage {
            configureLoweredIrDumpHandlers()
        }
    }
}

abstract class AbstractJsES6BoxWithInlineAnonymousFunctionsTest : AbstractJsES6BoxTest(
    testGroupOutputDirPrefix = "es6BoxWithInlineAnonymousFunctions/",
) {
    override val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>
        get() = listOf(IGNORE_WITH_INLINE_ANONYMOUS_FUNCTIONS)

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        commonConfiguration {
            defaultDirectives {
                +GENERATE_INLINE_ANONYMOUS_FUNCTIONS
            }
        }
    }
}

abstract class AbstractJsES6WithConstLetBoxTest : AbstractJsES6BoxTest(
    testGroupOutputDirPrefix = "es6BoxWithConstLet/",
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useConstLet()
    }
}

abstract class AbstractJsSwcBoxTest(
    testGroupOutputDirPrefix: String = "swcBox/",
) : AbstractLightTreeJsBoxTest(testGroupOutputDirPrefix, TargetBackend.JS_IR_ES6) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useSwc()
        nonGroupingStage {
            configureLoweredIrDumpHandlers()
        }
    }
}

abstract class AbstractJsCodegenSplittingTest(
    pathToTestDir: String = "compiler/testData/codegen/",
    testGroupOutputDirPrefix: String = "codegen/boxInlineSplitted/",
) : AbstractJsTwoStageCodegenBoxTestBase(pathToTestDir, testGroupOutputDirPrefix) {
    override val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>
        get() = listOf(IGNORE_BACKEND_MULTI_MODULE)

    override fun NonGroupingStageTestConfigurationBuilder.configureModuleStructure() {
        @OptIn(TestInfrastructureInternals::class)
        useModuleStructureTransformers(::SplittingModuleTransformerForBoxTests)
        useMetaTestConfigurators(::SplittingTestConfigurator)
    }

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            configureIrHandlersStep {
                useHandlers(
                    { testServices, artifactKind ->
                        IrTextDumpHandler(
                            testServices = testServices,
                            artifactKind = artifactKind,
                            customExtension = "splitted.ir",
                            directive = DUMP_IR_AFTER_SPLITTING,
                            directiveForIrDifference = DUMP_IR_AFTER_SPLITTING_DIFFERENCE,
                            showOffsets = true,
                        )
                    },
                )
            }
        }
    }
}
