/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.plugin.sandbox

import org.jetbrains.kotlin.js.test.runners.AbstractJsLightTreeBlackBoxCodegenWithSeparateKmpCompilationTest
import org.jetbrains.kotlin.js.test.runners.AbstractJsTwoStageCodegenBoxTestBase
import org.jetbrains.kotlin.js.test.runners.AbstractLightTreeJsIrTextTest
import org.jetbrains.kotlin.js.test.runners.AbstractLoadCompiledJsKotlinTest
import org.jetbrains.kotlin.kotlinp.jvm.test.CompareMetadataHandler
import org.jetbrains.kotlin.plugin.sandbox.PluginSandboxDirectives.DONT_LOAD_IN_SYNTHETIC_MODULES
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.backend.handlers.IrPrettyKotlinDumpHandler
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.configureFirHandlersStep
import org.jetbrains.kotlin.test.builders.configureIrHandlersStep
import org.jetbrains.kotlin.test.builders.configureJvmArtifactsHandlersStep
import org.jetbrains.kotlin.test.configuration.enableLazyResolvePhaseChecking
import org.jetbrains.kotlin.test.configuration.setupJvmPipelineSteps
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.DISABLE_FIR_DUMP_HANDLER
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.ENABLE_PLUGIN_PHASES
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.FIR_DUMP
import org.jetbrains.kotlin.test.directives.TestDumpDirectives
import org.jetbrains.kotlin.test.frontend.fir.FirFailingTestSuppressor
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirDiagnosticsHandler
import org.jetbrains.kotlin.test.grouping.AllTestsIsolator
import org.jetbrains.kotlin.test.runners.AbstractFirLoadK2CompiledJvmKotlinTest
import org.jetbrains.kotlin.test.runners.AbstractKotlinCompilerJvmTest
import org.jetbrains.kotlin.test.runners.AbstractPhasedJvmDiagnosticLightTreeTest
import org.jetbrains.kotlin.test.runners.codegen.AbstractFirLightTreeBlackBoxCodegenTest
import org.jetbrains.kotlin.test.runners.codegen.AbstractJvmBlackBoxCodegenWithSeparateKmpCompilationTestBase
import org.jetbrains.kotlin.test.runners.ir.AbstractJvmIrTextTest

open class AbstractFirJvmLightTreePluginBlackBoxCodegenTest : AbstractFirLightTreeBlackBoxCodegenTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.commonFirWithPluginFrontendConfiguration()
    }
}

open class AbstractFirJvmLightTreePluginBlackBoxCodegenTestWithoutPlugins : AbstractFirJvmLightTreePluginBlackBoxCodegenTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.commonWithoutPluginConfiguration()
    }
}

open class AbstractFirJvmLightTreePluginBlackBoxCodegenWithSeparateKmpCompilationTest :
    AbstractJvmBlackBoxCodegenWithSeparateKmpCompilationTestBase(parser = FirParser.LightTree) {

    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.commonFirWithPluginFrontendConfiguration()
    }
}

open class AbstractJsLightTreePluginBlackBoxCodegenTest : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "plugins/plugin-sandbox/testData/box",
    testGroupOutputDirPrefix = "pluginSandboxBox/",
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder) {
        super.configure(builder)
        builder.nonGroupingStage {
            commonJsBoxWithPluginConfiguration()
            // The tests have expected dumps or several modules.
            useGroupingTestIsolators({ AllTestsIsolator(it, isolated = true) })
        }
    }
}

open class AbstractJsLightTreePluginBlackBoxCodegenWithSeparateKmpCompilationTest :
    AbstractJsLightTreeBlackBoxCodegenWithSeparateKmpCompilationTest(
        pathToTestDir = "plugins/plugin-sandbox/testData/box",
        testGroupOutputDirPrefix = "pluginSandboxBoxWithSeparateKmpCompilation/",
    ) {

    override fun configure(builder: TwoStageTestConfigurationBuilder) {
        super.configure(builder)
        builder.nonGroupingStage { commonJsBoxWithPluginConfiguration() }
    }
}

private fun TestConfigurationBuilder.commonJsBoxWithPluginConfiguration() {
    commonFirWithPluginFrontendConfiguration(dumpFir = false)
    defaultDirectives {
        +DISABLE_FIR_DUMP_HANDLER
    }
}

open class AbstractFirLightTreeJvmPluginIrTextTest : AbstractJvmIrTextTest(FirParser.LightTree) {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.commonFirWithPluginFrontendConfiguration()
        builder.defaultDirectives { +CodegenTestDirectives.SKIP_KT_DUMP }
    }
}

open class AbstractFirLightTreeJvmPluginIrTextTestWithoutPlugins : AbstractFirLightTreeJvmPluginIrTextTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.commonWithoutPluginConfiguration()
    }
}

open class AbstractLightTreeJsPluginIrTextTest : AbstractLightTreeJsIrTextTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.commonFirWithPluginFrontendConfiguration()
        builder.defaultDirectives { +CodegenTestDirectives.SKIP_KT_DUMP }
    }
}

open class AbstractLightTreeJsPluginIrTextTestWithoutPlugins : AbstractLightTreeJsPluginIrTextTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        builder.commonWithoutPluginConfiguration()
    }
}

abstract class AbstractFirLightTreePluginDiagnosticTest : AbstractPhasedJvmDiagnosticLightTreeTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        with(builder) {
            commonFirWithPluginFrontendConfiguration()
            useFailureSuppressors(::FirFailingTestSuppressor)
        }
    }
}

open class AbstractFirLoadK2CompiledWithPluginJvmKotlinTest : AbstractFirLoadK2CompiledJvmKotlinTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        with(builder) {
            defaultDirectives {
                +DONT_LOAD_IN_SYNTHETIC_MODULES
            }
            commonFirWithPluginFrontendConfiguration()
            configureIrHandlersStep {
                useHandlers(::IrPrettyKotlinDumpHandler)
            }
        }
    }
}

open class AbstractLoadCompiledWithPluginJsKotlinTest : AbstractLoadCompiledJsKotlinTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        super.configure(builder)
        with(builder) {
            defaultDirectives {
                +DONT_LOAD_IN_SYNTHETIC_MODULES
            }
            commonFirWithPluginFrontendConfiguration()
        }
    }
}

open class AbstractFirMetadataPluginSandboxTest : AbstractKotlinCompilerJvmTest() {
    override fun configure(builder: TestConfigurationBuilder) {
        with(builder) {
            setupJvmPipelineSteps(FirParser.LightTree)
            configureFirHandlersStep {
                useHandlers(::FirDiagnosticsHandler)
            }
            enableMetaInfoHandler()
            commonFirWithPluginFrontendConfiguration(dumpFir = false)
            configureJvmArtifactsHandlersStep {
                useHandlers({ CompareMetadataHandler(it, extension = ".metadata.txt", verbose = true) })
            }
        }
    }
}

fun TestConfigurationBuilder.commonFirWithPluginFrontendConfiguration(dumpFir: Boolean = true) {
    enableLazyResolvePhaseChecking()

    defaultDirectives {
        +ENABLE_PLUGIN_PHASES
        if (dumpFir) {
            +FIR_DUMP
        }
    }

    useConfigurators(
        ::PluginAnnotationsProvider,
        ::ExtensionRegistrarConfigurator
    )

    useCustomRuntimeClasspathProviders(
        ::PluginRuntimeAnnotationsProvider
    )

    useFailureSuppressors(
        ::FirFailingTestSuppressor,
    )
}

fun TestConfigurationBuilder.commonWithoutPluginConfiguration() {
    defaultDirectives {
        +PluginSandboxDirectives.DISABLE_PLUGIN
        TestDumpDirectives.DUMP_CLASSIFIER with "withoutPlugin"
    }

    useMetaTestConfigurators(::WithoutPluginsTestConfigurator)
}
