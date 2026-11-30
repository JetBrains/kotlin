/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle

/**
 * An element of a JVM classpath root [JavaRoot], normally file or a directory.
 */
interface JvmRootEntry {
    val name: String

    val nameWithoutExtension: String

    /** The extension of [name] without the dot, or `null` if the name has none. */
    val extension: String?

    val isDirectory: Boolean

    /** Whether the entry still exists. Within the lifetime of an index, entries of the index's roots are expected to stay valid. */
    val isValid: Boolean

    /** Finds the direct child with exactly the given [name] (case-sensitive). */
    fun findChild(name: String): JvmRootEntry?

    /** The direct children of this entry; empty for files. */
    val children: Collection<JvmRootEntry>

    /** Whether this entry or any entry below it, a file or a directory, has the given [extension]. */
    fun containsExtensionRecursively(extension: String): Boolean

    fun toHandle(root: JavaRoot): BinaryClassFileHandle
}

/** Creates the top [JvmRootEntry] of each [JavaRoot] of an index, selecting the file-system backend of the root. */
fun interface JvmRootEntryFactory {
    fun createRootEntry(root: JavaRoot): JvmRootEntry
}

/**
 * Whether this top entry of a root comes from the root itself: a [JvmRootEntryFactory] that cannot open a root, e.g. a corrupt archive,
 * returns an entry without children instead.
 */
internal val JvmRootEntry.isReadableRoot: Boolean
    get() = this !== EmptyRootEntry

/** The entry of a root that cannot be read, e.g. a corrupt archive. */
internal object EmptyRootEntry : JvmRootEntry {
    override val name: String get() = ""
    override val nameWithoutExtension: String get() = ""
    override val extension: String? get() = null
    override val isDirectory: Boolean get() = true
    override val isValid: Boolean get() = true
    override fun findChild(name: String): JvmRootEntry? = null
    override val children: List<JvmRootEntry> get() = emptyList()
    override fun containsExtensionRecursively(extension: String): Boolean = false
    override fun toHandle(root: JavaRoot): BinaryClassFileHandle = error("An empty root has no files")
}
