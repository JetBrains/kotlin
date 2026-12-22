/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalWasmDsl::class, ExperimentalKotlinGradlePluginApi::class)

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.internal.parallelism.KotlinWebMaxParallelWorkersSettingsImpl
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_JS_COMPILE_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_JS_LINK_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.InvalidKotlinMaxWorkers
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsLinkTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsLinkTask
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.util.assertContainsDiagnostic
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.isParallelismLimitServiceRegistered
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.maxParallelUsagesByLimitService
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class KotlinWebSettingsDslTest {

    private val js = KotlinWebPlatformType.JS.platformName
    private val wasmJs = KotlinWebPlatformType.WasmJS.platformName

    @Test
    fun `Gradle property applies to a value the settings DSL does not set`() {
        val project = webProject(
            gradleProperties = mapOf(KOTLIN_JS_COMPILE_MAX_WORKERS to "1", KOTLIN_JS_LINK_MAX_WORKERS to "2"),
        ) {
            jsDsl.linkMaxWorkers.set(4)
        }

        assertEquals(1, project.maxParallelUsagesByLimitService<KotlinJsCompileTask>())
        assertEquals(4, project.maxParallelUsagesByLimitService<KotlinJsLinkTask>())
    }

    @Test
    fun `JS and Wasm JS settings DSL values register separate limit services`() {
        val project = webProject {
            jsDsl.compileMaxWorkers.set(1)
            jsDsl.linkMaxWorkers.set(2)
            wasmJsDsl.compileMaxWorkers.set(3)
            wasmJsDsl.linkMaxWorkers.set(4)
        }

        assertEquals(1, project.maxParallelUsagesByLimitService<KotlinJsCompileTask>())
        assertEquals(2, project.maxParallelUsagesByLimitService<KotlinJsLinkTask>())
        assertEquals(3, project.maxParallelUsagesByLimitService<KotlinWasmJsCompileTask>())
        assertEquals(4, project.maxParallelUsagesByLimitService<KotlinWasmJsLinkTask>())
    }

    @Test
    fun `settings DSL registers no limit service when neither the DSL nor the Gradle property is set`() {
        val project = webProject()

        assertFalse(project.isParallelismLimitServiceRegistered<KotlinJsCompileTask>())
        assertFalse(project.isParallelismLimitServiceRegistered<KotlinJsLinkTask>())
        assertFalse(project.isParallelismLimitServiceRegistered<KotlinWasmJsCompileTask>())
        assertFalse(project.isParallelismLimitServiceRegistered<KotlinWasmJsLinkTask>())
    }

    @Test
    fun `non-positive settings DSL values are reported`() {
        val project = webProject {
            jsDsl.compileMaxWorkers.set(0)
            wasmJsDsl.linkMaxWorkers.set(-1)
        }

        project.assertContainsDiagnostic(InvalidKotlinMaxWorkers.settingsDsl("Kotlin/JS", js, "compileMaxWorkers", 0))
        project.assertContainsDiagnostic(InvalidKotlinMaxWorkers.settingsDsl("Kotlin/Wasm JS", wasmJs, "linkMaxWorkers", -1))
    }

    private class WebSettingsDsl(project: Project) {
        val jsDsl = KotlinWebMaxParallelWorkersSettingsImpl.js(project.objects, project.providers, project.gradle)
        val wasmJsDsl = KotlinWebMaxParallelWorkersSettingsImpl.wasmJs(project.objects, project.providers, project.gradle)

        fun registerParallelismLimitServices() {
            jsDsl.registerParallelismLimitServices()
            wasmJsDsl.registerParallelismLimitServices()
        }
    }

    private fun webProject(
        gradleProperties: Map<String, String> = emptyMap(),
        configureDsl: WebSettingsDsl.() -> Unit = {},
    ): Project {
        // Settings plugin registers services before project setup actions run.
        val project = buildProjectWithMPP(
            preApplyCode = {
                gradleProperties.forEach { (name, value) -> propertiesExtension.set(name, value) }
                val dsl = WebSettingsDsl(this)
                dsl.configureDsl()
                dsl.registerParallelismLimitServices()
            }
        ) {
            kotlin {
                js { nodejs() }
                wasmJs { nodejs() }
            }
        }
        project.evaluate()
        return project
    }
}
