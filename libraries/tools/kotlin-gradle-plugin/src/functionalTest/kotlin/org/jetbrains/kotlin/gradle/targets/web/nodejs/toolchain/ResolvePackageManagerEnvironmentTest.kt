/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNodeJsToolchainDsl::class)
@file:Suppress("UsagesOfObsoleteApi")

package org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain

import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.*
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinDiagnosticsException
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ToolingDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.createAnExceptionForFatalDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.setupKotlinToolingDiagnosticsParameters
import org.jetbrains.kotlin.gradle.plugin.diagnostics.toolingDiagnosticsContext
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootExtension
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin
import org.jetbrains.kotlin.gradle.targets.js.nodejs.PackageManagerEnvironment
import org.jetbrains.kotlin.gradle.targets.js.npm.BaseNpmExtension
import org.jetbrains.kotlin.gradle.targets.js.npm.NodeJsEnvironment
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmEnvironment
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnEnvironment
import org.jetbrains.kotlin.gradle.targets.web.nodejs.packageManagerEnvironment
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import org.jetbrains.kotlin.gradle.utils.newInstance
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame

class ResolvePackageManagerEnvironmentTest {

    @TempDir
    lateinit var tempDir: File

    private val linux = BuildPlatform("linux", "x64")

    private val nodeDir: File get() = tempDir.resolve("node-v24.0.0-linux-x64")
    private val bundledNpmCli: File get() = nodeDir.resolve("lib/node_modules/npm/bin/npm-cli.js")

    private class JsProject(val project: Project) {
        val nodeJsRoot: NodeJsRootExtension = NodeJsRootPlugin.apply(project)
        val nodeJs: NodeJsEnvSpec = NodeJsPlugin.apply(project)

        val legacyNodeExecutable: String get() = nodeJs.env.get().executable
        val legacyPackageManagerEnv get() = nodeJsRoot.packageManagerExtension.get().environment

        val nodeJsRequest: Provider<NodeJsRequest> = project.provider {
            project.objects.newInstance<NodeJsRequest>().apply {
                version("24.0.0")
                platform.set(BuildPlatform("linux", "x64"))
            }
        }

        fun resolve(service: NodeJsToolchainService<*>): Pair<NodeJsEnvironment, PackageManagerEnvironment> {
            val facade = project.objects.newInstance<NodeJsInstallation>().apply {
                nodeJsToolchainService.set(service)
                nodeJsRequest.set(this@JsProject.nodeJsRequest)
                if (service.isNodeJsToolchainDisabled()) legacyNodeJsExecutable.set(nodeJs.executable)
                setupKotlinToolingDiagnosticsParameters(project)
            }
            val nodeJsEnv = NodeJsEnvironment(
                nodeJsRoot.rootPackageDirectory,
                facade.nodeJsExecutable.get(),
                nodeJsRoot.packageManagerExtension.get().packageManager,
            )
            return nodeJsEnv to packageManagerEnvironment(legacyPackageManagerEnv, facade.bundledNpmCliFile.orNull)
        }

        fun fatalDiagnosticException(diagnostic: ToolingDiagnostic): KotlinDiagnosticsException =
            diagnostic.createAnExceptionForFatalDiagnostic(project.toolingDiagnosticsContext.renderingOptions)
    }

    private fun jsProject(yarn: Boolean = false): JsProject {
        val project = buildProjectWithMPP(
            preApplyCode = {
                propertiesExtension.set("kotlin.js.yarn", yarn.toString())
            }
        ) {
            multiplatformExtension.js { nodejs() }
        }
        project.evaluate()
        return JsProject(project).apply {
            (nodeJsRoot.packageManagerExtension.get() as? BaseNpmExtension)?.apply {
                ignoreScripts.set(false)
                override("is-number", "7.0.0")
            }
        }
    }

    /**
     * Provisions [executable], and records the requests it gets.
     */
    private inner class NodeJsToolchainMockService(
        private val project: Project,
        private val executable: String?,
    ) : NodeJsToolchainService<NodeJsToolchainService.Parameters> {
        val requests = mutableListOf<NodeJsRequest>()

        override fun getParameters(): NodeJsToolchainService.Parameters = error("Not used")

        override fun request(nodeJsRequest: NodeJsRequest): Provider<NodeJsExecutable> {
            requests.add(nodeJsRequest)
            return project.provider {
                project.objects.newInstance<NodeJsExecutable>().apply {
                    executable.set(this@NodeJsToolchainMockService.executable)
                    version.set(nodeJsRequest.version)
                    platform.set(linux)
                }
            }
        }
    }

    /**
     * Creates the layout of the official Node.js distribution, and returns its node executable.
     */
    private fun nodeJsDistribution(withNpm: Boolean): File {
        if (withNpm) bundledNpmCli.apply { parentFile.mkdirs(); createNewFile() }
        return nodeDir.resolve("bin/node").apply { parentFile.mkdirs(); createNewFile() }
    }

    private fun JsProject.assertNodeJsEnvironment(expectedNodeExecutable: String, actual: NodeJsEnvironment) {
        assertEquals(expectedNodeExecutable, actual.nodeExecutable)
        assertEquals(nodeJsRoot.rootPackageDirectory.get(), actual.rootPackageDir.get())
        assertSame(nodeJsRoot.packageManagerExtension.get().packageManager, actual.packageManager)
    }

    @Test
    fun `disabled toolchain returns the legacy environment`() {
        val js = jsProject()
        val service = DisabledNodeJsToolchainServiceImpl.registerIfAbsent(js.project.gradle).get()

        val (nodeJsEnv, packageManagerEnv) = js.resolve(service)

        js.assertNodeJsEnvironment(js.legacyNodeExecutable, nodeJsEnv)
        assertSame(js.legacyPackageManagerEnv, packageManagerEnv)
    }

    @Test
    fun `npm bundled with the provisioned node js is used`() {
        val js = jsProject()
        val node = nodeJsDistribution(withNpm = true)
        val service = NodeJsToolchainMockService(js.project, node.absolutePath)

        val (nodeJsEnv, packageManagerEnv) = js.resolve(service)

        js.assertNodeJsEnvironment(node.absolutePath, nodeJsEnv)
        val legacyNpmEnv = assertIs<NpmEnvironment>(js.legacyPackageManagerEnv)
        assertEquals(
            NpmEnvironment(
                executable = bundledNpmCli.absolutePath,
                ignoreScripts = false,
                standalone = false,
                overrides = legacyNpmEnv.overrides,
            ),
            packageManagerEnv,
            "Expected npm-cli.js to be run by the provisioned node, keeping ignoreScripts and overrides",
        )
        assertEquals(listOf("is-number"), legacyNpmEnv.overrides.map { it.path })
        assertEquals(
            listOf(
                // expect two calls to the "service" when  with the same node.js version
                NodeJsVersion("24.0.0"), // when nodeJsEnv is built
                NodeJsVersion("24.0.0"), // when packageManagerEnv is built
            ), service.requests.map { it.version.get() })
    }

    @Test
    fun `npm from PATH is used when the provisioned node js is from PATH`() {
        val js = jsProject()
        val service = NodeJsToolchainMockService(js.project, "node")

        val (nodeJsEnv, packageManagerEnv) = js.resolve(service)

        js.assertNodeJsEnvironment("node", nodeJsEnv)
        assertSame(js.legacyPackageManagerEnv, packageManagerEnv)
    }

    @Test
    fun `npm from PATH is used when the provisioned node js does not bundle npm`() {
        val js = jsProject()
        val node = nodeJsDistribution(withNpm = false)
        val service = NodeJsToolchainMockService(js.project, node.absolutePath)

        val (nodeJsEnv, packageManagerEnv) = js.resolve(service)

        js.assertNodeJsEnvironment(node.absolutePath, nodeJsEnv)
        assertSame(js.legacyPackageManagerEnv, packageManagerEnv)
    }

    @Test
    fun `yarn environment is kept, and run by the provisioned node js`() {
        val js = jsProject(yarn = true)
        val node = nodeJsDistribution(withNpm = true)
        val service = NodeJsToolchainMockService(js.project, node.absolutePath)

        val (nodeJsEnv, packageManagerEnv) = js.resolve(service)

        js.assertNodeJsEnvironment(node.absolutePath, nodeJsEnv)
        assertIs<YarnEnvironment>(packageManagerEnv)
        assertSame(js.legacyPackageManagerEnv, packageManagerEnv)
    }

    @Test
    fun `reports a diagnostic when the toolchain does not provision a node js executable`() {
        val js = jsProject()
        val service = NodeJsToolchainMockService(js.project, executable = null)

        val exception = assertFailsWith<KotlinDiagnosticsException> { js.resolve(service) }

        assertEquals(js.fatalDiagnosticException(KotlinToolingDiagnostics.NodeJsExecutableNotProvisioned()).message, exception.message)
    }
}
