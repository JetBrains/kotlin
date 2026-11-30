/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_COMPILE_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_RUN_COMPILER_VIA_BUILD_TOOLS_API
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.isParallelismLimitServiceRegistered
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.maxParallelUsagesOf
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KotlinNativeCompileTest {

    @Test
    fun `KotlinNativeCompile runs via the Build Tools API by default, and KotlinNativeLink does not`() {
        val project = buildProjectWithMPP {
            kotlin {
                linuxX64 { binaries.executable() }
            }
        }
        project.evaluate()

        assertTrue((project.tasks.getByName("compileKotlinLinuxX64") as KotlinNativeCompile).runViaBuildToolsApi.get())
        assertFalse((project.tasks.getByName("linkDebugExecutableLinuxX64") as KotlinNativeLink).runViaBuildToolsApi.get())
    }

    @Test
    fun `KotlinNativeCompile does not run via the Build Tools API when it is disabled by the property`() {
        val project = buildProjectWithMPP(
            preApplyCode = { propertiesExtension.set(KOTLIN_NATIVE_RUN_COMPILER_VIA_BUILD_TOOLS_API, "false") }
        ) {
            kotlin {
                linuxX64()
            }
        }
        project.evaluate()

        assertFalse((project.tasks.getByName("compileKotlinLinuxX64") as KotlinNativeCompile).runViaBuildToolsApi.get())
    }

    @Test
    fun `KotlinNativeCompile task configures the parallelism limit service using the KOTLIN_NATIVE_COMPILE_MAX_WORKERS property, when set`() {
        val project = buildProjectWithMPP(
            preApplyCode = { propertiesExtension.set(KOTLIN_NATIVE_COMPILE_MAX_WORKERS, "3") }
        ) {
            kotlin {
                linuxX64()
            }
        }
        project.evaluate()

        // Force the KotlinNativeCompile task to be instantiated, so its configureEach actions run
        project.tasks.getByName("compileKotlinLinuxX64") as KotlinNativeCompile

        assertEquals(3, project.maxParallelUsagesOf<KotlinNativeCompile>())
    }

    @Test
    fun `KotlinNativeCompile task does not register the parallelism limit service when the KOTLIN_NATIVE_COMPILE_MAX_WORKERS property is not set`() {
        val project = buildProjectWithMPP {
            kotlin {
                linuxX64()
            }
        }
        project.evaluate()

        // Force the KotlinNativeCompile task to be instantiated, so its configureEach actions run
        project.tasks.getByName("compileKotlinLinuxX64") as KotlinNativeCompile

        assertFalse(project.isParallelismLimitServiceRegistered<KotlinNativeCompile>())
    }
}
