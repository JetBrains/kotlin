/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JvmDependenciesIndexImpl
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntryFactory
import org.jetbrains.kotlin.name.FqName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JvmDependenciesIndexRootEntriesTest : JvmDependenciesIndexContractTestBase() {
    private val createdFor = mutableListOf<JavaRoot>()

    private val countingFactory = JvmRootEntryFactory { root ->
        createdFor += root
        rootRegistry.vfsEntries.createRootEntry(root)
    }

    @Test
    fun entryIsCreatedWhenTraversalFirstReachesItsRoot() {
        val first = dir("first", "p/A.class").dirRoot()
        val second = dir("second", "p/B.class").dirRoot()
        val index = JvmDependenciesIndexImpl(listOf(first, second), countingFactory)

        assertTrue(index.hasPackage(FqName("p")))
        assertEquals(listOf(first), createdFor, "the lookup stops at the first root")

        assertEquals("B", index.findClassFiles(classId("p/B"), CLASS).single().nameWithoutExtension)
        assertEquals(listOf(first, second), createdFor, "each entry is created once")
    }
}
