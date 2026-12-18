/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.khint

import org.jetbrains.kotlin.cli.jvm.config.jvmClasspathRoots
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrarAdapter
import org.jetbrains.kotlin.khint.diagnostics.FirErrorsKhint
import java.io.File

class KhintCompilerPluginRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String get() = PLUGIN_ID
    override val supportsK2: Boolean get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        FirExtensionRegistrarAdapter.registerExtension(FirKhintExtensionRegistrar(classpathIndex(configuration)))
    }

    companion object {
        const val PLUGIN_ID: String = "org.jetbrains.kotlin.khint"

        fun classpathIndex(configuration: CompilerConfiguration): ClasspathIndex {
            val jdkHome = when {
                configuration.getBoolean(JVMConfigurationKeys.NO_JDK) -> null
                else -> configuration.get(JVMConfigurationKeys.JDK_HOME) ?: File(System.getProperty("java.home"))
            }
            return ClasspathIndex(configuration.jvmClasspathRoots, jdkHome)
        }
    }
}

class FirKhintExtensionRegistrar(private val classpath: ClasspathIndex) : FirExtensionRegistrar() {
    override fun ExtensionRegistrarContext.configurePlugin() {
        +{ session: FirSession -> FirKhintCheckersExtension(session, classpath) }
        registerDiagnosticContainers(FirErrorsKhint)
    }
}
