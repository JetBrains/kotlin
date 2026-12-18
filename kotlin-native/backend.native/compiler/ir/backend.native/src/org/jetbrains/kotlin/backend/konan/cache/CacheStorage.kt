/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.cache

import org.jetbrains.kotlin.backend.common.serialization.FingerprintHash
import org.jetbrains.kotlin.backend.konan.DependenciesSerializer
import org.jetbrains.kotlin.backend.konan.NativeGenerationState
import org.jetbrains.kotlin.backend.konan.NativeSecondStageCompilationConfig
import org.jetbrains.kotlin.backend.konan.OutputFiles
import org.jetbrains.kotlin.backend.konan.serialization.CacheDeserializationStrategy
import org.jetbrains.kotlin.backend.konan.serialization.CacheMetadata
import org.jetbrains.kotlin.backend.konan.serialization.CacheMetadataSerializer
import org.jetbrains.kotlin.backend.konan.serialization.ClassInfoSerializer
import org.jetbrains.kotlin.backend.konan.serialization.ClassHierarchySerializer
import org.jetbrains.kotlin.backend.konan.serialization.EagerInitializedPropertySerializer
import org.jetbrains.kotlin.backend.konan.serialization.InlineFunctionBodyReferenceSerializer
import org.jetbrains.kotlin.backend.konan.serialization.IrDependenciesSerializer
import org.jetbrains.kotlin.backend.konan.serialization.ObjCAdapterSerializer
import org.jetbrains.kotlin.backend.konan.serialization.PartialLinkageIssuesSerializer
import org.jetbrains.kotlin.backend.konan.serialization.RawValGettersSerializer
import org.jetbrains.kotlin.backend.konan.util.compilerFingerprint
import org.jetbrains.kotlin.backend.konan.util.runtimeFingerprint
import org.jetbrains.kotlin.konan.config.cachedLibraryDependenciesFingerprint
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.isHeaderCache
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.isNativeStdlib
import org.jetbrains.kotlin.library.newCompanionInitializationEnabled
import java.io.File
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.bufferedWriter
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.pathString
import kotlin.io.path.writeBytes
import kotlin.io.path.writeLines
import kotlin.random.Random

private fun NativeGenerationState.generateCacheMetadata(): CacheMetadata {
    val library = cacheInfo!!.klib
    val runtimeFingerprint = if (library.isNativeStdlib) {
        config.distribution.runtimeFingerprint(config.target)
    } else {
        null
    }
    return CacheMetadata(
            hash = klibHash,
            host = HostManager.host,
            target = config.target,
            compilerFingerprint = config.distribution.compilerFingerprint,
            runtimeFingerprint = runtimeFingerprint,
            dependenciesFingerprint = config.configuration[CACHE_BATCH]?.let { batch ->
                // The batch is keyed by Klib.canonicalPath and must contain every library compiled here.
                // A silent miss would store a null fingerprint for IC caches, making them forever stale (see [CacheBuilder.staleCacheReason]).
                val key = cacheInfo.klib.canonicalPath.pathString
                require(key in batch) { "Library ${cacheInfo.klib.path} is not found in the cache batch" }
                when (val member = batch[key]) {
                    is CacheBatchMember.PerFile -> member.dependenciesFingerprint
                    is CacheBatchMember.Monolithic, null -> null
                }
            } ?: config.configuration.cachedLibraryDependenciesFingerprint?.let { FingerprintHash.fromString(it) },
            newCompanionInitialization = library.newCompanionInitializationEnabled,
    )
}

internal class CacheStorage(private val generationState: NativeGenerationState) {
    private val outputFiles = generationState.outputFiles

    companion object {
        @OptIn(ExperimentalPathApi::class)
        fun renameOutput(outputFiles: OutputFiles, overwrite: Boolean) {
            if (outputFiles.mainFile.exists()) {
                if (!overwrite) {
                    outputFiles.tempCacheDirectory!!.deleteRecursively()
                    return
                }
                // For caches the output file is a directory. It might be already created,
                // we have to delete it in order for the next renaming operation to succeed.
                val tempDirectoryForRemoval = File(outputFiles.mainFileName + "-to-remove" + Random.nextLong())
                if (!outputFiles.mainFile.toFile().renameTo(tempDirectoryForRemoval))
                    return
                tempDirectoryForRemoval.deleteRecursively()
            }
            if (!outputFiles.tempCacheDirectory!!.toFile().renameTo(outputFiles.mainFile.toFile()))
                outputFiles.tempCacheDirectory.deleteRecursively()
        }
    }

    fun saveAdditionalCacheInfo() {
        outputFiles.prepareTempDirectories()
        if (!generationState.config.produce.isHeaderCache) {
            saveMetadata()
        }
        saveInlineFunctionBodies()
        saveCacheBitcodeDependencies()
        saveIrDependencies()
        saveClassInfos()
        saveEagerInitializedProperties()
        saveRawValGetters()
        saveObjCAdapters()
        savePartialLinkageIssues()
        saveClassHierarchy()
    }

    private fun saveMetadata() {
        outputFiles.cacheMetadata!!.bufferedWriter().use {
            CacheMetadataSerializer.serialize(it, generationState.generateCacheMetadata())
        }
    }

    private fun saveCacheBitcodeDependencies() {
        outputFiles.bitcodeDependenciesFile!!.writeLines(
                DependenciesSerializer.serialize(generationState.dependenciesTracker.immediateBitcodeDependencies))
    }

    private fun saveIrDependencies() {
        val irDependencies = generationState.context.irDependencies
        check(generationState.config.producePerFileCache xor (irDependencies == null)) {
            "The IR dependencies must be built only for per-file caches"
        }
        if (irDependencies == null) return

        val cacheInfo = generationState.cacheInfo!!
        // A per-file cache is always built out of a single file, whatever has been requested to be cached (see TopLevelPhases.kt)
        val filePath = (cacheInfo.strategy as CacheDeserializationStrategy.SingleFile).filePath
        outputFiles.irDependenciesFile!!.writeBytes(
                IrDependenciesSerializer.serialize(irDependencies.of(cacheInfo.klib, filePath))
        )
    }

    private fun saveInlineFunctionBodies() {
        outputFiles.inlineFunctionBodiesFile!!.writeBytes(
                InlineFunctionBodyReferenceSerializer.serialize(generationState.inlineFunctionBodies))
    }

    private fun saveClassInfos() {
        outputFiles.classInfoFile!!.writeBytes(
                ClassInfoSerializer.serialize(generationState.classInfos))
    }

    private fun saveEagerInitializedProperties() {
        outputFiles.eagerInitializedPropertiesFile!!.writeBytes(
                EagerInitializedPropertySerializer.serialize(generationState.eagerInitializedFiles))
    }

    private fun saveRawValGetters() {
        outputFiles.rawValGettersFile!!.writeBytes(
                RawValGettersSerializer.serialize(generationState.rawValGetters))
    }

    private fun saveObjCAdapters() {
        outputFiles.objCAdaptersFile!!.writeBytes(ObjCAdapterSerializer.serialize(generationState.objCAdapters))
    }

    /**
     * Stores the partial linkage issues reported for the code being cached, so that the compilations that reuse
     * this cache instead of compiling the code once again can report the very same issues (KT-78253).
     *
     * An issue may only be stored in the cache of a file that is rebuilt by every change which could resolve that
     * issue - otherwise the issue would outlive the problem it reports. Hence:
     * - An issue reported for one of the files being cached is stored in the cache of that very file. Whatever
     *   fixes such an issue - an edit of the file itself or of a declaration it references - makes that file dirty:
     *   the references are recorded before the partial linkage patches the IR, see [saveIrDependencies].
     * - An issue reported for anything else (e.g. for an inline function of a dependency, whose body is
     *   deserialized lazily, or for a missing declaration) is stored only if this compilation caches a single cache unit,
     *   which is then the only code that could have triggered the issue. When several files are cached at once,
     *   there is no way to tell which of them is responsible: keeping the issue in the caches of all of them would
     *   make the issue survive in the caches of the innocent files, so it is not stored at all.
     * - The same applies to a batched compilation caching multiple libraries (whether rebuilt whole or partially):
     *   an issue reported for one of the files being cached is stored only in the cache of that file and library,
     *   and an issue reported for anything else is stored only if the entire compilation caches a single file.
     */
    private fun savePartialLinkageIssues() {
        val config = generationState.config
        val libraryBeingCached = generationState.cacheInfo!!.klib
        val deserializationStrategy = generationState.cacheDeserializationStrategy
        val memberStrategy = config.librariesToCache[libraryBeingCached]?.strategy

        fun KotlinLibrary.moduleName() = generationState.context.irLinker
                .findKonanModuleDeserializer(this)?.moduleFragment?.name?.asString()

        val moduleName = libraryBeingCached.moduleName()
        val otherModuleNamesBeingCached = config.librariesToCache.keys
                .filter { it != libraryBeingCached }
                .mapNotNullTo(mutableSetOf()) { it.moduleName() }

        val issues = config.partialLinkageIssues.collectResult().filter { issue ->
            // Different modules may contain the same source path, especially when KLIB paths are relative.
            val isFromCachedModule = issue.moduleName == moduleName
            when {
                // The issue is reported for the code that is being cached here.
                isFromCachedModule && deserializationStrategy?.contains(issue.filePath) == true -> true
                // The issue belongs to the cache of another file of the same library compiled in this compilation.
                isFromCachedModule && memberStrategy?.contains(issue.filePath) == true -> false
                // The issue belongs to another library compiled in this very compilation.
                issue.moduleName in otherModuleNamesBeingCached -> false
                else -> config.isCompilingSingleCacheUnit
            }
        }

        // Most caches have no issues at all, so don't bother creating a file for them.
        if (issues.isEmpty()) return

        outputFiles.partialLinkageIssuesFile!!.writeBytes(PartialLinkageIssuesSerializer.serialize(issues))
    }

    private fun saveClassHierarchy() {
        outputFiles.classHierarchyFile!!.writeBytes(
                ClassHierarchySerializer.serialize(generationState.classHierarchy))
    }

    private val NativeSecondStageCompilationConfig.isCompilingSingleCacheUnit: Boolean
        get() = librariesToCache.values.singleOrNull()?.let { partialCacheInfo ->
            when (val strategy = partialCacheInfo.strategy) {
                is SingleFile -> true
                is MultipleFiles -> strategy.filePaths.size == 1
                WholeModule if producePerFileCache ->
                    generationState.context.irLinker
                            .findKonanModuleDeserializer(partialCacheInfo.klib)?.files?.size == 1
                WholeModule -> true
                Nothing -> false
            }
        } == true
}
