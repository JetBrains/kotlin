/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.serialization

import org.jetbrains.kotlin.ir.util.IdSignature

/**
 * What the IR of a cached file depends on, as it is seen right after the IR linkage and before the partial linkage
 * replaces the unusable references with stubs. The incremental compilation uses it for dirty files analysis.
 *
 * This is not the same as the dependencies collected by [org.jetbrains.kotlin.backend.konan.DependenciesTracker]: those tell whose
 * symbols the generated code uses, i.e., what has to be linked along with it. But the code may be affected by a declaration and
 * still use nothing of it: a class used only as a type, an optimized away type check/enum access, a partial linkage stub and so on.
 *
 * @property referencedFiles The files declaring anything referenced from the IR of the cached file.
 * @property unresolvedSignatures The signatures of the top-level declarations referenced from the IR of the cached file
 *   which none of the linked libraries declares. Whenever some library starts declaring one of them, the references
 *   get resolved differently, so the cache has to be rebuilt.
 */
internal class IrDependencies(
        val referencedFiles: Set<FileReference>,
        val unresolvedSignatures: Set<IdSignature.CommonSignature>,
) {
    /** @property fileId The ID of the file as [org.jetbrains.kotlin.backend.konan.CacheSupport.cacheFileId] computes it. */
    data class FileReference(val libraryName: String, val fileId: String)

    fun isEmpty(): Boolean = referencedFiles.isEmpty() && unresolvedSignatures.isEmpty()

    companion object {
        val EMPTY = IrDependencies(emptySet(), emptySet())

        fun merge(dependencies: List<IrDependencies>): IrDependencies = when (dependencies.size) {
            0 -> EMPTY
            1 -> dependencies[0]
            else -> IrDependencies(
                    dependencies.flatMapTo(mutableSetOf()) { it.referencedFiles },
                    dependencies.flatMapTo(mutableSetOf()) { it.unresolvedSignatures },
            )
        }
    }
}

internal object IrDependenciesSerializer {
    private const val NUM_FILE_REFERENCE_ENTRIES: Int = 2
    private const val NUM_SIGNATURE_ENTRIES: Int = 7

    fun serialize(dependencies: IrDependencies): ByteArray {
        val stringTable = buildStringTable {
            dependencies.referencedFiles.forEach { (val libraryName, val fileId) ->
                +libraryName
                +fileId
            }
            dependencies.unresolvedSignatures.forEach {
                +it.packageFqName
                +it.declarationFqName
            }
        }
        val size = stringTable.sizeBytes +
                Int.SIZE_BYTES + dependencies.referencedFiles.size * Int.SIZE_BYTES * NUM_FILE_REFERENCE_ENTRIES +
                Int.SIZE_BYTES + dependencies.unresolvedSignatures.size * Int.SIZE_BYTES * NUM_SIGNATURE_ENTRIES
        val stream = ByteArrayStream(ByteArray(size))
        stringTable.serialize(stream)
        stream.writeInt(dependencies.referencedFiles.size)
        dependencies.referencedFiles.forEach { (val libraryName, val fileId) ->
            stream.writeInt(stringTable.indices[libraryName]!!)
            stream.writeInt(stringTable.indices[fileId]!!)
        }
        stream.writeInt(dependencies.unresolvedSignatures.size)
        dependencies.unresolvedSignatures.forEach {
            stream.writeInt(stringTable.indices[it.packageFqName]!!)
            stream.writeInt(stringTable.indices[it.declarationFqName]!!)
            stream.writeInt(if (it.id == null) 0 else 1)
            stream.writeLong(it.id ?: 0L)
            stream.writeLong(it.mask)
        }

        return stream.buf
    }

    fun deserialize(data: ByteArray): IrDependencies {
        val stream = ByteArrayStream(data)
        val stringTable = StringTable.deserialize(stream)
        val referencedFiles = linkedSetOf<IrDependencies.FileReference>()
        repeat(stream.readInt()) {
            val libraryName = stringTable[stream.readInt()]
            val fileId = stringTable[stream.readInt()]
            referencedFiles.add(IrDependencies.FileReference(libraryName, fileId))
        }
        val unresolvedSignatures = linkedSetOf<IdSignature.CommonSignature>()
        repeat(stream.readInt()) {
            val packageFqName = stringTable[stream.readInt()]
            val declarationFqName = stringTable[stream.readInt()]
            val hasId = stream.readInt() != 0
            val id = stream.readLong()
            val mask = stream.readLong()
            unresolvedSignatures.add(
                    IdSignature.CommonSignature(packageFqName, declarationFqName, id.takeIf { hasId }, mask, description = null)
            )
        }

        return IrDependencies(referencedFiles, unresolvedSignatures)
    }
}
