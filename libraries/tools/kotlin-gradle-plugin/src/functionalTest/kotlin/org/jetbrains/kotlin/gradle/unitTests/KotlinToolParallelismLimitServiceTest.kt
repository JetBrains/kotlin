/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalWasmDsl::class)

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.internal.parallelism.parallelismLimitServiceName
import org.jetbrains.kotlin.gradle.internal.parallelism.registerKotlinParallelismLimitService
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_JS_COMPILE_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_JS_LINK_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_LINK_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_WASM_JS_COMPILE_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_WASM_JS_LINK_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.InvalidKotlinMaxWorkers
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsLinkTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsCompileTask
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinWasmJsLinkTask
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.gradle.util.assertContainsDiagnostic
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.isParallelismLimitServiceRegistered
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.maxParallelUsagesOf
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import org.jetbrains.kotlin.gradle.util.usedParallelismLimitServiceNames
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame

class KotlinToolParallelismLimitServiceTest {

    abstract class FirstTask : DefaultTask()
    abstract class SecondTask : DefaultTask()

    @Test
    fun `registerKotlinParallelismLimitService sets maxParallelUsages`() {
        val project = buildProject()

        project.gradle.registerKotlinParallelismLimitService(FirstTask::class.java, maxParallelUsages = 3)

        assertEquals(3, project.maxParallelUsagesOf<FirstTask>())
    }

    @Test
    fun `registerKotlinParallelismLimitService reuses the same service instance for the same task type`() {
        val project = buildProject()

        val first = project.gradle.registerKotlinParallelismLimitService(FirstTask::class.java, maxParallelUsages = 2)
        val second = project.gradle.registerKotlinParallelismLimitService(FirstTask::class.java, maxParallelUsages = 2)

        assertSame(first.get(), second.get())
    }

    @Test
    fun `registerKotlinParallelismLimitService uses independent services for different task types`() {
        val project = buildProject()

        project.gradle.registerKotlinParallelismLimitService(FirstTask::class.java, maxParallelUsages = 2)
        project.gradle.registerKotlinParallelismLimitService(SecondTask::class.java, maxParallelUsages = 6)

        assertEquals(2, project.maxParallelUsagesOf<FirstTask>())
        assertEquals(6, project.maxParallelUsagesOf<SecondTask>())
    }

    @ParameterizedTest
    @CsvSource(
        "kotlin.native.compileMaxWorkers, 0, Kotlin/Native",
        "kotlin.native.linkMaxWorkers, 0, Kotlin/Native",
        "kotlin.native.linkMaxWorkers, -1, Kotlin/Native",
        "kotlin.native.linkMaxWorkers, abc, Kotlin/Native",
        "kotlin.native.commonizeCInteropMaxWorkers, 0, Kotlin/Native",
        "kotlin.js.compileMaxWorkers, 0, Kotlin/JS",
        "kotlin.js.linkMaxWorkers, -1, Kotlin/JS",
        "kotlin.wasm.jsCompileMaxWorkers, abc, Kotlin/Wasm JS",
        "kotlin.wasm.jsLinkMaxWorkers, 0, Kotlin/Wasm JS",
    )
    fun `max workers Gradle property reports an invalid value`(propertyName: String, value: String, toolName: String) {
        val project = buildProjectWithMPP(preApplyCode = { propertiesExtension.set(propertyName, value) })
        project.evaluate()

        project.assertContainsDiagnostic(InvalidKotlinMaxWorkers.gradleProperty(toolName, propertyName, value))
    }

    @Test
    fun `invalid max workers Gradle property registers no limit service`() {
        val project = buildProjectWithMPP(
            preApplyCode = {
                propertiesExtension.set(KOTLIN_NATIVE_LINK_MAX_WORKERS, "0")
                propertiesExtension.set(KOTLIN_JS_LINK_MAX_WORKERS, "0")
                propertiesExtension.set(KOTLIN_WASM_JS_LINK_MAX_WORKERS, "abc")
            }
        )
        project.evaluate()

        assertFalse(project.isParallelismLimitServiceRegistered<KotlinNativeLink>())
        assertFalse(project.isParallelismLimitServiceRegistered<KotlinJsLinkTask>())
        assertFalse(project.isParallelismLimitServiceRegistered<KotlinWasmJsLinkTask>())
    }
}
