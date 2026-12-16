/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.platform.scripting

import com.intellij.openapi.components.serviceOrNull
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaPlatformInterface
import org.jetbrains.kotlin.analysis.api.platform.KaEngineService
import org.jetbrains.kotlin.config.CompilerConfiguration

/**
 * Creates [KotlinScriptAnalysisConfiguration]s for [KotlinScriptAnalysisConfigurationProvider] implementations.
 *
 * [KaScriptAnalysisConfigurationFactory] is an application service provided by the Analysis API scripting support.
 */
@KaExperimentalApi
@KaPlatformInterface
public interface KaScriptAnalysisConfigurationFactory : KaEngineService {
    /**
     * Creates a [KotlinScriptAnalysisConfiguration] from the [compilerConfiguration] used to analyze a script.
     *
     * The [compilerConfiguration] must have `scriptingHostConfiguration` set to a `ScriptingHostConfiguration` with
     * `scriptCompilationConfigurationProvider` and `scriptRefinedCompilationConfigurationsCache` (declared in
     * `org.jetbrains.kotlin.scripting.compiler.plugin.definitions`).
     */
    public fun create(compilerConfiguration: CompilerConfiguration): KotlinScriptAnalysisConfiguration

    @KaExperimentalApi
    @KaPlatformInterface
    public companion object {
        /**
         * Returns the [KaScriptAnalysisConfigurationFactory], or `null` if the Analysis API is used without scripting support.
         */
        public fun getInstance(): KaScriptAnalysisConfigurationFactory? = serviceOrNull()
    }
}
