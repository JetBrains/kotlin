/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */


package org.jetbrains.kotlin.analysis.low.level.api.fir.scripting

import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.scripting.compiler.plugin.services.FirScriptConfiguratorExtensionImpl
import org.jetbrains.kotlin.scripting.compiler.plugin.services.FirScriptDefinitionProviderService
import org.jetbrains.kotlin.scripting.compiler.plugin.services.FirScriptResolutionConfigurationExtensionImpl
import kotlin.script.experimental.host.ScriptingHostConfiguration

/**
 * The class is a copy of [org.jetbrains.kotlin.scripting.compiler.plugin.FirScriptingCompilerExtensionRegistrar] adapted for the usage
 * outside the compiler context. Difference lies in its constructor parameters, namely in
 * [org.jetbrains.kotlin.config.CompilerConfiguration] replaced with a ready [hostConfiguration], which already has
 * [org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptCompilationConfigurationProvider] and
 * [org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache] set
 * (see [org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.LLFirScriptingHostConfigurationProvider]).
 */
internal class FirScriptingCompilerExtensionIdeRegistrar(
    private val hostConfiguration: ScriptingHostConfiguration,
) : FirExtensionRegistrar() {

    override fun ExtensionRegistrarContext.configurePlugin() {
        +FirScriptDefinitionProviderService.getFactory { hostConfiguration }

        +FirScriptConfiguratorExtensionImpl.getFactory()
        +FirScriptResolutionConfigurationExtensionImpl.getFactory()
    }
}
