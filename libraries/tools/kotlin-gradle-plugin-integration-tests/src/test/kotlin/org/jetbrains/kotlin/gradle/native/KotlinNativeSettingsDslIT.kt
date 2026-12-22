/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.native

import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.targets.native.internal.CInteropCommonizerTask
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.gradle.testbase.GradleTest
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.NativeGradlePluginTests
import org.jetbrains.kotlin.gradle.testbase.assertOutputContains
import org.jetbrains.kotlin.gradle.testbase.assertOutputDoesNotContain
import org.jetbrains.kotlin.gradle.testbase.project
import org.jetbrains.kotlin.gradle.util.applyKotlinEcosystemSettings
import org.jetbrains.kotlin.gradle.util.registeredMaxParallelUsages
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.test.assertEquals

@DisplayName("Kotlin/Native max workers configured in the settings plugin")
@NativeGradlePluginTests
@OptIn(ExperimentalKotlinGradlePluginApi::class)
@MustRunOnChangesInGradle
class KotlinNativeSettingsDslIT : KGPBaseTest() {

    @DisplayName("Max workers come from the settings DSL, then the Gradle property, and stay unset when neither is set")
    @GradleTest
    fun testMaxWorkersResolveFromSettingsDslThenGradleProperty(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            applyKotlinEcosystemSettings {
                native { compileMaxWorkers.set(4) }
            }

            val maxParallelUsages = registeredMaxParallelUsages(
                listOf(
                    KotlinNativeCompile::class.java,
                    KotlinNativeLink::class.java,
                    CInteropCommonizerTask::class.java,
                ),
                "-Pkotlin.native.compileMaxWorkers=2", "-Pkotlin.native.linkMaxWorkers=3",
            ) {
                assertOutputContains("Kotlin/Native settings DSL value 4 overrides Gradle property kotlin.native.compileMaxWorkers=2")
                assertOutputDoesNotContain("overrides Gradle property kotlin.native.linkMaxWorkers")
            }
            assertEquals(listOf(4, 3, null), maxParallelUsages)
        }
    }
}
