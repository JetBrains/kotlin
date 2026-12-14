/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.api.wasm

import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotBasedIncrementalCompilationConfiguration

/**
 * A configuration for incremental compilation of a Wasm klib based on snapshots of its dependencies.
 *
 * The properties and options are those of [KlibSnapshotBasedIncrementalCompilationConfiguration].
 *
 * This interface is not intended to be implemented by the API consumers.
 *
 * @see org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation.Builder.snapshotBasedIcConfigurationBuilder
 * @since 2.5.20
 */
@ExperimentalBuildToolsApi
public interface WasmSnapshotBasedIncrementalCompilationConfiguration : KlibSnapshotBasedIncrementalCompilationConfiguration,
    WasmIncrementalCompilationConfiguration {

    /**
     * A builder for [WasmSnapshotBasedIncrementalCompilationConfiguration].
     *
     * @since 2.5.20
     */
    public interface Builder : KlibSnapshotBasedIncrementalCompilationConfiguration.Builder {
        /**
         * Creates an immutable instance of [WasmSnapshotBasedIncrementalCompilationConfiguration] based on the configuration of
         * this builder.
         */
        override fun build(): WasmSnapshotBasedIncrementalCompilationConfiguration
    }

    /**
     * Creates a builder for [WasmSnapshotBasedIncrementalCompilationConfiguration] that contains a copy of this configuration.
     */
    override fun toBuilder(): Builder
}
