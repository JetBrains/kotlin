/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.scripting.definitions

import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.extensions.ExtensionPointDescriptor
import org.jetbrains.kotlin.scripting.resolve.ScriptCompilationConfigurationResult
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.SourceCode

@RequiresOptIn(
    message = "For K2 use scripting host configuration based helpers (e.g. getRefinedCompilationConfiguration)",
    level = RequiresOptIn.Level.WARNING
)
annotation class K1SpecificScriptingServiceAccessor

// TODO: deprecate/optin in favor of K2 infrastructure (ScriptRefinedCompilationConfigurationCache for this one)
open class ScriptConfigurationsProvider(
    project: Project?
) {
    init {
        @OptIn(K1SpecificScriptingServiceAccessor::class)
        project?.let { this.project = it }
    }

    // This lateinit var property was introduced instead of a constructor property before
    // to keep the class API as stable as possible during migration to K2 extension mechanism.
    // As we now create (Cli)ScriptConfigurationsProvider from ScriptingK2CompilerPluginRegistrar and it shouldn't have access to Project,
    // we have to accept project = null in the constructor call.
    // As we don't want to pass project to API functions directly due to API stability reasons,
    // we have to initialize it explicitly before calling API functions requiring it,
    // most often getScriptCompilationConfiguration -- see declaration below and its override.
    @property:K1SpecificScriptingServiceAccessor
    lateinit var project: Project

    /**
     * Currently the main method that should be used to get the configuration, others should be deprecated
     */
    open fun getScriptCompilationConfiguration(
        scriptSource: SourceCode,
        providedConfiguration: ScriptCompilationConfiguration? = null,
    ): ScriptCompilationConfigurationResult? = null

    companion object : ExtensionPointDescriptor<ScriptConfigurationsProvider>(
        "org.jetbrains.kotlin.scriptConfigurationsProvider",
        ScriptConfigurationsProvider::class.java
    ) {
        @K1SpecificScriptingServiceAccessor
        fun getInstance(project: Project): ScriptConfigurationsProvider? =
            project.getService(ScriptConfigurationsProvider::class.java)
    }
}
