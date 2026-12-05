/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index.nio

import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle

/**
 * A package directory of a `ct.sym` module root, reimplementing behavior of  [org.jetbrains.kotlin.cli.jvm.modules.CtSymDirectoryContainer].
 */
class CtSymRootEntry private constructor(
    private val parts: List<JvmRootEntry>,
    private val packages: Map<String, Boolean>,
    private val currentPackage: String,
    private val skipPackageCheck: Boolean,
) : JvmRootEntry {
    override val name: String
        get() = currentPackage.substringAfterLast(".")

    override val nameWithoutExtension: String
        get() = name

    override val extension: String?
        get() = null

    override val isDirectory: Boolean
        get() = true

    override val isValid: Boolean
        get() = parts.all { it.isValid }

    override val children: List<JvmRootEntry> by lazy(LazyThreadSafetyMode.PUBLICATION) { computeChildren() }

    private val childrenByName: Map<String, JvmRootEntry> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        LinkedHashMap<String, JvmRootEntry>().apply { children.forEach { putIfAbsent(it.name, it) } }
    }

    /**
     * The children of all parts, in the order of the parts: as in `CtSymDirectoryContainer`, the first directory of a package emits the
     * package entry, and the directories of the same package in later parts are appended to the parts of that entry. Files are kept only
     * in an exported package.
     */
    private fun computeChildren(): List<JvmRootEntry> {
        val partChildren = parts.flatMap { it.children }
        if (partChildren.isEmpty()) return emptyList()

        val isExported = skipPackageCheck || packages.getOrDefault(currentPackage, false)
        val result = ArrayList<JvmRootEntry>()
        val packageParts = HashMap<String, MutableList<JvmRootEntry>>()
        for (child in partChildren) {
            if (child.isDirectory) {
                val childPackage = if (currentPackage.isEmpty()) child.name else currentPackage + "." + child.name
                if (!skipPackageCheck && childPackage !in packages) continue
                val existingParts = packageParts[childPackage]
                if (existingParts != null) {
                    existingParts += child
                } else {
                    val newParts = mutableListOf(child)
                    packageParts[childPackage] = newParts
                    result += CtSymRootEntry(newParts, packages, childPackage, skipPackageCheck)
                }
            } else if (isExported) {
                result += CtSymFileEntry(child, this)
            }
        }
        return result
    }

    override fun findChild(name: String): JvmRootEntry? = childrenByName[name]

    override fun containsExtensionRecursively(extension: String): Boolean =
        children.any { it.containsExtensionRecursively(extension) }

    override fun toHandle(root: JavaRoot): BinaryClassFileHandle =
        throw UnsupportedOperationException("A ct.sym package directory has no class-file handle: $currentPackage")

    override fun toString(): String = "ct.sym package '$currentPackage' of $parts"

    companion object {
        /** The root entry of a `ct.sym` module root made up of the module directories [parts]. */
        fun root(parts: List<JvmRootEntry>, packages: Map<String, Boolean>, skipPackageCheck: Boolean): CtSymRootEntry =
            CtSymRootEntry(parts, packages, currentPackage = "", skipPackageCheck)
    }
}

private class CtSymFileEntry(private val file: JvmRootEntry, private val packageEntry: CtSymRootEntry) : JvmRootEntry by file {
    override fun toHandle(root: JavaRoot): BinaryClassFileHandle = CtSymClassFileHandle(file.toHandle(root), packageEntry, root)

    override fun toString(): String = file.toString()
}

private class CtSymClassFileHandle(
    private val handle: BinaryClassFileHandle,
    private val packageEntry: CtSymRootEntry,
    private val root: JavaRoot,
) : BinaryClassFileHandle by handle {
    override fun sibling(nameWithExtension: String): BinaryClassFileHandle? =
        packageEntry.findChild(nameWithExtension)?.takeIf { !it.isDirectory }?.toHandle(root)

    override fun equals(other: Any?): Boolean = this === other || other is CtSymClassFileHandle && handle == other.handle

    override fun hashCode(): Int = handle.hashCode()

    override fun toString(): String = handle.toString()
}
