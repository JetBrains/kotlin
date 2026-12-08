/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental

import org.jetbrains.kotlin.generators.dsl.junit5.generateTestGroupSuiteWithJUnit5

fun main(args: Array<String>) {
    generateTestGroupSuiteWithJUnit5(args) {
        testGroup("compiler/incremental-compilation-impl/tests-gen", "compiler/incremental-compilation-impl/testData") {
            testClass<AbstractIncrementalJvmCompilerRunnerTest> {
                modelForDirectoryBasedTest(
                    "incremental", "pureKotlin", extension = null, recursive = false,
                    excludedPattern = ExcludePattern.KNOWN_ISSUES
                )
                modelForDirectoryBasedTest("incremental", "classHierarchyAffected", extension = null, recursive = false)
                modelForDirectoryBasedTest("incremental", "inlineFunCallSite", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest(
                    "incremental", "withJava", extension = null, excludeParentDirs = true,
                    excludedPattern = ExcludePattern.KNOWN_ISSUES
                )
                modelForDirectoryBasedTest("incremental", "incrementalJvmCompilerOnly", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest("incremental", "sealed", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest("incremental", "resolution", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest(
                    "incremental", "scopeExpansion", extension = null, excludeParentDirs = true,
                    // KT-13677: the subclass is not recompiled when a member of its parent becomes public
                    excludedPattern = "(^protectedBecomesPublicAccessedTroughChild$)"
                )
            }

            // Multi-module scenarios run on JS only: there is no multi-module runner for JVM here.
            // Multi-module IC on JVM is tested in the Build Tools API tests, see testCrossModuleIncrementalChanges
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
                modelForDirectoryBasedTest(
                    "incremental", "pureKotlin", extension = null, recursive = false,
                    excludedPattern = listOf(
                        "(^sealedClassesAddInheritor$)", // KT-92078: JS does not recompile the sealed parent
                        "(^bridgeWithThrows$)", // JVM only: uses java.io.IOException
                        "(^unwrapJvmFieldInJvmNameFromObject$)", // JVM only: uses @JvmName and @JvmField
                        "(^changeTypealiasTypeWithHierarchy$)", // KT-89851: the klib IC cache does not track typealiases
                        "(^changeTopLevelTypeAlias$)", // KT-89851: the klib IC cache does not track typealiases
                        ExcludePattern.KNOWN_ISSUES,
                    ).joinToString("|")
                )
                modelForDirectoryBasedTest("incremental", "classHierarchyAffected", extension = null, recursive = false)
                modelForDirectoryBasedTest("incremental", "js", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest("incremental", "inlineFunCallSite", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest(
                    "incremental", "sealed", extension = null, excludeParentDirs = true,
                    // KT-92078: JS does not recompile the file with an exhaustive `when` over the sealed interface
                    excludedPattern = "(^addedEntry$)"
                )
                modelForDirectoryBasedTest("incremental", "resolution", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest(
                    "incremental", "scopeExpansion", extension = null, excludeParentDirs = true,
                    excludedPattern = listOf(
                        "(^changeTypeAliasAndUsage$)", // KT-67482
                        "(^protectedBecomesPublicAccessedTroughChild$)", // KT-67482
                        "(^protectedBecomesInternal$)", // JVM only: uses @JvmField
                    ).joinToString("|")
                )
            }

            testClass<AbstractJvmProtoComparisonTest> {
                modelForDirectoryBasedTest("comparison", "classSignatureChange", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest("comparison", "classPrivateOnlyChange", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest("comparison", "classMembersOnlyChanged", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest("comparison", "packageMembers", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest("comparison", "unchanged", extension = null, excludeParentDirs = true)
                modelForDirectoryBasedTest("comparison", "jvmOnly", extension = null, excludeParentDirs = true)
            }

            testClass<AbstractJvmLookupTrackerTest> {
                modelForDirectoryBasedTest("lookupTracker", "jvm", extension = null, recursive = false)
            }
        }
    }
}

private object ExcludePattern {
    // Tests excluded because of open IC bugs. Enable a test when its issue is fixed.
    // The JVM and JS test classes share this list. A test that fails only on JS is excluded in the JS test class instead
    val KNOWN_ISSUES = listOf(
        "(^addNullableAnnotation$)", // KT-89329
        "(^renameFileWithFunctionOverloadAndCreateConflict$)", // KT-89565
        "(^changeMethodToPropertyInInheritance$)" // KT-11196
    ).joinToString("|")
}
