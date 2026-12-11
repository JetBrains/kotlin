/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.build.report.metrics.measure
import org.jetbrains.kotlin.incremental.LookupStorage
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathSnapshotBuildReporter
import org.jetbrains.kotlin.incremental.snapshots.LazySnapshotLoadingMetrics
import org.jetbrains.kotlin.incremental.storage.ListExternalizer
import org.jetbrains.kotlin.incremental.storage.loadFromFile
import org.jetbrains.kotlin.name.ClassId
import java.io.File
import java.lang.ref.WeakReference

/**
 * Loads and caches the klib snapshots needed before and after compilation, so that the current snapshot is loaded and shrunk only
 * once per build.
 *
 * @param shrunkPreviousSnapshotFile file with the shrunk snapshot saved by the previous build
 * @param currentSnapshotFiles files with the current [KlibEntrySnapshot]s, one per klib
 */
internal class LazyKlibSnapshot(
    private val shrunkPreviousSnapshotFile: File,
    private val currentSnapshotFiles: List<File>,
    // TODO(KT-92165): Use a klib reporter and klib metrics instead of the classpath tags of `LazySnapshotLoadingMetrics`
    private val reporter: ClasspathSnapshotBuildReporter,
) {
    private var currentSnapshot: List<KlibFileSnapshot>? = null
    private var computedShrunkSnapshotAgainstPreviousLookups: Pair<WeakReference<LookupStorage>, List<KlibFileSnapshot>>? = null
    private var savedShrunkSnapshot: List<KlibFileSnapshot>? = null

    fun getCurrentKlibSnapshot(metricToReportIfComputing: LazySnapshotLoadingMetrics): List<KlibFileSnapshot> {
        currentSnapshot?.let { return it }

        return reporter.measure(metricToReportIfComputing.loadClasspathSnapshotTag) {
            val snapshots = currentSnapshotFiles.flatMap { KlibEntrySnapshotExternalizer.loadFromFile(it).klibFileSnapshots }
            reporter.measure(metricToReportIfComputing.removeDuplicateClassesTag) {
                removeDuplicateClasses(snapshots)
            }
        }.also { currentSnapshot = it }
    }

    fun getComputedShrunkKlibSnapshotAgainstPreviousLookups(
        lookupStorage: LookupStorage,
        metricToReportIfComputing: LazySnapshotLoadingMetrics,
    ): List<KlibFileSnapshot> {
        val stored = computedShrunkSnapshotAgainstPreviousLookups
        if (stored != null && stored.first.get() === lookupStorage) {
            return stored.second
        }

        val currentSnapshot = getCurrentKlibSnapshot(metricToReportIfComputing)
        return reporter.measure(metricToReportIfComputing.calculateShrunkClasspathTag) {
            KlibSnapshotShrinker.shrink(currentSnapshot, lookupStorage)
        }.also { computedShrunkSnapshotAgainstPreviousLookups = WeakReference(lookupStorage) to it }
    }

    fun getSavedShrunkKlibSnapshotAgainstPreviousLookups(metricToReportIfComputing: LazySnapshotLoadingMetrics): List<KlibFileSnapshot> {
        savedShrunkSnapshot?.let { return it }

        return reporter.measure(metricToReportIfComputing.loadShrunkClasspathTag) {
            ListExternalizer(KlibSnapshotExternalizer).loadFromFile(shrunkPreviousSnapshotFile)
        }.also { savedShrunkSnapshot = it }
    }
}

// TODO(KT-92304): Verify how duplicates are handled in klibs
/**
 * Keeps only the first copy of each class, assumed to be the one the compiler uses, like `removeDuplicateAndInaccessibleClasses` on the
 * JVM. [snapshots] must be in classpath order. Unlike on the JVM, inaccessible classes are already left out by the snapshotter.
 */
internal fun removeDuplicateClasses(snapshots: List<KlibFileSnapshot>): List<KlibFileSnapshot> {
    val seenClassIds = HashSet<ClassId>()

    return snapshots.mapNotNull { snapshot ->
        val usedClassSnapshots = snapshot.classSnapshots.filter { seenClassIds.add(it.classId) }
        when {
            usedClassSnapshots.isEmpty() && snapshot.packageSnapshot.packageMemberNames.isEmpty() -> null
            usedClassSnapshots.size == snapshot.classSnapshots.size -> snapshot
            else -> KlibFileSnapshot(
                packageName = snapshot.packageName,
                classSnapshots = usedClassSnapshots,
                packageSnapshot = snapshot.packageSnapshot,
            )
        }
    }
}
