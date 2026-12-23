/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics.checkers

import org.jetbrains.kotlin.compilerRunner.btapi.konan.KotlinNativeDistributionCompatibility
import org.jetbrains.kotlin.compilerRunner.btapi.konan.kotlinNativeDistributionCompatibility
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginLifecycle
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.kotlinPropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.await
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinGradleProjectChecker
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinGradleProjectCheckerContext
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsCollector
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

/**
 * Reports projects where the K/N klib compilation via the Build Tools API is enabled (explicitly or by default),
 * but falls back to the compiler of the Kotlin/Native distribution because the distribution is incompatible.
 */
internal object KotlinNativeBuildToolsApiCompilationChecker : KotlinGradleProjectChecker {
    override suspend fun KotlinGradleProjectCheckerContext.runChecks(collector: KotlinToolingDiagnosticsCollector) {
        val extension = multiplatformExtension ?: return
        KotlinPluginLifecycle.Stage.ReadyForExecution.await()
        if (extension.awaitTargets().none { it is KotlinNativeTarget }) return
        if (!project.kotlinPropertiesProvider.runKotlinNativeCompilerViaBuildToolsApi.get()) return

        val diagnostic = when (val compatibility = project.kotlinNativeDistributionCompatibility.get()) {
            is KotlinNativeDistributionCompatibility.Compatible -> return
            is KotlinNativeDistributionCompatibility.IncompatibleVersion ->
                KotlinNativeBuildToolsApiCompilationFallback(compatibility.nativeVersion, compatibility.compilerVersion)
            is KotlinNativeDistributionCompatibility.CustomNativeHome ->
                KotlinNativeBuildToolsApiCompilationFallback.withCustomNativeHome(compatibility.nativeHome, compatibility.compilerVersion)
        }
        collector.report(diagnosticsContext, diagnostic)
    }
}
