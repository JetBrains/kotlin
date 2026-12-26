/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.utils

import org.jetbrains.kotlin.js.config.TsCompilationStrategy
import org.jetbrains.kotlin.js.test.handlers.JsDtsHandler
import org.jetbrains.kotlin.js.test.handlers.JsExportSourcePreprocessor
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.builders.configureJsArtifactsHandlersStep
import org.jetbrains.kotlin.test.directives.JsEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.utils.bind

fun TestConfigurationBuilder.configureJsTypeScriptExportTest(isWholeFileJsExport: Boolean, expectedDtsSuffix: String? = null) {
    defaultDirectives {
        JsEnvironmentConfigurationDirectives.TS_COMPILATION_STRATEGY with TsCompilationStrategy.MERGED
    }
    useSourcePreprocessor(::JsExportSourcePreprocessor.bind(isWholeFileJsExport))
    configureJsArtifactsHandlersStep {
        useHandlers(::JsDtsHandler.bind(expectedDtsSuffix))
    }
}
