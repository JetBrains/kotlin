/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index.nio

import org.jetbrains.kotlin.cli.jvm.index.JavaFileExtension
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString

/**
 * A [JvmRootEntry] over a [Path] of any file-system provider (the default one for directory roots, `jrt:` for JDK modules).
 */
class PathRootEntry private constructor(
    val path: Path,
    override val name: String,
    private val parent: PathRootEntry?,
    /** The diagnostic path of the root entry, if it is not the [path] itself (e.g. `<jdk home>!/modules/java.base` for JRT). */
    private val rootPathForDiagnostics: String?,
) : JvmRootEntry {
    /** The slash-separated path from the root entry to this entry; empty for the root entry. */
    val relativePath: String
        get() {
            val parent = parent ?: return ""
            return if (parent.parent == null) name else parent.relativePath + "/" + name
        }

    override val nameWithoutExtension: String
        get() = name.withoutExtension()

    override val extension: String?
        get() = name.extensionOrNull()

    // Asked once, as `KotlinLocalVirtualFile` does: the index is built over roots that do not change during the compilation.
    private var isDirectoryCache: Boolean? = null

    override val isDirectory: Boolean
        get() = isDirectoryCache ?: Files.isDirectory(path).also { isDirectoryCache = it }

    override val isValid: Boolean
        get() = true

    /** The children of a directory by their exact names, in the VFS order; empty for a file. */
    private val contents: LinkedHashMap<String, PathRootEntry> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (isDirectory) list() else NO_CHILDREN
    }

    private fun list(): LinkedHashMap<String, PathRootEntry> {
        val result = LinkedHashMap<String, PathRootEntry>()
        try {
            Files.newDirectoryStream(path).use { stream ->
                // The order of the VFS: sorted by name on the local file system (`KotlinLocalVirtualFile`), as listed for `jrt:`.
                val children = if (path.fileSystem == FileSystems.getDefault()) stream.sortedBy { it.fileName?.toString() } else stream
                for (child in children) {
                    val childName = child.fileName?.toString()?.removeSuffix("/") ?: continue
                    result[childName] = PathRootEntry(child, childName, this, rootPathForDiagnostics)
                }
            }
        } catch (_: IOException) {
            // An unreadable directory has no children, as in the VFS.
            result.clear()
        } catch (_: DirectoryIteratorException) {
            // The same, for an I/O error during the iteration.
            result.clear()
        }
        return result
    }

    override fun findChild(name: String): JvmRootEntry? = contents[name]

    override val children: Collection<JvmRootEntry>
        get() = contents.values

    override fun containsExtensionRecursively(extension: String): Boolean =
        this.extension == extension || contents.values.any { it.containsExtensionRecursively(extension) }

    override fun toHandle(root: JavaRoot): BinaryClassFileHandle = PathClassFileHandle(this, root)

    internal fun sibling(name: String): PathRootEntry? = parent?.contents?.get(name)

    /** A hash code of [relativePath], computed without building the path. */
    internal fun pathHashCode(): Int = parent?.let { 31 * it.pathHashCode() + name.hashCode() } ?: 0

    /** Whether [other], possibly of another tree of the root, is at the same path. */
    internal fun hasSamePathAs(other: PathRootEntry): Boolean {
        if (this === other) return true
        val parent = parent
        val otherParent = other.parent
        if (parent == null || otherParent == null) return parent == null && otherParent == null
        return name == other.name && parent.hasSamePathAs(otherParent)
    }

    internal val pathForDiagnostics: String
        get() = when {
            // With forward slashes, as the VFS paths, also on Windows.
            rootPathForDiagnostics == null -> path.invariantSeparatorsPathString
            relativePath.isEmpty() -> rootPathForDiagnostics
            else -> rootPathForDiagnostics.trimEnd('/') + "/" + relativePath
        }

    override fun toString(): String = pathForDiagnostics

    companion object {
        private val NO_CHILDREN = LinkedHashMap<String, PathRootEntry>()

        fun root(path: Path, pathForDiagnostics: String? = null): PathRootEntry =
            PathRootEntry(path, name = path.fileName?.toString().orEmpty(), parent = null, pathForDiagnostics)
    }
}

private val KNOWN_EXTENSIONS: Array<String> = JavaFileExtension.entries.map { it.extension }.toTypedArray()

/** The part after the last dot, or `null` without a dot; the constant of a [JavaFileExtension] when it is one. */
internal fun CharSequence.extensionOrNull(): String? {
    val dot = lastDotIndex()
    if (dot < 0) return null
    val extensionLength = length - dot - 1
    for (i in KNOWN_EXTENSIONS.indices) {
        val known = KNOWN_EXTENSIONS[i]
        if (known.length == extensionLength && endsWith(known)) return known
    }
    return subSequence(dot + 1, length).toString()
}

/** The part before the last dot, or the whole name without a dot. */
internal fun CharSequence.withoutExtension(): String {
    val dot = lastDotIndex()
    return if (dot < 0) toString() else subSequence(0, dot).toString()
}

// `CharSequence.lastIndexOf(Char)` copies a sequence that is not a `String` into a char array.
private fun CharSequence.lastDotIndex(): Int {
    for (i in length - 1 downTo 0) {
        if (this[i] == '.') return i
    }
    return -1
}
