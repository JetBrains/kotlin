/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.konan.target.LinkerOutputKind
import org.jetbrains.kotlin.library.uniqueName
import kotlin.io.path.Path
import kotlin.io.path.name

/**
 * Check if we should link static caches into an object file before running full linkage.
 */
internal fun shouldPerformPreLink(config: NativeSecondStageCompilationConfig, caches: ResolvedCacheBinaries, linkerOutputKind: LinkerOutputKind): Boolean {
    // Pre-link is only useful when producing static library. Otherwise its just a waste of time.
    val isStaticLibrary = linkerOutputKind == LinkerOutputKind.STATIC_LIBRARY &&
            config.isFinalBinary
    val enabled = config.cacheSupport.preLinkCaches
    val nonEmptyCaches = caches.static.isNotEmpty()
    return isStaticLibrary && enabled && nonEmptyCaches
}

/**
 * List of cache binaries that are required for the final artifact.
 * [static] is a list of static libraries (e.g. "libcache.a")
 * [dynamic] is a list of dynamic libraries (e.g. "libcache.dylib")
 */
internal class ResolvedCacheBinaries(val static: List<String>, val dynamic: List<String>) {
    fun isEmpty(): Boolean = static.isEmpty() && dynamic.isEmpty()
}

/**
 * Find binary files for compiler caches that are actually required for the linkage.
 */
internal fun resolveCacheBinaries(
        cachedLibraries: CachedLibraries,
        dependenciesTrackingResult: DependenciesTrackingResult,
): ResolvedCacheBinaries {

    val staticCaches = mutableListOf<String>()
    val dynamicCaches = mutableListOf<String>()

    dependenciesTrackingResult.allCachedBitcodeDependencies
            .sortedBy { it.library.uniqueName }
            .forEach { (val library, val kind) ->
                // Maybe turn it into a warning and continue linkage without caches?
                val cache = cachedLibraries.getLibraryCache(library) ?: error("Library $library is expected to be cached")

                val targetList = when (cache.kind) {
                    CachedLibraries.Kind.DYNAMIC -> dynamicCaches
                    CachedLibraries.Kind.STATIC -> staticCaches
                    CachedLibraries.Kind.HEADER -> error("Header cache ${cache.path} cannot be used for linking")
                }

                val newAddition = when (kind) {
                    is DependenciesTracker.DependencyKind.CertainFiles if cache is CachedLibraries.Cache.PerFile ->
                        kind.files.sortedBy { it.fileId }.map { cache.getFileBinaryPath(it.fileId) }
                    else -> cache.binariesPaths.sortedBy { Path(it).name }
                }

                targetList += newAddition
            }

    return ResolvedCacheBinaries(static = staticCaches, dynamic = dynamicCaches)
}
