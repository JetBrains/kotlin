/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compiler.plugin

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import org.jetbrains.annotations.TestOnly
import org.jetbrains.kotlin.K1Deprecation
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfigurationKey
import org.jetbrains.kotlin.extensions.CompilerConfigurationExtension
import org.jetbrains.kotlin.extensions.ProjectIndependentCompilerConfigurationExtension

fun CompilerPluginRegistrar.ExtensionStorage.registerInProject(
    project: Project,
    errorMessage: (Any) -> String = { "Error while registering ${it.javaClass.name} "}
) {
    for ([extensionPoint, extensions] in registeredExtensions) {
        for (extension in extensions) {
            @Suppress("UNCHECKED_CAST")
            try {
                val platformExtensionPoint = project.extensionArea.getExtensionPointIfRegistered<Any>(extensionPoint.name) ?: continue
                if (platformExtensionPoint.extensions.any { it.javaClass == extension.javaClass }) continue
                platformExtensionPoint.registerExtension(extension, project)
            } catch (e: AbstractMethodError) {
                throw IllegalStateException(errorMessage(extension), e)
            }
        }
    }
    for (disposable in disposables) {
        Disposer.register(project) { disposable.dispose() }
    }
}

private val EXTENSION_STORAGE_USED_FOR_PLUGINS: CompilerConfigurationKey<CompilerPluginRegistrar.ExtensionStorage> =
    CompilerConfigurationKey.create("extension storage used for the compiler plugins")

private val PLUGIN_CONFIGURATION_UPDATES_APPLIED: CompilerConfigurationKey<Boolean> =
    CompilerConfigurationKey.create("configuration updates of the compiler plugins applied")

fun CompilerConfiguration.registerCompilerPluginExtensions(): CompilerPluginRegistrar.ExtensionStorage? {
    val extensionStorage = extensionsStorage ?: return null
    if (get(EXTENSION_STORAGE_USED_FOR_PLUGINS) === extensionStorage) return extensionStorage
    for (registrar in getList(CompilerPluginRegistrar.COMPILER_PLUGIN_REGISTRARS)) {
        with(registrar) { extensionStorage.registerExtensions(this@registerCompilerPluginExtensions) }
    }
    get(TEST_ONLY_PLUGIN_REGISTRATION_CALLBACK)?.invoke(extensionStorage)
    put(EXTENSION_STORAGE_USED_FOR_PLUGINS, extensionStorage)
    return extensionStorage
}

@OptIn(K1Deprecation::class)
fun CompilerConfiguration.tryApplyPluginConfigurationUpdates(): Boolean {
    registerCompilerPluginExtensions()
    if (arePluginConfigurationUpdatesApplied) return true
    val extensions = getCompilerExtensions(CompilerConfigurationExtension)
    if (extensions.any { it !is ProjectIndependentCompilerConfigurationExtension }) return false
    for (extension in extensions) {
        (extension as ProjectIndependentCompilerConfigurationExtension).updateConfiguration(this)
    }
    markPluginConfigurationUpdatesApplied()
    return true
}

val CompilerConfiguration.arePluginConfigurationUpdatesApplied: Boolean
    get() = getBoolean(PLUGIN_CONFIGURATION_UPDATES_APPLIED)

internal fun CompilerConfiguration.markPluginConfigurationUpdatesApplied() {
    put(PLUGIN_CONFIGURATION_UPDATES_APPLIED, true)
}

@TestOnly
fun registerExtensionsForTest(
    project: Project,
    configuration: CompilerConfiguration,
    register: CompilerPluginRegistrar.ExtensionStorage.(CompilerConfiguration) -> Unit
) {
    val extensionStorage = configuration.extensionsStorage ?: error("Extensions storage is not registered")
    extensionStorage.register(configuration)
    extensionStorage.registerInProject(project)
}

/**
 * This configuration key is used to provide a way to programmatically register compiler plugins
 * in the [org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment.registerExtensionsFromPlugins].
 *
 * This key is allowed to be used ONLY in tests
 */
val TEST_ONLY_PLUGIN_REGISTRATION_CALLBACK: CompilerConfigurationKey<(CompilerPluginRegistrar.ExtensionStorage) -> Unit> =
    CompilerConfigurationKey.create("TEST_ONLY_PLUGIN_REGISTRATION_CALLBACK")

/**
 * This configuration key is used to provide a way to programmatically do something with [Project]
 * during environment configuration.
 *
 * This key is allowed to be used ONLY in tests
 */
val TEST_ONLY_PROJECT_CONFIGURATION_CALLBACK: CompilerConfigurationKey<(Project) -> Unit> =
    CompilerConfigurationKey.create("TEST_ONLY_PROJECT_CONFIGURATION_CALLBACK")
