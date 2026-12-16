/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.scripting

import com.intellij.openapi.components.serviceOrNull
import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import kotlin.script.experimental.host.ScriptingHostConfiguration

/**
 * An optional project service which provides the [ScriptingHostConfiguration] used to analyze a [KaScriptModule].
 * The returned host configuration must have
 * [org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptCompilationConfigurationProvider] and
 * [org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache] set.
 */
public interface LLFirScriptingHostConfigurationProvider {
    public fun getHostConfiguration(module: KaScriptModule): ScriptingHostConfiguration

    public companion object {
        public fun getInstance(project: Project): LLFirScriptingHostConfigurationProvider? =
            project.serviceOrNull<LLFirScriptingHostConfigurationProvider>()
    }
}
