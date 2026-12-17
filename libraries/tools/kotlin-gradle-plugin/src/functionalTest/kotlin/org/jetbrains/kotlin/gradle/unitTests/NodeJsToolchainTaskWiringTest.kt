/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNodeJsToolchainDsl::class)

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsToolchainService
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsVersion
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsExec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinNpmInstallTask
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinToolingSetupTask
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.RootPackageJsonTask
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest
import org.jetbrains.kotlin.gradle.targets.js.testing.WebpackBundleKotlinJsTests
import org.jetbrains.kotlin.gradle.targets.js.testing.mocha.KotlinMocha
import org.jetbrains.kotlin.gradle.targets.js.testing.playwright.KotlinPlaywrightJsTestFramework
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.*
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import org.jetbrains.kotlin.internal.KgpBuildConstants
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import kotlin.test.*
import java.io.File

class NodeJsToolchainTaskWiringTest {

    @TempDir
    lateinit var tempDir: File

    private fun buildJsBrowserProject(preApplyCode: Project.() -> Unit = {}): Project {
        val project = buildProjectWithMPP(preApplyCode = preApplyCode) {
            with(multiplatformExtension) {
                js {
                    browser()
                    binaries.executable()
                }
            }
        }
        project.evaluate()
        return project
    }

    private fun Project.registeredService(): NodeJsToolchainService<*> = gradle.sharedServices.registrations
        .getByName(nodeJsServiceName)
        .service
        .get() as NodeJsToolchainService<*>

    @Test
    fun `default node js request uses the default version and the build platform`() {
        val request = buildProject().requestDefaultNodeJs().get()

        assertEquals(KgpBuildConstants.DEFAULT_NODE_JS_VERSION, request.version.get().version)
        assertTrue(request.platform.isPresent, "Expected the platform to default to the build platform")
    }

    @Test
    fun `webpack tasks use the node js toolchain service and request node js`() {
        val project = buildJsBrowserProject()

        val webpackTasks = project.tasks.withType(KotlinWebpack::class.java).toList()
        assertTrue(webpackTasks.isNotEmpty(), "Expected at least one KotlinWebpack task")
        webpackTasks.forEach { task ->
            assertTrue(task.nodeJsInstallation.nodeJsToolchainService.isPresent, "Expected ${task.name} to have the toolchain service")
            assertEquals(KgpBuildConstants.DEFAULT_NODE_JS_VERSION, task.nodeJsInstallation.nodeJsRequest.get().version.get().version)
        }
    }

    @Test
    fun `webpack bundle task for js tests uses the node js toolchain service`() {
        val project = buildProjectWithMPP {
            with(multiplatformExtension) {
                js {
                    browser {
                        test.apply { chromium() }
                    }
                }
            }
        }
        project.evaluate()

        val task = project.tasks.withType(WebpackBundleKotlinJsTests::class.java).singleOrNull()
        assertNotNull(task, "Expected the bundle task to be registered once a browser runner is declared")
        assertTrue(task.nodeJsInstallation.nodeJsToolchainService.isPresent)
    }

    @Test
    fun `node js exec does not resolve the executable at configuration time`() {
        val project = buildProjectWithMPP(
            preApplyCode = {
                propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_JS_NODEJS_TOOLCHAIN_MODE, "download")
            }
        ) {
            with(multiplatformExtension) {
                js {
                    nodejs()
                    binaries.executable()
                }
            }
        }
        project.evaluate()
        assertIs<DefaultNodeJsToolchainServiceImpl>(project.registeredService())

        val tasks = project.tasks.withType(NodeJsExec::class.java).toList()
        assertTrue(tasks.isNotEmpty(), "Expected at least one NodeJsExec task")
        tasks.forEach { task ->
            assertNull(task.executable, "Expected ${task.name} to resolve Node.js only at execution time")
            assertTrue(
                !task.nodeJsInstallation.legacyNodeJsExecutable.isPresent,
                "Expected no legacy executable when the toolchain is enabled",
            )
            assertEquals(KgpBuildConstants.DEFAULT_NODE_JS_VERSION, task.nodeJsInstallation.nodeJsRequest.get().version.get().version)
        }
    }

    @Test
    fun `npm install and tooling setup tasks use the node js toolchain service`() {
        val project = buildProjectWithMPP(
            preApplyCode = {
                propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_JS_NODEJS_TOOLCHAIN_MODE, "download")
            }
        ) {
            with(multiplatformExtension) {
                js { nodejs() }
                wasmJs { nodejs() }
            }
        }
        project.evaluate()
        assertIs<DefaultNodeJsToolchainServiceImpl>(project.registeredService())

        val npmInstallTasks = project.tasks.withType(KotlinNpmInstallTask::class.java).toList()
        val toolingSetupTasks = project.tasks.withType(KotlinToolingSetupTask::class.java).toList()
        assertTrue(npmInstallTasks.isNotEmpty(), "Expected at least one KotlinNpmInstallTask")
        assertTrue(toolingSetupTasks.isNotEmpty(), "Expected at least one KotlinToolingSetupTask")

        npmInstallTasks.forEach { task ->
            assertIs<DefaultNodeJsToolchainServiceImpl>(
                task.nodeJsInstallation.get().nodeJsToolchainService.get(),
                "Expected ${task.name} to use the toolchain",
            )
            assertEquals(KgpBuildConstants.DEFAULT_NODE_JS_VERSION, task.nodeJsInstallation.get().nodeJsRequest.get().version.get().version)
        }
        toolingSetupTasks.forEach { task ->
            assertIs<DefaultNodeJsToolchainServiceImpl>(
                task.nodeJsInstallation.get().nodeJsToolchainService.get(),
                "Expected ${task.name} to use the toolchain",
            )
            assertEquals(KgpBuildConstants.DEFAULT_NODE_JS_VERSION, task.nodeJsInstallation.get().nodeJsRequest.get().version.get().version)
        }

        val rootPackageJsonTasks = project.tasks.withType(RootPackageJsonTask::class.java).toList()
        assertTrue(rootPackageJsonTasks.isNotEmpty(), "Expected at least one RootPackageJsonTask")
        rootPackageJsonTasks.forEach { task ->
            assertIs<DefaultNodeJsToolchainServiceImpl>(
                task.nodeJsInstallation.get().nodeJsToolchainService.get(),
                "Expected ${task.name} to use the toolchain",
            )
        }
    }

    @Test
    fun `node js exec keeps a custom executable`() {
        val project = buildProjectWithMPP(
            preApplyCode = {
                propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_JS_NODEJS_TOOLCHAIN_MODE, "download")
            }
        ) {
            with(multiplatformExtension) {
                js {
                    nodejs()
                    binaries.executable()
                }
            }
        }
        project.evaluate()
        assertIs<DefaultNodeJsToolchainServiceImpl>(project.registeredService())

        val task = project.tasks.withType(NodeJsExec::class.java).first()
        task.executable = "/custom/node"
        task.resolveExecutableIfNotCustomized()

        assertEquals("/custom/node", task.executable)
    }

    @Test
    fun `playwright framework resolves the legacy executable when the toolchain is disabled`() {
        val project = buildProjectWithMPP {
            with(multiplatformExtension) {
                js {
                    browser {
                        test.apply { chromium() }
                    }
                }
            }
        }
        project.evaluate()
        assertIs<DisabledNodeJsToolchainServiceImpl>(project.registeredService())

        val framework = assertIs<KotlinPlaywrightJsTestFramework>(
            (project.tasks.getByName("jsBrowserTest") as KotlinJsTest).testFramework
        )
        assertTrue(framework.executable.get().isNotBlank(), "Expected the legacy executable to be resolved")
    }

    @Test
    fun `disabled toolchain resolves the legacy executable`() {
        // node.js toolchain is disabled by default
        val project = buildProjectWithMPP {
            with(multiplatformExtension) {
                js { nodejs() }
            }
            project.plugins.withType(NodeJsPlugin::class.java) {
                with(project.extensions.getByType(NodeJsEnvSpec::class.java)) {
                    download.set(false)
                    command.set("/legacy/node")
                }
            }
        }
        project.evaluate()
        assertIs<DisabledNodeJsToolchainServiceImpl>(project.registeredService())

        val framework = assertIs<KotlinMocha>((project.tasks.getByName("jsNodeTest") as KotlinJsTest).testFramework)

        assertEquals("/legacy/node", framework.executable.get())
    }

    @Test
    fun `legacy executable is empty when the toolchain is enabled`() {
        val project = buildProjectWithMPP(
            preApplyCode = {
                propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_JS_NODEJS_TOOLCHAIN_MODE, "download")
            }
        ) {
            with(multiplatformExtension) {
                js {
                    nodejs()
                    binaries.executable()
                }
            }
        }
        project.evaluate()
        assertIs<DefaultNodeJsToolchainServiceImpl>(project.registeredService())
        project.tasks.withType(NodeJsExec::class.java).forEach { task ->
            val legacyExecutable = task.nodeJsInstallation.legacyNodeJsExecutable
            assertTrue(!legacyExecutable.isPresent, "Expected no legacy executable when the toolchain service is enabled")
        }
    }

    @Test
    fun `KT-92513 mocha framework runs the executable provisioned by the node js toolchain`() {
        val installationsDir = tempDir.resolve("nodejs-installations")
        val project = buildProjectWithMPP(
            preApplyCode = {
                propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_JS_NODEJS_TOOLCHAIN_MODE, "download")
                propertiesExtension.set(
                    PropertiesProvider.PropertyNames.KOTLIN_JS_NODEJS_TOOLCHAIN_INSTALLATION_DIR,
                    installationsDir.absolutePath,
                )
            }
        ) {
            with(multiplatformExtension) {
                js { nodejs() }
            }
        }
        project.evaluate()
        assertIs<DefaultNodeJsToolchainServiceImpl>(project.registeredService())

        val mockNodeJsExecutable = project.mockNodeJsToolchainProvisioning(installationsDir)

        val framework = assertIs<KotlinMocha>((project.tasks.getByName("jsNodeTest") as KotlinJsTest).testFramework)
        assertIs<NodeJsInstallation>(framework.frameworkTaskInputs)
        assertEquals(mockNodeJsExecutable.absolutePath, framework.executable.get())
    }

    private fun Project.mockNodeJsToolchainProvisioning(installationsDir: File): File {
        val platform = project.providers.detectBuildPlatform().get()
        val installationDir = installationsDir.resolve(
            nodeJsDistributionName(NodeJsVersion(KgpBuildConstants.DEFAULT_NODE_JS_VERSION), platform)
        )
        val installedNodeJs = nodeJsExecutableFile(installationDir, platform).apply {
            parentFile.mkdirs()
            createNewFile()
        }

        return installedNodeJs
    }
}
