/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.library.loader

import org.jetbrains.kotlin.io.FastZipFileSystemAccessor
import org.jetbrains.kotlin.io.ZipFileSystemAccessor
import org.jetbrains.kotlin.library.KotlinAbiVersion
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.hasAbi
import org.jetbrains.kotlin.library.impl.KlibImpl
import org.jetbrains.kotlin.library.isAnyPlatformStdlib
import org.jetbrains.kotlin.library.loader.KlibLoaderResult.ProblemCase.IncompatibleAbiVersion
import org.jetbrains.kotlin.library.loader.KlibLoaderResult.ProblemCase.InvalidLibraryFormat
import org.jetbrains.kotlin.library.loader.KlibLoaderResult.ProblemCase.LibraryNotFound
import org.jetbrains.kotlin.library.loader.KlibLoaderResult.ProblematicLibrary
import java.io.File
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.exists

/**
 * The [KlibLoader] component helps to load [KotlinLibrary]s based on the supplied
 * library paths (see [KlibLoaderSpec.libraryPaths]) and the specified settings,
 * for example, [KlibLoaderSpec.zipFileSystemAccessor].
 *
 * This component also performs a limited set of basic checks, such as
 * - Checking a platform and a specific target, see [KlibLoaderSpec.platformChecker]
 * - Checking ABI version compatibility, see [KlibLoaderSpec.maxPermittedAbiVersion]
 *
 * Any other checks, if they are necessary, should be performed outside [KlibLoader].
 *
 * Sorting of libraries, if it's really necessary, should also be performed outside
 * [KlibLoader].
 *
 * Note: [KlibLoader] does not add to the [KlibLoaderResult] any transitive
 * dependencies that any of the loaded libraries might have. Only the libraries
 * specified in [KlibLoaderSpec.libraryPaths] may appear in [KlibLoaderResult].
 */
class KlibLoader(init: KlibLoaderSpec.() -> Unit) {
    private val libraryProviders = ArrayList<KlibLibraryProvider>()
    private val libraryPaths = ArrayList<String>()
    private var platformChecker: KlibPlatformChecker? = null
    private var minPermittedAbiVersion: KotlinAbiVersion? = null
    private var maxPermittedAbiVersion: KotlinAbiVersion? = null
    private var minSupportedCompilerVersionHint: String? = null
    private var zipFileSystemAccessor: ZipFileSystemAccessor? = null
    private var manifestTransformer: KlibManifestTransformer? = null
    private var cancellationChecker: KlibLoadingCancellationChecker? = null

    init {
        object : KlibLoaderSpec {
            override fun libraryProviders(providers: List<KlibLibraryProvider>) {
                libraryProviders += providers
            }

            override fun libraryProviders(vararg providers: KlibLibraryProvider) {
                libraryProviders += providers
            }

            override fun libraryPaths(paths: List<String>) {
                libraryPaths.addAll(paths)
            }

            override fun libraryPaths(vararg paths: String) {
                libraryPaths += paths
            }

            override fun libraryPaths(vararg paths: File) {
                paths.mapTo(libraryPaths) { it.path }
            }

            override fun libraryPaths(vararg paths: Path) {
                paths.mapTo(libraryPaths) { it.toString() }
            }

            override fun platformChecker(checker: KlibPlatformChecker) {
                platformChecker = checker
            }

            override fun minPermittedAbiVersion(abiVersion: KotlinAbiVersion, compilerVersion: String?) {
                minPermittedAbiVersion = abiVersion
                minSupportedCompilerVersionHint = compilerVersion
            }

            override fun maxPermittedAbiVersion(abiVersion: KotlinAbiVersion) {
                maxPermittedAbiVersion = abiVersion
            }

            override fun zipFileSystemAccessor(accessor: ZipFileSystemAccessor) {
                zipFileSystemAccessor = accessor
            }

            override fun manifestTransformer(transformer: KlibManifestTransformer) {
                manifestTransformer = transformer
            }

            override fun cancellationChecker(checker: KlibLoadingCancellationChecker) {
                cancellationChecker = checker
            }
        }.init()
    }

    fun load(): KlibLoaderResult {
        // Convert all collected library paths to a library provider.
        val libraryProviders: List<KlibLibraryProvider> = buildList {
            this += DefaultKlibLibraryProvider(libraryPaths)
            this += libraryProviders
        }

        return KlibLoaderImpl(
            libraryProviders = libraryProviders,
            platformChecker = platformChecker,
            minPermittedAbiVersion = minPermittedAbiVersion,
            maxPermittedAbiVersion = maxPermittedAbiVersion,
            minSupportedCompilerVersionHint = minSupportedCompilerVersionHint,
            zipFileSystemAccessor = zipFileSystemAccessor ?: FastZipFileSystemAccessor.inPlaceInstance,
            manifestTransformer = manifestTransformer,
            cancellationChecker = cancellationChecker,
        ).loadLibraries()
    }
}

interface KlibLoaderSpec {
    fun libraryProviders(providers: List<KlibLibraryProvider>)
    fun libraryProviders(vararg providers: KlibLibraryProvider)

    fun libraryPaths(paths: List<String>)
    fun libraryPaths(vararg paths: String)
    fun libraryPaths(vararg paths: File)
    fun libraryPaths(vararg paths: Path)

    fun platformChecker(checker: KlibPlatformChecker)
    fun minPermittedAbiVersion(abiVersion: KotlinAbiVersion, compilerVersion: String?)
    fun maxPermittedAbiVersion(abiVersion: KotlinAbiVersion)
    fun zipFileSystemAccessor(accessor: ZipFileSystemAccessor)

    fun manifestTransformer(transformer: KlibManifestTransformer)

    fun cancellationChecker(checker: KlibLoadingCancellationChecker)
}

private class KlibLoaderImpl(
    private val libraryProviders: List<KlibLibraryProvider>,
    private val platformChecker: KlibPlatformChecker?,
    private val minPermittedAbiVersion: KotlinAbiVersion?,
    private val maxPermittedAbiVersion: KotlinAbiVersion?,
    private val minSupportedCompilerVersionHint: String?,
    private val zipFileSystemAccessor: ZipFileSystemAccessor,
    private val manifestTransformer: KlibManifestTransformer?,
    private val cancellationChecker: KlibLoadingCancellationChecker?,
) {
    /**
     * This is needed to avoid inspecting the same canonical path more than once.
     *
     * Note that transformation of a raw library path, which actually can be any form of
     * a relative path, to a canonical path happens after checking that the path is valid
     * and points to an existing file system object. That is why we have to keep both
     * [problematicLibraries] and [visitedCanonicalPaths] to have complete deduplication.
     *
     * N.B. The original order of paths is preserved!
     */
    private val visitedCanonicalPaths = LinkedHashMap</* canonical path */ Path, LibraryStatus>()

    /**
     * Generally, all identified loading problems are stored in [visitedCanonicalPaths] as [LibraryStatus.FailedToLoad].
     * Except for one specific case: The library's raw path was not valid, and therefore it was not possible to
     * convert it to a canonical path and add the entry to [visitedCanonicalPaths].
     *
     * At the same time we need to provide the list of loading problems in [KlibLoaderResult.problematicLibraries]
     * in exactly the same order as they were encountered during the loading process.
     *
     * So, we have to keep all loading problems as a separate list.
     *
     * N.B. The original order of paths is preserved!
     */
    private val problematicLibraries = LinkedHashMap</* raw path */ String, ProblematicLibrary>()

    fun loadLibraries(): KlibLoaderResult {
        libraryProviders.forEach { libraryProvider -> loadLibrariesSuggestedByProvider(libraryProvider) }

        val loadedLibrariesStdlibFirst = ArrayList<KotlinLibrary>()

        visitedCanonicalPaths.values.forEach { status ->
            if (status is LibraryStatus.SuccessfullyLoaded) {
                val library = status.library

                // Stdlib is a special library. In many cases it should be the first to be deserialized
                // to make the necessary preparations (set up built-ins, etc.)
                // So, it's wise to explicitly set it to the first place even if sorting of libraries per se
                // is not the responsibility of [KlibLoader].
                if (library.isAnyPlatformStdlib)
                    loadedLibrariesStdlibFirst.add(0, library)
                else
                    loadedLibrariesStdlibFirst.add(library)

                // Post-process all successfully loaded libraries.
                libraryProviders.forEach { libraryProvider ->
                    libraryProvider.postProcessLoadedLibrary(
                        klib = library,
                        wasLoadedByTheCurrentProvider = libraryProvider === status.firstProviderThatSuggestedTheLibrary
                    )
                }
            }
        }

        return KlibLoaderResult(loadedLibrariesStdlibFirst, problematicLibraries.values.toList())
    }

    private fun loadLibrariesSuggestedByProvider(libraryProvider: KlibLibraryProvider) {
        cancellationChecker?.checkCanceled()

        val providedRawPaths = libraryProvider.getLibraryPaths()
        if (providedRawPaths.isEmpty()) return

        // Use LinkedHashSet for deduplication of repeated raw paths. Preserve the order.
        val deduplicatedRawPaths = LinkedHashSet(providedRawPaths)

        deduplicatedRawPaths.forEach { rawPath ->
            cancellationChecker?.checkCanceled()

            if (rawPath in problematicLibraries) {
                // We've already seen this raw path and identified it as problematic. No need to inspect again.
                return@forEach
            }

            val validPath: Path? = if (rawPath.isEmpty())
                null
            else
                try {
                    Paths.get(rawPath)
                } catch (_: InvalidPathException) {
                    null
                }

            if (validPath == null || !validPath.exists()) {
                problematicLibraries[rawPath] = ProblematicLibrary(rawPath, LibraryNotFound)
                return@forEach
            }

            val canonicalPath: Path = validPath.toRealPath()

            when (visitedCanonicalPaths[canonicalPath]) {
                is LibraryStatus.SuccessfullyLoaded -> {
                    // Has been already successfully loaded.
                }

                is LibraryStatus.FailedToLoad -> {
                    // Has been already seen and failed to load. No need to inspect it again.
                }

                null -> {
                    // Has not been seen yet. Try to load it.
                    val visitedStatus = loadSingleLibrary(rawPath, validPath, canonicalPath)
                    visitedCanonicalPaths[canonicalPath] = visitedStatus

                    when (visitedStatus) {
                        is LibraryStatus.SuccessfullyLoaded -> {
                            // To keep track of all providers that suggested this path.
                            visitedStatus.firstProviderThatSuggestedTheLibrary = libraryProvider
                        }

                        is LibraryStatus.FailedToLoad -> {
                            problematicLibraries[rawPath] = visitedStatus.problem
                        }
                    }
                }
            }
        }
    }

    private fun loadSingleLibrary(rawPath: String, validPath: Path, canonicalPath: Path): LibraryStatus {
        cancellationChecker?.checkCanceled()

        val library = try {
            // Important: Initialization of a KlibImpl instance always triggers reading and parsing
            // of the manifest file. If the manifest, which is the essential part of KLIB, is not available
            // or is corrupted, an exception is thrown. We immediately treat such library as problematic.
            KlibImpl(
                path = validPath,
                canonicalPath = canonicalPath,
                zipFileSystemAccessor = zipFileSystemAccessor,
                manifestTransformer = manifestTransformer,
            )
        } catch (_: Exception) {
            return LibraryStatus.FailedToLoad(ProblematicLibrary(rawPath, InvalidLibraryFormat))
        }

        platformChecker?.check(library)?.let { platformCheckMismatch ->
            return LibraryStatus.FailedToLoad(ProblematicLibrary(rawPath, platformCheckMismatch))
        }

        if ((minPermittedAbiVersion != null || maxPermittedAbiVersion != null) && library.hasAbi) {
            val libraryAbiVersion: KotlinAbiVersion? = library.versions.abiVersion
            if (libraryAbiVersion == null
                || (minPermittedAbiVersion != null && !libraryAbiVersion.isAtLeast(minPermittedAbiVersion))
                || (maxPermittedAbiVersion != null && !libraryAbiVersion.isAtMost(maxPermittedAbiVersion))
            ) {
                return LibraryStatus.FailedToLoad(
                    ProblematicLibrary(
                        libraryPath = rawPath,
                        problemCase = IncompatibleAbiVersion(
                            libraryVersions = library.versions,
                            minPermittedAbiVersion = minPermittedAbiVersion,
                            maxPermittedAbiVersion = maxPermittedAbiVersion,
                            minSupportedCompilerVersionHint = minSupportedCompilerVersionHint,
                        )
                    )
                )
            }
        }

        return LibraryStatus.SuccessfullyLoaded(library)
    }

    private sealed interface LibraryStatus {
        class SuccessfullyLoaded(val library: KotlinLibrary) : LibraryStatus {
            lateinit var firstProviderThatSuggestedTheLibrary: KlibLibraryProvider
        }

        class FailedToLoad(val problem: ProblematicLibrary) : LibraryStatus
    }
}
