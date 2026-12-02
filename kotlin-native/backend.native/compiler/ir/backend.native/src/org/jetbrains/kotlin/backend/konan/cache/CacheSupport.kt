/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.cache

import org.jetbrains.kotlin.backend.common.serialization.*
import org.jetbrains.kotlin.backend.konan.library.KlibDAG
import org.jetbrains.kotlin.backend.konan.serialization.CacheDeserializationStrategy
import org.jetbrains.kotlin.backend.konan.serialization.KonanPartialModuleDeserializer
import org.jetbrains.kotlin.backend.konan.serialization.PartialCacheInfo
import org.jetbrains.kotlin.backend.konan.util.reportCompilationErrorAndThrow
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.konan.config.NativeConfigurationKeys
import org.jetbrains.kotlin.konan.config.filesToCache
import org.jetbrains.kotlin.konan.config.konanLibraryToAddToCache
import org.jetbrains.kotlin.konan.config.makePerFileCache
import org.jetbrains.kotlin.konan.config.preLinkCaches
import org.jetbrains.kotlin.konan.target.CompilerOutputKind
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.components.irOrFail
import org.jetbrains.kotlin.protobuf.ExtensionRegistryLite
import java.nio.file.Path
import kotlin.collections.iterator
import kotlin.io.path.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.isDirectory
import kotlin.io.path.pathString
import org.jetbrains.kotlin.backend.common.serialization.proto.IrFile as ProtoFile

data class FileWithFqName(val filePath: String, val fqName: String)

fun KotlinLibrary.getFilesWithFqNames(): List<FileWithFqName> {
    val ir = irOrFail
    val fileProtos = Array<ProtoFile>(ir.irFileCount) {
        ProtoFile.parseFrom(ir.irFile(it).codedInputStream, ExtensionRegistryLite.getEmptyRegistry())
    }
    return fileProtos.mapIndexed { index, proto ->
        val fileReader = IrLibraryFileFromBytes(IrKlibBytesSource(ir, index))
        val fileEntry = fileReader.fileEntry(proto)
        FileWithFqName(
                fileReader.deserializeFileEntryName(fileEntry),
                fileReader.deserializeFqName(proto.fqNameList),
        )
    }
}

fun KotlinLibrary.getFileFqNames(filePaths: List<String>): List<String> {
    val ir = irOrFail
    val fileProtos = Array<ProtoFile>(ir.irFileCount) {
        ProtoFile.parseFrom(ir.irFile(it).codedInputStream, ExtensionRegistryLite.getEmptyRegistry())
    }
    val filePathToIndexAndReader = fileProtos.withIndex().associate {
        val fileReader = IrLibraryFileFromBytes(IrKlibBytesSource(ir, it.index))
        val fileEntry = ir.fileEntry(it.value, it.index)
        fileReader.deserializeFileEntryName(fileEntry) to (it.index to fileReader)
    }
    return filePaths.map { filePath ->
        val [index, fileReader] = filePathToIndexAndReader[filePath] ?: error("No file with path $filePath is found in klib $path")
        fileReader.deserializeFqName(fileProtos[index].fqNameList)
    }
}

class CacheSupport(
        private val configuration: CompilerConfiguration,
        internal val klibDag: KlibDAG,
        ignoreCacheReason: String?,
        systemCacheDirectory: Path,
        autoCacheDirectory: Path,
        incrementalCacheDirectory: Path?,
        target: KonanTarget,
        val produce: CompilerOutputKind
) {
    // Note: The order of libraries is not important here.
    private val pathToLibrary = klibDag.librariesReverseTopoSorted.associateBy { it.canonicalPath }

    private fun findLibrary(path: Path): KotlinLibrary? =
            runCatching { path.toRealPath() }.getOrNull()?.let { pathToLibrary[it] }

    private val autoCacheableFrom = configuration[NativeConfigurationKeys.AUTO_CACHEABLE_FROM]!!
            .map {
                Path(it).takeIf { it.isDirectory() }
                        ?: configuration.reportCompilationErrorAndThrow("auto cacheable root $it is not found or is not a directory")
            }

    private val implicitCacheDirectories = buildList {
        configuration[NativeConfigurationKeys.CACHE_DIRECTORIES]!!.forEach {
            add(Path(it).takeIf { it.isDirectory() }
                    ?: configuration.reportCompilationErrorAndThrow("cache directory $it is not found or is not a directory"))
        }
        systemCacheDirectory.takeIf { autoCacheableFrom.isNotEmpty() || incrementalCacheDirectory != null }?.let { add(it) }
        autoCacheDirectory.takeIf { autoCacheableFrom.isNotEmpty() }?.let { add(it) }
        incrementalCacheDirectory?.let { add(it) }
    }

    internal fun tryGetImplicitOutput(cacheInfo: PartialCacheInfo?): String? {
        val libraryToCache = cacheInfo ?: return null
        // Put the resulting library in its batch-assigned directory (for monolithic auto-cache batches)
        // or in the first implicit cache directory.
        val cacheDirectory = configuration[CACHE_BATCH]
                ?.get(libraryToCache.klib.canonicalPath.pathString)
                ?.let { (it as? CacheBatchMember.Monolithic)?.outputCacheDirectory }
                ?: implicitCacheDirectories.firstOrNull()
                ?: return null
        val singleFileStrategy = libraryToCache.strategy as? SingleFile
        val baseLibraryCacheDirectory = cacheDirectory.resolve(
                if (singleFileStrategy == null)
                    CachedLibraries.getCachedLibraryName(libraryToCache.klib)
                else
                    CachedLibraries.getPerFileCachedLibraryName(libraryToCache.klib)
        )
        val singleFilePath = singleFileStrategy?.filePath
                ?: return baseLibraryCacheDirectory.absolutePathString()

        val fileCacheDirectory = baseLibraryCacheDirectory.resolve(cacheFileId(singleFileStrategy.fqName, singleFilePath))
        return fileCacheDirectory.absolutePathString()
    }

    // Libraries requested to be cached mapped to the source file paths to rebuild (empty means whole library).
    private val requestedFilesToCache: Map<KotlinLibrary, List<String>> = configuration[CACHE_BATCH]?.let { batch ->
        require(configuration.konanLibraryToAddToCache == null) { "Batched build cannot be mixed with single cache build" }
        when {
            configuration.makePerFileCache -> {
                require(batch.values.all { it is CacheBatchMember.PerFile }) {
                    "Per-file cache batch can only contain per-file cache batch members"
                }
            }
            else -> {
                require(batch.values.all { it is CacheBatchMember.Monolithic }) {
                    "Partial file caching in a batch is only supported for per-file caches"
                }
            }
        }
        batch.entries.associate { [path, member] ->
            val filesToCache = (member as? CacheBatchMember.PerFile)?.filesToCache ?: []
            getLibrary(Path(path)) to filesToCache
        }
    } ?: configuration.konanLibraryToAddToCache?.let { path ->
        mapOf(getLibrary(Path(path)) to configuration.filesToCache)
    } ?: emptyMap()

    internal val cachedLibraries: CachedLibraries = run {
        val explicitCacheFiles = configuration[NativeConfigurationKeys.CACHED_LIBRARIES]!!

        val explicitCaches = explicitCacheFiles.entries.associate { [libraryPath, cachePath] ->
            val library = findLibrary(Path(libraryPath))
                    ?: configuration.reportCompilationErrorAndThrow("cache not applied: library $libraryPath in $cachePath")

            library to cachePath
        }

        val hasCachedLibs = explicitCacheFiles.isNotEmpty() || implicitCacheDirectories.isNotEmpty()

        if (ignoreCacheReason != null && hasCachedLibs) {
            configuration.report(CliDiagnostics.KONAN_ARGUMENT_WARNING, "Cached libraries will not be used $ignoreCacheReason")
        }

        val ignoreCachedLibraries = ignoreCacheReason != null
        CachedLibraries(
                configuration = configuration,
                target = target,
                klibDag = klibDag,
                explicitCaches = if (ignoreCachedLibraries) emptyMap() else explicitCaches,
                implicitCacheDirectories = if (ignoreCachedLibraries) emptyList() else implicitCacheDirectories,
                autoCacheDirectory = autoCacheDirectory,
                autoCacheableFrom = if (ignoreCachedLibraries) emptyList() else autoCacheableFrom,
                filesBeingCached = requestedFilesToCache,
        )
    }

    private fun getLibrary(path: Path) =
            findLibrary(path) ?: error("library to cache\n" +
                    "  ${path.pathString}\n" +
                    "not found among resolved libraries:\n  " +
                    klibDag.librariesReverseTopoSorted.joinToString("\n  ") { it.path.pathString })

    internal val librariesToCache: Map<KotlinLibrary, PartialCacheInfo> = buildMap {
        val isBatch = configuration[CACHE_BATCH] != null
        for ([kotlinLibrary, filesToCache] in requestedFilesToCache) {
            val libraryCache = cachedLibraries.getLibraryCache(kotlinLibrary, allowIncomplete = true)
            if (isBatch) {
                if (filesToCache.isEmpty()) {
                    require(libraryCache == null) {
                        "Cache batch contains an already cached library: ${kotlinLibrary.path}"
                    }
                }
            } else if (libraryCache is Monolithic) {
                continue
            }
            val strategy = when {
                filesToCache.isEmpty() -> CacheDeserializationStrategy.WholeModule
                else -> CacheDeserializationStrategy.MultipleFiles(filesToCache, kotlinLibrary.getFileFqNames(filesToCache))
            }
            put(kotlinLibrary, PartialCacheInfo(kotlinLibrary, strategy))
        }
    }

    internal val preLinkCaches: Boolean =
            configuration.preLinkCaches

    companion object {
        fun cacheFileId(fqName: String, filePath: String) =
                "${if (fqName == "") "ROOT" else fqName}.${filePath.hashCode().toString(Character.MAX_RADIX)}"
    }

    fun checkConsistency() {
        // Note: The libraries should be in the reverse topo-order here.
        for (library in klibDag.librariesReverseTopoSorted) {
            val cache = cachedLibraries.getLibraryCache(library)
            if (cache != null || library in librariesToCache) {
                val dependencies = klibDag.getAllDependencies(library)
                for (dependency in dependencies) {
                    if (!cachedLibraries.isLibraryCached(dependency) && dependency !in librariesToCache) {
                        val description = if (cache != null) "cached (in ${cache.path})" else "going to be cached"
                        configuration.reportCompilationErrorAndThrow("${library.path} is $description, but its dependency isn't: ${dependency.path}")
                    }
                }
            }
        }

        // Ensure not making cache for libraries that are already cached:
        librariesToCache.keys.forEach { library ->
            val cache = cachedLibraries.getLibraryCache(library)
            if (cache is Monolithic) {
                configuration.reportCompilationErrorAndThrow("can't cache library '${library.path}' " +
                        "that is already cached in '${cache.path}'")
            }
        }
    }
}

internal class FileIdProvider(private val deserializer: KonanPartialModuleDeserializer) {
    val sortedFileIds by lazy {
        deserializer.getDeserializationStates()
                .sortedBy { it.file.fileEntry.name }
                .map { CacheSupport.cacheFileId(it.file.packageFqName.asString(), it.file.fileEntry.name) }
    }
}
