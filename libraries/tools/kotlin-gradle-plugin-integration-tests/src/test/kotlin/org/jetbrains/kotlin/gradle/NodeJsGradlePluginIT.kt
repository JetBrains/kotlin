/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.Action
import org.gradle.api.initialization.resolve.RepositoriesMode
import org.gradle.api.tasks.StopExecutionException
import org.gradle.kotlin.dsl.kotlin
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.PreInstalledNodeJsToolchainService
import org.jetbrains.kotlin.gradle.ecosystem.KotlinEcosystemExtension
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmExtension
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.util.isTeamCityRun
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import java.io.File
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertTrue


@MppGradlePluginTests
@MustRunOnChangesInGradle
class NodeJsGradlePluginIT : KGPBaseTest() {

    override val defaultBuildOptions: BuildOptions
        // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
        get() = super.defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899()

    @DisplayName("Set different Node.js versions in different subprojects")
    @GradleTest
    @TestMetadata("subprojects-nodejs-setup")
    fun testDifferentVersionInSubprojects(gradleVersion: GradleVersion) {
        project(
            "subprojects-nodejs-setup",
            gradleVersion
        ) {
            build(":app1:jsNodeDevelopmentRun") {
                assertOutputContains("Hello with version: v22.2.0")
            }

            build(":app2:jsNodeDevelopmentRun") {
                assertOutputContains("Hello with version: v22.1.0")
            }
        }
    }

    @DisplayName("Check that changing granularity doesn't break incremental compilation")
    @GradleTest
    @TestMetadata("subprojects-nodejs-setup")
    fun testIncrementalCompilationWithChangingGranularity(gradleVersion: GradleVersion) {
        project("subprojects-nodejs-setup", gradleVersion) {
            gradleProperties.appendText(
                """
                |
                |kotlin.incremental.js.ir=true
                |kotlin.js.ir.output.granularity=whole-program
                """.trimMargin()
            )

            build(":app1:jsNodeDevelopmentRun") {
                assertOutputContains("Hello with version: v22.2.0")
            }

            gradleProperties.appendText(
                """
                |
                |kotlin.js.ir.output.granularity=per-file
                """.trimMargin()
            )

            build(":app1:jsNodeDevelopmentRun") {
                assertOutputContains("Hello with version: v22.2.0")
            }
        }
    }

    @DisplayName("Set different Node.js versions in root project and subprojects")
    @GradleTest
    @TestMetadata("subprojects-nodejs-setup")
    fun testDifferentVersionInRootProjectAndSubprojects(gradleVersion: GradleVersion) {
        project(
            "subprojects-nodejs-setup",
            gradleVersion
        ) {
            @Suppress("DEPRECATION", "UPPER_BOUND_VIOLATED_BASED_ON_JAVA_ANNOTATIONS")
            buildScriptInjection {
                project.rootProject.plugins.withType(NodeJsPlugin::class.java, Action {
                    project.rootProject.extensions.getByType(NodeJsEnvSpec::class.java).version.set("22.3.0")
                })
            }

            build(":app1:jsNodeDevelopmentRun") {
                assertOutputContains("Hello with version: v22.2.0")
            }

            build(":app2:jsNodeDevelopmentRun") {
                assertOutputContains("Hello with version: v22.1.0")
            }
        }
    }

    @DisplayName("Node.js setup test with downloadBaseUrl = null")
    @GradleTest
    @TestMetadata("nodejs-setup-with-user-repositories")
    fun testSetupWithoutDownloadBaseUrl(gradleVersion: GradleVersion) {
        project("nodejs-setup-with-user-repositories", gradleVersion) {
            build(":kotlinNodeJsSetup")
        }
    }

    @DisplayName("KT-55620: Node.js toolchain with FAIL_ON_PROJECT_REPOS")
    @GradleTest
    @OptIn(ExperimentalNodeJsToolchainDsl::class)
    fun testNodeToolchainWithFailOnProjectRepos(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            addEcosystemPluginToBuildScriptCompilationClasspath()
            settingsBuildScriptInjection {
                settings.dependencyResolutionManagement {
                    it.repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                }
            }
            settingsBuildScriptInjection {
                settings.plugins.apply("org.jetbrains.kotlin.ecosystem")
                settings.extensions.getByType(KotlinEcosystemExtension::class.java).toolchainManagement {
                    nodeJs {
                        toolchainService(PreInstalledNodeJsToolchainService::class) {
                            nodeJsExecutable.set("node")
                        }
                    }
                }
            }

            buildScriptInjection {
                project.applyMultiplatform {
                    js {
                        browser()
                        nodejs()
                    }
                }
            }

            // The old setup must not add a project repository when a toolchain service provisions Node.js
            build(":kotlinNodeJsSetup") {
                assertTasksSkipped(":kotlinNodeJsSetup")
            }
        }
    }

    @DisplayName("KT-91711: npm install with the downloading Node.js toolchain does not need npm on PATH")
    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED)
    fun testNpmInstallWithDownloadingNodeJsToolchainWithoutHostNpm(gradleVersion: GradleVersion) {
        testPackageManagerInstallWithDownloadingNodeJsToolchainWithoutHostNodeJs(gradleVersion, useYarn = false)
    }

    @DisplayName("KT-91711: yarn install with the downloading Node.js toolchain does not need Node.js on PATH")
    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED)
    fun testYarnInstallWithDownloadingNodeJsToolchainWithoutHostNodeJs(gradleVersion: GradleVersion) {
        testPackageManagerInstallWithDownloadingNodeJsToolchainWithoutHostNodeJs(gradleVersion, useYarn = true)
    }

    @DisplayName("KT-91711: npm install with the pre-installed Node.js toolchain uses node and npm from PATH")
    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED)
    fun testNpmInstallWithPreInstalledNodeJsToolchainFromPath(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    js { nodejs() }
                    sourceSets.jsMain.dependencies { implementation(npm("is-number", "7.0.0")) }
                }
                @Suppress("DEPRECATION")
                project.extensions.getByType(NpmExtension::class.java).command
                    .set(project.projectDir.resolve("mocked-bin/npm").absolutePath)
            }

            if (isTeamCityRun) {
                //TODO KT-92338 TeamCity agents have no pre-installed Node.js on PATH, so it cannot be detected
                buildAndFail(
                    ":kotlinNpmInstall",
                    "-Pkotlin.js.nodeJsToolchainMode=preinstalled",
                ) {
                    assertOutputContains(
                        "Cannot run 'node' to detect the pre-installed Node.js. " +
                                "Make sure Node.js is installed and available on the PATH."
                    )
                }
            } else {
                // `node` from PATH has no bundled npm-cli.js next to it, so `npm` from `legacyPackageManagerEnvironment`
                build(
                    ":kotlinNpmInstall",
                    "-Pkotlin.js.nodeJsToolchainMode=preinstalled",
                ) {
                    assertTasksSkipped(":kotlinNodeJsSetup")
                    assertTasksExecuted(":kotlinNpmInstall")
                    assertFileInProjectExists("build/js/node_modules/is-number/package.json")
                }
            }
        }
    }

    @DisplayName("KT-91711: npm install with the downloading Node.js toolchain provisions Node.js at execution time")
    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED)
    fun testNpmInstallProvisionsNodeJsAtExecutionTime(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    js { nodejs() }
                    sourceSets.jsMain.dependencies { implementation(npm("is-number", "7.0.0")) }
                }
            }

            // A fresh installation directory, so Node.js is downloaded by this build
            val installationDir = projectPath.resolve("nodejs-toolchains").toFile()

            build(
                ":kotlinNpmInstall",
                "-Pkotlin.js.nodeJsToolchainMode=download",
                "-Pkotlin.js.nodeJsToolchainInstallationDir=${installationDir.absolutePath}",
            ) {
                val lines = output.lines()
                val downloadLine = lines.indexOfFirst { it.startsWith("Downloading Node.js") }
                val firstTaskLine = lines.indexOfFirst { it.startsWith("> Task ") }
                assertTrue(downloadLine >= 0, "Expected Node.js to be downloaded")
                assertTrue(
                    firstTaskLine in 0..<downloadLine,
                    "Expected Node.js to be downloaded when tasks run, not when the configuration cache entry is stored",
                )
                assertTasksExecuted(":kotlinNpmInstall")
            }
        }
    }

    @DisplayName("KT-92513: Mocha tests with the downloading Node.js toolchain do not need Node.js on PATH")
    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED)
    @OptIn(EnvironmentalVariablesOverride::class)
    fun testMochaTestsWithDownloadingNodeJsToolchainWithoutHostNodeJs(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    js { nodejs() }
                    sourceSets.jsTest.dependencies { implementation(kotlin("test")) }
                }
            }
            kotlinSourcesDir("jsTest").createDirectories().resolve("SimpleTest.kt").writeText(
                """
                |import kotlin.test.Test
                |import kotlin.test.assertEquals
                |
                |class SimpleTest {
                |    @Test
                |    fun sum() = assertEquals(4, 2 + 2)
                |}
                |""".trimMargin()
            )

            build(
                ":jsNodeTest",
                "-Pkotlin.js.nodeJsToolchainMode=download",
                environmentVariables = EnvironmentalVariables { it.withPathWithoutNodeJs() },
            ) {
                assertTasksExecuted(":jsNodeTest")
            }
        }
    }

    @DisplayName("KT-92513: JS test tasks re-run when the requested Node.js version changes")
    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED)
    fun testJsTestTaskTracksRequestedNodeJsAsInput(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    js { nodejs() }
                    sourceSets.jsTest.dependencies { implementation(kotlin("test")) }
                }
                // Only the up-to-date check of the task is tested, so don't run the tests
                project.tasks.named("jsNodeTest") { task ->
                    task.doFirst { throw StopExecutionException() }
                }
            }
            kotlinSourcesDir("jsTest").createDirectories().resolve("SimpleTest.kt").writeText(
                """
                |import kotlin.test.Test
                |import kotlin.test.assertEquals
                |
                |class SimpleTest {
                |    @Test
                |    fun sum() = assertEquals(4, 2 + 2)
                |}
                """.trimMargin()
            )

            fun BuildResult.jsNodeTestOutcome() = tasks.single { it.path == ":jsNodeTest" }.outcome
            val toolchain = "-Pkotlin.js.nodeJsToolchainMode=download"

            build(":jsNodeTest", toolchain) {
                assertEquals(TaskOutcome.SUCCESS, jsNodeTestOutcome())
            }
            build(":jsNodeTest", toolchain) {
                assertEquals(TaskOutcome.UP_TO_DATE, jsNodeTestOutcome())
            }
            build(":jsNodeTest", toolchain, "-Pkotlin.defaultNodeJsVersion=22.12.0") {
                assertEquals(TaskOutcome.SUCCESS, jsNodeTestOutcome())
                assertEquals(
                    listOf("Value of input property 'nodeJsRequestInput\$kotlin_gradle_plugin_common.version.version' has changed for task ':jsNodeTest'"),
                    notUpToDateReasons(":jsNodeTest"),
                )
            }
        }
    }

    @DisplayName("KT-92513: D8 and Wasmtime test tasks stay up to date when the requested Node.js version changes")
    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED)
    @OptIn(ExperimentalWasmDsl::class)
    fun testTestTasksNotRunningOnNodeJsDoNotTrackRequestedNodeJs(gradleVersion: GradleVersion) {
        val testTasks = listOf(":wasmJsD8Test", ":wasmWasiWasmtimeTest")
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    wasmJs { d8() }
                    wasmWasi { wasmtime() }
                    sourceSets.commonTest.dependencies { implementation(kotlin("test")) }
                }
                // Only the up-to-date checks of the tasks are tested, so don't run the tests
                testTasks.forEach { testTask ->
                    project.tasks.named(testTask.removePrefix(":")) { task ->
                        task.doFirst { throw StopExecutionException() }
                    }
                }
            }
            kotlinSourcesDir("commonTest").createDirectories().resolve("SimpleTest.kt").writeText(
                """
                |import kotlin.test.Test
                |import kotlin.test.assertEquals
                |
                |class SimpleTest {
                |    @Test
                |    fun sum() = assertEquals(4, 2 + 2)
                |}
                |""".trimMargin()
            )

            fun BuildResult.testTaskOutcomes() = testTasks.associateWith { path -> tasks.single { it.path == path }.outcome }
            val toolchain = "-Pkotlin.js.nodeJsToolchainMode=download"

            build(*testTasks.toTypedArray(), toolchain) {
                assertEquals(testTasks.associateWith { TaskOutcome.SUCCESS }, testTaskOutcomes())
            }
            build(*testTasks.toTypedArray(), toolchain, "-Pkotlin.defaultNodeJsVersion=22.12.0") {
                assertEquals(testTasks.associateWith { TaskOutcome.UP_TO_DATE }, testTaskOutcomes())
            }
        }
    }

    @OptIn(EnvironmentalVariablesOverride::class)
    private fun testPackageManagerInstallWithDownloadingNodeJsToolchainWithoutHostNodeJs(
        gradleVersion: GradleVersion,
        useYarn: Boolean,
    ) {
        project(
            "empty",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(jsOptions = defaultBuildOptions.jsOptions?.copy(yarn = useYarn)),
        ) {
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    js { nodejs() }
                    sourceSets.jsMain.dependencies { implementation(npm("is-number", "7.0.0")) }
                }
            }

            build(
                ":kotlinNpmInstall",
                "-Pkotlin.js.nodeJsToolchainMode=download",
                environmentVariables = EnvironmentalVariables { it.withPathWithoutNodeJs() },
            ) {
                assertTasksSkipped(":kotlinNodeJsSetup")
                assertTasksExecuted(":kotlinNpmInstall")
            }
        }
    }
}

/**
 * The reasons Gradle logs at info level for running [taskPath] instead of considering it up to date.
 */
private fun BuildResult.notUpToDateReasons(taskPath: String): List<String> =
    output.lines()
        .dropWhile { it != "Task '$taskPath' is not up-to-date because:" }
        .drop(1)
        .takeWhile { it.startsWith("  ") }
        .map { it.trim() }

private fun Map<String, String>.withPathWithoutNodeJs(): Map<String, String> {
    // On Windows the variable is usually named `Path`, and the map returned by `System.getenv()` is case-sensitive
    val pathKey = keys.firstOrNull { it.equals("PATH", ignoreCase = true) } ?: return this
    val path = getValue(pathKey).split(File.pathSeparator)
        .filterNot { dir -> listOf("node", "node.exe", "npm", "npm.cmd").any { File(dir, it).exists() } }
        .joinToString(File.pathSeparator)
    return this + (pathKey to path)
}
