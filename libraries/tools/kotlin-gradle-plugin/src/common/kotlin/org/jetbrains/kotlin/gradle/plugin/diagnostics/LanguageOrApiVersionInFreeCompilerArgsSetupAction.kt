/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.KotlinNativeCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.btaApiVersion
import org.jetbrains.kotlin.gradle.dsl.btaLanguageVersion
import org.jetbrains.kotlin.gradle.dsl.kotlinExtensionOrNull
import org.jetbrains.kotlin.gradle.plugin.KotlinProjectSetupAction
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.LanguageOrApiVersionInFreeCompilerArgs
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.plugin.kotlinToolingVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.utils.API_VERSION_ARGUMENT
import org.jetbrains.kotlin.gradle.utils.LANGUAGE_VERSION_ARGUMENT
import org.jetbrains.kotlin.gradle.utils.compilerLanguageVersion
import org.jetbrains.kotlin.gradle.utils.findLastArgumentValueOrNull
import org.jetbrains.kotlin.gradle.utils.toKotlinToolingVersionOrNull
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion

internal val LanguageOrApiVersionInFreeCompilerArgsSetupAction = KotlinProjectSetupAction {
    val pluginVersion = getKotlinPluginVersion()
    tasks.withType(UsesKotlinToolingDiagnostics::class.java).configureEach { task ->
        if (task !is KotlinCompilationTask<*>) return@configureEach
        val options = task.compilerOptions
        val compilerVersion = kotlinExtensionOrNull?.compilerVersion?.orElse(pluginVersion) ?: provider { pluginVersion }
        val usesBundledCompiler = options is KotlinNativeCompilerOptions

        task.reportVersionInFreeCompilerArgs(
            options.freeCompilerArgs, LANGUAGE_VERSION_ARGUMENT, "languageVersion", options.btaLanguageVersion,
            usesBundledCompiler, compilerVersion, kotlinToolingVersion,
        )
        task.reportVersionInFreeCompilerArgs(
            options.freeCompilerArgs, API_VERSION_ARGUMENT, "apiVersion", options.btaApiVersion,
            usesBundledCompiler, compilerVersion, kotlinToolingVersion, fallbackArgument = LANGUAGE_VERSION_ARGUMENT,
        )
    }
}

private fun UsesKotlinToolingDiagnostics.reportVersionInFreeCompilerArgs(
    freeCompilerArgs: Provider<List<String>>,
    argument: String,
    compilerOption: String,
    typedVersion: Provider<KotlinVersion>,
    usesBundledCompiler: Boolean,
    compilerVersion: Provider<String>,
    pluginVersion: KotlinToolingVersion,
    fallbackArgument: String? = null,
) {
    doFirst {
        val freeArgs = freeCompilerArgs.get()
        val versionFromFreeArgs = freeArgs.findLastArgumentValueOrNull(argument) ?: return@doFirst
        val fallbackVersionFromFreeArgs = fallbackArgument?.let(freeArgs::findLastArgumentValueOrNull)
        val overriddenVersionSource = overriddenVersionSource(
            typedVersion.orNull, versionFromFreeArgs, fallbackVersionFromFreeArgs,
            usesBundledCompiler, compilerVersion.get().toKotlinToolingVersionOrNull(), pluginVersion,
        )
        val projectPath = toolingDiagnosticsContext.get().projectPath
        toolingDiagnosticsCollector.get().report(
            this,
            LanguageOrApiVersionInFreeCompilerArgs(argument, compilerOption, versionFromFreeArgs, overriddenVersionSource),
            reportOnce = true,
            key = "$projectPath#${LanguageOrApiVersionInFreeCompilerArgs.id}$argument${overriddenVersionSource.orEmpty()}",
        )
    }
}

internal fun overriddenVersionSource(
    overriddenVersion: KotlinVersion?,
    versionFromFreeArgs: String,
    fallbackVersionFromFreeArgs: String?,
    usesBundledCompiler: Boolean,
    compilerVersion: KotlinToolingVersion?,
    pluginVersion: KotlinToolingVersion,
): String? {
    if (overriddenVersion?.stringValue == versionFromFreeArgs) return null
    if (fallbackVersionFromFreeArgs != null && overriddenVersion?.stringValue == fallbackVersionFromFreeArgs) return null
    val defaultVersion = if (usesBundledCompiler) null else compilerVersion?.let { compilerLanguageVersion(it, pluginVersion) }
    return when {
        overriddenVersion != defaultVersion -> "the 'compilerOptions' DSL"
        usesBundledCompiler || compilerVersion == pluginVersion -> "the Kotlin Gradle plugin version"
        else -> "'kotlin.compilerVersion'"
    }
}
