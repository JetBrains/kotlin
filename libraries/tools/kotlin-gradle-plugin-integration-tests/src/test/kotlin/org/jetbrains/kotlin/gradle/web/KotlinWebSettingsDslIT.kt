/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.web

import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsLinkTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsLinkTask
import org.jetbrains.kotlin.gradle.testbase.GradleTest
import org.jetbrains.kotlin.gradle.testbase.JsGradlePluginTests
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.assertOutputContains
import org.jetbrains.kotlin.gradle.testbase.assertOutputDoesNotContain
import org.jetbrains.kotlin.gradle.testbase.project
import org.jetbrains.kotlin.gradle.util.applyKotlinEcosystemSettings
import org.jetbrains.kotlin.gradle.util.registeredMaxParallelUsages
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.test.assertEquals

@DisplayName("Kotlin/JS and Kotlin/Wasm JS max workers configured in the settings plugin")
@JsGradlePluginTests
@OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalWasmDsl::class)
@MustRunOnChangesInGradle
class KotlinWebSettingsDslIT : KGPBaseTest() {

    @DisplayName("Max workers come from the settings DSL, then the Gradle property, and stay unset when neither is set")
    @GradleTest
    fun testMaxWorkersResolveFromSettingsDslThenGradleProperty(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            applyKotlinEcosystemSettings {
                js { compileMaxWorkers.set(4) }
                wasmJs { linkMaxWorkers.set(5) }
            }

            val maxParallelUsages = registeredMaxParallelUsages(
                listOf(
                    KotlinJsCompileTask::class.java,
                    KotlinJsLinkTask::class.java,
                    KotlinWasmJsCompileTask::class.java,
                    KotlinWasmJsLinkTask::class.java,
                ),
                "-Pkotlin.js.compileMaxWorkers=2", "-Pkotlin.js.linkMaxWorkers=3",
            ) {
                assertOutputContains("Kotlin/JS settings DSL value 4 overrides Gradle property kotlin.js.compileMaxWorkers=2")
                assertOutputDoesNotContain("overrides Gradle property kotlin.js.linkMaxWorkers")
            }
            assertEquals(listOf(4, 3, null, 5), maxParallelUsages)
        }
    }
}
