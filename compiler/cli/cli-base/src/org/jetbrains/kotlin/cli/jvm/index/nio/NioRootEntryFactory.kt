/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index.nio

import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.index.VfsRootEntry

object NioRootEntryFactory : JvmRootEntryFactory {
    override fun createRootEntry(root: JavaRoot): JvmRootEntry {
        val file = root.file
        val path = if (file.isDirectory) file.fileSystem.getNioPath(file) else null
        return path?.let { PathRootEntry.root(it, file.path) } ?: VfsRootEntry(file)
    }
}
