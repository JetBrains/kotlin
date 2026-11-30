/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.jvm.environment.asJvmClasspathRootId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import java.util.concurrent.ConcurrentHashMap

/**
 * Maps the id of each classpath root to its location and its [VirtualFile]. [JavaRoot] and [JavaModule.Root] carry only the id; the
 * code creating a root registers it here.
 *
 * Code that needs the [VirtualFile] of a root (the PSI Java view, VFS entries, search scopes) asks [virtualFile]; the NIO entries are
 * created from [location]. A root that was not registered is an error, so that a root added without registration is found early.
 */
class JavaRootRegistry {
    private class RegisteredRoot(val file: VirtualFile) {
        val location: JvmRootLocation by lazy { JvmRootLocation.of(file) }
    }

    private val roots = ConcurrentHashMap<JvmClasspathRootId, RegisteredRoot>()

    /**
     * Registers [file] as the root [id]. The first registration of an id wins: the roots are recomputed from the same content roots
     * (e.g. when the classpath is updated), which yields the same files.
     */
    fun register(file: VirtualFile, id: JvmClasspathRootId = file.asJvmClasspathRootId()): JvmClasspathRootId {
        roots.putIfAbsent(id, RegisteredRoot(file))
        return id
    }

    /** Registers [file] and returns its root; see [JavaRoot] for [id]. */
    fun javaRoot(
        file: VirtualFile,
        type: JavaRoot.RootType,
        prefixFqName: FqName? = null,
        id: JvmClasspathRootId = file.asJvmClasspathRootId(),
    ): JavaRoot = JavaRoot(register(file, id), type, prefixFqName)

    /** Registers [file] and returns its module root; see [JavaModule.Root] for [id]. */
    fun moduleRoot(
        file: VirtualFile,
        isBinary: Boolean,
        isBinarySignature: Boolean = false,
        id: JvmClasspathRootId = file.asJvmClasspathRootId(),
    ): JavaModule.Root = JavaModule.Root(register(file, id), isBinary, isBinarySignature)

    private fun registered(id: JvmClasspathRootId): RegisteredRoot =
        roots[id] ?: error("The classpath root '${id.id}' is not registered")

    fun virtualFile(id: JvmClasspathRootId): VirtualFile = registered(id).file

    fun virtualFile(root: JavaRoot): VirtualFile = virtualFile(root.id)

    fun virtualFile(root: JavaModule.Root): VirtualFile = virtualFile(root.id)

    /** Where the root [id] lies, derived from its [VirtualFile] on the first request. */
    fun location(id: JvmClasspathRootId): JvmRootLocation = registered(id).location

    /** Entries over the [VirtualFile]s of the roots. */
    val vfsEntries: JvmRootEntryFactory = JvmRootEntryFactory { root -> VfsRootEntry(virtualFile(root)) }
}
