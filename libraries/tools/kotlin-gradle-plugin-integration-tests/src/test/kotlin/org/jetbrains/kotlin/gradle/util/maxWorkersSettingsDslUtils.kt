/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.util

import org.gradle.api.Task
import org.gradle.testkit.runner.BuildResult
import org.jetbrains.kotlin.gradle.ecosystem.KotlinEcosystemExtension
import org.jetbrains.kotlin.gradle.internal.parallelism.parallelismLimitServiceName
import org.jetbrains.kotlin.gradle.testbase.TestProject
import org.jetbrains.kotlin.gradle.testbase.addEcosystemPluginToBuildScriptCompilationClasspath
import org.jetbrains.kotlin.gradle.testbase.buildScriptReturn
import org.jetbrains.kotlin.gradle.testbase.settingsBuildScriptInjection

/**
 * Applies the `org.jetbrains.kotlin.ecosystem` settings plugin and configures its `kotlin { ... }` block.
 */
internal fun TestProject.applyKotlinEcosystemSettings(configure: KotlinEcosystemExtension.() -> Unit) {
    addEcosystemPluginToBuildScriptCompilationClasspath()
    settingsBuildScriptInjection {
        settings.plugins.apply("org.jetbrains.kotlin.ecosystem")
        settings.extensions.getByType(KotlinEcosystemExtension::class.java).configure()
    }
}

/**
 * Runs `tasks` with [gradleProperties] and returns the `maxParallelUsages` of the parallelism limit service of each
 * task type in [taskTypes], or `null` when that service is not registered.
 */
internal fun TestProject.registeredMaxParallelUsages(
    taskTypes: List<Class<out Task>>,
    vararg gradleProperties: String,
    buildAssertions: BuildResult.() -> Unit = {},
): List<Int?> =
    buildScriptReturn {
        taskTypes.map { taskType ->
            project.gradle.sharedServices.registrations
                .findByName(parallelismLimitServiceName(taskType))
                ?.maxParallelUsages?.orNull
        }
    }.buildAndReturn("tasks", *gradleProperties, buildAssertions = buildAssertions)
