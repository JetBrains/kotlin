/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:UseSerializers(AbsolutePathAsStringSerializer::class)

package org.jetbrains.kotlin.buildtools.internal.js

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.js.JsSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.internal.DeepCopyable
import org.jetbrains.kotlin.buildtools.internal.klib.KlibSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.daemon.common.serialization.AbsolutePathAsStringSerializer
import java.nio.file.Path

@Serializable
internal class JsSnapshotBasedIncrementalCompilationConfigurationImpl : KlibSnapshotBasedIncrementalCompilationConfigurationImpl,
    JsSnapshotBasedIncrementalCompilationConfiguration,
    JsSnapshotBasedIncrementalCompilationConfiguration.Builder,
    DeepCopyable<JsSnapshotBasedIncrementalCompilationConfigurationImpl> {

    constructor(
        workingDirectory: Path,
        sourcesChanges: SourcesChanges,
        dependenciesSnapshotFiles: List<Path>,
    ) : super(
        workingDirectory,
        sourcesChanges,
        dependenciesSnapshotFiles,
    )

    private constructor(other: JsSnapshotBasedIncrementalCompilationConfigurationImpl) : super(other)

    override fun build(): JsSnapshotBasedIncrementalCompilationConfiguration = deepCopy()

    override fun toBuilder(): JsSnapshotBasedIncrementalCompilationConfiguration.Builder = deepCopy()

    override fun deepCopy(): JsSnapshotBasedIncrementalCompilationConfigurationImpl =
        JsSnapshotBasedIncrementalCompilationConfigurationImpl(this)
}
