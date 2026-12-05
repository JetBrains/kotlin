/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import com.intellij.testFramework.LightVirtualFile
import org.jetbrains.kotlin.cli.jvm.modules.CtSymClassVirtualFile
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VfsRootEntryTest {
    @Test
    fun leafWithNullChildArrayHasNoChildren() {
        val leaf = CtSymClassVirtualFile(parent = null, file = LightVirtualFile("A.sig"))
        assertNull(leaf.children)

        val entry = VfsRootEntry(leaf)
        assertFalse(entry.isDirectory)
        assertTrue(entry.children.isEmpty())
    }
}
