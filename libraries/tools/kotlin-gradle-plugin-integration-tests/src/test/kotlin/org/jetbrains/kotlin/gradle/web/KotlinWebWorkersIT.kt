/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.web

import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsLinkTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsLinkTask
import org.jetbrains.kotlin.gradle.testbase.BuildOptions.ConfigurationCacheValue
import org.jetbrains.kotlin.gradle.testbase.BuildOptions.IsolatedProjectsMode
import org.jetbrains.kotlin.gradle.testbase.GradleTest
import org.jetbrains.kotlin.gradle.testbase.JsGradlePluginTests
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.assertTasksExecuted
import org.jetbrains.kotlin.gradle.testbase.build
import org.jetbrains.kotlin.gradle.testbase.buildScriptInjection
import org.jetbrains.kotlin.gradle.testbase.compileStubSourceWithSourceSetName
import org.jetbrains.kotlin.gradle.testbase.plugins
import org.jetbrains.kotlin.gradle.testbase.project
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.testbase.include
import org.jetbrains.kotlin.gradle.util.KotlinToolParallelismTestProbeService.Companion.observedMaxParallelWorkers
import org.jetbrains.kotlin.gradle.util.KotlinToolParallelismTestProbeService.Companion.registerParallelismProbeServiceIfAbsent
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.test.assertEquals

@DisplayName("Smoke tests for Kotlin/JS and Kotlin/Wasm JS tasks that use Workers API")
@JsGradlePluginTests
@MustRunOnChangesInGradle
class KotlinWebWorkersIT : KGPBaseTest() {

    @DisplayName("JS and Wasm JS compile and link tasks run in parallel up to their maxWorkers limit with configuration cache disabled")
    @GradleTest
    fun testWebTaskParallelismIsCappedWithConfigurationCacheDisabled(gradleVersion: GradleVersion) =
        assertWebTaskParallelismIsCapped(gradleVersion, IsolatedProjectsMode.DISABLED, ConfigurationCacheValue.DISABLED)

    @DisplayName("JS and Wasm JS compile and link tasks run in parallel up to their maxWorkers limit with configuration cache enabled")
    @GradleTest
    fun testWebTaskParallelismIsCappedWithConfigurationCacheEnabled(gradleVersion: GradleVersion) =
        assertWebTaskParallelismIsCapped(gradleVersion, IsolatedProjectsMode.DISABLED, ConfigurationCacheValue.ENABLED)

    private fun assertWebTaskParallelismIsCapped(
        gradleVersion: GradleVersion,
        isolatedProjectsMode: IsolatedProjectsMode,
        configurationCache: ConfigurationCacheValue,
    ) {
        val jsCompileMaxWorkers = 2
        val jsLinkMaxWorkers = 2
        val wasmJsCompileMaxWorkers = 2
        val wasmJsLinkMaxWorkers = 2
        val buildOptions = defaultBuildOptions.copy(
            configurationCache = configurationCache,
            isolatedProjects = isolatedProjectsMode,
            maxWorkers = jsCompileMaxWorkers + jsLinkMaxWorkers + wasmJsCompileMaxWorkers + wasmJsLinkMaxWorkers + 1,
        )
        project("empty", gradleVersion, buildOptions) {
            plugins {
                kotlin("multiplatform")
            }
            val reportDir = projectPath.resolve("build/parallelismReports").toFile()
            buildScriptInjection {
                project.applyMultiplatform {
                    js { nodejs(); binaries.executable() }
                    wasmJs { nodejs(); binaries.executable() }
                    sourceSets.commonMain.get().compileStubSourceWithSourceSetName()
                    sourceSets.commonTest.get().compileStubSourceWithSourceSetName()
                    sourceSets.commonMain.get().dependencies {
                        implementation(project(":lib1"))
                        implementation(project(":lib2"))
                        implementation(project(":lib3"))
                    }
                }

                project.registerParallelismProbeServiceIfAbsent<KotlinJsCompileTask>(reportDir, expectedRunning = jsCompileMaxWorkers)
                project.registerParallelismProbeServiceIfAbsent<KotlinJsLinkTask>(reportDir, expectedRunning = jsLinkMaxWorkers)
                project.registerParallelismProbeServiceIfAbsent<KotlinWasmJsCompileTask>(
                    reportDir, expectedRunning = wasmJsCompileMaxWorkers
                )
                project.registerParallelismProbeServiceIfAbsent<KotlinWasmJsLinkTask>(reportDir, expectedRunning = wasmJsLinkMaxWorkers)
            }

            listOf("lib1", "lib2", "lib3").forEach { name ->
                val subproject = project("empty", gradleVersion) {
                    buildScriptInjection {
                        project.applyMultiplatform {
                            js { nodejs() }
                            wasmJs { nodejs() }
                            sourceSets.commonMain.get().compileStubSourceWithSourceSetName()
                        }

                        project.registerParallelismProbeServiceIfAbsent<KotlinJsCompileTask>(
                            reportDir, expectedRunning = jsCompileMaxWorkers
                        )
                        project.registerParallelismProbeServiceIfAbsent<KotlinWasmJsCompileTask>(
                            reportDir, expectedRunning = wasmJsCompileMaxWorkers
                        )
                    }
                }
                include(subproject, name)
            }

            build(
                ":compileDevelopmentExecutableKotlinJs",
                ":compileProductionExecutableKotlinJs",
                ":compileTestDevelopmentExecutableKotlinJs",
                ":compileDevelopmentExecutableKotlinWasmJs",
                ":compileProductionExecutableKotlinWasmJs",
                ":compileTestDevelopmentExecutableKotlinWasmJs",
                "-Pkotlin.js.compileMaxWorkers=$jsCompileMaxWorkers",
                "-Pkotlin.js.linkMaxWorkers=$jsLinkMaxWorkers",
                "-Pkotlin.wasm.jsCompileMaxWorkers=$wasmJsCompileMaxWorkers",
                "-Pkotlin.wasm.jsLinkMaxWorkers=$wasmJsLinkMaxWorkers",
            ) {
                assertTasksExecuted(
                    ":compileKotlinJs",
                    ":lib1:compileKotlinJs",
                    ":lib2:compileKotlinJs",
                    ":lib3:compileKotlinJs",
                    ":compileTestKotlinJs",
                    ":compileKotlinWasmJs",
                    ":lib1:compileKotlinWasmJs",
                    ":lib2:compileKotlinWasmJs",
                    ":lib3:compileKotlinWasmJs",
                    ":compileTestKotlinWasmJs",
                )
            }

            // 2 of the 3 lib compileKotlinJs tasks.
            assertEquals(jsCompileMaxWorkers, reportDir.observedMaxParallelWorkers<KotlinJsCompileTask>())
            // 2 of the 3 root JS links: development, production and test.
            assertEquals(jsLinkMaxWorkers, reportDir.observedMaxParallelWorkers<KotlinJsLinkTask>())
            // 2 of the 3 lib compileKotlinWasmJs tasks.
            assertEquals(wasmJsCompileMaxWorkers, reportDir.observedMaxParallelWorkers<KotlinWasmJsCompileTask>())
            // 2 of the 3 root Wasm JS links: development, production and test.
            assertEquals(wasmJsLinkMaxWorkers, reportDir.observedMaxParallelWorkers<KotlinWasmJsLinkTask>())
        }
    }
}
