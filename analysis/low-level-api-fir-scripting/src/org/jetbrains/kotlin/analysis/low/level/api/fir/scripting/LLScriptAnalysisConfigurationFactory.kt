/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.scripting

import org.jetbrains.kotlin.analysis.api.platform.scripting.KaScriptAnalysisConfigurationFactory
import org.jetbrains.kotlin.analysis.api.platform.scripting.KotlinScriptAnalysisConfiguration
import org.jetbrains.kotlin.analysis.api.platform.scripting.KotlinScriptAnalysisConfigurationProvider
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.scriptingHostConfiguration
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptCompilationConfigurationProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withVirtualFileEntry
import kotlin.script.experimental.host.ScriptingHostConfiguration

internal class LLScriptAnalysisConfigurationFactory : KaScriptAnalysisConfigurationFactory {
    override fun create(compilerConfiguration: CompilerConfiguration): KotlinScriptAnalysisConfiguration {
        val hostConfiguration = requireNotNull(compilerConfiguration.scriptingHostConfiguration as? ScriptingHostConfiguration) {
            "The compiler configuration must have scriptingHostConfiguration set"
        }
        require(hostConfiguration[ScriptingHostConfiguration.scriptCompilationConfigurationProvider] != null) {
            "The script host configuration must have scriptCompilationConfigurationProvider set"
        }
        require(hostConfiguration[ScriptingHostConfiguration.scriptRefinedCompilationConfigurationsCache] != null) {
            "The script host configuration must have scriptRefinedCompilationConfigurationsCache set"
        }
        return KotlinScriptAnalysisConfigurationImpl(hostConfiguration)
    }
}

internal class KotlinScriptAnalysisConfigurationImpl(val hostConfiguration: ScriptingHostConfiguration) : KotlinScriptAnalysisConfiguration

internal fun KaScriptModule.getProvidedHostConfiguration(): ScriptingHostConfiguration? {
    val configuration = KotlinScriptAnalysisConfigurationProvider.getInstance()?.getConfiguration(this) ?: return null
    if (configuration !is KotlinScriptAnalysisConfigurationImpl) {
        errorWithAttachment(
            "${KotlinScriptAnalysisConfiguration::class.simpleName} must be created with ${KaScriptAnalysisConfigurationFactory::class.simpleName}"
        ) {
            withEntry("configurationClass", configuration::class.java.name)
            withVirtualFileEntry("file", file.virtualFile)
        }
    }
    return configuration.hostConfiguration
}
