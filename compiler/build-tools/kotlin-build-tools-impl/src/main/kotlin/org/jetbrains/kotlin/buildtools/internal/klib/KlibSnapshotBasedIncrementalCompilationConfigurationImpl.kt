/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.klib

import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.internal.BaseIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.BaseOptionWithDefault
import org.jetbrains.kotlin.buildtools.internal.Options
import org.jetbrains.kotlin.buildtools.internal.UseFromImplModuleRestricted
import org.jetbrains.kotlin.buildtools.internal.checkOptionIsAvailableForVersion
import org.jetbrains.kotlin.incremental.ClasspathChanges
import org.jetbrains.kotlin.incremental.ClasspathSnapshotFiles
import java.nio.file.Path

internal abstract class KlibSnapshotBasedIncrementalCompilationConfigurationImpl(
    override val workingDirectory: Path,
    override val sourcesChanges: SourcesChanges,
    override val dependenciesSnapshotFiles: List<Path>,
    override val options: Options,
) : BaseIncrementalCompilationConfigurationImpl(), KlibSnapshotBasedIncrementalCompilationConfiguration,
    KlibSnapshotBasedIncrementalCompilationConfiguration.Builder {

    // TODO(KT-92172): Use a library-neutral replacement of `ClasspathChanges`
    val classpathChanges: ClasspathChanges.ClasspathSnapshotEnabled
        get() {
            val snapshotFiles = ClasspathSnapshotFiles(dependenciesSnapshotFiles.map { it.toFile() }, workingDirectory.toFile())
            return when {
                !snapshotFiles.shrunkPreviousClasspathSnapshotFile.exists() ->
                    ClasspathChanges.ClasspathSnapshotEnabled.NotAvailableDueToMissingClasspathSnapshot(snapshotFiles)
                this[FORCE_RECOMPILATION] ->
                    ClasspathChanges.ClasspathSnapshotEnabled.NotAvailableForNonIncrementalRun(snapshotFiles)
                this[ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] ->
                    ClasspathChanges.ClasspathSnapshotEnabled.IncrementalRun.NoChanges(snapshotFiles)
                else ->
                    ClasspathChanges.ClasspathSnapshotEnabled.IncrementalRun.ToBeComputedByIncrementalCompiler(snapshotFiles)
            }
        }

    @UseFromImplModuleRestricted
    override fun <V> get(key: KlibSnapshotBasedIncrementalCompilationConfiguration.Option<V>): V = options[key]

    @UseFromImplModuleRestricted
    override fun <V> set(key: KlibSnapshotBasedIncrementalCompilationConfiguration.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        options[key] = value
    }

    operator fun <V> get(key: Option<V>): V = options[key]

    operator fun <V> set(key: Option<V>, value: V) {
        options[key] = value
    }

    class Option<V>(id: String, default: V) : BaseOptionWithDefault<V>(id, defaultValue = default)

    companion object {
        val ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES: Option<Boolean> = Option("ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES", false)
    }
}
