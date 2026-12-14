/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.wasm

import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.wasm.WasmSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.internal.DeepCopyable
import org.jetbrains.kotlin.buildtools.internal.Options
import org.jetbrains.kotlin.buildtools.internal.initializeOptions
import org.jetbrains.kotlin.buildtools.internal.klib.KlibSnapshotBasedIncrementalCompilationConfigurationImpl
import java.nio.file.Path

internal class WasmSnapshotBasedIncrementalCompilationConfigurationImpl private constructor(
    workingDirectory: Path,
    sourcesChanges: SourcesChanges,
    dependenciesSnapshotFiles: List<Path>,
    options: Options,
) : KlibSnapshotBasedIncrementalCompilationConfigurationImpl(workingDirectory, sourcesChanges, dependenciesSnapshotFiles, options),
    WasmSnapshotBasedIncrementalCompilationConfiguration,
    WasmSnapshotBasedIncrementalCompilationConfiguration.Builder,
    DeepCopyable<WasmSnapshotBasedIncrementalCompilationConfigurationImpl> {

    constructor(
        workingDirectory: Path,
        sourcesChanges: SourcesChanges,
        dependenciesSnapshotFiles: List<Path>,
    ) : this(
        workingDirectory,
        sourcesChanges,
        dependenciesSnapshotFiles,
        Options(WasmSnapshotBasedIncrementalCompilationConfiguration::class)
    ) {
        initializeOptions(this::class, options)
    }

    override fun build(): WasmSnapshotBasedIncrementalCompilationConfiguration = deepCopy()

    override fun toBuilder(): WasmSnapshotBasedIncrementalCompilationConfiguration.Builder = deepCopy()

    override fun deepCopy(): WasmSnapshotBasedIncrementalCompilationConfigurationImpl =
        WasmSnapshotBasedIncrementalCompilationConfigurationImpl(
            workingDirectory,
            sourcesChanges,
            dependenciesSnapshotFiles.toList(),
            options.deepCopy()
        )
}
