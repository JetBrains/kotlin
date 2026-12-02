/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.cache

import org.jetbrains.kotlin.analyzer.CompilationErrorException
import org.jetbrains.kotlin.backend.common.IdSignaturesExtractorFromKlibWithIndices
import org.jetbrains.kotlin.backend.common.IdSignaturesExtractorFromRegularKlib
import org.jetbrains.kotlin.backend.common.serialization.FingerprintHash
import org.jetbrains.kotlin.backend.common.serialization.SerializedIrFileFingerprint
import org.jetbrains.kotlin.backend.common.serialization.SerializedKlibFingerprint
import org.jetbrains.kotlin.backend.konan.CompilationSpawner
import org.jetbrains.kotlin.backend.konan.NativeSecondStageCompilationConfig
import org.jetbrains.kotlin.backend.konan.TestRunnerKind
import org.jetbrains.kotlin.backend.konan.isFinalBinary
import org.jetbrains.kotlin.backend.konan.setupCommonOptionsForCaches
import org.jetbrains.kotlin.backend.konan.util.compilerFingerprint
import org.jetbrains.kotlin.backend.konan.util.reportCompilationErrorAndThrow
import org.jetbrains.kotlin.cli.reportLog
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.nativeBinaryOptions.BinaryOptions
import org.jetbrains.kotlin.konan.config.*
import org.jetbrains.kotlin.konan.library.isExplicitlySpecifiedByUserInCLIArgument
import org.jetbrains.kotlin.konan.library.isImplicitlyLoadedFromKotlinNativeDistribution
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.konan.target.isFullCache
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.isNativeStdlib
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary
import org.jetbrains.kotlin.library.newCompanionInitializationEnabled
import org.jetbrains.kotlin.library.uniqueName
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolutePathString
import org.jetbrains.kotlin.io.canonicalPathString
import org.jetbrains.kotlin.io.withExclusiveFileLock
import org.jetbrains.kotlin.konan.config.NativeConfigurationKeys.DEBUG_PREFIX_MAP
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.absolute
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.time.Duration.Companion.milliseconds

private const val MIN_BATCH_SIZE: Int = 2

// TODO: deleteRecursively might throw an exception!
class CacheBuilder(
        val config: NativeSecondStageCompilationConfig,
        val compilationSpawner: CompilationSpawner
) {
    private val configuration = config.configuration
    private val autoCacheableFrom = configuration[NativeConfigurationKeys.AUTO_CACHEABLE_FROM]!!.map { Path(Path(it).canonicalPathString()) }
    private val icEnabled = configuration[CommonConfigurationKeys.INCREMENTAL_COMPILATION]!!
    private val includedLibraries = configuration.konanIncludedLibraries
            .map { Path(it).canonicalPathString() }.toSet()
    private val friendLibraryPaths = config.loadedKlibs.friends.map { it.canonicalPath.pathString }
    private val generateTestRunner = configuration.getNotNull(NativeConfigurationKeys.GENERATE_TEST_RUNNER)

    /**
     * The friends and the test runner of the compilation are bound to its [includedLibraries]. But a cache build applies them
     * to all the libraries it caches, so an included library having any of these gets a dedicated cache build.
     */
    private val KotlinLibrary.needsDedicatedCacheBuild: Boolean
        get() = (friendLibraryPaths.isNotEmpty() || generateTestRunner != TestRunnerKind.NONE)
                && canonicalPath.pathString in includedLibraries

    fun needToBuild() = config.ignoreCacheReason == null
            && (config.isFinalBinary || config.produce.isFullCache)
            && (autoCacheableFrom.isNotEmpty() || icEnabled)

    // Note: It's not totally clear, but likely the libraries in `uniqueNameToLibrary` should be in the reverse topo-order.
    private val uniqueNameToLibrary by lazy { config.klibDag.librariesReverseTopoSorted.associateBy { it.uniqueName } }

    private val caches = mutableMapOf<KotlinLibrary, CachedLibraries.Cache>()
    private val cacheRootDirectories = mutableMapOf<KotlinLibrary, String>()

    private val isMonolithicCacheBudgetEnabled: Boolean
        get() = config.batchedCacheBuild && configuration[BinaryOptions.monolithicCacheBatchBudget] != null
    private val monolithicCacheBatchBudget: Int =
            configuration[BinaryOptions.monolithicCacheBatchBudget]?.toInt() ?: DEFAULT_MONOLITHIC_BATCH_BUDGET_AMOUNT

    /**
     * What part of a library cache has been built during this compilation. See `wasRebuiltInThisRun`.
     */
    private sealed class RebuiltCache {
        /** The cache of the whole library. */
        object WholeLibrary : RebuiltCache()

        /** The per-file caches of the files with the given cache file IDs. */
        class Files : RebuiltCache() {
            val fileIds = mutableSetOf<String>()
        }
    }

    private val rebuiltCaches = mutableMapOf<KotlinLibrary, RebuiltCache>()

    /**
     * Whether the cache of the given file of [library] (or of the whole [library], if [fileId] is `null`) has been
     * built during this compilation.
     */
    fun wasRebuiltInThisRun(library: KotlinLibrary, fileId: String?): Boolean = when (val rebuiltCache = rebuiltCaches[library]) {
        null -> false
        RebuiltCache.WholeLibrary -> true
        is RebuiltCache.Files -> fileId in rebuiltCache.fileIds
    }

    // If libA depends on libB, then dependableLibraries[libB] contains libA.
    private val dependableLibraries = mutableMapOf<KotlinLibrary, MutableList<KotlinLibrary>>()

    private fun findAllDependable(libraries: List<KotlinLibrary>): Set<KotlinLibrary> {
        val visited = mutableSetOf<KotlinLibrary>()

        fun dfs(library: KotlinLibrary) {
            visited.add(library)
            dependableLibraries[library]?.forEach {
                if (it !in visited) dfs(it)
            }
        }

        libraries.forEach { if (it !in visited) dfs(it) }
        return visited
    }

    private data class LibraryFile(val library: KotlinLibrary, val file: String) {
        override fun toString() = "${library.uniqueName}|$file"
    }

    private val KotlinLibrary.isExternal: Boolean
        get() {
            val libraryCanonicalPath = Path(path.canonicalPathString())
            return autoCacheableFrom.any { libraryCanonicalPath.startsWith(it) }
        }

    private val KotlinLibrary.isBatchableExternalMonolithic: Boolean
        get() = !isCInteropLibrary()
                && !isNativeStdlib
                && !isImplicitlyLoadedFromKotlinNativeDistribution
                && (generateTestRunner == TestRunnerKind.NONE || canonicalPath.pathString !in includedLibraries)

    private val KotlinLibrary.isSubjectOfIC: Boolean
        get() = isExplicitlySpecifiedByUserInCLIArgument && !isExternal && !isNativeStdlib

    // Among the IC'ed libraries only the cinterop ones are cached monolithically (see buildLibraryCache).
    private val KotlinLibrary.isCachedPerFile: Boolean
        get() = isSubjectOfIC && !isCInteropLibrary()

    // Only monolithically cached non-distribution dependencies (auto-cached external libraries and IC'ed cinterop libraries)
    // contribute to the fingerprint: changes in the per-file cached dependencies are tracked by the dirty-file analysis,
    // and the distribution libraries only change together with the compiler fingerprint (they live in compiler's dist directory).
    private fun computeDependenciesFingerprint(library: KotlinLibrary): FingerprintHash {
        val monolithicallyCachedDependencies = config.klibDag.getAllDependencies(library).filter {
            !it.isCachedPerFile && !it.isImplicitlyLoadedFromKotlinNativeDistribution && !it.isNativeStdlib
        }
        return CachedLibraries.computeDependenciesFingerprint(monolithicallyCachedDependencies)
    }

    private val currentCompilerFingerprint by lazy { config.distribution.compilerFingerprint }

    // Returns a human-readable reason if the cache of an IC'ed library cannot be reused, or null if it is up to date.
    private fun staleCacheReason(library: KotlinLibrary, cache: CachedLibraries.Cache): String? {
        val metadata = when (cache) {
            is Monolithic -> cache.getMetadataOrNull() // A cinterop library.
            is PerFile -> {
                // All files of a per-file cache are produced against the same compiler and dependencies,
                // so any file's metadata identifies the fingerprints of the whole cache.
                val anyCachedFile = Path(cache.path).listDirectoryEntries().firstOrNull()?.name ?: return null
                cache.getMetadataOrNull(anyCachedFile)
            }
        }
        return when {
            metadata == null ->
                "has no metadata (it was produced by a compiler older than 2.2.20)"
            metadata.compilerFingerprint != currentCompilerFingerprint ->
                "was produced by a different compiler version"
            metadata.dependenciesFingerprint != computeDependenciesFingerprint(library) ->
                "was produced against different dependencies"
            metadata.newCompanionInitialization != library.newCompanionInitializationEnabled ->
                "was produced with a different companion initialization order"
            cache is Monolithic
                    && metadata.hash != SerializedKlibFingerprint(library.path.toFile()).klibFingerprint ->
                "does not match the current content of the library"
            else -> null
        }
    }

    /**
     * The dirty-file analysis only sees the libraries being linked: the cache of a library which is not among them is not updated
     * along with its dependencies, and nothing would notice that when the library comes back, since a recorded dependency
     * keeps no version of the file it points to. So remove such caches: they are rebuilt from scratch if their libraries return.
     *
     * Note: this implies that the incremental cache directory is not shared between the links of different binaries.
     */
    @OptIn(ExperimentalPathApi::class)
    private fun removeCachesOfNotLinkedLibraries() {
        val cacheDirectory = config.incrementalCacheDirectory!!
        // The directory is only created along with the first cache built in it.
        if (!cacheDirectory.isDirectory()) return
        val cacheNamesOfLinkedLibraries = config.klibDag.librariesReverseTopoSorted.flatMapTo(mutableSetOf()) {
            listOf(CachedLibraries.getPerFileCachedLibraryName(it), CachedLibraries.getCachedLibraryName(it))
        }
        cacheDirectory.listDirectoryEntries()
                .filter { it.isDirectory() && it.name !in cacheNamesOfLinkedLibraries }
                .forEach {
                    configuration.reportLog("Removing the incremental cache of a library which is not linked: $it")
                    it.deleteRecursively()
                }
    }

    @OptIn(ExperimentalPathApi::class)
    fun build() {
        val externalLibrariesToCache = mutableListOf<KotlinLibrary>()
        val icedLibraries = mutableListOf<KotlinLibrary>()
        val lastRebuiltArchives = mutableListOf<Path>()

        // Note: The libraries should be in the reverse topo-order here!
        config.klibDag.librariesReverseTopoSorted.forEach { library ->
            // For MinGW target avoid compiling caches for anything except stdlib.
            if (config.target == MINGW_X64 && !library.isNativeStdlib) {
                return@forEach
            }
            val isSubjectOfIC = library.isSubjectOfIC
            val cache = config.cachedLibraries.getLibraryCache(library, allowIncomplete = isSubjectOfIC)
            cache?.let {
                caches[library] = it
                cacheRootDirectories[library] = it.rootDirectory
            }
            if (isSubjectOfIC) {
                icedLibraries += library
            } else {
                if (cache == null) externalLibrariesToCache += library
            }
            config.klibDag.getDirectDependencies(library).forEach { dependency ->
                dependableLibraries.getOrPut(dependency) { mutableListOf() }.add(library)
            }
        }

        // [rebuiltLibraries] keeps every library built ahead of the per-library loop at the end, which then skips it.
        // The batched build also relies on it to tell which dependencies are already up to date at the moment of batching.
        val rebuiltLibraries = mutableSetOf<KotlinLibrary>()

        // Let's check if we can batch the external libraries to be built
        if (isMonolithicCacheBudgetEnabled && externalLibrariesToCache.size >= MIN_BATCH_SIZE) {

            for (library in externalLibrariesToCache) {
                if (library.isBatchableExternalMonolithic) continue
                if (config.klibDag.getAllDependencies(library).any { it !in cacheRootDirectories }) continue
                val builtCachePaths = buildLibraryCache(library, true, emptyList())
                if (builtCachePaths.isNotEmpty()) {
                    rebuiltLibraries += library
                    lastRebuiltArchives.addAll(builtCachePaths)
                }
            }

            tryBuildExternalMonolithicCacheBatch(externalLibrariesToCache, rebuiltLibraries)
                    ?.let { [batchLibraries, builtCachePaths] ->
                        rebuiltLibraries.addAll(batchLibraries)
                        lastRebuiltArchives.addAll(builtCachePaths)
                    }
        }

        for (library in externalLibrariesToCache) {
            if (library in externalLibrariesToCache) continue
            val builtCachePaths = buildLibraryCache(library, true, [])
            if (builtCachePaths.isNotEmpty()) {
                rebuiltLibraries += library
                lastRebuiltArchives.addAll(builtCachePaths)
            }
        }

        if (!icEnabled) {
            dumpLastRebuiltArchivesToDisk(lastRebuiltArchives)
            return
        }

        removeCachesOfNotLinkedLibraries()

        // The incremental dirty-file check later on only compares the IR content hash of each source file. So switching to
        // a different compiler without running `clean` would silently reuse the bitcode produced by the previous compiler,
        // leading to linkage/runtime errors. Each cache records the producing compiler's fingerprint, so force a full rebuild
        // of any cached library whose fingerprint does not match the current compiler. (Distribution/auto caches live inside
        // the compiler distribution directory so they are naturally rebuilt with each compiler version.)
        // Similarly, the dirty-file check doesn't notice changes in external cached dependencies if their caches already exist.
        // This happens when a dependency is changed to an already-cached version, e.g. rolled back to the version it had before
        // an update (KT-87194). Each cache records the fingerprint of such dependencies, so force a full rebuild whenever
        // it doesn't match the current dependencies.
        // The dirty-file check doesn't cover the monolithically cached cinterop libraries either: their caches are looked up
        // by the library name, so a changed library would silently reuse the stale cache (KT-87273). Each cache records
        // the fingerprint of its library, so force a rebuild whenever it doesn't match the current library.
        // The dirty-file check doesn't notice the library-wide switch of the companion initialization order either: it is
        // only recorded in the klib manifest (with `-Xcompanion-blocks`), yet affects the code generated for every file
        // of the library (KT-89390). Each cache records the order it was produced with, so force a full rebuild on a mismatch.
        // Caches produced by compilers older than 2.2.20 don't have the metadata at all; rebuild them as well (KT-87202).
        val staleCaches = icedLibraries.mapNotNull { library ->
            val cache = caches[library] ?: return@mapNotNull null
            staleCacheReason(library, cache)?.let { reason ->
                configuration.reportLog("Incremental cache for ${library.path} $reason; rebuilding it")
                library to cache
            }
        }

        // Unlike per-file caches, which are rebuilt in place file by file, a stale monolithic cache is deleted
        // and then rebuilt from scratch.
        val [staleMonolithicCaches, stalePerFileCaches] = staleCaches.partition { it.second is Monolithic }
        staleMonolithicCaches.forEach { [library, cache] ->
            Path(cache.rootDirectory).deleteRecursively()
            caches.remove(library)
            cacheRootDirectories.remove(library)
        }

        // Build all the monolithic (cinterop) caches right away: the dependent cache builds spawned below,
        // including the batched one, read them at their fixed name-keyed locations.
        for (library in icedLibraries) {
            if (library.isCachedPerFile || caches[library] != null) continue
            val builtCachePaths = buildLibraryCache(library, false, emptyList())
            if (builtCachePaths.isNotEmpty()) {
                rebuiltLibraries += library
                lastRebuiltArchives.addAll(builtCachePaths)
            }
        }

        // Every library dependable on one of the changed external libraries needs its cache to be fully rebuilt.
        val needFullRebuild = findAllDependable(externalLibrariesToCache) + stalePerFileCaches.map { it.first }

        val libraryFilesWithFqNames = mutableMapOf<KotlinLibrary, List<FileWithFqName>>()

        val changedFiles = mutableListOf<LibraryFile>()
        val removedFiles = mutableListOf<LibraryFile>()
        val addedFiles = mutableListOf<LibraryFile>()
        val reversedPerFileDependencies = mutableMapOf<LibraryFile, MutableList<LibraryFile>>()
        val librariesWithTrackedFiles = icedLibraries.filterTo(mutableSetOf()) { !it.isCInteropLibrary() }
        // The libraries from [needFullRebuild] are analyzed as well, even though all of their files are rebuilt anyway:
        // their dependents are not necessarily rebuilt (a stale per-file cache goes to [needFullRebuild] alone), so the changed
        // and removed files of such a library have to start the dirty-file walk below just like those of any other cached library.
        for (library in icedLibraries) {
            val cache = caches[library] ?: continue
            if (cache !is PerFile) {
                require(library.isCInteropLibrary())
                continue
            }

            val libraryCacheRootDir = Path(cache.path)
            val cachedFiles = libraryCacheRootDir.listDirectoryEntries().map { it.name }

            val actualFilesWithFqNames = library.getFilesWithFqNames()
            libraryFilesWithFqNames[library] = actualFilesWithFqNames
            val actualFiles = actualFilesWithFqNames.withIndex()
                    .associate { CacheSupport.cacheFileId(it.value.fqName, it.value.filePath) to it.index }
                    .toMutableMap()

            for (cachedFile in cachedFiles) {
                val libraryFile = LibraryFile(library, cachedFile)
                val fileIndex = actualFiles[cachedFile]
                if (fileIndex == null) {
                    removedFiles.add(libraryFile)
                } else {
                    actualFiles.remove(cachedFile)
                    val actualContentHash = SerializedIrFileFingerprint(library, fileIndex).fileFingerprint
                    // Missing metadata (a cache produced by a compiler older than 2.2.20) means the file has to be rebuilt.
                    val previousContentHash = cache.getMetadataOrNull(cachedFile)?.hash
                    // The code of a file depends on everything its IR references, even if nothing of that is used directly,
                    // hence the dirty files are found by the IR dependencies. The bitcode dependencies of a cache (they tell
                    // whose symbols the cached code uses, which is what the system linker needs) aren't looked at - they are
                    // a subset of the IR ones (some of the dependencies might get optimized away by the time codegen is run).
                    // The only exception is stdlib, but it's shipped along with the compiler and all the caches would be rendered
                    // stale in that case anyway.
                    val irDependencies = cache.getFileIrDependencies(cachedFile)
                    // A recorded dependency on a library that is not among the resolved libraries anymore
                    // (e.g. the module was removed from the project after the cache had been built, KT-61644)
                    // means the file has to be rebuilt (the cache references a missing library which would lead
                    // to a linkage error otherwise); there is nothing to propagate through such an edge.
                    val [knownIrDependencies, removedIrDependencies] = irDependencies.referencedFiles
                            .partition { it.libraryName in uniqueNameToLibrary }
                    if (previousContentHash != actualContentHash || removedIrDependencies.isNotEmpty())
                        changedFiles.add(libraryFile)

                    for ((val libraryName, val fileId) in knownIrDependencies) {
                        val dependency = uniqueNameToLibrary[libraryName]!!
                        // Most of the dependencies are usually on stdlib and external libraries, which are never walked through.
                        if (dependency !in librariesWithTrackedFiles) continue
                        reversedPerFileDependencies
                                .getOrPut(LibraryFile(dependency, fileId)) { mutableListOf() }
                                .add(libraryFile)
                    }
                }
            }
            for (newFile in actualFiles.keys)
                addedFiles.add(LibraryFile(library, newFile))
        }

        configuration.reportLog("IC analysis results")
        configuration.reportLog("    CACHED:")
        icedLibraries.filter { caches[it] != null }.forEach { configuration.reportLog("        ${it.path}") }
        configuration.reportLog("    CLEAN BUILD:")
        icedLibraries.filter { caches[it] == null }.forEach { configuration.reportLog("        ${it.path}") }
        configuration.reportLog("    FULL REBUILD:")
        icedLibraries.filter { it in needFullRebuild }.forEach { configuration.reportLog("        ${it.path}") }
        configuration.reportLog("    ADDED FILES:")
        addedFiles.forEach { configuration.reportLog("        $it") }
        configuration.reportLog("    REMOVED FILES:")
        removedFiles.forEach { configuration.reportLog("        $it") }
        configuration.reportLog("    CHANGED FILES:")
        changedFiles.forEach { configuration.reportLog("        $it") }

        val dirtyFiles = mutableSetOf<LibraryFile>()

        fun dfs(libraryFile: LibraryFile) {
            dirtyFiles += libraryFile
            reversedPerFileDependencies[libraryFile]?.forEach {
                if (it !in dirtyFiles) dfs(it)
            }
        }

        removedFiles.forEach {
            if (it !in dirtyFiles) dfs(it)
        }
        changedFiles.forEach {
            if (it !in dirtyFiles) dfs(it)
        }
        dirtyFiles.addAll(addedFiles)

        removedFiles.forEach {
            dirtyFiles.remove(it)
            Path(caches[it.library]!!.rootDirectory).resolve(it.file).deleteRecursively()
        }
        // The dirty files of the fully rebuilt libraries only matter as the sources of the walk: the whole cache is rebuilt anyway.
        dirtyFiles.removeAll { it.library in needFullRebuild }

        val groupedDirtyFiles = dirtyFiles.groupBy { it.library }
        configuration.reportLog("    DIRTY FILES:")
        groupedDirtyFiles.values.flatten().forEach {
            configuration.reportLog("        $it")
        }

        // The dirty files of each library resolved to the paths of the source files, which is what a cache build
        // takes (see [NativeConfigurationKeys.FILES_TO_CACHE] and [CacheBatchMember.PerFile.filesToCache]). Note: A library
        // from [needFullRebuild] never has an entry here (its dirty files were dropped above) because it is rebuilt whole.
        val dirtyFilesToCache = groupedDirtyFiles.mapValues { [library, libraryFiles] ->
            val filesWithFqNames = libraryFilesWithFqNames[library]!!.associateBy { (val filePath, val fqName) ->
                CacheSupport.cacheFileId(fqName, filePath)
            }
            libraryFiles.map { filesWithFqNames[it.file]!!.filePath }
        }

        if (config.batchedCacheBuild) {
            tryBuildCacheBatch(icedLibraries, needFullRebuild, dirtyFilesToCache, rebuiltLibraries)
                    ?.let { [batchLibraries, builtCachePaths] ->
                        rebuiltLibraries.addAll(batchLibraries)
                        lastRebuiltArchives.addAll(builtCachePaths)
                    }
        }

        for (library in icedLibraries) {
            if (library in rebuiltLibraries) continue
            val filesToCache = dirtyFilesToCache[library].orEmpty()

            val isFirstBuild = caches[library] == null

            val builtCachePaths = when {
                library in needFullRebuild -> {
                    buildLibraryCache(library, false, emptyList())
                }
                isFirstBuild || filesToCache.isNotEmpty() -> {
                    buildLibraryCache(library, false, filesToCache)
                }
                else -> emptyList()
            }

            lastRebuiltArchives.addAll(builtCachePaths)
        }

        dumpLastRebuiltArchivesToDisk(lastRebuiltArchives)
    }

    private fun tryBuildExternalMonolithicCacheBatch(
            libraries: List<KotlinLibrary>,
            rebuiltLibraries: Set<KotlinLibrary>
    ): Pair<List<KotlinLibrary>, List<Path>>? {
        if (monolithicCacheBatchBudget <= 0) return null // With no meaningful budget, there is nothing we can build

        val candidates = libraries.filter { it !in rebuiltLibraries && it.isBatchableExternalMonolithic }
        if (candidates.size < MIN_BATCH_SIZE) return null

        val candidatesSet = candidates.toSet()

        val batch = candidates.filter { candidate ->
            val candidateDependencies = config.klibDag.getAllDependencies(candidate)
            candidateDependencies.all { dependency ->
                dependency in candidatesSet || dependency in rebuiltLibraries || dependency in cacheRootDirectories
            }
        }
        val batchSet = batch.toSet()
        val excludedFromBatch = (candidates - batchSet)
        if (excludedFromBatch.isNotEmpty()) {
            configuration.reportLog("EXCLUDED FROM MONOLITHIC BATCH (a dependency has pending rebuilds): " +
                    excludedFromBatch.joinToString { it.uniqueName })
        }
        if (batch.size < MIN_BATCH_SIZE) return null

        val nonConflictingGroups = splitIntoNonConflictingGroups(batch, batchSet)
        val batchGroups = nonConflictingGroups.flatMap { group ->
            createBatchGroups(group, monolithicCacheBatchBudget)
        }
        if (batchGroups.all { it.size < MIN_BATCH_SIZE }) return null

        val builtLibraries = mutableListOf<KotlinLibrary>()
        val builtArchives = mutableListOf<Path>()
        for (subBatch in batchGroups) {
            val archives = if (subBatch.size == 1) {
                buildLibraryCache(subBatch.single(), isExternal = true, filesToCache = emptyList())
            } else {
                buildMonolithicCacheBatch(subBatch)
            }
            builtLibraries.addAll(subBatch)
            builtArchives.addAll(archives)
        }

        return builtLibraries to builtArchives
    }

    private fun buildMonolithicCacheBatch(batch: List<KotlinLibrary>): List<Path> {
        val cacheDirectories = batch.associateWith { library ->
            CachedLibraries.computeLibraryCacheDirectory(config.autoCacheDirectory, library, config.klibDag)
        }
        val outputs = batch.associateWith { library ->
            cacheDirectories[library]!!.resolve(CachedLibraries.getCachedLibraryName(library))
        }
        // Prepare the file-system by creating cache directories
        cacheDirectories.values.forEach { it.createDirectories() }

        // Cache building can happening in other Kotlin/Native processes as well. Therefore conflicts may appear.
        // To avoid so, we lock the flocks in canonical sorted path order.
        val lockFiles = outputs.values
                .map { Path("${it.absolutePathString()}.lock") }
                .distinct()
                .sortedBy { it.absolutePathString() }

        withExclusiveFileLocks(lockFiles) {
            val librariesToBuild = buildList {
                for (library in batch) {
                    val output = outputs[library]!!
                    // Maybe another process built that library, we need to update our internal state
                    // if that is the case
                    if (output.exists()) {
                        cacheRootDirectories[library] = output.absolutePathString()
                    } else {
                        add(library)
                    }
                }
            }

            when {
                librariesToBuild.isEmpty() -> return@withExclusiveFileLocks
                librariesToBuild.size == 1 -> {
                    val library = librariesToBuild.single()
                    val dependencies = config.klibDag.getAllDependencies(library).toList()
                    val dependencyCaches = dependencies.map { cacheRootDirectories[it]!! }
                    configuration.reportLog("CACHING ${library.path}")
                    tryBuildingLibraryCache(
                            library = library,
                            dependencies = dependencies,
                            dependencyCaches = dependencyCaches,
                            libraryCacheDirectory = cacheDirectories[library]!!,
                            makePerFileCache = false,
                            filesToCache = [],
                            libraryCache = outputs[library]!!,
                    )
                }
                else -> {
                    val librariesToBuildSet = librariesToBuild.toSet()
                    val dependencies = librariesToBuild.flatMap { config.klibDag.getAllDependencies(it) }
                            .distinct()
                            .filter { it !in librariesToBuildSet }
                    val dependencyCaches = dependencies.map { cacheRootDirectories[it]!! }

                    configuration.reportLog("CACHING BATCH: ${librariesToBuild.joinToString { it.uniqueName }}")
                    librariesToBuild.forEach { library -> configuration.reportLog("    ${library.path}") }

                    trySpawningCacheBuild(
                            libraries = librariesToBuild,
                            dependencies = dependencies,
                            dependencyCaches = dependencyCaches,
                            cacheDirectory = config.autoCacheDirectory,
                            makePerFileCache = false,
                            outputs = librariesToBuild.map { outputs[it]!! },
                    ) {
                        val cacheBatch = librariesToBuild.associate { kotlinLibrary ->
                            kotlinLibrary.canonicalPath.pathString to CacheBatchMember.Monolithic(
                                    outputCacheDirectory = cacheDirectories[kotlinLibrary]!!,
                            )
                        }
                        put(CACHE_BATCH, cacheBatch)
                    }

                    for (library in librariesToBuildSet) {
                        cacheRootDirectories[library] = outputs.getValue(library).absolutePathString()
                        recordRebuiltCacheFiles(library, makePerFileCache = false, emptyList())
                    }
                }
            }
        }

        return batch.flatMap { library ->
            library.getMonolithicCachedBinaryFilePaths(outputs.getValue(library).absolute())
        }
    }

    private fun withExclusiveFileLocks(lockFiles: List<Path>, index: Int = 0, action: () -> Unit) {
        if (index !in lockFiles.indices) {
            action()
            return
        }
        withExclusiveFileLock(lockFiles[index], retryTimeout = 200.milliseconds) {
            withExclusiveFileLocks(lockFiles, index + 1, action) // Try acquiring next file lock
        }
    }

    /**
     * Builds in spawned batched compilations the per-file caches of all the libraries that need rebuilding:
     * the ones having no cache at all (on a clean build that is every library) and the ones from [needFullRebuild],
     * both built whole, as well as the ones having dirty files, which rebuild only those, reusing the caches
     * of their other files (see [dirtyFilesToCache]).
     *
     * A batched compilation creates the IR linker once and thus deserializes the common dependencies
     * (like stdlib) once instead of multiple times (once per library).
     *
     * The linker maps every signature to a single declaration, and a batch deserializes the files being rebuilt across all
     * its libraries (as well as referenced declarations from their dependencies) in a single linker, so two libraries sharing
     * a top-level signature (e.g. identical `internal` top-level functions in the same package) could clash with
     * "symbol is already bound" or resolve to the wrong body. Such libraries are put into separate batches, built one after
     * another in the dependency order.
     *
     * Returns the libraries built together with their binary archives, or null if batching is not applicable.
     */
    private fun tryBuildCacheBatch(
            libraries: List<KotlinLibrary>,
            needFullRebuild: Set<KotlinLibrary>,
            dirtyFilesToCache: Map<KotlinLibrary, List<String>>,
            rebuiltLibraries: Set<KotlinLibrary>,
    ): Pair<List<KotlinLibrary>, List<Path>>? {
        val candidates = libraries.filter {
            it.isCachedPerFile
                    && (it !in caches || it in needFullRebuild || it in dirtyFilesToCache)
                    && (generateTestRunner == NONE || !it.needsDedicatedCacheBuild) // Left to the per-library builds.
        }
        if (candidates.size < 2) return null // No benefit from batching build.
        val candidatesSet = candidates.toSet()
        val dirtyLibraries = dirtyFilesToCache.keys
        // A batch member may only depend on other members - a dependency with pending rebuilds is rebuilt by
        // the very same batched compilation when it is a member itself - and on up-to-date caches. A dependency
        // with pending rebuilds left out of the batch must be rebuilt before its dependents (which the
        // per-library loop does by following the reverse topo-order), so its dependents cannot be batched.
        val batch = candidates.filter { candidate ->
            config.klibDag.getAllDependencies(candidate).all { dependency ->
                dependency in candidatesSet || dependency in rebuiltLibraries
                        || (dependency in cacheRootDirectories && dependency !in dirtyLibraries && dependency !in needFullRebuild)
            }
        }
        val batchSet = batch.toSet()
        (candidates - batchSet).takeIf { it.isNotEmpty() }?.let { excluded ->
            configuration.reportLog("EXCLUDED FROM BATCH (a dependency has pending rebuilds): ${excluded.joinToString { it.uniqueName }}")
        }
        if (batch.size < 2) return null

        val groups = splitIntoNonConflictingGroups(batch, batchSet)
        if (groups.all { it.size < 2 }) return null // Nothing left to batch.

        val builtLibraries = mutableListOf<KotlinLibrary>()
        val builtArchives = mutableListOf<Path>()
        for (group in groups) {
            val archives = buildCacheBatch(group, dirtyFilesToCache)
            builtLibraries.addAll(group)
            builtArchives.addAll(archives)
        }
        return builtLibraries to builtArchives
    }

    /**
     * Splits [batch] (in the reverse topo-order) into groups having no common cross-library top-level signatures.
     * The groups are ordered so that each library goes after all its dependencies from [batch]: a library joins
     * the first group it does not conflict with among the groups not preceding those of its dependencies.
     *
     * The check covers everything a group's compilation loads, i.e. the members together with their (cached)
     * dependencies: a dependency with the same signature as a library from another member's closure would be resolved
     * to whichever of the two got deserialized first (e.g. inside a cached inline function body), silently binding to the
     * wrong body. Each per-library build loads only its own closure, so a clash within a single closure is pre-existing
     * and not of the batching's concern. However, which of the clashing declarations gets reached depends on what else
     * is compiled alongside (only one of them might be reached by the library's own build). Thus, a group whose loaded
     * libraries share a signature conservatively doesn't grow any further.
     */
    private fun splitIntoNonConflictingGroups(batch: List<KotlinLibrary>, batchSet: Set<KotlinLibrary>): List<List<KotlinLibrary>> {
        class Group {
            val libraries = mutableListOf<KotlinLibrary>()
            val loadedLibraries = mutableSetOf<KotlinLibrary>()
            val signatureOwners = mutableMapOf<IdSignature, KotlinLibrary>()
            var sealed = false // Some of the loaded libraries share a signature.
        }

        val signaturesCache = mutableMapOf<KotlinLibrary, Set<IdSignature>>()
        fun KotlinLibrary.signatures() = signaturesCache.getOrPut(this) { getTopLevelNonPrivateSignatures() }

        fun KotlinLibrary.loadedClosure(): List<KotlinLibrary> =
                listOf(this) + config.klibDag.getAllDependencies(this).filter {
                    !it.isImplicitlyLoadedFromKotlinNativeDistribution && !it.isNativeStdlib && !it.isCInteropLibrary()
                }

        // The groups are built in order (groups[0] is built first, groups[1] is the next, ...)
        val groups = mutableListOf(Group()) // The list always contains one dummy group at the end to not bother with empty list.
        val groupIndices = mutableMapOf<KotlinLibrary, Int>()
        for (library in batch) {
            val closure = library.loadedClosure()
            val firstAllowedIndex = config.klibDag.getAllDependencies(library)
                    .filter { it in batchSet }
                    // A library can't be placed into a group built before its dependencies.
                    .maxOfOrNull { groupIndices.getValue(it) } ?: 0
            var groupIdx = firstAllowedIndex
            do {
                val group = groups[groupIdx++]
                var hasConflicts = group.sealed
                if (hasConflicts) continue // A sealed group has conflicts by definition.
                var index = 0
                do {
                    val loaded = closure[index++]
                    if (loaded in group.loadedLibraries) continue // The already loaded libraries are the same ones, not clashing.
                    val conflict = loaded.signatures().firstOrNull { it in group.signatureOwners } ?: continue
                    hasConflicts = true
                    val owner = group.signatureOwners[conflict]!!
                    val ownerMember = group.libraries.first { owner == it || owner in config.klibDag.getAllDependencies(it) }
                    configuration.reportLog(
                            "SPLITTING BATCH: ${library.uniqueName} and ${ownerMember.uniqueName} share a top-level signature: $conflict" +
                                    (if (loaded != library || owner != ownerMember) " (via ${loaded.uniqueName} and ${owner.uniqueName})" else ""))
                } while (index < closure.size && !hasConflicts)
            } while (groupIdx < groups.size && hasConflicts)
            if (groupIdx == groups.size)
                groups.add(Group()) // The dummy group has been used - add a new one.
            val group = groups[--groupIdx]
            group.libraries.add(library)
            groupIndices[library] = groupIdx
            // Note: A clash inside the closure itself is pre-existing (see above), so the closure is added unconditionally,
            // but the group gets sealed.
            for (loaded in closure) {
                if (!group.loadedLibraries.add(loaded)) continue // Already added by other group's member.
                for (signature in loaded.signatures()) {
                    // Note: although here group-wide signatureOwners is used, a conflict can only be inside the closure because
                    // otherwise it would have been found in the previous loop and current group wouldn't have been picked.
                    val owner = group.signatureOwners.putIfAbsent(signature, loaded) ?: continue
                    if (!group.sealed) {
                        group.sealed = true
                        configuration.reportLog(
                                "SEALING BATCH: ${library.uniqueName} loads ${owner.uniqueName} and ${loaded.uniqueName}" +
                                        " sharing a top-level signature: $signature")
                    }
                }
            }
        }

        groups.removeLast() // Remove the (empty) dummy group.
        return groups.map { it.libraries }
    }

    /**
     * The signatures of the library's top-level declarations that might clash across libraries.
     */
    private fun KotlinLibrary.getTopLevelNonPrivateSignatures(): Set<IdSignature> =
            IdSignaturesExtractorFromKlibWithIndices(this, IdSignaturesExtractorFromRegularKlib(this))
                    .extractOnlyTopLevelPublicSignatures() // Internal are also included in the result.
                    .declaredSignatures

    /**
     * Builds the per-file caches of [batch] (whole libraries or only the files in [dirtyFilesToCache]) in a single
     * spawned compilation and returns the rebuilt binary archives.
     */
    @OptIn(ExperimentalPathApi::class)
    private fun buildCacheBatch(
            batch: List<KotlinLibrary>,
            dirtyFilesToCache: Map<KotlinLibrary, List<String>>,
    ): List<Path> {
        val batchSet = batch.toSet()
        val cacheDirectory = config.incrementalCacheDirectory!!
        val outputs = batch.associateWith { cacheDirectory.resolve(CachedLibraries.getPerFileCachedLibraryName(it)) }
        val filesToCache = batch.associateWith { dirtyFilesToCache[it].orEmpty() }

        val dependencies = batch.flatMap { config.klibDag.getAllDependencies(it) }
                .distinct()
                .filter { it !in batchSet }
                .sortedBy { config.loadedKlibs.libraryRank[it] } // Always keep dependencies in CLI order!

        // The members built whole are built from scratch: drop the stale caches of the [needFullRebuild] ones
        // as well as any incomplete leftovers of an interrupted build. The other members are rebuilt in place:
        // their caches must survive, both for this compilation (it loads the not rebuilt files from them)
        // and for the following ones.
        outputs.forEach { [library, output] ->
            if (filesToCache.getValue(library).isNotEmpty()) return@forEach
            output.deleteRecursively()
            caches.remove(library)
        }
        cacheDirectory.createDirectories()
        configuration.reportLog("CACHING BATCH: ${batch.joinToString { it.uniqueName }}")
        batch.forEach { library ->
            configuration.reportLog("    ${library.path}")
            filesToCache.getValue(library).forEach { configuration.reportLog("        $it") }
        }
        trySpawningCacheBuild(
                libraries = batch,
                dependencies = dependencies,
                dependencyCaches = dependencies.map { cacheRootDirectories.getValue(it) },
                cacheDirectory = cacheDirectory,
                makePerFileCache = true,
                outputs = outputs.values.toList(),
        ) {
            val cacheBatch = batch.associate { kotlinLibrary ->
                kotlinLibrary.canonicalPath.pathString to CacheBatchMember.PerFile(
                        dependenciesFingerprint = computeDependenciesFingerprint(kotlinLibrary),
                        filesToCache = filesToCache.getValue(kotlinLibrary)
                )
            }
            put(CACHE_BATCH, cacheBatch)
            setupBuildSpecificDebugInfoOptions()
        }

        val rebuiltArchives = mutableListOf<Path>()
        outputs.forEach { [library, output] ->
            cacheRootDirectories[library] = output.absolutePathString()
            val files = filesToCache.getValue(library)
            rebuiltArchives.addAll(library.getPerFileCachedBinaryFilePaths(output, files))

            recordRebuiltCacheFiles(library, makePerFileCache = true, files)
        }
        return rebuiltArchives
    }

    private fun KotlinLibrary.getPerFileCachedBinaryFilePaths(cacheRoot: Path, filesToCache: List<String>): List<Path> {
        // Restrict to the files rebuilt this run (empty = whole-library build) so the IC build output doesn't list untouched files as rebuilt.
        val filesToCacheSet = filesToCache.toSet()
        return getFilesWithFqNames()
                .filter { filesToCacheSet.isEmpty() || it.filePath in filesToCacheSet }
                .map { (val filePath, val fqName) ->
                    val fileId = CacheSupport.cacheFileId(fqName, filePath)
                    cacheRoot.resolve(fileId).resolve("bin").resolve("lib$fileId.a")
                }
    }

    private fun KotlinLibrary.getMonolithicCachedBinaryFilePaths(cacheRoot: Path): List<Path> {
        val libraryFilename = "lib${CachedLibraries.getCachedLibraryName(this)}.a"
        return listOf(cacheRoot.resolve("bin").resolve(libraryFilename))
    }

    private fun buildLibraryCache(library: KotlinLibrary, isExternal: Boolean, filesToCache: List<String>): List<Path> {
        val dependencies = config.klibDag.getAllDependencies(library)
                .sortedBy { config.loadedKlibs.libraryRank[it] } // Always keep dependencies in CLI order!

        val dependencyCaches = dependencies.map {
            cacheRootDirectories[it] ?: run {
                configuration.reportLog("SKIPPING ${library.path} as some of the dependencies aren't cached")
                return emptyList()
            }
        }

        configuration.reportLog("CACHING ${library.path}")
        filesToCache.forEach { configuration.reportLog("    $it") }

        // Produce monolithic caches for external libraries for now, except debug stdlib:
        // its cache is per-file by default (see [NativeSecondStageCompilationConfig.perFileCacheForStdlib]),
        // so when it has to be rebuilt here it must match the per-file layout the distribution ships.
        val makePerFileCache = !library.isCInteropLibrary() &&
                (!isExternal || (library.isNativeStdlib && config.perFileCacheForStdlib)) &&
                !(library.isNativeStdlib && config.optimizationsEnabled)

        val libraryCacheDirectory = when {
            library.isImplicitlyLoadedFromKotlinNativeDistribution || library.isNativeStdlib -> config.systemCacheDirectory
            isExternal -> CachedLibraries.computeLibraryCacheDirectory(
                    config.autoCacheDirectory, library, config.klibDag)
            else -> config.incrementalCacheDirectory!!
        }
        val libraryCache = libraryCacheDirectory.resolve(
                if (makePerFileCache)
                    CachedLibraries.getPerFileCachedLibraryName(library)
                else
                    CachedLibraries.getCachedLibraryName(library)
        )
        libraryCacheDirectory.createDirectories()

        /*
         * Use lock file to not allow caches building in parallel. Actually, this is OK (there are some synchronization
         * mechanisms in the compiler) but may take up a lot of memory (especially when building stdlib cache). In particular,
         * this happens during some tests which specify certain binary options which won't allow to use the precompiled caches.
         */
        val lockFileName = "${libraryCache.absolutePathString()}.lock"
        val lockFile = if (isExternal) {
            // External (system/auto) caches are shared between processes and may be built
            // in parallel so guard their construction with a file lock.
            Path(lockFileName)
        } else {
            // Incremental caches live in a per-project directory and are never built in parallel.
            null
        }

        buildUnderFileLock(lockFile, skipBuildAction = {
            libraryCache.exists().also {
                if (it) cacheRootDirectories[library] = libraryCache.absolutePathString()
            }
        }) {
            tryBuildingLibraryCache(library, dependencies, dependencyCaches, libraryCacheDirectory, makePerFileCache, filesToCache, libraryCache)
        }

        val cacheRootPath = libraryCache.absolute()

        return if (makePerFileCache) {
            library.getPerFileCachedBinaryFilePaths(cacheRootPath, filesToCache)
        } else {
            library.getMonolithicCachedBinaryFilePaths(cacheRootPath)
        }
    }

    /**
     * If [lockFile] is `null`, performs [buildAction] without any synchronization.
     * Otherwise, acquires an OS-level file lock on [lockFile] (see [withExclusiveFileLock]), calls [skipBuildAction]
     * under the lock to check whether the build should be skipped (e.g. the cache was already built by another process),
     * and if not, runs [buildAction] under the lock.
     *
     * Note: it is not absolutely necessary to always achieve mutual exclusion: the [buildAction] is
     * thread-safe and idempotent. The goal of the synchronization is to avoid memory pressure
     * caused by simultaneous build of the cache for a large library like stdlib.
     */
    private fun buildUnderFileLock(
            lockFile: Path?,
            skipBuildAction: () -> Boolean,
            buildAction: () -> Unit,
    ) {
        if (lockFile == null) {
            return buildAction()
        }

        withExclusiveFileLock(lockFile, retryTimeout = 200.milliseconds) {
            if (!skipBuildAction()) buildAction()
        }
    }

    @OptIn(ExperimentalPathApi::class)
    private fun tryBuildingLibraryCache(
            library: KotlinLibrary,
            dependencies: List<KotlinLibrary>,
            dependencyCaches: List<String>,
            libraryCacheDirectory: Path,
            makePerFileCache: Boolean,
            filesToCache: List<String>,
            libraryCache: Path,
    ) {
        configuration.reportLog(
                "-p static_cache -Xadd-cache=${library.path} \\\n" +
                        dependencies.joinToString("\n") { "-library ${it.canonicalPath.pathString} \\" } + "\n" +
                        dependencies.zip(dependencyCaches).joinToString("\n") { [dependency, dependencyCache] ->
                            "-Xcached-library=${dependency.canonicalPath.pathString},$dependencyCache \\"
                        } + "\n" +
                        "-Xcache-directory=${libraryCacheDirectory.absolutePathString()}\n"
        )
        trySpawningCacheBuild(
                listOf(library),
                dependencies,
                dependencyCaches,
                libraryCacheDirectory,
                makePerFileCache,
                listOf(libraryCache),
        ) {
            val libraryPath = library.canonicalPath.pathString
            konanLibraryToAddToCache = libraryPath
            if (libraryPath in this@CacheBuilder.includedLibraries) {
                konanFriendLibraries = friendLibraryPaths
                val generateTestRunner = this@CacheBuilder.generateTestRunner
                if (generateTestRunner != TestRunnerKind.NONE) {
                    this.generateTestRunner = generateTestRunner
                    konanIncludedLibraries = listOf(libraryPath)
                    configuration.testDumpOutputPath?.let { testDumpOutputPath = it }
                }
            }
            if (library.isSubjectOfIC) {
                cachedLibraryDependenciesFingerprint = computeDependenciesFingerprint(library).toString()
                setupBuildSpecificDebugInfoOptions()
            }
            if (filesToCache.isNotEmpty())
                this.filesToCache = filesToCache
        }

        cacheRootDirectories[library] = libraryCache.absolutePathString()

        recordRebuiltCacheFiles(library, makePerFileCache, filesToCache)
    }

    /**
     * The paths in the debug info are specific to the build, so the options controlling them aren't a part of the cache flavor
     * and are only passed to the builds of the caches which aren't shared between the projects.
     */
    private fun CompilerConfiguration.setupBuildSpecificDebugInfoOptions() {
        putIfNotNull(DEBUG_PREFIX_MAP, config.configuration[DEBUG_PREFIX_MAP])
        putIfNotNull(BinaryOptions.debugCompilationDir, config.configuration[BinaryOptions.debugCompilationDir])
    }

    /**
     * Spawns a compilation building the caches of [libraries] (located at [outputs]) in [cacheDirectory]
     * against the [dependencies] cached at [dependencyCaches].
     * [setupConfiguration] adds the options specific to the particular build.
     */
    @OptIn(ExperimentalPathApi::class)
    private fun trySpawningCacheBuild(
            libraries: List<KotlinLibrary>,
            dependencies: List<KotlinLibrary>,
            dependencyCaches: List<String>,
            cacheDirectory: Path,
            makePerFileCache: Boolean,
            outputs: List<Path>,
            setupConfiguration: CompilerConfiguration.() -> Unit,
    ) {
        val dependenciesAndLibraries = (dependencies + libraries)
                .sortedBy { config.loadedKlibs.libraryRank[it] } // Always keep libraries in CLI order!

        try {
            compilationSpawner.spawn(config.additionalCacheFlags /* TODO: Some way to put them directly to CompilerConfiguration? */) {
                config.configuration.konanHome?.let { konanHome = it }
                setupCommonOptionsForCaches(config)
                konanProducedArtifactKind = STATIC_CACHE
                // CHECK_DEPENDENCIES is computed based on outputKind, which is overwritten in the line above
                // So we have to change CHECK_DEPENDENCIES accordingly, otherwise they might not be downloaded (see KT-67547)
                checkDependencies = true
                konanNoDefaultLibs = true
                konanNoStdlib = true
                konanLibraries = dependenciesAndLibraries.map { it.canonicalPath.pathString }
                cachedLibraries = dependencies.zip(dependencyCaches).associate { [dependency, dependencyCache] ->
                    dependency.canonicalPath.pathString to dependencyCache
                }
                cacheDirectories = listOf(cacheDirectory.absolutePathString())
                this.makePerFileCache = makePerFileCache
                serializedKlibDag = config.klibDag.serialize() // Put the DAG of dependencies to compiler configuration to avoid re-computing it again.
                setupConfiguration()
            }
        } catch (t: Throwable) {
            outputs.forEach {
                try {
                    it.deleteRecursively()
                } catch (_: Throwable) {
                    // Nothing to do.
                }
            }
            val message = (t as? CompilationErrorException)?.message
                    ?: run {
                        val workaround = when {
                            // The stdlib per-file cache is a system cache, not part of incremental compilation.
                            makePerFileCache && libraries.singleOrNull()?.isNativeStdlib == true ->
                                "stdlib per-file cache (-Xbinary=perFileCacheForStdlib=false)"
                            makePerFileCache ->
                                "incremental compilation (kotlin.incremental.native=false)"
                            else ->
                                "compiler caches (https://kotl.in/disable-native-cache)"
                        }
                        val cacheDescription = libraries.singleOrNull()?.let { "cache for ${it.path}" }
                                ?: "batched cache for [${libraries.joinToString { it.uniqueName }}]"
                        @Suppress("IncorrectFormatting") val extraUserInfo =
                                """
                                    Failed to build $cacheDescription.
                                    As a workaround, please try to disable $workaround

                                    Also, consider filing an issue with full Gradle log here: https://kotl.in/issue
                                    """.trimIndent()
                        "$extraUserInfo\n\n${t.message}\n\n${t.stackTraceToString()}"
                    }
            configuration.reportCompilationErrorAndThrow(message)
        }
    }

    private fun recordRebuiltCacheFiles(library: KotlinLibrary, makePerFileCache: Boolean, filesToCache: List<String>): Unit {
        val filesToCacheSet = filesToCache.toSet()
        when {
            makePerFileCache && filesToCacheSet.isNotEmpty() -> {
                val rebuiltFiles = when (val rebuiltCache = rebuiltCaches.getOrPut(library) { RebuiltCache.Files() }) {
                    RebuiltCache.WholeLibrary -> return // Already covers every file of the library.
                    is RebuiltCache.Files -> rebuiltCache.fileIds
                }
                library.getFilesWithFqNames()
                        .filter { it.filePath in filesToCacheSet }
                        .forEach { rebuiltFiles += CacheSupport.cacheFileId(it.fqName, it.filePath) }
            }
            else -> {
                rebuiltCaches[library] = RebuiltCache.WholeLibrary
            }
        }
    }

    private fun dumpLastRebuiltArchivesToDisk(lastRebuiltArchives: List<Path>) {
        config.dumpBuiltCachesTo?.let { outputPath ->
            val rebuiltArchivesFile = Path(outputPath)
            val fileContent = if (lastRebuiltArchives.isEmpty())
                ""
            else
                lastRebuiltArchives.joinToString("\n") { it.absolutePathString() } + "\n"
            rebuiltArchivesFile.writeText(fileContent)
        }
    }
}
