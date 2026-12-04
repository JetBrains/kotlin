/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.JvmClassFileNameUtils
import org.jetbrains.kotlin.serialization.deserialization.builtins.BuiltInSerializerProtocol
import java.util.*
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

// TODO: KT-58327 needs to be adapted/removed if we want compiler to be multithreaded

/**
 * Speeds up finding files/classes in the classpath/Java source roots.
 *
 * The main idea of this class is for each package to store all roots that contain the package to avoid excessive file system traversal.
 *
 * ### Locking
 *
 * The caches are filled lazily and are not thread-safe. Since they could be used concurrently, e.g. from the Analysis API calls, the
 * access is guarded by the [lock], including across file-system access.
 *
 * Caller code runs under the lock: the callback of [traverseFilesInPackage] and [ClassFileFilter.accepts] in `findClassFiles`.
 * It must not call back into the index or do slow work. The lock is re-entrant, but operations could extend the caches while
 * they are being iterated.
 *
 * Lock order: the read lock of [JvmDependenciesDynamicCompoundIndex] is taken before the lock of a child index.
 */
abstract class JvmDependenciesIndexBase(
    protected val roots: List<JavaRoot>,
    private val rootEntryFactory: JvmRootEntryFactory,
) : JvmDependenciesIndex {
    protected val lock = ReentrantLock()

    private val maxIndex: Int
        get() = roots.size

    // each "Cache" object corresponds to a package
    protected class Cache {
        private val innerPackageCaches = HashMap<String, Cache>()

        operator fun get(name: String) = innerPackageCaches.getOrPut(name, ::Cache)

        // indices of roots that are known to contain this package
        // if this list contains [1, 3, 5] then roots with indices 1, 3 and 5 are known to contain this package, 2 and 4 are known not to (no information about roots 6 or higher)
        // if this list contains maxIndex that means that all roots containing this package are known
        @Suppress("DEPRECATION") // TODO: fix deprecation
        val rootIndices = com.intellij.util.containers.IntArrayList(2)
    }

    // root "Cache" object corresponds to DefaultPackage which exists in every root. Roots with non-default fqname are also listed here but
    // they will be ignored on requests with invalid fqname prefix.
    private val rootCache: Cache by lazy {
        Cache().apply {
            roots.indices.forEach(rootIndices::add)
            rootIndices.add(maxIndex)
            rootIndices.trimToSize()
        }
    }

    override val indexedRoots by lazy { roots.asSequence() }

    /**
     * The top entry of each root, by root index. An element is created by the first traversal that reaches its root.
     * Accessed only under [lock].
     */
    private val rootEntries = arrayOfNulls<JvmRootEntry>(roots.size)

    private fun rootEntry(rootIndex: Int): JvmRootEntry {
        check(lock.isHeldByCurrentThread)
        return rootEntries[rootIndex] ?: rootEntryFactory.createRootEntry(roots[rootIndex]).also { rootEntries[rootIndex] = it }
    }

    private val packageCache: Array<out MutableMap<String, JvmRootEntry?>> by lazy {
        Array(roots.size) { Object2ObjectOpenHashMap<String, JvmRootEntry?>() }
    }

    final override fun hasPackage(packageFqName: FqName, acceptedRootTypes: Set<JavaRoot.RootType>): Boolean {
        var found = false
        lock.withLock {
            traverseIndex(packageFqName, acceptedRootTypes) { _, _ ->
                found = true
                false // stop at the first hit
            }
        }
        return found
    }

    final override fun findBuiltInsFile(packageFqName: FqName): BinaryClassFileHandle? {
        val fileName = BuiltInSerializerProtocol.getBuiltInsFileName(packageFqName)
        var result: BinaryClassFileHandle? = null
        lock.withLock {
            traverseIndex(packageFqName, JavaRoot.OnlyBinary) { directory, root ->
                val file = directory.findChild(fileName)?.takeIf { it.isValid }
                if (file != null) result = file.toHandle(root)
                file == null
            }
        }
        return result
    }

    protected fun traverseEntriesInPackage(
        packageFqName: FqName,
        acceptedRootTypes: Set<JavaRoot.RootType>,
        continueSearch: (JvmRootEntry, JavaRoot) -> Boolean
    ) {
        lock.withLock {
            traverseIndex(packageFqName, acceptedRootTypes) { dir, root ->
                for (child in dir.children) {
                    val shouldContinueSearch = continueSearch(child, root)
                    if (!shouldContinueSearch) return@traverseIndex false
                }
                true
            }
        }
    }

    abstract override fun findClassFiles(
        classId: ClassId,
        acceptedExtensions: JavaFileExtensions,
    ): Collection<BinaryClassFileHandle>

    override fun traverseFilesInPackage(
        packageFqName: FqName,
        acceptedExtensions: JavaFileExtensions,
        continueSearch: (BinaryClassFileHandle) -> Boolean,
    ) {
        traverseEntriesInPackage(packageFqName, acceptedExtensions.rootTypes) { file, root ->
            val extension = file.extension ?: return@traverseEntriesInPackage true

            if (extension in acceptedExtensions) {
                continueSearch(file.toHandle(root))
            } else {
                true
            }
        }
    }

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

    /**
     * @param handleEntry A function that is given an index entry made up of the directory in the root ([JvmRootEntry]) and the [JavaRoot].
     *  It should handle this entry and return whether the traversal should be continued.
     */
    protected inline fun traverseIndex(
        packageFqName: FqName,
        acceptedRootTypes: Set<JavaRoot.RootType>,
        handleEntry: (JvmRootEntry, JavaRoot) -> Boolean,
    ) {
        // a list of package sub names, ["org", "jb", "kotlin"]
        val packagesPath = packageFqName.pathSegments().map { JvmClassFileNameUtils.packageDirectoryName(it) ?: return }
        // a list of caches corresponding to packages, [default, "org", "org.jb", "org.jb.kotlin"]
        val caches = cachesPath(packagesPath)

        var processedRootsUpTo = -1
        // traverse caches starting from last, which contains most specific information

        // NOTE: indices manipulation instead of using caches.reversed() is here for performance reasons
        for (cacheIndex in caches.lastIndex downTo 0) {
            val cacheRootIndices = caches[cacheIndex].rootIndices
            for (i in 0 until cacheRootIndices.size()) {
                val rootIndex = cacheRootIndices[i]
                if (rootIndex <= processedRootsUpTo) continue // roots with those indices have been processed by now

                val directoryInRoot = travelPath(rootIndex, packageFqName, packagesPath, cacheIndex, caches) ?: continue
                val root = roots[rootIndex]
                if (root.type in acceptedRootTypes) {
                    val continueTraversal = handleEntry(directoryInRoot, root)
                    if (!continueTraversal) {
                        return
                    }
                }
            }
            processedRootsUpTo = if (cacheRootIndices.isEmpty) processedRootsUpTo else cacheRootIndices[cacheRootIndices.size() - 1]
        }
    }

    // try to find a target directory corresponding to package represented by packagesPath in a given root represented by index
    // possibly filling "Cache" objects with new information
    protected fun travelPath(
        rootIndex: Int,
        packageFqName: FqName,
        packagesPath: List<String>,
        fillCachesAfter: Int,
        cachesPath: List<Cache>
    ): JvmRootEntry? {
        check(lock.isHeldByCurrentThread)
        if (rootIndex >= maxIndex) {
            for (i in (fillCachesAfter + 1) until cachesPath.size) {
                // We know all roots that contain this package by now.
                cachesPath[i].rootIndices.apply {
                    add(maxIndex)
                    trimToSize()
                }
            }
            return null
        }

        return packageCache[rootIndex].getOrPut(packageFqName.asString()) {
            doTravelPath(rootIndex, packagesPath, fillCachesAfter, cachesPath)
        }
    }

    private fun doTravelPath(rootIndex: Int, packagesPath: List<String>, fillCachesAfter: Int, cachesPath: List<Cache>): JvmRootEntry? {
        val pathRoot = roots[rootIndex]
        val prefixPathSegments = pathRoot.prefixFqName?.pathSegments()

        var currentFile = rootEntry(rootIndex)

        for (pathIndex in packagesPath.indices) {
            val subPackageName = packagesPath[pathIndex]
            if (prefixPathSegments != null && pathIndex < prefixPathSegments.size) {
                // Traverse prefix first instead of traversing real directories
                if (prefixPathSegments[pathIndex].identifier != subPackageName) {
                    return null
                }
            } else {
                currentFile = currentFile.findChildPackage(subPackageName, pathRoot.type) ?: return null
            }

            val correspondingCacheIndex = pathIndex + 1
            if (correspondingCacheIndex > fillCachesAfter) {
                // subPackageName exists in this root
                cachesPath[correspondingCacheIndex].rootIndices.add(rootIndex)
            }
        }

        return currentFile
    }

    private fun JvmRootEntry.findChildPackage(subPackageName: String, rootType: JavaRoot.RootType): JvmRootEntry? {
        val childDirectory = findChild(subPackageName) ?: return null

        val fileExtension = rootType.classFileExtension.extension

        // If in addition to a directory "foo" there's a class file "foo.class" AND there are no classes anywhere in the directory "foo",
        // then we ignore the directory and let the resolution choose the class "foo" instead.
        if (findChild(JvmClassFileNameUtils.fileName(subPackageName, fileExtension))?.isDirectory == false) {
            if (!childDirectory.containsExtensionRecursively(fileExtension)) {
                return null
            }
        }

        return childDirectory
    }

    protected fun cachesPath(path: List<String>): List<Cache> {
        val caches = ArrayList<Cache>(path.size + 1)
        caches.add(rootCache)
        var currentCache = rootCache
        for (subPackageName in path) {
            currentCache = currentCache[subPackageName]
            caches.add(currentCache)
        }
        return caches
    }
}
