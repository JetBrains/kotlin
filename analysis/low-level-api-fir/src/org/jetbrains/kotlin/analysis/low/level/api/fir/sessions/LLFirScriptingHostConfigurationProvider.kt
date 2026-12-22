/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.sessions

import com.intellij.openapi.components.serviceOrNull
import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLFirInternals
import kotlin.script.experimental.host.ScriptingHostConfiguration

/**
 * An optional project service which provides the [ScriptingHostConfiguration] used to analyze a [KaScriptModule].
 * The returned host configuration must have
 * [org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptCompilationConfigurationProvider] and
 * [org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache] set.
 *
 * Platforms which don't register the service (e.g., the Standalone Analysis API) get a default host configuration.
 */
@LLFirInternals
interface LLFirScriptingHostConfigurationProvider {
    fun getHostConfiguration(module: KaScriptModule): ScriptingHostConfiguration

    @LLFirInternals
    companion object {
        fun getInstance(project: Project): LLFirScriptingHostConfigurationProvider? =
            project.serviceOrNull<LLFirScriptingHostConfigurationProvider>()
    }
}
