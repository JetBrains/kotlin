/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners

import org.jetbrains.kotlin.js.test.JsSteppingTestAdditionalSourceProvider
import org.jetbrains.kotlin.js.test.handlers.JsDebugRunner
import org.jetbrains.kotlin.js.test.handlers.JsIrRecompiledArtifactsIdentityHandler
import org.jetbrains.kotlin.js.test.handlers.JsSizeHandler
import org.jetbrains.kotlin.js.test.handlers.JsSourceMapPathRewriter
import org.jetbrains.kotlin.js.test.handlers.JsSourceMapValidator
import org.jetbrains.kotlin.test.Constructor
import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.TestInfrastructureInternals
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives.IGNORE_BACKEND_MULTI_MODULE
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.NO_COMMON_FILES
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.ONLY_DEV
import org.jetbrains.kotlin.test.directives.model.ValueDirective
import org.jetbrains.kotlin.test.grouping.AllTestsIsolator
import org.jetbrains.kotlin.test.model.BinaryArtifactHandler
import org.jetbrains.kotlin.test.model.BinaryArtifacts
import org.jetbrains.kotlin.test.services.SplittingModuleTransformerForBoxTests
import org.jetbrains.kotlin.test.services.SplittingTestConfigurator

abstract class AbstractJsSteppingTest(
    testGroupOutputDirPrefix: String = "debug/stepping/",
    targetBackend: TargetBackend = TargetBackend.JS_IR,
) : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "compiler/testData/debug/stepping/",
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
    targetBackend = targetBackend,
) {
    override val isolatedTestHandlers: List<Constructor<BinaryArtifactHandler<BinaryArtifacts.Js>>>
        get() = listOf(
            ::JsSourceMapPathRewriter,
            ::JsIrRecompiledArtifactsIdentityHandler,
            ::JsSizeHandler,
            ::JsDebugRunner,
            ::JsSourceMapValidator,
        )

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            // Every test is run under the debugger on its own.
            useGroupingTestIsolators({ AllTestsIsolator(it, isolated = true) })
            defaultDirectives {
                +ONLY_DEV
                +NO_COMMON_FILES
            }
            useAdditionalSourceProviders(::JsSteppingTestAdditionalSourceProvider)
        }
    }
}

abstract class AbstractJsSteppingSplitTest : AbstractJsSteppingTest(
    testGroupOutputDirPrefix = "debug/steppingSplit/"
) {
    override val additionalIgnoreDirectives: List<ValueDirective<TargetBackend>>
        get() = listOf(IGNORE_BACKEND_MULTI_MODULE)

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            @OptIn(TestInfrastructureInternals::class)
            useModuleStructureTransformers(::SplittingModuleTransformerForBoxTests)
            useMetaTestConfigurators(::SplittingTestConfigurator)
        }
    }
}

abstract class AbstractJsES6SteppingTest : AbstractJsSteppingTest(
    testGroupOutputDirPrefix = "debug/steppingEs6/",
    targetBackend = TargetBackend.JS_IR_ES6,
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        useEs6()
        nonGroupingStage {
            configureLoweredIrDumpHandlers()
        }
    }
}
