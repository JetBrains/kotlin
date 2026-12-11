/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.logging.LogLevel
import org.gradle.kotlin.dsl.kotlin
import org.gradle.testkit.runner.BuildResult
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.applyJvm
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.jetbrains.kotlin.gradle.util.useCompilerVersion
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import java.nio.file.Path
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.assertEquals

@DisplayName("'-Xjvm-default' override")
@JvmGradlePluginTests
@MustRunOnChangesInGradle
internal class JvmDefaultIT : KGPBaseTest() {

    override val defaultBuildOptions: BuildOptions = super.defaultBuildOptions.copy(
        logLevel = LogLevel.INFO,
    )

    @DisplayName("No override happens without 'kotlin-dsl' plugin")
    @GradleTest
    fun noOverrideNoKotlinDslPlugin(
        gradleVersion: GradleVersion
    ) {
        project("emptyKts", gradleVersion) {
            plugins {
                kotlin("jvm")
            }

            buildScriptInjection {
                project.applyJvm {
                    compilerOptions.freeCompilerArgs.add("-Xjvm-default=disable")
                }
            }
            kotlinSourcesDir().also { it.createDirectories() }.writeMainFun()

            build(":compileKotlin") {
                assertOutputDoesNotContain("Stable '-jvm-default' argument is configured in the presence of 'kotlin-dsl' plugin, no need to override.")
                assertOutputDoesNotContain("Overriding '-Xjvm-default=")
            }
        }
    }

    @DisplayName("Should override 'kotlin-dsl' plugin value")
    @GradleTest
    @GradleTestVersions(
        maxVersion = TestVersions.Gradle.G_9_6 // Gradle 9.7+ configures by default proper value
    )
    fun overrideKotlinDslPlugin(
        gradleVersion: GradleVersion,
    ) {
        project("emptyKts", gradleVersion) {
            plugins {
                kotlin("jvm")
                id("kotlin-dsl")
            }

            overrideOldGradleBoundLanguageVersionsWith23()
            kotlinSourcesDir().also { it.createDirectories() }.writeMainFun()

            checkJvmDefaultReplacement(
                "no-compatibility",
                null
            ) {
                assertOutputDoesNotContain("Stable '-jvm-default' argument is configured in the presence of 'kotlin-dsl' plugin, no need to override.")
                assertOutputContains(
                    "Overriding '-Xjvm-default=all' to stable compiler plugin argument '-jvm-default=no-compatibility' in the presence of 'kotlin-dsl' plugin."
                )
            }
        }
    }

    @OptIn(ExperimentalBuildToolsApi::class, ExperimentalKotlinGradlePluginApi::class)
    @DisplayName("Should not override 'kotlin-dsl' plugin value if using BTA with older Kotlin compiler version")
    @GradleTest
    @GradleTestVersions(
        maxVersion = TestVersions.Gradle.G_9_6 // Gradle 9.7+ releases using incompatible by metadata with Kotlin compiler 2.2.0 artifacts
    )
    fun notOverrideKotlinDslPluginOnUsingBtaWithOlderCompilerVersion(
        gradleVersion: GradleVersion,
    ) {
        project("emptyKts", gradleVersion) {
            plugins {
                kotlin("jvm")
                id("kotlin-dsl")
            }

            gradleProperties.appendText(
                """
                kotlin.compiler.runViaBuildToolsApi=true
                """.trimIndent()
            )
            buildScriptInjection {
                useCompilerVersion("2.2.0")
            }
            overrideOldGradleBoundLanguageVersionsWith23()
            kotlinSourcesDir().also { it.createDirectories() }.writeMainFun()

            build(":compileKotlin") {
                assertOutputDoesNotContain("Stable '-jvm-default' argument is configured in the presence of 'kotlin-dsl' plugin, no need to override.")
                assertOutputDoesNotContain("Overriding '-Xjvm-default=")
            }
        }
    }

    @DisplayName("Should override 'kotlin-dsl' plugin value if using BTA with current Kotlin compiler version")
    @GradleTest
    @GradleTestVersions(
        maxVersion = TestVersions.Gradle.G_9_6 // Gradle 9.7+ configures by default proper value
    )
    fun overrideKotlinDslPluginOnUsingBtaWithCurrentCompilerVersion(
        gradleVersion: GradleVersion,
    ) {
        project("emptyKts", gradleVersion) {
            plugins {
                kotlin("jvm")
                id("kotlin-dsl")
            }

            gradleProperties.appendText(
                """
                kotlin.compiler.runViaBuildToolsApi=true
                """.trimIndent()
            )

            overrideOldGradleBoundLanguageVersionsWith23()
            kotlinSourcesDir().also { it.createDirectories() }.writeMainFun()

            checkJvmDefaultReplacement(
                "no-compatibility",
                null,
            ) {
                assertOutputDoesNotContain("Stable '-jvm-default' argument is configured in the presence of 'kotlin-dsl' plugin, no need to override.")
                assertOutputContains(
                    "Overriding '-Xjvm-default=all' to stable compiler plugin argument '-jvm-default=no-compatibility' in the presence of 'kotlin-dsl' plugin."
                )
            }
        }
    }

    @DisplayName("Stable -jvm-default option is specified")
    @GradleTest
    @GradleTestVersions(
        maxVersion = TestVersions.Gradle.G_9_6 // Gradle 9.7+ configures by default proper value
    )
    fun stableJvmDefaultOptionIsPresent(
        gradleVersion: GradleVersion,
    ) {
        project("emptyKts", gradleVersion) {
            plugins {
                kotlin("jvm")
                id("kotlin-dsl")
            }

            buildScriptInjection {
                project.applyJvm {
                    compilerOptions {
                        jvmDefault.set(JvmDefaultMode.ENABLE)
                    }
                }
            }
            overrideOldGradleBoundLanguageVersionsWith23()

            kotlinSourcesDir().also { it.createDirectories() }.writeMainFun()

            checkJvmDefaultReplacement(
                "enable",
                null,
            ) {
                assertOutputContains("Stable '-jvm-default' argument is configured in the presence of 'kotlin-dsl' plugin, no need to override.")
                assertOutputDoesNotContain(
                    "Overriding '-Xjvm-default=all' to stable compiler plugin argument '-jvm-default=no-compatibility' in the presence of 'kotlin-dsl' plugin."
                )
            }
        }
    }

    private fun Path.writeMainFun() = resolve("main.kt").writeText(
        //language=kotlin
        """
        |package com.example
        |
        |fun main() {
        |    println("Hello, world!")
        |}
        """.trimMargin()
    )

    // Gradle versions 8.* and before use either LV 1.4 or 1.8, but they both are currently disabled
    private fun TestProject.overrideOldGradleBoundLanguageVersionsWith23() {
        buildScriptInjection {
            project.afterEvaluate {
                project.afterEvaluate {
                    project.tasks.named("compileKotlin", KotlinJvmCompile::class.java) {
                        it.compilerOptions {
                            languageVersion.set(KotlinVersion.V2_3)
                            apiVersion.set(KotlinVersion.V2_3)
                        }
                    }
                }
            }
        }
    }

    private fun TestProject.checkJvmDefaultReplacement(
        expectedJvmDefaultStable: String?,
        expectedJvmDefaultDeprecated: String?,
        buildOutputAssertions: BuildResult.() -> Unit = {}
    ) {
        val jvmArgs = providerBuildScriptReturn {
            kotlinJvm.target.compilations.getByName(KotlinCompilation.MAIN_COMPILATION_NAME).compileTaskProvider.map {
                (it as KotlinCompile).createCompilerArguments(KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext.default)
            }
        }.buildAndReturn(":compileKotlin", buildAction = BuildActions.build, buildAssertions = buildOutputAssertions)

        assertEquals(expectedJvmDefaultStable, jvmArgs.jvmDefaultStable)
        @Suppress("DEPRECATION")
        assertEquals(expectedJvmDefaultDeprecated, jvmArgs.jvmDefault)
    }
}
