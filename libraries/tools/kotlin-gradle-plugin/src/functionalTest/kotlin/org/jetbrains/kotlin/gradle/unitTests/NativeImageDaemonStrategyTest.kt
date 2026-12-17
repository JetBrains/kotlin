/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.extraProperties
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilerExecutionStrategy
import org.jetbrains.kotlin.gradle.tasks.OOMErrorException
import org.jetbrains.kotlin.gradle.tasks.kotlinNativeImageDaemonOOMHelperMessage
import org.jetbrains.kotlin.gradle.tasks.throwExceptionIfCompilationFailed
import org.jetbrains.kotlin.gradle.util.applyKotlinJvmPlugin
import org.jetbrains.kotlin.gradle.util.assertNoDiagnostics
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.gradle.util.checkDiagnostics
import org.jetbrains.kotlin.gradle.utils.named
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NativeImageDaemonStrategyTest {

    @Test
    fun `native-daemon strategy is parsed from the Gradle property`() {
        val project = jvmProject(strategy = "native-daemon")

        assertEquals(KotlinCompilerExecutionStrategy.NATIVE_DAEMON, project.compileKotlin.compilerExecutionStrategy.get())
    }

    @Test
    fun `native-daemon strategy reports the experimental feature warning`() {
        val project = jvmProject(strategy = "native-daemon")
        project.compileKotlin

        project.checkDiagnostics("nativeImageDaemonExperimentalFeatureWarning")
    }

    @Test
    fun `native-daemon experimental feature warning is reported once per build`() {
        val root = buildProject()
        root.extraProperties.set("kotlin.compiler.execution.strategy", "native-daemon")
        val subprojects = listOf("a", "b").map { name ->
            buildProject(projectBuilder = { withParent(root).withName(name) }) {
                applyKotlinJvmPlugin()
            }
        }
        root.applyKotlinJvmPlugin()
        root.evaluate()
        subprojects.forEach { it.evaluate() }
        (subprojects + root).forEach { it.compileKotlin }

        root.checkDiagnostics("nativeImageDaemonExperimentalFeatureWarningOncePerBuild")
    }

    @Test
    fun `native image daemon OOM guidance explains max heap size`() {
        val exception = assertFailsWith<OOMErrorException> {
            throwExceptionIfCompilationFailed(ExitCode.OOM_ERROR, KotlinCompilerExecutionStrategy.NATIVE_DAEMON)
        }

        assertEquals(kotlinNativeImageDaemonOOMHelperMessage, exception.message)
    }

    @Test
    fun `relative native image dist path is resolved against the root project directory`() {
        val root = buildProject()
        val subproject = buildProject(projectBuilder = { withParent(root).withName("sub") }) {
            extraProperties.set(PropertiesProvider.PropertyNames.KOTLIN_NATIVE_IMAGE_DIST_PATH, "dist/native-image")
            applyKotlinJvmPlugin()
        }
        root.evaluate()
        subproject.evaluate()

        assertEquals(
            root.projectDir.resolve("dist/native-image"),
            subproject.compileKotlin.nativeImageDistPath.get().asFile,
        )
    }

    @Test
    fun `absolute native image dist path is used as is`() {
        val distPath = createTempDirectory("native-image-dist").toFile()
        val project = jvmProject(distPath = distPath.absolutePath)

        assertEquals(distPath, project.compileKotlin.nativeImageDistPath.get().asFile)
    }

    private fun jvmProject(strategy: String? = null, distPath: String? = null): Project {
        val project = buildProjectWithJvm(
            preApplyCode = {
                if (strategy != null) {
                    extraProperties.set("kotlin.compiler.execution.strategy", strategy)
                }
                if (distPath != null) {
                    extraProperties.set(PropertiesProvider.PropertyNames.KOTLIN_NATIVE_IMAGE_DIST_PATH, distPath)
                }
            }
        )
        project.evaluate()
        return project
    }

    private val Project.compileKotlin: KotlinCompile
        get() = tasks.named<KotlinCompile>("compileKotlin").get()
}
