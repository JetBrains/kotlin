/*
 * Copyright 2010-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.testing

import org.gradle.api.file.Directory
import org.gradle.api.internal.tasks.testing.TestExecuter
import org.gradle.api.internal.tasks.testing.TestExecutionSpec
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.targets.js.npm.RequiresNpmDependencies
import org.jetbrains.kotlin.gradle.targets.web.ObsoleteJsAndWasmToolingProvisioning
import org.jetbrains.kotlin.gradle.utils.processes.ProcessLaunchOptions

interface KotlinJsTestFramework : RequiresNpmDependencies {
    val settingsState: String

    val workingDir: Provider<Directory>

    /**
     * The Node.js executable of the old (non-toolchain) setup.
     *
     * [KotlinJsTest] runs the tests with it only when the Node.js toolchain is disabled.
     * Otherwise, it runs them with the Node.js provisioned by the toolchain.
     */
    @get:ObsoleteJsAndWasmToolingProvisioning
    val executable: Provider<String>

    fun createTestExecutionSpec(
        task: KotlinJsTest,
        launchOpts: ProcessLaunchOptions,
        nodeJsArgs: MutableList<String>,
        debug: Boolean,
    ): TestExecutionSpec

    /** Will be assigned to task property with @[org.gradle.api.tasks.Nested] annotation. So it must comply with its requirements */
    val frameworkTaskInputs: Any?
        get() = null

    /**  */
    fun createTestExecuter(): TestExecuter<*>? = null

    companion object
}
