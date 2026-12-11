/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.config.keys.generator

import org.jetbrains.kotlin.config.DuplicatedUniqueNameStrategy
import org.jetbrains.kotlin.config.KlibAbiCompatibilityLevel
import org.jetbrains.kotlin.config.keys.generator.model.KeysContainer
import org.jetbrains.kotlin.incremental.js.IncrementalDataProvider
import org.jetbrains.kotlin.incremental.js.IncrementalNextRoundChecker
import org.jetbrains.kotlin.incremental.js.IncrementalResultsConsumer
import org.jetbrains.kotlin.io.ZipFileSystemAccessor
import org.jetbrains.kotlin.library.KotlinAbiVersion

@Suppress("unused")
object KlibConfigurationKeysContainer : KeysContainer("org.jetbrains.kotlin.config", "KlibConfigurationKeys") {
    val KLIB_RELATIVE_PATH_BASES by key<List<String>>("Provides a path from which relative paths in klib are being computed.")

    val PRODUCE_KLIB_SIGNATURES_CLASH_CHECKS by key<Boolean>("Turn on the checks on uniqueness of signatures.")

    val DUPLICATED_UNIQUE_NAME_STRATEGY by key<DuplicatedUniqueNameStrategy>("Duplicated KLIB dependencies handling strategy.")

    val CUSTOM_KLIB_ABI_VERSION by key<KotlinAbiVersion>(throwOnNull = false)

    val KLIB_ABI_COMPATIBILITY_LEVEL by key<KlibAbiCompatibilityLevel>(defaultValue = "KlibAbiCompatibilityLevel.LATEST_STABLE")

    val ZIP_FILE_SYSTEM_ACCESSOR by key<ZipFileSystemAccessor>("Zip file system accessor, used for klib reading.")

    val USE_FAST_KLIB_FILE_SYSTEM by key<Boolean>(
        comment = "Use fast memory-mapped KLIB file system accessor for KLIB reading.",
        defaultValue = "true",
    )

    val SKIP_LIBRARY_SPECIAL_COMPATIBILITY_CHECKS by key<Boolean>("Skip library compatibility checks for stdlib and kotlin.test library.")

    val INCREMENTAL_DATA_PROVIDER by key<IncrementalDataProvider>(
        comment = "Provides the compilation results from previous iteration of IC",
        throwOnNull = false
    )

    val INCREMENTAL_RESULTS_CONSUMER by key<IncrementalResultsConsumer>(
        comment = "Consumes the compilation results from current iteration of IC",
        throwOnNull = false
    )

    val INCREMENTAL_NEXT_ROUND_CHECKER by key<IncrementalNextRoundChecker>(
        comment = "Responsible for checking if next round of IC is needed",
        throwOnNull = false
    )

}
