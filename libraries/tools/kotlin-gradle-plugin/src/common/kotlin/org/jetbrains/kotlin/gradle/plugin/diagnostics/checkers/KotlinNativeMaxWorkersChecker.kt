/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics.checkers

import org.gradle.api.Task
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginLifecycle
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_COMMONIZE_CINTEROP_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_COMPILE_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_LINK_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.await
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinGradleProjectChecker
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinGradleProjectCheckerContext
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.InvalidKotlinNativeMaxWorkers
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsCollector
import org.jetbrains.kotlin.gradle.plugin.diagnostics.reportOncePerGradleBuild
import org.jetbrains.kotlin.gradle.targets.native.internal.CInteropCommonizerTask
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.internal.compilerRunner.native.parallelismLimitServiceName
import org.jetbrains.kotlin.internal.compilerRunner.native.toParallelMaxWorkersOrNull

internal object KotlinNativeMaxWorkersChecker : KotlinGradleProjectChecker {
    private data class MaxWorkersSetting(val propertyName: String, val dslName: String, val taskType: Class<out Task>)

    private val settings = listOf(
        MaxWorkersSetting(KOTLIN_NATIVE_COMPILE_MAX_WORKERS, "compileMaxWorkers", KotlinNativeCompile::class.java),
        MaxWorkersSetting(KOTLIN_NATIVE_LINK_MAX_WORKERS, "linkMaxWorkers", KotlinNativeLink::class.java),
        MaxWorkersSetting(KOTLIN_NATIVE_COMMONIZE_CINTEROP_MAX_WORKERS, "commonizeCInteropMaxWorkers", CInteropCommonizerTask::class.java),
    )

    override suspend fun KotlinGradleProjectCheckerContext.runChecks(collector: KotlinToolingDiagnosticsCollector) {
        KotlinPluginLifecycle.Stage.AfterFinaliseDsl.await()

        for (setting in settings) {
            val propertyValue = kotlinPropertiesProvider.property(setting.propertyName).orNull
            if (propertyValue != null && propertyValue.toParallelMaxWorkersOrNull() == null) {
                collector.reportOncePerGradleBuild(
                    diagnosticsContext,
                    InvalidKotlinNativeMaxWorkers.gradleProperty(setting.propertyName, propertyValue),
                    key = "${InvalidKotlinNativeMaxWorkers.id}:${setting.propertyName}=$propertyValue",
                )
            }

            /**
             * We can't read the settings DSL here, so we read the limit service that
             * [org.jetbrains.kotlin.internal.compilerRunner.native.KotlinNativeSettingsDslImpl.registerParallelismLimitServices] registers.
             * If that registration removed, `KotlinNativeSettingsDslTest.non-positive settings DSL values are reported` fails.
             */
            val registeredValue = project.gradle.sharedServices.registrations
                .findByName(parallelismLimitServiceName(setting.taskType))
                ?.maxParallelUsages?.orNull
            if (registeredValue != null && registeredValue <= 0) {
                collector.reportOncePerGradleBuild(
                    diagnosticsContext,
                    InvalidKotlinNativeMaxWorkers.settingsDsl(setting.dslName, registeredValue),
                    key = "${InvalidKotlinNativeMaxWorkers.id}:dsl:${setting.dslName}",
                )
            }
        }
    }
}
