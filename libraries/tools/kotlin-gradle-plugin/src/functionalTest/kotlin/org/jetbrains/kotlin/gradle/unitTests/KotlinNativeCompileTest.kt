/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.jetbrains.kotlin.compilerRunner.btapi.konan.isKotlinNativeVersionCompatible
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_COMPILE_MAX_WORKERS
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_RUN_COMPILER_VIA_BUILD_TOOLS_API
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.gradle.util.assertContainsDiagnostic
import org.jetbrains.kotlin.gradle.util.assertNoDiagnostics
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
        val project = buildNativeProject(nativeVersion = { getKotlinPluginVersion() }) {
            kotlin {
                linuxX64 { binaries.executable() }
            }
        }

        assertTrue(project.compileTask.runViaBuildToolsApi.get())
        assertFalse((project.tasks.getByName("linkDebugExecutableLinuxX64") as KotlinNativeLink).runViaBuildToolsApi.get())
        project.assertNoDiagnostics(KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback)
    }

    @Test
    fun `KotlinNativeCompile does not run via the Build Tools API when it is disabled by the property`() {
        val project = buildNativeProject(nativeVersion = { getKotlinPluginVersion() }, runViaBuildToolsApi = "false")

        assertFalse(project.compileTask.runViaBuildToolsApi.get())
        project.assertNoDiagnostics(KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback)
    }

    @Test
    fun `KotlinNativeCompile falls back from the Build Tools API enabled by default with an incompatible Kotlin Native version`() {
        val project = buildNativeProject(nativeVersion = { INCOMPATIBLE_NATIVE_VERSION })

        assertFalse(project.compileTask.runViaBuildToolsApi.get())
        project.assertContainsDiagnostic(
            KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback(
                INCOMPATIBLE_NATIVE_VERSION,
                project.getKotlinPluginVersion(),
            )
        )
    }

    @Test
    fun `KotlinNativeCompile does not report the fallback when the Build Tools API is disabled with an incompatible Kotlin Native version`() {
        val project = buildNativeProject(nativeVersion = { INCOMPATIBLE_NATIVE_VERSION }, runViaBuildToolsApi = "false")

        assertFalse(project.compileTask.runViaBuildToolsApi.get())
        project.assertNoDiagnostics(KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback)
    }

    @Test
    fun `KotlinNativeCompile falls back from the explicitly enabled Build Tools API with an incompatible Kotlin Native version`() {
        val project = buildNativeProject(nativeVersion = { INCOMPATIBLE_NATIVE_VERSION }, runViaBuildToolsApi = "true")

        assertFalse(project.compileTask.runViaBuildToolsApi.get())
        project.assertContainsDiagnostic(
            KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback(
                INCOMPATIBLE_NATIVE_VERSION,
                project.getKotlinPluginVersion(),
            )
        )
    }

    @Test
    fun `KotlinNativeCompile falls back from the explicitly enabled Build Tools API with a custom Kotlin Native home`() {
        val nativeHome = "/custom/kotlin-native"
        val project = buildNativeProject(
            nativeVersion = { getKotlinPluginVersion() },
            runViaBuildToolsApi = "true",
            nativeHome = nativeHome,
        )

        assertFalse(project.compileTask.runViaBuildToolsApi.get())
        project.assertContainsDiagnostic(
            KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback.withCustomNativeHome(
                nativeHome,
                project.getKotlinPluginVersion(),
            )
        )
    }

    @Test
    fun `Kotlin Native version compatibility with the Build Tools API compiler`() {
        assertTrue(isKotlinNativeVersionCompatible("2.5.20", "2.5.20"))
        assertTrue(isKotlinNativeVersionCompatible("2.5.20-dev-123", "2.5.20-dev"))
        assertTrue(isKotlinNativeVersionCompatible("2.5.21", "2.5.20"))
        assertFalse(isKotlinNativeVersionCompatible("2.5.0-dev-10290", "2.5.20-dev"))
        assertFalse(isKotlinNativeVersionCompatible("2.4.20", "2.5.20"))
        assertFalse(isKotlinNativeVersionCompatible("2.6.0", "2.5.20"))
        assertFalse(isKotlinNativeVersionCompatible("not a version", "2.5.20"))
    }

    private fun buildNativeProject(
        nativeVersion: Project.() -> String,
        runViaBuildToolsApi: String? = null,
        nativeHome: String? = null,
        configure: Project.() -> Unit = { kotlin { linuxX64() } },
    ): Project = buildProjectWithMPP(
        preApplyCode = {
            propertiesExtension.set("kotlin.native.version", nativeVersion())
            if (runViaBuildToolsApi != null) propertiesExtension.set(KOTLIN_NATIVE_RUN_COMPILER_VIA_BUILD_TOOLS_API, runViaBuildToolsApi)
            if (nativeHome != null) propertiesExtension.set("kotlin.native.home", nativeHome)
        },
        code = configure,
    ).also { it.evaluate() }

    private val Project.compileTask: KotlinNativeCompile
        get() = tasks.getByName("compileKotlinLinuxX64") as KotlinNativeCompile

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

    private companion object {
        const val INCOMPATIBLE_NATIVE_VERSION = "2.4.20"
    }
}
