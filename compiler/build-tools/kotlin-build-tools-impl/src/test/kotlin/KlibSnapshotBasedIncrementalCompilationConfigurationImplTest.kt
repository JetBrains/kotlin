/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.klib

import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.internal.BaseIncrementalCompilationConfigurationImpl.Companion.FORCE_RECOMPILATION
import org.jetbrains.kotlin.buildtools.internal.js.JsSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.klib.KlibSnapshotBasedIncrementalCompilationConfigurationImpl.Companion.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES
import org.jetbrains.kotlin.incremental.ClasspathChanges.ClasspathSnapshotEnabled
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createFile

class KlibSnapshotBasedIncrementalCompilationConfigurationImplTest {
    @TempDir
    lateinit var workingDirectory: Path

    private val dependenciesSnapshotFiles = listOf(Paths.get("lib1.snapshot"), Paths.get("lib2.snapshot"))

    private fun configuration(): KlibSnapshotBasedIncrementalCompilationConfigurationImpl =
        JsSnapshotBasedIncrementalCompilationConfigurationImpl(workingDirectory, SourcesChanges.ToBeCalculated, dependenciesSnapshotFiles)

    private fun createShrunkSnapshot() {
        configuration().classpathChanges.classpathSnapshotFiles.shrunkPreviousClasspathSnapshotFile.toPath().createFile()
    }

    @Test
    fun `snapshot changes are not available without a snapshot of the previous compilation`() {
        val configuration = configuration()
        configuration[ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] = true

        val classpathChanges = configuration.classpathChanges

        assertInstanceOf<ClasspathSnapshotEnabled.NotAvailableDueToMissingClasspathSnapshot>(classpathChanges)
        assertEquals(dependenciesSnapshotFiles.map { it.toFile() }, classpathChanges.classpathSnapshotFiles.currentClasspathEntrySnapshotFiles)
        assertEquals(workingDirectory.toFile(), classpathChanges.classpathSnapshotFiles.shrunkPreviousClasspathSnapshotFile.parentFile)
    }

    @Test
    fun `snapshot changes are not available for a forced recompilation`() {
        createShrunkSnapshot()
        val configuration = configuration()
        configuration[FORCE_RECOMPILATION] = true
        configuration[ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] = true

        assertInstanceOf<ClasspathSnapshotEnabled.NotAvailableForNonIncrementalRun>(configuration.classpathChanges)
    }

    @Test
    fun `there are no snapshot changes when the build tool assures it`() {
        createShrunkSnapshot()
        val configuration = configuration()
        configuration[ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] = true

        assertInstanceOf<ClasspathSnapshotEnabled.IncrementalRun.NoChanges>(configuration.classpathChanges)
    }

    @Test
    fun `snapshot changes are computed by the incremental compiler by default`() {
        createShrunkSnapshot()

        assertInstanceOf<ClasspathSnapshotEnabled.IncrementalRun.ToBeComputedByIncrementalCompiler>(configuration().classpathChanges)
    }
}
