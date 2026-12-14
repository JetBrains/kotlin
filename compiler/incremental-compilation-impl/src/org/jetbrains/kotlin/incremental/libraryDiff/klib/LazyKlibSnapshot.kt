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
import java.io.File
import java.lang.ref.WeakReference

/**
 * Loads and caches the klib snapshots needed before and after compilation, so that the current snapshot is loaded and shrunk only
 * once per build.
 *
 * @param currentSnapshotFiles files with the current [KlibEntrySnapshot]s, one per klib
 * @param shrunkPreviousSnapshotFile file with the shrunk snapshot saved by the previous build
 */
internal class LazyKlibSnapshot(
    private val currentSnapshotFiles: List<File>,
    private val shrunkPreviousSnapshotFile: File,
    // TODO(KT-92165): Use a klib reporter and klib metrics instead of the classpath tags of `LazySnapshotLoadingMetrics`
    private val reporter: ClasspathSnapshotBuildReporter,
) {
    private var currentSnapshot: List<KlibFileSnapshot>? = null
    private var computedShrunkSnapshotAgainstPreviousLookups: Pair<WeakReference<LookupStorage>, List<KlibFileSnapshot>>? = null
    private var savedShrunkSnapshot: List<KlibFileSnapshot>? = null

    // TODO(KT-92323): Cache the loaded snapshots across builds, like `CachedClasspathSnapshotSerializer`
    fun getCurrentKlibSnapshot(metricToReportIfComputing: LazySnapshotLoadingMetrics): List<KlibFileSnapshot> {
        currentSnapshot?.let { return it }

        return reporter.measure(metricToReportIfComputing.loadClasspathSnapshotTag) {
            currentSnapshotFiles.flatMap { KlibEntrySnapshotExternalizer.loadFromFile(it).klibFileSnapshots }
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
