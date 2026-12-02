/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.cache

import org.jetbrains.kotlin.backend.common.serialization.FingerprintHash
import org.jetbrains.kotlin.config.CompilerConfigurationKey
import java.nio.file.Path

internal const val DEFAULT_MONOLITHIC_BATCH_BUDGET_AMOUNT: Int = 16

internal const val MIN_BATCH_SIZE: Int = 2

/** Libraries whose caches are built by a single batched compilation, keyed by canonical klib path. */
internal val CACHE_BATCH = CompilerConfigurationKey.create<Map<String, CacheBatchMember>>("Internal configuration key for cache batches")

internal sealed interface CacheBatchMember {
    class PerFile(val dependenciesFingerprint: FingerprintHash, val filesToCache: List<String>) : CacheBatchMember
    class Monolithic(val outputCacheDirectory: Path?) : CacheBatchMember
}

internal fun <T> createBatchGroups(
        items: List<T>,
        maximumBatchSize: Int,
): List<List<T>> = items.chunked(maximumBatchSize)
