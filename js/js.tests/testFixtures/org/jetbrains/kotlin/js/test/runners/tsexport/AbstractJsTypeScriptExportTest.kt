/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners.tsexport

import org.jetbrains.kotlin.js.config.TsCompilationStrategy
import org.jetbrains.kotlin.js.test.handlers.JsDtsHandler
import org.jetbrains.kotlin.js.test.handlers.JsExportSourcePreprocessor
import org.jetbrains.kotlin.js.test.runners.AbstractJsTwoStageCodegenBoxTestBase
import org.jetbrains.kotlin.js.test.runners.configureLoweredIrDumpHandlers
import org.jetbrains.kotlin.js.test.runners.useEs6
import org.jetbrains.kotlin.test.Constructor
import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.GENERATE_DTS_FROM_IR
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives.TS_COMPILATION_STRATEGY
import org.jetbrains.kotlin.test.grouping.AllTestsIsolator
import org.jetbrains.kotlin.test.model.BinaryArtifactHandler
import org.jetbrains.kotlin.test.model.BinaryArtifacts
import org.jetbrains.kotlin.test.services.configuration.JsEnvironmentConfigurator
import org.jetbrains.kotlin.utils.bind

abstract class AbstractJsTypeScriptExportTestBase(
    testGroupOutputDirPrefix: String,
    private val isWholeFileJsExport: Boolean,
    private val targetBackend: TargetBackend,
) : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "${JsEnvironmentConfigurator.TEST_DATA_DIR_PATH}/typescript-export/js/",
    testGroupOutputDirPrefix = testGroupOutputDirPrefix,
    targetBackend = targetBackend,
) {
    // Some tests check how erroneous declarations are exported.
    override val failOnFrontendErrors: Boolean
        get() = false

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            // The expected .d.ts files are those of a single test.
            useGroupingTestIsolators({ AllTestsIsolator(it, isolated = true) })
            defaultDirectives {
                TS_COMPILATION_STRATEGY with TsCompilationStrategy.MERGED
            }
            useSourcePreprocessor(::JsExportSourcePreprocessor.bind(isWholeFileJsExport))
        }
        if (targetBackend == TargetBackend.JS_IR_ES6) {
            useEs6()
            nonGroupingStage {
                configureLoweredIrDumpHandlers()
            }
        }
    }
}

abstract class AbstractJsTypeScriptExportTest(
    testGroupOutputDirPrefix: String = "typescript-export/es5",
    isWholeFileJsExport: Boolean = false,
    targetBackend: TargetBackend = TargetBackend.JS_IR,
) : AbstractJsTypeScriptExportTestBase(testGroupOutputDirPrefix, isWholeFileJsExport, targetBackend) {
    override val isolatedTestHandlers: List<Constructor<BinaryArtifactHandler<BinaryArtifacts.Js>>>
        get() = super.isolatedTestHandlers + { JsDtsHandler(it) }

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            defaultDirectives {
                +GENERATE_DTS_FROM_IR
            }
        }
    }
}

abstract class AbstractJsTypeScriptWholeFileExportTest : AbstractJsTypeScriptExportTest(
    testGroupOutputDirPrefix = "typescript-export/es5-whole-file",
    isWholeFileJsExport = true,
)

abstract class AbstractJsES6TypeScriptExportTest(
    testGroupOutputDirPrefix: String = "typescript-export/es6",
    isWholeFileJsExport: Boolean = false,
) : AbstractJsTypeScriptExportTest(testGroupOutputDirPrefix, isWholeFileJsExport, TargetBackend.JS_IR_ES6)

abstract class AbstractJsES6TypeScriptWholeFileExportTest : AbstractJsES6TypeScriptExportTest(
    testGroupOutputDirPrefix = "typescript-export/es6-whole-file",
    isWholeFileJsExport = true,
)
