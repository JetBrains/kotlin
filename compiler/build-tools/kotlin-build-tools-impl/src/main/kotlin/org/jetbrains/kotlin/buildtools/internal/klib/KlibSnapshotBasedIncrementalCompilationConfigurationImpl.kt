/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:UseSerializers(AbsolutePathAsStringSerializer::class)

package org.jetbrains.kotlin.buildtools.internal.klib

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.internal.BaseIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.UseFromImplModuleRestricted
import org.jetbrains.kotlin.buildtools.internal.checkOptionIsAvailableForVersion
import org.jetbrains.kotlin.buildtools.internal.daemon.SourcesChangesSerializer
import org.jetbrains.kotlin.buildtools.internal.daemon.cast
import org.jetbrains.kotlin.buildtools.internal.daemon.throwPropertyNotFound
import org.jetbrains.kotlin.daemon.common.serialization.AbsolutePathAsStringSerializer
import org.jetbrains.kotlin.incremental.ClasspathChanges
import org.jetbrains.kotlin.incremental.ClasspathSnapshotFiles
import java.nio.file.Path

@Serializable
internal abstract class KlibSnapshotBasedIncrementalCompilationConfigurationImpl : BaseIncrementalCompilationConfigurationImpl,
    KlibSnapshotBasedIncrementalCompilationConfiguration,
    KlibSnapshotBasedIncrementalCompilationConfiguration.Builder {

    final override val workingDirectory: Path

    @Serializable(SourcesChangesSerializer::class)
    final override val sourcesChanges: SourcesChanges
    final override val dependenciesSnapshotFiles: List<@Serializable(AbsolutePathAsStringSerializer::class) Path>

    internal var assuredNoDependencySnapshotChanges: Boolean = false

    constructor(workingDirectory: Path, sourcesChanges: SourcesChanges, dependenciesSnapshotFiles: List<Path>) : super() {
        this.workingDirectory = workingDirectory
        this.sourcesChanges = sourcesChanges
        this.dependenciesSnapshotFiles = dependenciesSnapshotFiles
    }

    protected constructor(other: KlibSnapshotBasedIncrementalCompilationConfigurationImpl) : super(other) {
        this.workingDirectory = other.workingDirectory
        this.sourcesChanges = other.sourcesChanges
        this.dependenciesSnapshotFiles = other.dependenciesSnapshotFiles.toList()
        this.assuredNoDependencySnapshotChanges = other.assuredNoDependencySnapshotChanges
    }

    // TODO(KT-92172): Use a library-neutral replacement of `ClasspathChanges`
    val classpathChanges: ClasspathChanges.ClasspathSnapshotEnabled
        get() {
            val snapshotFiles = ClasspathSnapshotFiles(dependenciesSnapshotFiles.map { it.toFile() }, workingDirectory.toFile())
            return when {
                !snapshotFiles.shrunkPreviousClasspathSnapshotFile.exists() ->
                    ClasspathChanges.ClasspathSnapshotEnabled.NotAvailableDueToMissingClasspathSnapshot(snapshotFiles)
                this.forceRecompilation ->
                    ClasspathChanges.ClasspathSnapshotEnabled.NotAvailableForNonIncrementalRun(snapshotFiles)
                this.assuredNoDependencySnapshotChanges ->
                    ClasspathChanges.ClasspathSnapshotEnabled.IncrementalRun.NoChanges(snapshotFiles)
                else ->
                    ClasspathChanges.ClasspathSnapshotEnabled.IncrementalRun.ToBeComputedByIncrementalCompiler(snapshotFiles)
            }
        }

    @Suppress("UNCHECKED_CAST")
    @UseFromImplModuleRestricted
    override fun <V> get(key: KlibSnapshotBasedIncrementalCompilationConfiguration.Option<V>): V = when (key.id) {
        "ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES" -> assuredNoDependencySnapshotChanges
        else -> throwPropertyNotFound(key.id)
    } as V

    @UseFromImplModuleRestricted
    override fun <V> set(key: KlibSnapshotBasedIncrementalCompilationConfiguration.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        when (key.id) {
            "ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES" -> assuredNoDependencySnapshotChanges = value.cast()
            else -> throwPropertyNotFound(key.id)
        }
    }
}
