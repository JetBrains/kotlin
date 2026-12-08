/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental

import org.jetbrains.kotlin.generators.dsl.TestGroup
import org.jetbrains.kotlin.generators.dsl.junit5.generateTestGroupSuiteWithJUnit5

fun main(args: Array<String>) {
    generateTestGroupSuiteWithJUnit5(args) {
        testGroup("compiler/incremental-compilation-impl/tests-gen", "compiler/incremental-compilation-impl/testData") {
            testClass<AbstractIncrementalJvmCompilerRunnerTest> {
                scenariosForEveryPlatform(
                    excluded = mapOf(
                        "pureKotlin" to ExcludePattern.KNOWN_ISSUES,
                        // KT-13677: the subclass is not recompiled when a member of its parent becomes public
                        "scopeExpansion" to "(^protectedBecomesPublicAccessedTroughChild$)",
                    )
                )
                modelForDirectoryBasedTest(
                    "incremental", "withJava", extension = null, excludeParentDirs = true,
                    excludedPattern = ExcludePattern.KNOWN_ISSUES
                )
                modelForDirectoryBasedTest("incremental", "incrementalJvmCompilerOnly", extension = null, excludeParentDirs = true)
            }

            // Multi-module scenarios run on JS only: there is no multi-module runner for JVM here.
            // Multi-module IC on JVM is tested in the BTA tests, e.g. see testCrossModuleIncrementalChanges
            // in compiler/build-tools/kotlin-build-tools-api-tests
            testClass<AbstractIncrementalJsKlibMultiModuleCompilerRunnerTest> {
                modelForDirectoryBasedTest("incremental/multiModule", "common", extension = null, excludeParentDirs = true)
            }

            testClass<AbstractIncrementalJsKlibMultiModuleWithKlibSnapshotsCompilerRunnerTest> {
                modelForDirectoryBasedTest(
                    "incremental/multiModule", "common", extension = null, excludeParentDirs = true,
                    // Klib snapshots do not track inline function bodies yet
                    excludedPattern = "^(inlineFunctionInlined|inlineFunctionTwoPackageParts|transitiveInlining)$",
                )
            }

            testClass<AbstractIncrementalJsKlibCompilerRunnerTest> {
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
            }

            testClass<AbstractJvmProtoComparisonTest> {
                model("comparison", extension = null, excludeParentDirs = true)
            }

            testClass<AbstractJvmLookupTrackerTest> {
                modelForDirectoryBasedTest("lookupTracker", "jvm", extension = null, recursive = false)
            }
        }
    }
}

private fun TestGroup.TestClass.scenariosForEveryPlatform(excluded: Map<String, String>) {
    for (folder in listOf("pureKotlin", "classHierarchyAffected", "inlineFunCallSite", "sealed", "resolution", "scopeExpansion")) {
        modelForDirectoryBasedTest("incremental", folder, extension = null, recursive = false, excludedPattern = excluded[folder])
    }
}

private object ExcludePattern {
    // Tests excluded because of open IC bugs. Enable a test when its issue is fixed.
    // The JVM and JS test classes share this list.
    val KNOWN_ISSUES = listOf(
        "(^addNullableAnnotation$)", // KT-89329
        "(^renameFileWithFunctionOverloadAndCreateConflict$)", // KT-89565
        "(^changeMethodToPropertyInInheritance$)" // KT-11196
    ).joinToString("|")
}
