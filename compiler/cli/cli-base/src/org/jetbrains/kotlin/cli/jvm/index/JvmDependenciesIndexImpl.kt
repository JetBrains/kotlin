/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.JvmClassFileNameUtils
import kotlin.concurrent.withLock

/**
 * The compiler implementation of [JvmDependenciesIndex].
 *
 * When searching for a class, the index returns only the first result and does not search for all possible results. This is legal in
 * compiler mode because it has a single-module view.
 */
class JvmDependenciesIndexImpl(
    roots: List<JavaRoot>,
    rootEntryFactory: JvmRootEntryFactory,
) : JvmDependenciesIndexBase(roots, rootEntryFactory) {
    // holds the request and the result last time we searched for class
    // helps improve several scenarios, LazyJavaResolverContext.findClassInJava being the most important
    private var lastClassFileSearch: Pair<ClassSearchRequest, Collection<BinaryClassFileHandle>>? = null

    override fun findClassFiles(
        classId: ClassId,
        acceptedExtensions: JavaFileExtensions,
    ): Collection<BinaryClassFileHandle> = findClassFilesWithFilter(classId, acceptedExtensions, filter = null)

    override fun findClassFiles(
        classId: ClassId,
        acceptedExtensions: JavaFileExtensions,
        filter: ClassFileFilter,
    ): Collection<BinaryClassFileHandle> = findClassFilesWithFilter(classId, acceptedExtensions, filter)

    override fun traverseFileNamesInPackage(
        packageFqName: FqName,
        acceptedExtensions: JavaFileExtensions,
        continueSearch: (String) -> Boolean,
    ) {
        traverseEntriesInPackage(packageFqName, acceptedExtensions.rootTypes) { file, _ ->
            val extension = file.extension ?: return@traverseEntriesInPackage true

            if (extension in acceptedExtensions) {
                continueSearch(file.nameWithoutExtension)
            } else {
                true
            }
        }
    }

    private fun findClassFilesWithFilter(
        classId: ClassId,
        acceptedExtensions: JavaFileExtensions,
        filter: ClassFileFilter?,
    ): Collection<BinaryClassFileHandle> {
        lock.withLock {
            // TODO: KT-58327 probably should be changed to thread local to fix fast-path
            // make a decision based on information saved from last class search
            val cachedClasses = lastClassFileSearch?.let { [cachedRequest, cachedResult] ->
                if (cachedRequest.classId != classId) return@let null
                if (cachedRequest.filter !== filter) return@let null

                val isMatchingRequest = if (cachedResult.isEmpty()) {
                    cachedRequest.acceptedExtensions.containsAll(acceptedExtensions)
                } else {
                    // The accepted extensions have to match exactly. Otherwise, the cache might produce files with unexpected extensions.
                    // The order must also be the same, as it determines which files are resolved first in each root, so the result might be
                    // different.
                    cachedRequest.acceptedExtensions == acceptedExtensions
                }

                if (isMatchingRequest) cachedResult else null
            }

            if (cachedClasses != null) return cachedClasses

            val result = searchClasses(classId, acceptedExtensions, filter)
            lastClassFileSearch = ClassSearchRequest(classId, acceptedExtensions, filter) to result
            return result
        }
    }

    /**
     * Searches for class files matching the given [classId] and [acceptedExtensions] by traversing the index.
     *
     * This method does not acquire [lock]. The caller is responsible for synchronization.
     */
    private fun searchClasses(
        classId: ClassId,
        acceptedExtensions: JavaFileExtensions,
        filter: ClassFileFilter?,
    ): Collection<BinaryClassFileHandle> {
        val results = mutableListOf<BinaryClassFileHandle>()
        val fileNameWithoutExtension = JvmClassFileNameUtils.fileNameWithoutExtension(classId.relativeClassName)
        val extensions = acceptedExtensions.extensions.toList()
        val fileNames = extensions.map { JvmClassFileNameUtils.fileName(fileNameWithoutExtension, it.extension) }

        traverseIndex(classId.packageFqName, acceptedExtensions.rootTypes) { directoryInRoot, root ->
            for (i in extensions.indices) {
                if (extensions[i].rootType != root.type) continue

                val file = directoryInRoot
                    .findChild(fileNames[i])
                    ?.takeIf { it.isValid }

                if (file != null) {
                    val classFile = file.toHandle(root)
                    if (filter == null || filter.accepts(classFile)) {
                        results.add(classFile)

                        // Stop the search. We've found the first accepted class virtual file.
                        return@traverseIndex false
                    }
                }
            }

            // Continue the search until a class virtual file has been found.
            true
        }

        return results.ifEmpty { emptyList() }
    }

    private data class ClassSearchRequest(
        val classId: ClassId,
        val acceptedExtensions: JavaFileExtensions,
        val filter: ClassFileFilter?,
    )
}
