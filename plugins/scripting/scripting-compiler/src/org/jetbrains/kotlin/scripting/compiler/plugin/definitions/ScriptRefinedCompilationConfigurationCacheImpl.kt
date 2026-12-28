/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.compiler.plugin.definitions

import org.jetbrains.kotlin.scripting.compiler.plugin.dependencies.toSystemIndependentScriptPath
import org.jetbrains.kotlin.scripting.compiler.plugin.dependencies.uniqueLocationId
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.SourceCode

class ScriptRefinedCompilationConfigurationCacheImpl : ScriptRefinedCompilationConfigurationCache {
    private val refinedCache = mutableMapOf<String, ResultWithDiagnostics<ScriptCompilationConfiguration>>()

    override fun getRefinedCompilationConfiguration(sourceCode: SourceCode): ResultWithDiagnostics<ScriptCompilationConfiguration>? =
        refinedCache[sourceCode.cacheKey()]

    override fun storeRefinedCompilationConfiguration(
        sourceCode: SourceCode,
        configuration: ResultWithDiagnostics<ScriptCompilationConfiguration>
    ): ResultWithDiagnostics<ScriptCompilationConfiguration>? =
        refinedCache.put(sourceCode.cacheKey(), configuration)

    override fun clearRefinedCompilationConfiguration(sourceCode: SourceCode): ResultWithDiagnostics<ScriptCompilationConfiguration>? =
        refinedCache.remove(sourceCode.cacheKey())

    // The configuration is looked up by the sources created from the compiled files (see `KtSourceFile.toScriptSource`), which keep only
    // the location of the original source, so the location is the key; the content-based id is used only for the sources without it
    private fun SourceCode.cacheKey(): String = locationId?.toSystemIndependentScriptPath() ?: uniqueLocationId()
}
