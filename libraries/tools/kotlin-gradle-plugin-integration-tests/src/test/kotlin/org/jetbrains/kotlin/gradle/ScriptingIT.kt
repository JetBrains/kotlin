/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.logging.LogLevel
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.report.BuildReportType
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInBuildToolsApi
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInCompilerPlugins
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.OS
import kotlin.io.path.relativeTo

@OsCondition(
    supportedOn = [OS.LINUX, OS.MAC, OS.WINDOWS],
    enabledOnCI = [OS.LINUX], // KT-88458 Compiler plugin is leaking file descriptor preventing cleaning the project on Windows
)
@DisplayName("Scripting plugin")
@MustRunOnChangesInGradle
@OtherGradlePluginTests
class ScriptingIT : KGPBaseTest() {
    override val defaultBuildOptions: BuildOptions
        get() = super.defaultBuildOptions.disableBuildCache(TEST_READS_TASK_OUTPUT)

    @TestMetadata("scripting")
    @DisplayName("basic script is working")
    @GradleTest
    @MustRunOnChangesInCompilerPlugins
    fun testScripting(gradleVersion: GradleVersion) {
        project("scripting", gradleVersion) {
            val appSubProject = subProject("app")
            val scriptTemplateSubProject = subProject("script-template")
            build("assemble", buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.DEBUG)) {
                assertCompiledKotlinSources(
                    listOf(
                        appSubProject.kotlinSourcesDir().resolve("world.greet.kts").relativeTo(projectPath),
                        scriptTemplateSubProject.kotlinSourcesDir().resolve("GreetScriptTemplate.kt").relativeTo(projectPath)
                    ),
                    output
                )
                assertFileExists(
                    appSubProject.kotlinClassesDir().resolve("World_greet.class")
                )
            }
        }
    }

    @TestMetadata("scriptingCustomExtension")
    @Disabled("Gradle synchronization bug: https://github.com/gradle/gradle/issues/23450")
    @DisplayName("With custom file extension compiled non-incremental")
    @GradleTest
    @MustRunOnChangesInCompilerPlugins
    @MustRunOnChangesInBuildToolsApi // BTA IC
    fun testScriptingCustomExtensionNonIncremental(gradleVersion: GradleVersion) {
        testScriptingCustomExtensionImpl(gradleVersion, withIC = false)
    }

    @TestMetadata("scriptingCustomExtension")
    @Disabled("Gradle synchronization bug: https://github.com/gradle/gradle/issues/23450")
    @DisplayName("With custom file extension compiled incremental")
    @GradleTest
    @MustRunOnChangesInCompilerPlugins
    @MustRunOnChangesInBuildToolsApi // BTA IC
    fun testScriptingCustomExtensionIncremental(gradleVersion: GradleVersion) {
        testScriptingCustomExtensionImpl(gradleVersion, withIC = true)
    }

    private fun testScriptingCustomExtensionImpl(
        gradleVersion: GradleVersion,
        withIC: Boolean,
    ) {
        project(
            "scriptingCustomExtension",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(
                incremental = withIC,
                buildReport = listOf(BuildReportType.FILE),
            )
        ) {
            val appSubproject = subProject("app")
            val bobGreetSource = appSubproject.kotlinSourcesDir().resolve("bob.greet")
            val bobGreet = bobGreetSource.relativeTo(projectPath)
            val aliceGreet = appSubproject.kotlinSourcesDir().resolve("alice.greet").relativeTo(projectPath)
            val worldGreet = appSubproject.kotlinSourcesDir().resolve("world.greet").relativeTo(projectPath)
            val greetScriptTemplateKt = subProject("script-template")
                .kotlinSourcesDir()
                .resolve("GreetScriptTemplate.kt")
                .relativeTo(projectPath)

            build(
                "assemble",
                buildOptions = if (withIC) buildOptions.copy(logLevel = LogLevel.DEBUG) else buildOptions,
            ) {
                val classesDir = appSubproject.kotlinClassesDir()
                assertFileExists(classesDir.resolve("World.class"))
                assertFileExists(classesDir.resolve("Alice.class"))
                assertFileExists(classesDir.resolve("Bob.class"))

                if (withIC) {
                    // compile iterations are not logged when IC is disabled
                    assertCompiledKotlinSources(
                        listOf(bobGreet, aliceGreet, worldGreet, greetScriptTemplateKt),
                        output
                    )
                }
            }

            bobGreetSource.modify { it.replace("Bob", "Uncle Bob") }
            build("assemble") {
                if (withIC) {
                    assertCompiledKotlinSourcesInBuildReport(listOf(bobGreet))
                }
            }
        }
    }

    @TestMetadata("simpleProject")
    @DisplayName("KT-31124: No scripting warning")
    @GradleTest
    fun testNoScriptingWarning(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            build("help") {
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinScriptingMisconfiguration)
            }
        }
    }

    // Compose only works on JDK 11+
    @TestMetadata("scriptingComposeInterop")
    @DisplayName("Compose compiler plugin should work with scripting")
    @GradleTest
    // TODO KT-90601 Move ScriptingIT testComposeInterop to the main-kts or scripting tests
    @MustRunOnChangesInCompilerPlugins
    fun testComposeInterop(gradleVersion: GradleVersion) {
        project(
            projectName = "scriptingComposeInterop",
            gradleVersion = gradleVersion,
        ) {
            val appSubProject = subProject("app")
            build(
                ":app:test", buildOptions = defaultBuildOptions.copy(
                    logLevel = LogLevel.DEBUG,
                )
            ) {
                assertCompiledKotlinSources(
                    listOf(
                        appSubProject.kotlinSourcesDir("test").resolve("script/ComposeMainKtsTest.kt").relativeTo(projectPath),
                    ),
                    output
                )
            }
        }
    }
}
