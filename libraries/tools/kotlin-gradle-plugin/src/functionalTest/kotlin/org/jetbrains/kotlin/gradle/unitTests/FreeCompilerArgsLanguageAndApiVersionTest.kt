/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext.Companion.lenient
import org.jetbrains.kotlin.gradle.plugin.diagnostics.overriddenVersionSource
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.main
import org.jetbrains.kotlin.gradle.utils.languageVersionFromFreeArgsOrOptions
import kotlin.test.Test
import kotlin.test.assertEquals

class FreeCompilerArgsLanguageAndApiVersionTest {

    @Test
    fun `freeCompilerArgs language version overrides compilerVersion and caps api version`() {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.apply {
            compilerVersion.set("2.4.0")
            compilerOptions.freeCompilerArgs.add("-language-version=2.2")
        }
        project.evaluate()

        assertEquals(
            mapOf("languageVersion" to "2.2", "apiVersion" to "2.2"),
            project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().languageAndApiVersionArguments(),
        )
    }

    @Test
    fun `freeCompilerArgs language version keeps conflicting explicit api version`() {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.compilerOptions.apply {
            apiVersion.set(KotlinVersion.KOTLIN_2_4)
            freeCompilerArgs.add("-language-version=2.3")
        }
        project.evaluate()

        assertEquals(
            mapOf("languageVersion" to "2.3", "apiVersion" to "2.4"),
            project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().languageAndApiVersionArguments(),
        )
    }

    @Test
    fun `freeCompilerArgs api version overrides plugin version`() {
        val defaultVersion = KotlinVersion.DEFAULT.version
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.compilerOptions.freeCompilerArgs.addAll("-language-version=$defaultVersion", "-api-version", "2.2")
        project.evaluate()

        assertEquals(
            mapOf("languageVersion" to defaultVersion, "apiVersion" to "2.2"),
            project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().languageAndApiVersionArguments(),
        )
    }

    @Test
    fun `freeCompilerArgs language version without value is ignored`() {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.compilerOptions.freeCompilerArgs.add("-language-version=")
        project.evaluate()

        val defaultVersion = KotlinVersion.DEFAULT.version
        assertEquals(
            mapOf("languageVersion" to defaultVersion, "apiVersion" to defaultVersion),
            project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().languageAndApiVersionArguments(),
        )
    }

    @Test
    fun `freeCompilerArgs language and api versions override explicit versions in all compile tasks`() {
        val project = buildProjectWithMPP {
            kotlin {
                jvm()
                js()
                linuxX64()
                compilerOptions {
                    languageVersion.set(KotlinVersion.KOTLIN_2_3)
                    apiVersion.set(KotlinVersion.KOTLIN_2_3)
                    freeCompilerArgs.addAll("-language-version=2.2", "-api-version=2.2")
                }
            }
        }.evaluate()

        val versions = mapOf("languageVersion" to "2.2", "apiVersion" to "2.2")
        project.tasks.withType(KotlinCompilationTask::class.java).forEach { task ->
            assertEquals(versions, task.languageAndApiVersionArguments(), task.name)
        }
    }

    @Test
    fun `freeCompilerArgs can be derived from language version`() {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.compilerOptions.apply {
            languageVersion.set(KotlinVersion.KOTLIN_2_3)
            freeCompilerArgs.addAll(languageVersion.map { listOf("-Xderived-from=${it.version}") })
        }
        project.evaluate()

        val compilerOptions = project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().compilerOptions
        assertEquals(KotlinVersion.KOTLIN_2_3, compilerOptions.languageVersion.get())
        assertEquals(listOf("-Xderived-from=2.3"), compilerOptions.freeCompilerArgs.get())
    }

    @Test
    fun `freeCompilerArgs from task output are not read at configuration time`() {
        val project = buildProjectWithJvm()
        val generateArgs = project.tasks.register("generateArgs") { task ->
            task.outputs.file(project.layout.buildDirectory.file("args.txt"))
        }
        project.kotlinJvmExtension.compilerOptions.freeCompilerArgs.addAll(
            generateArgs.map<List<String>> { error("freeCompilerArgs must not be read at configuration time") }
        )
        project.evaluate()

        assertEquals(
            KotlinVersion.DEFAULT,
            project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().compilerOptions.languageVersion.orNull,
        )
    }

    @Test
    fun `language version from freeCompilerArgs is preferred and typed version stays unchanged`() {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.compilerOptions.languageVersion.set(KotlinVersion.KOTLIN_2_4)
        project.evaluate()

        val compilerOptions = project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().compilerOptions
        assertEquals(KotlinVersion.KOTLIN_2_4, compilerOptions.languageVersionFromFreeArgsOrOptions())

        compilerOptions.freeCompilerArgs.add("-language-version=2.3")
        assertEquals(KotlinVersion.KOTLIN_2_3, compilerOptions.languageVersionFromFreeArgsOrOptions())
        assertEquals(KotlinVersion.KOTLIN_2_4, compilerOptions.languageVersion.get())
    }

    @Test
    fun `overridden version source names where the typed version comes from`() {
        val default = KotlinVersion.DEFAULT
        assertEquals("the Kotlin Gradle plugin version", overriddenVersionSource(default, false, "2.5.20", "2.5.20"))
        assertEquals("the Kotlin Gradle plugin version", overriddenVersionSource(null, true, "2.4.0", "2.5.20"))
        assertEquals("'kotlin.compilerVersion'", overriddenVersionSource(KotlinVersion.KOTLIN_2_4, false, "2.4.0", "2.5.20"))
        assertEquals("the 'compilerOptions' DSL", overriddenVersionSource(KotlinVersion.KOTLIN_2_3, false, "2.5.20", "2.5.20"))
    }

    private fun KotlinCompilationTask<*>.languageAndApiVersionArguments(): Map<String, String?> {
        val arguments = (this as KotlinCompilerArgumentsProducer).createCompilerArguments(lenient) as CommonCompilerArguments
        return mapOf("languageVersion" to arguments.languageVersion, "apiVersion" to arguments.apiVersion)
    }
}
