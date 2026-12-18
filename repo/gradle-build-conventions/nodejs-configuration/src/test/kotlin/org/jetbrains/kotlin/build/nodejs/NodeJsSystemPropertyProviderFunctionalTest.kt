/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.build.nodejs

import KotlinBuildProperties
import LazySystemPropertyProvider
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsToolchainService
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalNodeJsToolchainDsl::class)
class NodeJsSystemPropertyProviderFunctionalTest {

    @Test
    fun `extension uses legacy setup without a registered toolchain service`() {
        val projectDir = temporaryProject
        writeProject(projectDir, projectDir.resolve("node-provisioned.txt"), configureNodeJsExtension = true)

        val result = runBuild(projectDir, "verifyNodeJsExtension")

        assertEquals(TaskOutcome.SUCCESS, result.task(":verifyNodeJsExtension")?.outcome)
    }

    @Test
    fun `extension uses registered toolchain service`() {
        val projectDir = temporaryProject
        writeProject(
            projectDir,
            projectDir.resolve("node-provisioned.txt"),
            configureNodeJsExtension = true,
            registerExtensionToolchainService = true,
        )

        val result = runBuild(projectDir, "verifyNodeJsExtension")

        assertEquals(TaskOutcome.SUCCESS, result.task(":verifyNodeJsExtension")?.outcome)
    }

    @Test
    fun `configuration cache is reused after provisioning Node`() {
        val projectDir = temporaryProject
        val markerFile = projectDir.resolve("node-provisioned.txt")
        writeProject(projectDir, markerFile)

        assertFalse(markerFile.toFile().exists())
        val firstRun = runBuild(projectDir, "run", "--configuration-cache")
        assertTrue(firstRun.output.contains("Configuration cache entry stored"), firstRun.output)
        assertTrue(firstRun.output.contains("node.path=fake-node"), firstRun.output)
        assertTrue(markerFile.toFile().readText().startsWith("24.2.0|"))

        val dryRun = runBuild(projectDir, "run", "--dry-run", "--configuration-cache")
        assertTrue(dryRun.output.contains("Configuration cache entry reused"), dryRun.output)

        val secondRun = runBuild(projectDir, "run", "--configuration-cache")
        assertTrue(secondRun.output.contains("Configuration cache entry reused"), secondRun.output)
        assertTrue(secondRun.output.contains("node.path=fake-node"), secondRun.output)
    }

    @Test
    fun `requested version and platform are task inputs`() {
        val projectDir = temporaryProject
        writeProject(projectDir, projectDir.resolve("node-provisioned.txt"))

        fun runTrackedTask(version: String, platform: String) = runBuild(
            projectDir, "trackedNodeTest", "--configuration-cache", "-PnodeVersion=$version", "-PnodePlatform=$platform"
        )

        assertEquals(TaskOutcome.SUCCESS, runTrackedTask("24.2.0", "linux").task(":trackedNodeTest")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, runTrackedTask("24.2.0", "linux").task(":trackedNodeTest")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, runTrackedTask("24.3.0", "linux").task(":trackedNodeTest")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, runTrackedTask("24.3.0", "darwin").task(":trackedNodeTest")?.outcome)
    }

    @Test
    fun `toolchain reported version and platform are task inputs`() {
        val projectDir = temporaryProject
        writeProject(projectDir, projectDir.resolve("node-provisioned.txt"))
        fun runTrackedTask() = runBuild(
            projectDir, "trackedNodeTest", "--configuration-cache", "-PnodeVersion=24.2.0", "-PnodePlatform=linux"
        )

        assertEquals(TaskOutcome.SUCCESS, runTrackedTask().task(":trackedNodeTest")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, runTrackedTask().task(":trackedNodeTest")?.outcome)
        projectDir.resolve("reported-version.txt").toFile().writeText("24.3.0")
        val changedVersionRun = runTrackedTask()
        assertTrue(changedVersionRun.output.contains("Configuration cache entry reused"), changedVersionRun.output)
        assertEquals(TaskOutcome.SUCCESS, changedVersionRun.task(":trackedNodeTest")?.outcome)
        projectDir.resolve("reported-os.txt").toFile().writeText("darwin")
        val changedPlatformRun = runTrackedTask()
        assertTrue(changedPlatformRun.output.contains("Configuration cache entry reused"), changedPlatformRun.output)
        assertEquals(TaskOutcome.SUCCESS, changedPlatformRun.task(":trackedNodeTest")?.outcome)
    }

    @Test
    fun `missing executable fails with a useful message`() {
        val projectDir = temporaryProject
        writeProject(projectDir, projectDir.resolve("node-provisioned.txt"))

        val result = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withArguments("run", "--configuration-cache", "-PmissingExecutable=true")
            .buildAndFail()
        assertTrue(result.output.contains("Node.js executable should be provisioned by the toolchain service"), result.output)
    }

    private fun writeProject(
        projectDir: Path,
        markerFile: Path,
        configureNodeJsExtension: Boolean = false,
        registerExtensionToolchainService: Boolean = false,
    ) {
        val classpath = listOf(
            NodeJsSystemPropertyProvider::class.java,
            NodeJsExtension::class.java,
            KotlinBuildProperties::class.java,
            LazySystemPropertyProvider::class.java,
            org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin::class.java,
            NodeJsToolchainService::class.java,
            RecordingNodeJsToolchainService::class.java,
        ).map { type -> File(type.protectionDomain.codeSource.location.toURI()).absolutePath }
            .distinct()
            .joinToString(",\n") { path -> "'${path.replace("\\", "\\\\").replace("'", "\\'")}'" }
        val testClasspath = listOf(
            "org.junit.jupiter.api.Test",
            "org.junit.jupiter.engine.JupiterTestEngine",
            "org.junit.platform.commons.JUnitException",
            "org.junit.platform.engine.TestEngine",
            "org.junit.platform.launcher.Launcher",
            "org.opentest4j.TestAbortedException",
        ).map { name -> File(javaClass.classLoader.loadClass(name).protectionDomain.codeSource.location.toURI()).absolutePath }
            .distinct()
            .joinToString(",\n") { path -> "'${path.replace("\\", "\\\\").replace("'", "\\'")}'" }
        val markerPath = markerFile.toAbsolutePath().toString().replace("\\", "\\\\").replace("'", "\\'")
        val extensionService = if (registerExtensionToolchainService) {
            """
                def serviceType = org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsToolchainService
                def extensionServiceName = "${'$'}{serviceType.name}_${'$'}{serviceType.classLoader.hashCode()}"
                gradle.sharedServices.registerIfAbsent(
                    extensionServiceName,
                    org.jetbrains.kotlin.build.nodejs.RecordingNodeJsToolchainService
                ) {
                    parameters.markerPath.set('$markerPath')
                    parameters.missingExecutable.set(false)
                }
            """.trimIndent()
        } else {
            ""
        }
        val extensionSetup = if (configureNodeJsExtension) {
            val expectedProviderClass = if (registerExtensionToolchainService) {
                "org.jetbrains.kotlin.build.nodejs.NodeJsSystemPropertyProvider"
            } else {
                "LazySystemPropertyProvider"
            }
            """
                project.pluginManager.apply(org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin)
                def nodeJsEnvSpec = project.extensions.getByName('kotlinNodeJsSpec')
                def nodeJsExtension = project.extensions.create(
                    'nodeJsExtension',
                    org.jetbrains.kotlin.build.nodejs.NodeJsExtension,
                    project, nodeJsEnvSpec, 'node.path', 'nodejs.lts'
                )
                tasks.register('configureNodeJsExtension', Test) {
                    nodeJsExtension.setupNodeJs(delegate, '24.2.0')
                }
                tasks.register('verifyNodeJsExtension') {
                    doLast {
                        def argumentProviders = tasks.named('configureNodeJsExtension', Test).get().jvmArgumentProviders
                        assert argumentProviders.any { it.class.name.startsWith('$expectedProviderClass') }
                    }
                }
            """.trimIndent()
        } else {
            ""
        }

        projectDir.resolve("settings.gradle").toFile().writeText("rootProject.name = 'nodejs-configuration-cache-test'\n")
        projectDir.resolve("build.gradle").toFile().writeText(
            """
                buildscript {
                    dependencies {
                        classpath files(
                            $classpath
                        )
                    }
                }

                plugins {
                    id 'java'
                }

                dependencies {
                    testImplementation files($testClasspath)
                }

                def nodeJsService = gradle.sharedServices.registerIfAbsent(
                    'recordingNodeJs',
                    org.jetbrains.kotlin.build.nodejs.RecordingNodeJsToolchainService
                ) {
                    parameters.markerPath.set('$markerPath')
                    parameters.missingExecutable.set(providers.gradleProperty('missingExecutable').map { it.toBoolean() }.orElse(false))
                }

                $extensionService
                $extensionSetup

                tasks.withType(Test).configureEach {
                    useJUnitPlatform()
                    testLogging.showStandardStreams = true
                }

                tasks.register('run', Test) {
                    testClassesDirs = sourceSets.test.output.classesDirs
                    classpath = sourceSets.test.runtimeClasspath
                    outputs.upToDateWhen { false }
                    org.jetbrains.kotlin.build.nodejs.NodeJsSystemPropertyProviderKt.addNodeJsSystemProperty(
                        delegate, nodeJsService, '24.2.0', 'node.path'
                    )
                }

                tasks.register('trackedNodeTest', Test) {
                    usesService(nodeJsService)

                    def nodeJsRequest = objects.newInstance(org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsRequest)
                    nodeJsRequest.version(providers.gradleProperty('nodeVersion').get())
                    nodeJsRequest.platform.set(new org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.BuildPlatform(
                        providers.gradleProperty('nodePlatform').get(), 'x64'
                    ))

                    def argumentProvider = objects.newInstance(org.jetbrains.kotlin.build.nodejs.NodeJsSystemPropertyProvider)
                    argumentProvider.property.set('node.path')
                    argumentProvider.nodeJsRequest.set(nodeJsRequest)
                    argumentProvider.nodeJsToolchainService.set(nodeJsService)
                    jvmArgumentProviders.add(argumentProvider)

                    testClassesDirs = sourceSets.test.output.classesDirs
                    classpath = sourceSets.test.runtimeClasspath
                }
            """.trimIndent()
        )
        val sourceDir = projectDir.resolve("src/test/java").toFile().apply { mkdirs() }
        sourceDir.resolve("NodeTest.java").writeText(
            """
                public class NodeTest {
                    @org.junit.jupiter.api.Test
                    public void nodePathIsAvailable() {
                        System.out.println("node.path=" + System.getProperty("node.path"));
                        if (!"fake-node".equals(System.getProperty("node.path"))) throw new AssertionError("Node path not supplied");
                    }
                }
            """.trimIndent()
        )
    }

    private fun runBuild(projectDir: Path, vararg arguments: String) =
        GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withArguments(*arguments)
            .build()

    @TempDir
    lateinit var temporaryProject: Path
}
