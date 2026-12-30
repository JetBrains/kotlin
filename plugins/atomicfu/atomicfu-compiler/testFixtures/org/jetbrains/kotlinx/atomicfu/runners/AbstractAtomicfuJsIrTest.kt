/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlinx.atomicfu.runners

import org.jetbrains.kotlin.js.test.runners.AbstractJsTwoStageCodegenBoxTestBase
import org.jetbrains.kotlin.test.builders.TwoStageTestConfigurationBuilder
import org.jetbrains.kotlin.test.configuration.setupDefaultDirectivesForIrDumps
import org.jetbrains.kotlin.test.grouping.AllTestsIsolator
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.RuntimeClasspathJsProvider
import org.jetbrains.kotlin.test.services.TestServices
import java.io.File

private val atomicfuJsCompileDependency = System.getProperty("atomicfuJs.classpath")
private val atomicfuJsIrRuntime = System.getProperty("atomicfuJsIrRuntimeForTests.classpath")

open class AbstractAtomicfuJsTest(
    testGroupOutputDirPrefix: String = "box/atomicfu"
) : AbstractJsTwoStageCodegenBoxTestBase(
    pathToTestDir = "plugins/atomicfu/atomicfu-compiler/testData/box/",
    testGroupOutputDirPrefix = testGroupOutputDirPrefix
) {
    override fun configure(builder: TwoStageTestConfigurationBuilder) {
        super.configure(builder)
        builder.nonGroupingStage {
            useConfigurators(::AtomicfuEnvironmentConfigurator)
            useCustomRuntimeClasspathProviders(::AtomicfuJsRuntimeClasspathProvider)
            setupDefaultDirectivesForIrDumps()
            // Every test has an expected IR dump.
            useGroupingTestIsolators({ AllTestsIsolator(it, isolated = true) })
        }
    }
}

private class AtomicfuJsRuntimeClasspathProvider(
    testServices: TestServices
) : RuntimeClasspathJsProvider(testServices) {
    override fun runtimeClassPaths(module: TestModule): List<File> {
        return super.runtimeClassPaths(module) + listOf(atomicfuJsCompileDependency, atomicfuJsIrRuntime).map { File(it) }
    }
}
