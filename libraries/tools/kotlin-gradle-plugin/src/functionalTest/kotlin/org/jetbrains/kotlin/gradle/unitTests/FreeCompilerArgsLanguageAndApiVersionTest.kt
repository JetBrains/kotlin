/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.btaLanguageVersion
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.dsl.set
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext.Companion.lenient
import org.jetbrains.kotlin.gradle.plugin.diagnostics.overriddenVersionSource
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.main
import org.jetbrains.kotlin.gradle.utils.defaultKotlinVersion
import org.jetbrains.kotlin.gradle.utils.languageVersionFromFreeArgsOrOptions
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import kotlin.test.Test
import kotlin.test.assertEquals

class FreeCompilerArgsLanguageAndApiVersionTest {

    @Test
    fun `default api version follows freeCompilerArgs language version`() {
        assertEquals(
            mapOf("languageVersion" to "2.6", "apiVersion" to "2.6"),
            jvmLanguageAndApiVersionArguments { compilerOptions.freeCompilerArgs.add("-language-version=2.6") },
        )
        assertEquals(
            mapOf("languageVersion" to "2.3", "apiVersion" to "2.3"),
            jvmLanguageAndApiVersionArguments {
                compilerVersion.set("2.4.0")
                compilerOptions.freeCompilerArgs.add("-language-version=2.3")
            },
        )
    }

    @Test
    fun `explicit api version is kept with higher freeCompilerArgs language version`() {
        assertEquals(
            mapOf("languageVersion" to "2.6", "apiVersion" to "2.5"),
            jvmLanguageAndApiVersionArguments {
                compilerOptions.languageVersion.set(KotlinVersion.V2_5)
                compilerOptions.apiVersion.set(KotlinVersion.V2_5)
                compilerOptions.freeCompilerArgs.add("-language-version=2.6")
            },
        )
    }

    @Test
    fun `explicit api version higher than freeCompilerArgs language version is lowered`() {
        assertEquals(
            mapOf("languageVersion" to "2.3", "apiVersion" to "2.3"),
            jvmLanguageAndApiVersionArguments {
                compilerOptions.apiVersion.set(KotlinVersion.V2_4)
                compilerOptions.freeCompilerArgs.add("-language-version=2.3")
            },
        )
    }

    @Test
    fun `freeCompilerArgs language version without value is ignored`() {
        val defaultVersion = defaultKotlinVersion.stringValue
        assertEquals(
            mapOf("languageVersion" to defaultVersion, "apiVersion" to defaultVersion),
            jvmLanguageAndApiVersionArguments { compilerOptions.freeCompilerArgs.add("-language-version=") },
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
                    languageVersion.set(KotlinVersion.V2_5)
                    apiVersion.set(KotlinVersion.V2_5)
                    freeCompilerArgs.addAll("-language-version=2.4", "-api-version", "2.3")
                }
            }
        }.evaluate()

        val versions = mapOf("languageVersion" to "2.4", "apiVersion" to "2.3")
        project.tasks.withType(KotlinCompilationTask::class.java).forEach { task ->
            assertEquals(versions, task.languageAndApiVersionArguments(), task.name)
        }
    }

    @Test
    fun `freeCompilerArgs can be derived from language version`() {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.compilerOptions.apply {
            languageVersion.set(KotlinVersion.V2_3)
            freeCompilerArgs.addAll(btaLanguageVersion.map { listOf("-Xderived-from=${it.stringValue}") })
        }
        project.evaluate()

        val compilerOptions = project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().compilerOptions
        assertEquals(KotlinVersion.V2_3, compilerOptions.btaLanguageVersion.get())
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
            defaultKotlinVersion,
            project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().compilerOptions.btaLanguageVersion.orNull,
        )
    }

    @Test
    fun `language version from freeCompilerArgs is preferred and typed version stays unchanged`() {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.compilerOptions.languageVersion.set(KotlinVersion.V2_4)
        project.evaluate()

        val compilerOptions = project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().compilerOptions
        assertEquals(KotlinVersion.V2_4, compilerOptions.languageVersionFromFreeArgsOrOptions())

        compilerOptions.freeCompilerArgs.add("-language-version=2.3")
        assertEquals(KotlinVersion.V2_3, compilerOptions.languageVersionFromFreeArgsOrOptions())
        assertEquals(KotlinVersion.V2_4, compilerOptions.btaLanguageVersion.get())
    }

    @Test
    fun `overridden version source names where the typed version comes from`() {
        val default = defaultKotlinVersion
        assertEquals(
            "the Kotlin Gradle plugin version",
            overriddenVersionSource(default, "2.6", null, false, KotlinToolingVersion("2.5.20"), KotlinToolingVersion("2.5.20")),
        )
        assertEquals(
            "the Kotlin Gradle plugin version",
            overriddenVersionSource(null, "2.6", null, true, KotlinToolingVersion("2.4.0"), KotlinToolingVersion("2.5.20")),
        )
        assertEquals(
            "'kotlin.compilerVersion'",
            overriddenVersionSource(KotlinVersion.V2_4, "2.6", null, false, KotlinToolingVersion("2.4.0"), KotlinToolingVersion("2.5.20")),
        )
        assertEquals(
            "the 'compilerOptions' DSL",
            overriddenVersionSource(KotlinVersion.V2_3, "2.6", null, false, KotlinToolingVersion("2.5.20"), KotlinToolingVersion("2.5.20")),
        )
        assertEquals(
            null,
            overriddenVersionSource(KotlinVersion.V2_3, "2.3", null, false, KotlinToolingVersion("2.5.20"), KotlinToolingVersion("2.5.20")),
        )
        assertEquals(
            null,
            overriddenVersionSource(
                KotlinVersion.V2_4, "2.3", "2.4", false, KotlinToolingVersion("2.5.20"), KotlinToolingVersion("2.5.20"),
            ),
        )
    }

    private fun jvmLanguageAndApiVersionArguments(configure: KotlinJvmProjectExtension.() -> Unit): Map<String, String?> {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.configure()
        project.evaluate()
        return project.kotlinJvmExtension.target.compilations.main.compileTaskProvider.get().languageAndApiVersionArguments()
    }

    private fun KotlinCompilationTask<*>.languageAndApiVersionArguments(): Map<String, String?> {
        val arguments = (this as KotlinCompilerArgumentsProducer).createCompilerArguments(lenient) as CommonCompilerArguments
        return mapOf("languageVersion" to arguments.languageVersion, "apiVersion" to arguments.apiVersion)
    }
}
