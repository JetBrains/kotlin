/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.serialization

/**
 * What a cached file's IR depends on, right after the IR linkage and before the partial linkage replaces the unusable references
 * with stubs. The incremental compilation uses it for dirty files analysis, so it is collected and saved for the per-file caches only.
 *
 * This is not the same as the dependencies collected by [org.jetbrains.kotlin.backend.konan.DependenciesTracker]: those tell whose
 * symbols the generated code uses, i.e., what has to be linked along with it. But the code may be affected by a declaration and
 * still use nothing of it: a class used only as a type, an optimized away type check/enum access, a partial linkage stub and so on.
 *
 * A reference to a top-level declaration which none of the libraries declares leaves no trace here: there is no file to depend on.
 * The caches affected by such declarations are found another way, see [org.jetbrains.kotlin.backend.common.KlibDAG.unresolvedSignatures].
 *
 * @property referencedFiles The files declaring anything referenced from the IR of the cached file.
 */
internal class IrDependencies(val referencedFiles: Set<FileReference>) {
    /** @property fileId The ID of the file as [org.jetbrains.kotlin.backend.konan.CacheSupport.cacheFileId] computes it. */
    data class FileReference(val libraryName: String, val fileId: String)

    companion object {
        val EMPTY = IrDependencies(emptySet())
    }
}

internal object IrDependenciesSerializer {
    private const val NUM_FILE_REFERENCE_ENTRIES: Int = 2

    fun serialize(dependencies: IrDependencies): ByteArray {
        val stringTable = buildStringTable {
            dependencies.referencedFiles.forEach { (val libraryName, val fileId) ->
                +libraryName
                +fileId
            }
        }
        val size = stringTable.sizeBytes +
                Int.SIZE_BYTES + dependencies.referencedFiles.size * Int.SIZE_BYTES * NUM_FILE_REFERENCE_ENTRIES
        val stream = ByteArrayStream(ByteArray(size))
        stringTable.serialize(stream)
        stream.writeInt(dependencies.referencedFiles.size)
        dependencies.referencedFiles.forEach { (val libraryName, val fileId) ->
            stream.writeInt(stringTable.indices[libraryName]!!)
            stream.writeInt(stringTable.indices[fileId]!!)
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

        return IrDependencies(referencedFiles)
    }
}
