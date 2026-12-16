/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNodeJsToolchainDsl::class, ExperimentalWasmDsl::class)

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.internal.tasks.testing.TestExecutionSpec
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsExecutable
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsRequest
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsToolchainService
import org.jetbrains.kotlin.gradle.targets.js.RequiredKotlinJsDependency
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTestFramework
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinWasmD8
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinWasmNode
import org.jetbrains.kotlin.gradle.targets.js.testing.karma.KotlinKarma
import org.jetbrains.kotlin.gradle.targets.js.testing.mocha.KotlinMocha
import org.jetbrains.kotlin.gradle.targets.js.testing.playwright.KotlinPlaywrightJsTestFramework
import org.jetbrains.kotlin.gradle.targets.wasm.testing.KotlinWasmtime
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.DisabledNodeJsToolchainServiceImpl
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.nodeJsServiceName
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.registerNodeJsToolchainServiceIfAbsent
import org.jetbrains.kotlin.gradle.testing.js.KgpTestFramework
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.utils.newInstance
import org.jetbrains.kotlin.gradle.utils.processes.ProcessLaunchOptions
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import javax.inject.Inject
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Checks which executable each [KotlinJsTest] runs its tests with.
 *
 * Only test frameworks that run on Node.js may use the Node.js provisioned by the toolchain.
 * Other frameworks, like D8 and Wasmtime, and custom frameworks must keep their own executable.
 */
class KotlinJsTestExecutableTest {

    @TestFactory
    fun `with the toolchain disabled, every framework runs with its own executable`(): List<DynamicTest> =
        testForEachFramework { framework ->
            val task = jsTestTask(toolchainEnabled = false)
            assertIs<DisabledNodeJsToolchainServiceImpl>(task.project.registeredService())
            task.testFramework = framework.create(task)
            assertEquals(framework.frameworkClassName, task.testFramework!!.javaClass.name, "Class created for $framework")

            assertEquals(task.testFramework!!.executable.get(), task.resolveTestExecutable(), "Executable of $framework")
        }

    @TestFactory
    fun `with the toolchain enabled, only frameworks that run on NodeJS use the NodeJS from the toolchain`(): List<DynamicTest> =
        testForEachFramework { framework ->
            val task = jsTestTask(toolchainEnabled = true)
            val service = assertIs<FakeNodeJsToolchainService>(task.project.registeredService())
            task.testFramework = framework.create(task)

            val executable = task.resolveTestExecutable()

            if (framework.runsOnNodeJs) {
                assertEquals(FakeNodeJsToolchainService.EXECUTABLE, executable, "Executable of $framework")
            } else {
                assertEquals(task.testFramework!!.executable.get(), executable, "Executable of $framework")
                assertEquals(emptyList(), service.requests, "Node.js requests of $framework")
            }
        }

    @Test
    fun `with the toolchain enabled, a custom framework runs with its own executable`() {
        val task = jsTestTask(toolchainEnabled = true)
        val service = assertIs<FakeNodeJsToolchainService>(task.project.registeredService())
        task.testFramework = CustomTestFramework(task)

        assertEquals("/custom/test/runner", task.resolveTestExecutable())
        assertEquals(emptyList(), service.requests)
    }

    private fun testForEachFramework(test: (KgpTestFramework) -> Unit): List<DynamicTest> =
        KgpTestFramework.entries.map { framework -> dynamicTest(framework.name) { test(framework) } }


    companion object {
        private fun jsTestTask(toolchainEnabled: Boolean): KotlinJsTest {
            val project = buildProjectWithMPP(
                preApplyCode = {
                    if (toolchainEnabled) {
                        registerNodeJsToolchainServiceIfAbsent(gradle, FakeNodeJsToolchainService::class.java) {}
                    }
                }
            ) {
                multiplatformExtension.js { nodejs() }
            }
            project.evaluate()
            return project.tasks.getByName("jsNodeTest") as KotlinJsTest
        }

        private fun Project.registeredService(): NodeJsToolchainService<*> = gradle.sharedServices.registrations
            .getByName(nodeJsServiceName)
            .service
            .get() as NodeJsToolchainService<*>
    }
}

/**
 * Creates this framework for [task].
 *
 * This is here and not in [KgpTestFramework], because most framework constructors are internal to the Kotlin Gradle Plugin.
 */
private fun KgpTestFramework.create(task: KotlinJsTest): KotlinJsTestFramework =
    when (this) {
        KgpTestFramework.MOCHA ->
            KotlinMocha(
                compilation = task.compilation,
                basePath = task.path,
            )
        KgpTestFramework.KARMA ->
            KotlinKarma(
                compilation = task.compilation,
                basePath = task.path,
                objects = task.project.objects,
            )
        KgpTestFramework.PLAYWRIGHT ->
            KotlinPlaywrightJsTestFramework(
                compilation = task.compilation,
                frameworkTaskInputs = task.project.objects.newInstance(),
                objects = task.project.objects,
            )
        KgpTestFramework.WASM_NODE ->
            KotlinWasmNode(kotlinJsTest = task)
        KgpTestFramework.WASM_D8 ->
            KotlinWasmD8(kotlinJsTest = task)
        KgpTestFramework.WASMTIME ->
            KotlinWasmtime(kotlinJsTest = task)
    }

private val KgpTestFramework.runsOnNodeJs: Boolean
    get() = when (this) {
        KgpTestFramework.MOCHA -> true
        KgpTestFramework.KARMA -> true
        KgpTestFramework.PLAYWRIGHT -> true
        KgpTestFramework.WASM_NODE -> true
        KgpTestFramework.WASM_D8 -> false
        KgpTestFramework.WASMTIME -> false
    }

/**
 * A test framework of a user, which runs the tests with its own executable.
 */
private class CustomTestFramework(task: KotlinJsTest) : KotlinJsTestFramework {
    override val settingsState: String = "custom"
    override val compilation: KotlinJsIrCompilation = task.compilation
    override val requiredNpmDependencies: Set<RequiredKotlinJsDependency> = emptySet()
    override val workingDir: Provider<Directory> = task.project.layout.buildDirectory
    override val executable: Provider<String> = task.project.provider { "/custom/test/runner" }

    override fun createTestExecutionSpec(
        task: KotlinJsTest,
        launchOpts: ProcessLaunchOptions,
        nodeJsArgs: MutableList<String>,
        debug: Boolean,
    ): TestExecutionSpec = error("Not used")
}

/**
 * Provisions [EXECUTABLE] for every request, and records the requests.
 */
private abstract class FakeNodeJsToolchainService : NodeJsToolchainService<NodeJsToolchainService.Parameters> {

    @get:Inject
    abstract val objects: ObjectFactory

    @get:Inject
    abstract val providers: ProviderFactory

    val requests = mutableListOf<NodeJsRequest>()

    override fun request(nodeJsRequest: NodeJsRequest): Provider<NodeJsExecutable> {
        requests.add(nodeJsRequest)
        return providers.provider {
            objects.newInstance<NodeJsExecutable>().apply { executable.set(EXECUTABLE) }
        }
    }

    companion object {
        const val EXECUTABLE = "/fake/toolchain/node"
    }
}
