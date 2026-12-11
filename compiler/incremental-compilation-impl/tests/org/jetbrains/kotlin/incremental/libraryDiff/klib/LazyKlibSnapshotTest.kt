/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.build.report.DoNothingBuildReporter
import org.jetbrains.kotlin.incremental.ClasspathChanges.ClasspathSnapshotEnabled.IncrementalRun.ToBeComputedByIncrementalCompiler
import org.jetbrains.kotlin.incremental.ClasspathSnapshotFiles
import org.jetbrains.kotlin.incremental.IncrementalCompilationContext
import org.jetbrains.kotlin.incremental.LookupStorage
import org.jetbrains.kotlin.incremental.LookupSymbol
import org.jetbrains.kotlin.incremental.NonRecoverableCompilationTransaction
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathSnapshotBuildReporter
import org.jetbrains.kotlin.incremental.libraryDiff.klib.util.KlibSnapshotTestCommon
import org.jetbrains.kotlin.incremental.snapshots.LazySnapshotLoadingMetrics.OnClasspathDiffComputation
import org.jetbrains.kotlin.incremental.storage.ListExternalizer
import org.jetbrains.kotlin.incremental.storage.saveToFile
import org.jetbrains.kotlin.utils.smartSetMultiMapOf
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertSame

class LazyKlibSnapshotTest : KlibSnapshotTestCommon() {

    private val firstKlib by lazy { snapshotKlib(File(klibTestDataDir, "KlibSnapshotShrinkerTest/src")) }
    private val secondKlib by lazy { snapshotKlib(File(klibTestDataDir, "KlibEntrySnapshotterTest/testContentHash/src/current")) }

    @Test
    fun testCurrentSnapshotOfAllKlibs() {
        val lazyKlibSnapshot = lazyKlibSnapshot(currentEntrySnapshots = listOf(firstKlib, secondKlib))

        assertEquals(
            (firstKlib.klibFileSnapshots + secondKlib.klibFileSnapshots).associate { it.sourceFilePath to it.contentHashes },
            lazyKlibSnapshot.getCurrentKlibSnapshot(OnClasspathDiffComputation).associate { it.sourceFilePath to it.contentHashes },
        )
    }

    /** Duplicate classes are removed on load: the second klib keeps only its fragments with package members, without classes. */
    @Test
    fun testDuplicateSnapshotsAcrossKlibs() {
        val lazyKlibSnapshot = lazyKlibSnapshot(currentEntrySnapshots = listOf(firstKlib, firstKlib))
        val fragments = lazyKlibSnapshot.getCurrentKlibSnapshot(OnClasspathDiffComputation)
        val firstKlibSize = firstKlib.klibFileSnapshots.size

        assertEquals(
            firstKlib.klibFileSnapshots.map { it.sourceFilePath } +
                    firstKlib.klibFileSnapshots.filter { it.packageSnapshot.packageMemberNames.isNotEmpty() }.map { it.sourceFilePath },
            fragments.map { it.sourceFilePath },
        )
        assertEquals(emptyList(), fragments.drop(firstKlibSize).flatMap { it.classSnapshots })
    }

    @Test
    fun testSavedShrunkSnapshot() {
        val shrunkSnapshot = firstKlib.klibFileSnapshots.filter { it.sourceFilePath == "com/example/Base.kt" }
        val lazyKlibSnapshot = lazyKlibSnapshot(shrunkPreviousSnapshot = shrunkSnapshot)

        assertEquals(
            listOf("com/example/Base.kt"),
            lazyKlibSnapshot.getSavedShrunkKlibSnapshotAgainstPreviousLookups(OnClasspathDiffComputation)
                .map { it.sourceFilePath },
        )
    }

    @Test
    fun testSnapshotsAreLoadedOnce() {
        val currentSnapshotFile = File(tmpDir, "current.bin").also { KlibEntrySnapshotExternalizer.saveToFile(it, firstKlib) }
        val shrunkPreviousSnapshotFile =
            File(tmpDir, "shrunk.bin").also { ListExternalizer(KlibSnapshotExternalizer).saveToFile(it, emptyList()) }
        val lazyKlibSnapshot = LazyKlibSnapshot(shrunkPreviousSnapshotFile, listOf(currentSnapshotFile), reporter)

        val current = lazyKlibSnapshot.getCurrentKlibSnapshot(OnClasspathDiffComputation)
        val savedShrunk = lazyKlibSnapshot.getSavedShrunkKlibSnapshotAgainstPreviousLookups(OnClasspathDiffComputation)
        currentSnapshotFile.delete()
        shrunkPreviousSnapshotFile.delete()

        assertSame(current, lazyKlibSnapshot.getCurrentKlibSnapshot(OnClasspathDiffComputation))
        assertSame(savedShrunk, lazyKlibSnapshot.getSavedShrunkKlibSnapshotAgainstPreviousLookups(OnClasspathDiffComputation))
    }

    @Test
    fun testShrinkAndSaveKlibSnapshot() {
        val currentSnapshotFile = File(tmpDir, "current.bin").also { KlibEntrySnapshotExternalizer.saveToFile(it, firstKlib) }
        val classpathChanges = ToBeComputedByIncrementalCompiler(ClasspathSnapshotFiles(listOf(currentSnapshotFile), tmpDir))
        val shrunkSnapshotFile = classpathChanges.classpathSnapshotFiles.shrunkPreviousClasspathSnapshotFile

        val icContext = IncrementalCompilationContext(
            storeFullFqNamesInLookupCache = true,
            transaction = NonRecoverableCompilationTransaction(),
        )
        LookupStorage(File(tmpDir, "lookups"), icContext).use { lookupStorage ->
            val lookups = smartSetMultiMapOf<LookupSymbol, String>().apply { put(LookupSymbol("Sub", "com.example"), "/src/Usage.kt") }
            lookupStorage.addAll(lookups, setOf("/src/Usage.kt"))

            shrinkAndSaveKlibSnapshot(
                classpathChanges, lookupStorage, LazyKlibSnapshot(shrunkSnapshotFile, listOf(currentSnapshotFile), reporter), reporter
            )
        }

        assertEquals(
            setOf("com/example/Sub.kt", "com/example/Base.kt"),
            LazyKlibSnapshot(shrunkSnapshotFile, emptyList(), reporter)
                .getSavedShrunkKlibSnapshotAgainstPreviousLookups(OnClasspathDiffComputation)
                .mapTo(mutableSetOf()) { it.sourceFilePath },
        )
    }

    /**
     * The first copy of `Sub` is shrunk away, while a fragment with a later copy is retained for its top-level function. The saved
     * snapshot must not bring back that later copy.
     */
    @Test
    fun testShrinkAndSaveKlibSnapshotWithShadowedClassInRetainedFragment() {
        val dir = File(klibTestDataDir, "LazyKlibSnapshotTest/shadowedClassInRetainedFragment")
        val currentSnapshotFiles = listOf("klib", "otherKlib").map { name ->
            File(tmpDir, "$name.bin").also { KlibEntrySnapshotExternalizer.saveToFile(it, snapshotKlib(File(dir, name))) }
        }
        val classpathChanges = ToBeComputedByIncrementalCompiler(ClasspathSnapshotFiles(currentSnapshotFiles, tmpDir))
        val shrunkSnapshotFile = classpathChanges.classpathSnapshotFiles.shrunkPreviousClasspathSnapshotFile

        val icContext = IncrementalCompilationContext(
            storeFullFqNamesInLookupCache = true,
            transaction = NonRecoverableCompilationTransaction(),
        )
        LookupStorage(File(tmpDir, "lookups"), icContext).use { lookupStorage ->
            val lookups = smartSetMultiMapOf<LookupSymbol, String>()
                .apply { put(LookupSymbol("topLevelFunction", "com.example"), "/src/Usage.kt") }
            lookupStorage.addAll(lookups, setOf("/src/Usage.kt"))

            shrinkAndSaveKlibSnapshot(
                classpathChanges, lookupStorage, LazyKlibSnapshot(shrunkSnapshotFile, currentSnapshotFiles, reporter), reporter
            )
        }

        val savedShrunk = LazyKlibSnapshot(shrunkSnapshotFile, emptyList(), reporter)
            .getSavedShrunkKlibSnapshotAgainstPreviousLookups(OnClasspathDiffComputation)
        assertEquals(listOf("com/example/OtherSubAndTopLevel.kt"), savedShrunk.map { it.sourceFilePath })
        assertEquals(listOf("com.example.Other"), savedShrunk.flatMap { it.classSnapshots }.map { it.classId.asFqNameString() })
    }

    private val reporter = ClasspathSnapshotBuildReporter(DoNothingBuildReporter)

    private fun lazyKlibSnapshot(
        shrunkPreviousSnapshot: List<KlibFileSnapshot> = emptyList(),
        currentEntrySnapshots: List<KlibEntrySnapshot> = emptyList(),
    ): LazyKlibSnapshot {
        val shrunkPreviousSnapshotFile =
            File(tmpDir, "shrunk-previous.bin").also { ListExternalizer(KlibSnapshotExternalizer).saveToFile(it, shrunkPreviousSnapshot) }
        val currentSnapshotFiles = currentEntrySnapshots.mapIndexed { index, entrySnapshot ->
            File(tmpDir, "current-$index.bin").also { KlibEntrySnapshotExternalizer.saveToFile(it, entrySnapshot) }
        }

        return LazyKlibSnapshot(shrunkPreviousSnapshotFile, currentSnapshotFiles, reporter)
    }
}
