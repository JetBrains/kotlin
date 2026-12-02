/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.cache

import org.jetbrains.kotlin.backend.common.serialization.FingerprintHash
import org.jetbrains.kotlin.config.CompilerConfigurationKey
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.isNativeStdlib
import org.jetbrains.kotlin.library.loadSizeInfo
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary
import java.nio.file.Path

internal const val DEFAULT_MONOLITHIC_BATCH_BUDGET_BYTES: Long = 15L * 1024 * 1024 // 15MB

internal const val MIN_BATCH_SIZE: Int = 2

/** Libraries whose caches are built by a single batched compilation, keyed by canonical klib path. */
internal val CACHE_BATCH = CompilerConfigurationKey.create<Map<String, CacheBatchMember>>("Internal configuration key for cache batches")

internal sealed interface CacheBatchMember {
    class PerFile(val dependenciesFingerprint: FingerprintHash, val filesToCache: List<String>) : CacheBatchMember
    class Monolithic(val outputCacheDirectory: Path?) : CacheBatchMember
}

internal fun KotlinLibrary.monolithicBatchCost(): Long {
    if (isCInteropLibrary() || isNativeStdlib) return 0L
    return loadSizeInfo(this.path)
            ?.children
            ?.firstOrNull { it.name == "IR (main)" }
            ?.size ?: 0L
}

internal fun createBatchGroups(
        libraries: List<KotlinLibrary>,
        startingBudget: Long,
        costOf: (KotlinLibrary) -> Long,
): List<List<KotlinLibrary>> {
    require(startingBudget > 0) {
        "Batch groups can be computed only with a positive budget value"
    }
    val groups = mutableListOf<List<KotlinLibrary>>()
    var currentBatchGroup = mutableListOf<KotlinLibrary>()
    var currentBudget = startingBudget

    for (lib in libraries) {
        val libCost = costOf(lib)
        if (libCost >= startingBudget) {
            if (currentBatchGroup.isNotEmpty()) {
                groups.add(currentBatchGroup)
                currentBatchGroup = mutableListOf()
                currentBudget = startingBudget
            }
            groups.add([lib])
            continue
        }
        if (currentBudget - libCost >= 0) {
            currentBatchGroup.add(lib)
            currentBudget -= libCost
            continue
        }

        if (currentBatchGroup.isNotEmpty()) {
            groups.add(currentBatchGroup)
        }
        currentBatchGroup = mutableListOf(lib)
        currentBudget = startingBudget - libCost
    }
    if (currentBatchGroup.isNotEmpty()) {
        groups.add(currentBatchGroup)
    }
    return groups
}
