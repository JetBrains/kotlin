/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:UseSerializers(AbsolutePathAsStringSerializer::class)

package org.jetbrains.kotlin.buildtools.internal.wasm

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.wasm.WasmSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.internal.DeepCopyable
import org.jetbrains.kotlin.buildtools.internal.klib.KlibSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.daemon.common.serialization.AbsolutePathAsStringSerializer
import java.nio.file.Path

@Serializable
internal class WasmSnapshotBasedIncrementalCompilationConfigurationImpl : KlibSnapshotBasedIncrementalCompilationConfigurationImpl,
    WasmSnapshotBasedIncrementalCompilationConfiguration,
    WasmSnapshotBasedIncrementalCompilationConfiguration.Builder,
    DeepCopyable<WasmSnapshotBasedIncrementalCompilationConfigurationImpl> {

    constructor(
        workingDirectory: Path,
        sourcesChanges: SourcesChanges,
        dependenciesSnapshotFiles: List<Path>,
    ) : super(
        workingDirectory,
        sourcesChanges,
        dependenciesSnapshotFiles,
    )

    private constructor(other: WasmSnapshotBasedIncrementalCompilationConfigurationImpl) : super(other)

    override fun build(): WasmSnapshotBasedIncrementalCompilationConfiguration = deepCopy()

    override fun toBuilder(): WasmSnapshotBasedIncrementalCompilationConfiguration.Builder = deepCopy()

    override fun deepCopy(): WasmSnapshotBasedIncrementalCompilationConfigurationImpl =
        WasmSnapshotBasedIncrementalCompilationConfigurationImpl(this)
}
