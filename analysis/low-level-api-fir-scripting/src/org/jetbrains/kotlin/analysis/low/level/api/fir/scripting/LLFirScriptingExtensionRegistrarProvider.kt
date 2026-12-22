/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.scripting

import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.LLFirScriptExtensionRegistrarProvider
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.LLFirScriptingHostConfigurationProvider
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.createForAnalysisApi
import org.jetbrains.kotlin.assignment.plugin.AssignmentCommandLineProcessor
import org.jetbrains.kotlin.assignment.plugin.AssignmentConfigurationKeys
import org.jetbrains.kotlin.assignment.plugin.k2.FirAssignmentPluginExtensionRegistrar
import org.jetbrains.kotlin.cli.plugins.processCompilerPluginsOptions
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.scripting.compiler.plugin.FirScriptingSamWithReceiverExtensionRegistrar
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.CliScriptDefinitionProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.ScriptCompilationConfigurationProviderOverDefinitionProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.ScriptRefinedCompilationConfigurationCacheImpl
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptCompilationConfigurationProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.makeScriptCompilerArguments
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinition
import org.jetbrains.kotlin.scripting.resolve.KtFileScriptSource
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withVirtualFileEntry
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.compilerOptions
import kotlin.script.experimental.api.valueOrNull
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.with
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration

internal class LLFirScriptingExtensionRegistrarProvider : LLFirScriptExtensionRegistrarProvider {
    @OptIn(ExperimentalCompilerApi::class)
    override fun getExtensionRegistrars(module: KaScriptModule): List<FirExtensionRegistrar> {
        val hostConfiguration = LLFirScriptingHostConfigurationProvider.getInstance(module.project)?.getHostConfiguration(module)
            ?.also { it.checkServiceHostConfiguration(module.file) }
            ?: createDefaultHostConfiguration()

        val baseCompilationConfiguration = hostConfiguration[ScriptingHostConfiguration.scriptCompilationConfigurationProvider]
            ?.let { it.findBaseCompilationConfiguration(KtFileScriptSource(module.file)) ?: it.getDefaultCompilationConfiguration() }
        if (baseCompilationConfiguration is ResultWithDiagnostics.Failure) {
            errorWithAttachment("Cannot find the base compilation configuration of the script") {
                withVirtualFileEntry("file", module.file.virtualFile)
                withEntry("diagnostics", baseCompilationConfiguration.reports.joinToString("\n") { it.message })
            }
        }
        val compilerOptions = baseCompilationConfiguration?.valueOrNull()
            ?.get(ScriptCompilationConfiguration.compilerOptions)
            .orEmpty()

        val compilerArguments = makeScriptCompilerArguments(compilerOptions)
        val commandLineProcessors = listOf(AssignmentCommandLineProcessor())
        val compilerConfiguration = CompilerConfiguration.createForAnalysisApi()
        processCompilerPluginsOptions(
            compilerConfiguration, compilerArguments.pluginOptions.asIterable(), commandLineProcessors
        )

        return buildList {
            add(FirScriptingCompilerExtensionIdeRegistrar(hostConfiguration))
            add(FirScriptingSamWithReceiverExtensionRegistrar())

            compilerConfiguration.getList(AssignmentConfigurationKeys.ASSIGNMENT_ANNOTATION).takeIf { it.isNotEmpty() }?.let {
                add(FirAssignmentPluginExtensionRegistrar(it))
            }
        }
    }

    private fun ScriptingHostConfiguration.checkServiceHostConfiguration(file: KtFile) {
        if (this[ScriptingHostConfiguration.scriptCompilationConfigurationProvider] == null) {
            errorWithAttachment(
                "LLFirScriptingHostConfigurationProvider returned a host configuration without scriptCompilationConfigurationProvider"
            ) {
                withVirtualFileEntry("file", file.virtualFile)
            }
        }
        if (this[ScriptingHostConfiguration.scriptRefinedCompilationConfigurationsCache] == null) {
            errorWithAttachment(
                "LLFirScriptingHostConfigurationProvider returned a host configuration without scriptRefinedCompilationConfigurationsCache"
            ) {
                withVirtualFileEntry("file", file.virtualFile)
            }
        }
    }

    /**
     * The host configuration for platforms which don't register [LLFirScriptingHostConfigurationProvider] (e.g., the Standalone Analysis
     * API): all scripts use the default script definition. Custom script definitions need the service.
     */
    private fun createDefaultHostConfiguration(): ScriptingHostConfiguration {
        val scriptDefinition = ScriptDefinition.getDefault(defaultJvmScriptingHostConfiguration)
        return scriptDefinition.hostConfiguration.with {
            scriptCompilationConfigurationProvider.replaceOnlyDefault {
                ScriptCompilationConfigurationProviderOverDefinitionProvider(
                    CliScriptDefinitionProvider().also { it.setScriptDefinitions(listOf(scriptDefinition)) }
                )
            }
            scriptRefinedCompilationConfigurationsCache.replaceOnlyDefault { ScriptRefinedCompilationConfigurationCacheImpl() }
        }
    }
}
