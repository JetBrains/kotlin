/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.runners.tsexport

import org.jetbrains.kotlin.js.test.handlers.AnalysisApiBasedDtsGenerationHandler
import org.jetbrains.kotlin.js.test.handlers.JsDtsHandler
import org.jetbrains.kotlin.test.Constructor
import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives.IGNORE_ANALYSIS_API_BASED_TYPESCRIPT_EXPORT
import org.jetbrains.kotlin.test.directives.DiagnosticsDirectives.DIAGNOSTICS
import org.jetbrains.kotlin.test.directives.model.ValueDirective
import org.jetbrains.kotlin.test.model.BinaryArtifactHandler
import org.jetbrains.kotlin.test.model.BinaryArtifacts
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi

@MustRunOnChangesInAnalysisApi
abstract class AbstractJsAnalysisApiTypeScriptExportTest(
    testGroupOutputDirPrefix: String = "typescript-export-aa/es5",
    isWholeFileJsExport: Boolean = false,
    targetBackend: TargetBackend = TargetBackend.JS_IR,
) : AbstractJsTypeScriptExportTestBase(testGroupOutputDirPrefix, isWholeFileJsExport, targetBackend) {
    override val customIgnoreDirective: ValueDirective<TargetBackend>
        get() = IGNORE_ANALYSIS_API_BASED_TYPESCRIPT_EXPORT

    override val isolatedTestHandlers: List<Constructor<BinaryArtifactHandler<BinaryArtifacts.Js>>>
        get() = super.isolatedTestHandlers + ::AnalysisApiBasedDtsGenerationHandler + { JsDtsHandler(it, expectedDtsSuffix = "aa") }

    override fun configure(builder: TwoStageTestConfigurationBuilder): Unit = with(builder) {
        super.configure(this)
        nonGroupingStage {
            defaultDirectives {
                DIAGNOSTICS with "-warnings"
            }
        }
    }
}

abstract class AbstractJsAnalysisApiTypeScriptWholeFileExportTest : AbstractJsAnalysisApiTypeScriptExportTest(
    testGroupOutputDirPrefix = "typescript-export-aa/es5-whole-file",
    isWholeFileJsExport = true,
)

abstract class AbstractJsES6AnalysisApiTypeScriptExportTest(
    testGroupOutputDirPrefix: String = "typescript-export-aa/es6",
    isWholeFileJsExport: Boolean = false,
) : AbstractJsAnalysisApiTypeScriptExportTest(testGroupOutputDirPrefix, isWholeFileJsExport, TargetBackend.JS_IR_ES6)

abstract class AbstractJsES6AnalysisApiTypeScriptWholeFileExportTest : AbstractJsES6AnalysisApiTypeScriptExportTest(
    testGroupOutputDirPrefix = "typescript-export-aa/es6-whole-file",
    isWholeFileJsExport = true,
)
