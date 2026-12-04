/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("IncorrectFormatting", "unused")

package org.jetbrains.kotlin.config

/*
 * This file was generated automatically
 * DO NOT MODIFY IT MANUALLY
 */

import org.jetbrains.kotlin.incremental.js.IncrementalDataProvider
import org.jetbrains.kotlin.incremental.js.IncrementalNextRoundChecker
import org.jetbrains.kotlin.incremental.js.IncrementalResultsConsumer
import org.jetbrains.kotlin.io.ZipFileSystemAccessor
import org.jetbrains.kotlin.library.KotlinAbiVersion

object KlibConfigurationKeys {
    // Provides a path from which relative paths in klib are being computed.
    @JvmField
    val KLIB_RELATIVE_PATH_BASES: CompilerConfigurationKey<List<String>> = CompilerConfigurationKey.create<List<String>>("KLIB_RELATIVE_PATH_BASES")

    // Turn on the checks on uniqueness of signatures.
    @JvmField
    val PRODUCE_KLIB_SIGNATURES_CLASH_CHECKS: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("PRODUCE_KLIB_SIGNATURES_CLASH_CHECKS")

    // Duplicated KLIB dependencies handling strategy.
    @JvmField
    val DUPLICATED_UNIQUE_NAME_STRATEGY: CompilerConfigurationKey<DuplicatedUniqueNameStrategy> = CompilerConfigurationKey.create<DuplicatedUniqueNameStrategy>("DUPLICATED_UNIQUE_NAME_STRATEGY")

    @JvmField
    val CUSTOM_KLIB_ABI_VERSION: CompilerConfigurationKey<KotlinAbiVersion> = CompilerConfigurationKey.create<KotlinAbiVersion>("CUSTOM_KLIB_ABI_VERSION")

    @JvmField
    val KLIB_ABI_COMPATIBILITY_LEVEL: CompilerConfigurationKey<KlibAbiCompatibilityLevel> = CompilerConfigurationKey.create<KlibAbiCompatibilityLevel>("KLIB_ABI_COMPATIBILITY_LEVEL")

    // Zip file system accessor, used for klib reading.
    @JvmField
    val ZIP_FILE_SYSTEM_ACCESSOR: CompilerConfigurationKey<ZipFileSystemAccessor> = CompilerConfigurationKey.create<ZipFileSystemAccessor>("ZIP_FILE_SYSTEM_ACCESSOR")

    // Skip library compatibility checks for stdlib and kotlin.test library.
    @JvmField
    val SKIP_LIBRARY_SPECIAL_COMPATIBILITY_CHECKS: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("SKIP_LIBRARY_SPECIAL_COMPATIBILITY_CHECKS")

    // Provides the compilation results from previous iteration of IC
    @JvmField
    val INCREMENTAL_DATA_PROVIDER: CompilerConfigurationKey<IncrementalDataProvider> = CompilerConfigurationKey.create<IncrementalDataProvider>("INCREMENTAL_DATA_PROVIDER")

    // Consumes the compilation results from current iteration of IC
    @JvmField
    val INCREMENTAL_RESULTS_CONSUMER: CompilerConfigurationKey<IncrementalResultsConsumer> = CompilerConfigurationKey.create<IncrementalResultsConsumer>("INCREMENTAL_RESULTS_CONSUMER")

    // Responsible for checking if next round of IC is needed
    @JvmField
    val INCREMENTAL_NEXT_ROUND_CHECKER: CompilerConfigurationKey<IncrementalNextRoundChecker> = CompilerConfigurationKey.create<IncrementalNextRoundChecker>("INCREMENTAL_NEXT_ROUND_CHECKER")

}

var CompilerConfiguration.klibRelativePathBases: List<String>
    get() = getList(KlibConfigurationKeys.KLIB_RELATIVE_PATH_BASES)
    set(value) { put(KlibConfigurationKeys.KLIB_RELATIVE_PATH_BASES, value) }

var CompilerConfiguration.produceKlibSignaturesClashChecks: Boolean
    get() = getBoolean(KlibConfigurationKeys.PRODUCE_KLIB_SIGNATURES_CLASH_CHECKS)
    set(value) { put(KlibConfigurationKeys.PRODUCE_KLIB_SIGNATURES_CLASH_CHECKS, value) }

var CompilerConfiguration.duplicatedUniqueNameStrategy: DuplicatedUniqueNameStrategy?
    get() = get(KlibConfigurationKeys.DUPLICATED_UNIQUE_NAME_STRATEGY)
    set(value) { put(KlibConfigurationKeys.DUPLICATED_UNIQUE_NAME_STRATEGY, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.customKlibAbiVersion: KotlinAbiVersion?
    get() = get(KlibConfigurationKeys.CUSTOM_KLIB_ABI_VERSION)
    set(value) { putIfNotNull(KlibConfigurationKeys.CUSTOM_KLIB_ABI_VERSION, value) }

var CompilerConfiguration.klibAbiCompatibilityLevel: KlibAbiCompatibilityLevel
    get() = get(KlibConfigurationKeys.KLIB_ABI_COMPATIBILITY_LEVEL, KlibAbiCompatibilityLevel.LATEST_STABLE)
    set(value) { put(KlibConfigurationKeys.KLIB_ABI_COMPATIBILITY_LEVEL, value) }

var CompilerConfiguration.zipFileSystemAccessor: ZipFileSystemAccessor?
    get() = get(KlibConfigurationKeys.ZIP_FILE_SYSTEM_ACCESSOR)
    set(value) { put(KlibConfigurationKeys.ZIP_FILE_SYSTEM_ACCESSOR, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.skipLibrarySpecialCompatibilityChecks: Boolean
    get() = getBoolean(KlibConfigurationKeys.SKIP_LIBRARY_SPECIAL_COMPATIBILITY_CHECKS)
    set(value) { put(KlibConfigurationKeys.SKIP_LIBRARY_SPECIAL_COMPATIBILITY_CHECKS, value) }

var CompilerConfiguration.incrementalDataProvider: IncrementalDataProvider?
    get() = get(KlibConfigurationKeys.INCREMENTAL_DATA_PROVIDER)
    set(value) { putIfNotNull(KlibConfigurationKeys.INCREMENTAL_DATA_PROVIDER, value) }

var CompilerConfiguration.incrementalResultsConsumer: IncrementalResultsConsumer?
    get() = get(KlibConfigurationKeys.INCREMENTAL_RESULTS_CONSUMER)
    set(value) { putIfNotNull(KlibConfigurationKeys.INCREMENTAL_RESULTS_CONSUMER, value) }

var CompilerConfiguration.incrementalNextRoundChecker: IncrementalNextRoundChecker?
    get() = get(KlibConfigurationKeys.INCREMENTAL_NEXT_ROUND_CHECKER)
    set(value) { putIfNotNull(KlibConfigurationKeys.INCREMENTAL_NEXT_ROUND_CHECKER, value) }

