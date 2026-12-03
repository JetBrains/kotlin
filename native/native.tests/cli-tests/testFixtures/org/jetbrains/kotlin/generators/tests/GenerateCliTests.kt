/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.generators.tests

import org.jetbrains.kotlin.generators.dsl.junit5.generateTestGroupSuiteWithJUnit5
import org.jetbrains.kotlin.generators.util.TestGeneratorUtil
import org.jetbrains.kotlin.incremental.ExcludePattern
import org.jetbrains.kotlin.incremental.scenariosForEveryPlatform
import org.jetbrains.kotlin.konan.test.cli.AbstractKlibToolCliTest
import org.jetbrains.kotlin.konan.test.cli.AbstractNativeCliTest
import org.jetbrains.kotlin.konan.test.ic.AbstractIncrementalNativeKlibCompilerRunnerTest
import org.jetbrains.kotlin.konan.test.ic.AbstractIncrementalNativeKlibMultiModuleCompilerRunnerTest
import org.jetbrains.kotlin.konan.test.ic.AbstractIncrementalNativeKlibMultiModuleWithKlibSnapshotsCompilerRunnerTest

fun main(args: Array<String>) {
    System.setProperty("java.awt.headless", "true")
    val mainClassName = TestGeneratorUtil.getMainClassName()

    val testsRoot = args[0]
    // "tolerateEmptyModels" is a workaround until KT-61602 is fixed
    generateTestGroupSuiteWithJUnit5(args + "tolerateEmptyModels", mainClassName) {
        testGroup(testsRoot, "native/native.tests/cli-tests/testData") {
            testClass<AbstractNativeCliTest> {
                model("cli", extension = "args", testMethod = "doNativeTest", recursive = false)
            }
            testClass<AbstractKlibToolCliTest> {
                model("cli/klib-tool", extension = "args", testMethod = "doKlibToolTest", recursive = false)
            }
        }

        // Copied from JS analog in `TestGeneratorForICTests`
        testGroup(testsRoot, "compiler/incremental-compilation-impl/testData") {
            testClass<AbstractIncrementalNativeKlibCompilerRunnerTest> {
                scenariosForEveryPlatform(
                    excluded = mapOf(
                        "pureKotlin" to listOf(
                            "(^sealedClassesAddInheritor$)", // KT-92078: JS does not recompile the sealed parent
                            "(^bridgeWithThrows$)", // JVM only: uses java.io.IOException
                            "(^unwrapJvmFieldInJvmNameFromObject$)", // JVM only: uses @JvmName and @JvmField
                            "(^changeTypealiasTypeWithHierarchy$)", // KT-89851: the klib IC cache does not track typealiases
                            "(^changeTopLevelTypeAlias$)", // KT-89851: the klib IC cache does not track typealiases
                            ExcludePattern.KNOWN_ISSUES,
                        ).joinToString("|"),
                        // KT-92078: JS does not recompile the file with an exhaustive `when` over the sealed interface
                        "sealed" to "(^addedEntry$)",
                        "scopeExpansion" to listOf(
                            "(^changeTypeAliasAndUsage$)", // KT-67482
                            "(^protectedBecomesPublicAccessedTroughChild$)", // KT-67482
                            "(^protectedBecomesInternal$)", // JVM only: uses @JvmField
                        ).joinToString("|"),
                    )
                )
                modelForDirectoryBasedTest("incremental", "js", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest("incremental", "native", extension = null, excludeParentDirs = true)
            }

            testClass<AbstractIncrementalNativeKlibMultiModuleCompilerRunnerTest> {
                modelForDirectoryBasedTest("incremental/multiModule", "common", extension = null, excludeParentDirs = true)
            }

            testClass<AbstractIncrementalNativeKlibMultiModuleWithKlibSnapshotsCompilerRunnerTest> {
                modelForDirectoryBasedTest(
                    "incremental/multiModule", "common", extension = null, excludeParentDirs = true,
                    // Klib snapshots do not track inline function bodies yet
                    excludedPattern = "^(inlineFunctionInlined|inlineFunctionTwoPackageParts|transitiveInlining)$",
                )
            }
        }
    }
}
