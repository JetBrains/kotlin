/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.internal.parallelism

import org.gradle.api.Task
import org.gradle.api.invocation.Gradle
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.jetbrains.kotlin.gradle.plugin.KotlinProjectSetupAction
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.kotlinPropertiesProvider

internal const val PARALLELISM_LIMIT_SERVICE_NAME = "KotlinToolParallelismLimitService"

/**
 * Build service used to cap how many instances of a given task type are allowed
 * to execute at the same time, regardless of how much parallelism (Workers API, Configuration Cache) would
 * otherwise be available.
 *
 * Register via [registerKotlinParallelismLimitService], one service per task type.
 */
private abstract class KotlinToolParallelismLimitService : BuildService<BuildServiceParameters.None>

/**
 * Registers (or reuses) the service that caps parallel tasks of [taskType] at [maxParallelUsages].
 */
internal fun Gradle.registerKotlinParallelismLimitService(
    taskType: Class<out Task>,
    maxParallelUsages: Int,
): Provider<out BuildService<*>> =
    sharedServices.registerIfAbsent(
        parallelismLimitServiceName(taskType),
        KotlinToolParallelismLimitService::class.java
    ) { spec ->
        spec.maxParallelUsages.set(maxParallelUsages)
    }

internal fun String.toParallelMaxWorkersOrNull(): Int? = toIntOrNull()?.takeIf { it > 0 }

internal fun parallelismLimitServiceName(taskType: Class<out Task>): String =
    "$PARALLELISM_LIMIT_SERVICE_NAME${taskType.simpleName}"

/**
 * Makes the task type of each [MaxWorkersOption] in [MaxWorkersSettings.all] use its parallelism limit service,
 * when the matching `*MaxWorkers` Gradle property or settings DSL value is set.
 */
internal val KotlinToolParallelismLimitSetupAction = KotlinProjectSetupAction {
    for (option in MaxWorkersSettings.all) {
        val taskType = option.taskType
        val limitService = gradle.sharedServices.registrations.findByName(parallelismLimitServiceName(taskType))?.service
            ?: kotlinPropertiesProvider.maxWorkers(option.propertyName)?.let { gradle.registerKotlinParallelismLimitService(taskType, it) }
            ?: continue
        tasks.withType(taskType).configureEach { it.usesService(limitService) }
    }
}
