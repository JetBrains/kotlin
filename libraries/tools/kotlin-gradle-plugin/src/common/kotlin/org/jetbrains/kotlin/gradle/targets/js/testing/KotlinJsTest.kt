/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.testing

import org.gradle.api.Action
import org.gradle.api.file.FileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.internal.tasks.testing.TestExecuter
import org.gradle.api.internal.tasks.testing.TestExecutionSpec
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.*
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import org.gradle.work.NormalizeLineEndings
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsRequest
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.targets.js.RequiredKotlinJsDependency
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.npm.RequiresNpmDependenciesTask
import org.jetbrains.kotlin.gradle.targets.js.testing.karma.KotlinKarma
import org.jetbrains.kotlin.gradle.targets.js.testing.mocha.KotlinMocha
import org.jetbrains.kotlin.gradle.targets.js.testing.playwright.KotlinPlaywrightJsTestFramework
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.UsesNodeJsToolchainService
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.requestDefaultNodeJs
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.resolveNodeJsExecutable
import org.jetbrains.kotlin.gradle.tasks.KotlinTest
import org.jetbrains.kotlin.gradle.utils.domainObjectSet
import org.jetbrains.kotlin.gradle.utils.newFileProperty
import org.jetbrains.kotlin.gradle.utils.processes.ProcessLaunchOptions.Companion.processLaunchOptions
import org.jetbrains.kotlin.gradle.utils.property
import javax.inject.Inject

@DisableCachingByDefault
@OptIn(ExperimentalNodeJsToolchainDsl::class)
abstract class KotlinJsTest
@Inject
internal constructor(
    @Transient
    @Internal
    override var compilation: KotlinJsIrCompilation,
    private val objects: ObjectFactory,
    execOps: ExecOperations,
) : KotlinTest(execOps),
    RequiresNpmDependenciesTask, UsesKotlinToolingDiagnostics, UsesNodeJsToolchainService {

    private val nodeJsRequest: Provider<NodeJsRequest> = project.requestDefaultNodeJs()

    /**
     * Only used for Gradle input tracking when the test framework runs on Node.js.
     * @see runsOnNodeJs
     */
    @get:Nested
    @get:Optional
    internal val nodeJsRequestInput: Provider<NodeJsRequest>
        get() = if (testFramework?.runsOnNodeJs == true) nodeJsRequest else objects.property()

    @Input
    var environment = mutableMapOf<String, String>()

    @get:Internal
    var testFramework: KotlinJsTestFramework? = null
        set(value) {
            field = value
            onTestFrameworkCallbacks.all { callback ->
                value?.let { callback.execute(it) }
            }
        }

    private var onTestFrameworkCallbacks = objects.domainObjectSet<Action<KotlinJsTestFramework>>()

    fun onTestFrameworkSet(action: Action<KotlinJsTestFramework>) {
        onTestFrameworkCallbacks.add(action)
    }

    @Suppress("unused")
    val testFrameworkSettings: String
        @Input get() = testFramework!!.settingsState

    @get:Nested
    @get:Optional
    @Suppress("unused")
    internal val testFrameworkInputs: Any?
        get() = testFramework?.frameworkTaskInputs

    @PathSensitive(PathSensitivity.ABSOLUTE)
    @InputFile
    @NormalizeLineEndings
    val inputFileProperty: RegularFileProperty = project.newFileProperty()

    @Input
    var debug: Boolean = false

    @Suppress("unused")
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    @get:IgnoreEmptyDirectories
    @get:NormalizeLineEndings
    @get:InputFiles
    val runtimeClasspath: FileCollection by lazy {
        compilation.runtimeDependencyFiles
    }

    @Suppress("unused")
    @get:IgnoreEmptyDirectories
    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    internal val compilationOutputs: FileCollection by lazy {
        compilation.output.allOutputs
    }

    @Suppress("unused")
    @get:Input
    val compilationId: String by lazy {
        compilation.let {
            val target = it.target
            target.project.path + "@" + target.name + ":" + it.compilationName
        }
    }

    @Input
    val nodeJsArgs: MutableList<String> =
        mutableListOf()

    override val requiredNpmDependencies: Set<RequiredKotlinJsDependency>
        @Internal get() = testFramework!!.requiredNpmDependencies

    fun useMocha() = useMocha {}
    fun useMocha(body: KotlinMocha.() -> Unit) =
        if (compilation.wasmTarget == null) {
            use(KotlinMocha(compilation, path), body)
        } else {
            logger.warn("Mocha test framework for Wasm target is not supported. For KotlinWasmNode used")
            testFramework
        }

    fun useMocha(fn: Action<KotlinMocha>) {
        useMocha {
            fn.execute(this)
        }
    }

    fun useKarma() = useKarma {}
    fun useKarma(body: KotlinKarma.() -> Unit): KotlinKarma =
        use(
            KotlinKarma(compilation, path, objects),
            body
        )

    fun useKarma(fn: Action<KotlinKarma>) {
        useKarma {
            fn.execute(this)
        }
    }

    fun environment(key: String, value: String) {
        this.environment[key] = value
    }

    private inline fun <T : KotlinJsTestFramework> use(runner: T, body: T.() -> Unit): T {
        val testFramework = runner.also(body)
        this.testFramework = testFramework

        return testFramework
    }

    /**
     * The executable to run the tests with.
     *
     * Frameworks that run on Node.js use the Node.js provisioned by the toolchain, when the toolchain is enabled.
     * Other frameworks, like D8, Wasmtime, or a custom one, always use their own executable.
     *
     * Provisions Node.js, so it must only be called at execution time.
     */
    internal fun resolveTestExecutable(): String {
        val testFramework = testFramework!!
        return if (testFramework.runsOnNodeJs) {
            // The executable of the test framework is the old (non-toolchain) one, so it is used only when the toolchain is disabled
            nodeJsToolchainService.get().resolveNodeJsExecutable(testFramework.executable, nodeJsRequest)
        } else {
            testFramework.executable.get()
        }
    }

    private val KotlinJsTestFramework.runsOnNodeJs: Boolean
        get() = this is KotlinMocha || this is KotlinKarma || this is KotlinPlaywrightJsTestFramework || this is KotlinWasmNode

    override fun createTestExecutionSpec(): TestExecutionSpec {
        val testExecutable = resolveTestExecutable()
        val launchOpts = objects.processLaunchOptions {
            workingDir.set(this@KotlinJsTest.testFramework!!.workingDir)
            executable.set(testExecutable)
            environment.putAll(this@KotlinJsTest.environment)
        }

        return testFramework!!.createTestExecutionSpec(
            task = this,
            launchOpts = launchOpts,
            nodeJsArgs = nodeJsArgs,
            debug = debug
        )
    }

    override fun createTestExecuter(): TestExecuter<*> {
        val testExecuter = testFramework!!.createTestExecuter() ?: super.createTestExecuter()
        return testExecuter
    }
}
