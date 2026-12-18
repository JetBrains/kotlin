/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.scripting

import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.LLFirScriptExtensionRegistrarProvider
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
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.ScriptRefinedCompilationConfigurationCacheOverConfigurationsProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptCompilationConfigurationProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.makeScriptCompilerArguments
import org.jetbrains.kotlin.scripting.definitions.K1SpecificScriptingServiceAccessor
import org.jetbrains.kotlin.scripting.definitions.ScriptConfigurationsProvider
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinition
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinitionProvider
import org.jetbrains.kotlin.scripting.definitions.findScriptDefinition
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
            ?: createLegacyHostConfiguration(module.file)

        // the default compilation configuration is used when no script definition matches the file
        val baseCompilationConfiguration = hostConfiguration[ScriptingHostConfiguration.scriptCompilationConfigurationProvider]
            ?.let { it.findBaseCompilationConfiguration(KtFileScriptSource(module.file)) ?: it.getDefaultCompilationConfiguration() }
        if (baseCompilationConfiguration is ResultWithDiagnostics.Failure) {
            val diagnostics = baseCompilationConfiguration.reports.joinToString("\n") { it.message }
            errorWithAttachment("Cannot find the base compilation configuration of the script:\n$diagnostics") {
                withVirtualFileEntry("file", module.file.virtualFile)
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
     * Transitional fallback for platforms which don't register [LLFirScriptingHostConfigurationProvider]: builds the host configuration
     * over the legacy [ScriptDefinitionProvider] and [ScriptConfigurationsProvider], or over the default script definition when the
     * platform doesn't provide script definitions at all (e.g., the Standalone Analysis API).
     */
    @OptIn(K1SpecificScriptingServiceAccessor::class)
    private fun createLegacyHostConfiguration(file: KtFile): ScriptingHostConfiguration {
        val project = file.project
        val definitionProvider = ScriptDefinitionProvider.getInstance(project)
        val scriptDefinition = if (definitionProvider != null) {
            file.findScriptDefinition() ?: errorWithAttachment("Cannot load script definition") {
                withVirtualFileEntry("file", file.virtualFile)
            }
        } else {
            ScriptDefinition.getDefault(defaultJvmScriptingHostConfiguration)
        }

        return scriptDefinition.hostConfiguration.with {
            scriptCompilationConfigurationProvider.replaceOnlyDefault {
                ScriptCompilationConfigurationProviderOverDefinitionProvider(
                    definitionProvider ?: CliScriptDefinitionProvider().also { it.setScriptDefinitions(listOf(scriptDefinition)) }
                )
            }
            scriptRefinedCompilationConfigurationsCache.replaceOnlyDefault {
                ScriptConfigurationsProvider.getInstance(project)?.let {
                    ScriptRefinedCompilationConfigurationCacheOverConfigurationsProvider(
                        legacyConfigurationsProvider = it,
                        definitionsProvider = this@with[ScriptingHostConfiguration.scriptCompilationConfigurationProvider],
                        project = project
                    )
                } ?: ScriptRefinedCompilationConfigurationCacheImpl()
            }
        }
    }
}
