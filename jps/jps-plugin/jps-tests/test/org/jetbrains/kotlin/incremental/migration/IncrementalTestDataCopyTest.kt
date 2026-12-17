/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.migration

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import java.io.File

// The tests of the incremental compiler read their own copy of these folders from compiler/incremental-compilation-impl/testData.
// A scenario that is added only to the JPS copy is not run by those tests.
class IncrementalTestDataCopyTest {
    @Test
    fun testEveryFolderHasCopyInIncrementalCompilerTestData() {
        val foldersWithoutCopy = copiedFolders.flatMap { [jpsFolder, icFolder] ->
            val jpsRoot = File(JPS_TEST_DATA, jpsFolder)
            val icRoot = File(IC_TEST_DATA, icFolder)
            assertTrue(jpsRoot.isDirectory) { "$jpsRoot is not found" }
            assertTrue(icRoot.isDirectory) { "$icRoot is not found" }

            jpsRoot.foldersWithFiles()
                .filterNot { File(icRoot, it).isDirectory }
                .map { "$jpsFolder/$it" }
                .filterNot { it in notCopied }
        }

        if (foldersWithoutCopy.isNotEmpty()) {
            fail<Unit>(
                """
                |These folders of $JPS_TEST_DATA have no copy in $IC_TEST_DATA:
                |${foldersWithoutCopy.joinToString("\n") { "  $it" }}
                |Add the scenario to $IC_TEST_DATA: the tests of the incremental compiler read their data from there.
                |If only the JPS tests need the folder, add it to notCopied in IncrementalTestDataCopyTest.
                """.trimMargin()
            )
        }
    }

    private fun File.foldersWithFiles(): List<String> =
        walkTopDown()
            .filter { it.isFile }
            .map { it.parentFile.relativeTo(this).invariantSeparatorsPath }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
}

private const val JPS_TEST_DATA = "jps/jps-plugin/testData"
private const val IC_TEST_DATA = "compiler/incremental-compilation-impl/testData"

// A folder of the JPS test data to its copy in the test data of the incremental compiler
private val copiedFolders = listOf(
    "incremental/pureKotlin" to "incremental/pureKotlin",
    "incremental/classHierarchyAffected" to "incremental/classHierarchyAffected",
    "incremental/inlineFunCallSite" to "incremental/inlineFunCallSite",
    "incremental/withJava" to "incremental/withJava",
    "incremental/incrementalJvmCompilerOnly" to "incremental/incrementalJvmCompilerOnly",
    "incremental/scopeExpansion" to "incremental/scopeExpansion",
    "incremental/sealed" to "incremental/sealed",
    "incremental/resolution" to "incremental/resolution",
    "incremental/multiModule/common" to "incremental/multiModule/common",
    "incremental/js" to "incremental/js",
    "incremental/lookupTracker/jvm" to "lookupTracker/jvm",
    "comparison" to "comparison",
)

private val notCopied = setOf(
    // Needs common and platform sources, so it is a BTA test now: ClasspathMetadataIncrementalTest
    "incremental/pureKotlin/sealedClassesWithExpectActual",
    // The copies of these three are in incremental/pureKotlin
    "incremental/withJava/other/classRedeclaration",
    "incremental/withJava/other/defaultValueInConstructorAdded",
    "incremental/js/inlineFunctionLocalDeclarationChanges",
    // No test runs it
    "comparison/jsOnly/externals",
)
