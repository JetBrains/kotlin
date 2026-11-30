/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.annotations.TestOnly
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
 * created from [location]. Asking for a root that was not registered is an error.
 */
class JavaRootRegistry {
    /** [file] is computed at most once; for a root registered by location it is `null` if the VFS cannot open the location. */
    private class RegisteredRoot(val file: Lazy<VirtualFile?>, val location: Lazy<JvmRootLocation>)

    private val roots = ConcurrentHashMap<JvmClasspathRootId, RegisteredRoot>()

    /**
     * Registers [file] as the root [id]. The first registration of an id, by either overload, wins: the roots are recomputed from the
     * same content roots (e.g. when the classpath is updated), which yields the same files.
     */
    fun register(file: VirtualFile, id: JvmClasspathRootId = file.asJvmClasspathRootId()): JvmClasspathRootId {
        roots.putIfAbsent(id, RegisteredRoot(lazyOf(file), lazy { JvmRootLocation.of(file) }))
        return id
    }

    /** Registers [location] as the root [id], with [findFile] finding its [VirtualFile] once, on the first request. */
    fun register(id: JvmClasspathRootId, location: JvmRootLocation, findFile: () -> VirtualFile?): JvmClasspathRootId {
        roots.putIfAbsent(id, RegisteredRoot(lazy(findFile), lazyOf(location)))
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

    /**
     * The [VirtualFile] of the registered root [id], or `null` if the VFS cannot open its location, e.g. a corrupt archive. Like every
     * other lookup here, it fails for a root that was not registered.
     */
    fun findVirtualFile(id: JvmClasspathRootId): VirtualFile? = registered(id).file.value

    fun virtualFile(id: JvmClasspathRootId): VirtualFile {
        val root = registered(id)
        return root.file.value ?: error("The classpath root '${id.id}' at ${root.location.value} has no virtual file")
    }

    fun virtualFile(root: JavaRoot): VirtualFile = virtualFile(root.id)

    fun virtualFile(root: JavaModule.Root): VirtualFile = virtualFile(root.id)

    /** Where the root [id] lies; for a root registered by its [VirtualFile], derived from that file on the first request. */
    fun location(id: JvmClasspathRootId): JvmRootLocation = registered(id).location.value

    /** The roots whose [VirtualFile] has been asked for; for tests of code that must not touch the VFS. */
    @get:TestOnly
    val rootsWithResolvedFiles: Set<JvmClasspathRootId>
        get() = roots.filterValues { it.file.isInitialized() }.keys

    /** Entries over the [VirtualFile]s of the roots; a root without a [VirtualFile] has no entries. */
    val vfsEntries: JvmRootEntryFactory = JvmRootEntryFactory { root -> findVirtualFile(root.id)?.let(::VfsRootEntry) ?: EmptyRootEntry }
}
