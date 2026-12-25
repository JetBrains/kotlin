/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.platform.scripting

import com.intellij.openapi.components.serviceOrNull
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaPlatformInterface
import org.jetbrains.kotlin.analysis.api.platform.KotlinOptionalPlatformComponent
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule

/**
 * [KotlinScriptAnalysisConfigurationProvider] provides the [KotlinScriptAnalysisConfiguration] used to analyze a [KaScriptModule], e.g.,
 * the script definition of the script and its refined compilation configuration.
 *
 * The component is optional. If [KotlinScriptAnalysisConfigurationProvider] is not implemented or returns `null` for a script, the
 * Analysis API engine analyzes the script with the default script definition. Custom script definitions require this component.
 *
 * [KotlinScriptAnalysisConfigurationProvider] is an application service. Implementations can get the project from [KaScriptModule.project].
 */
@KaExperimentalApi
@KaPlatformInterface
public interface KotlinScriptAnalysisConfigurationProvider : KotlinOptionalPlatformComponent {
    /**
     * Returns the analysis configuration for the script [module], or `null` if the default script definition should be used.
     *
     * The configuration must be created with [KaScriptAnalysisConfigurationFactory].
     */
    public fun getConfiguration(module: KaScriptModule): KotlinScriptAnalysisConfiguration?

    @KaExperimentalApi
    @KaPlatformInterface
    public companion object {
        /**
         * Returns the application's [KotlinScriptAnalysisConfigurationProvider], or `null` if the platform doesn't provide one.
         */
        public fun getInstance(): KotlinScriptAnalysisConfigurationProvider? = serviceOrNull()
    }
}

/**
 * An opaque configuration used by the Analysis API engine to analyze scripts.
 *
 * Platforms must not implement this interface. Instances are created by [KaScriptAnalysisConfigurationFactory] from the scripting host
 * configuration of the platform.
 */
@KaExperimentalApi
@KaPlatformInterface
public interface KotlinScriptAnalysisConfiguration
