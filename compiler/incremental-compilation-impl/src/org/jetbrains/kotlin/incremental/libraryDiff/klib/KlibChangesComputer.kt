/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.build.report.debug
import org.jetbrains.kotlin.build.report.metrics.COMPUTE_CHANGED_AND_IMPACTED_SET
import org.jetbrains.kotlin.build.report.metrics.COMPUTE_CLASS_CHANGES
import org.jetbrains.kotlin.build.report.metrics.COMPUTE_IMPACTED_SET
import org.jetbrains.kotlin.build.report.metrics.measure
import org.jetbrains.kotlin.incremental.LookupStorage
import org.jetbrains.kotlin.incremental.classpathDiff.BreadthFirstSearch.findReachableNodes
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathSnapshotBuildReporter
import org.jetbrains.kotlin.incremental.classpathDiff.ProgramSymbolSet
import org.jetbrains.kotlin.incremental.snapshots.LazySnapshotLoadingMetrics

// TODO(KT-92167): Use `ProgramSymbolSet` and `BreadthFirstSearch` from libraryDiff instead of classpathDiff
/** Computes changes between two klib snapshots. */
internal object KlibChangesComputer {

    /**
     * Computes changes between the current and previous klib snapshots, plus unchanged elements that are impacted by the changes.
     *
     * Like on the JVM, the current snapshot is first shrunk against the lookups of the previous build, then compared with the shrunk
     * snapshot saved by the previous build.
     */
    fun computeKlibChanges(
        lookupStorage: LookupStorage,
        lazyKlibSnapshot: LazyKlibSnapshot,
        // TODO(KT-92165): Use a klib reporter and klib metrics instead of `OnClasspathDiffComputation` and the classpath reporter
        reporter: ClasspathSnapshotBuildReporter,
    ): ProgramSymbolSet {
        val currentSnapshots = lazyKlibSnapshot.getCurrentKlibSnapshot(LazySnapshotLoadingMetrics.OnClasspathDiffComputation)
        val shrunkCurrentSnapshots = lazyKlibSnapshot
            .getComputedShrunkKlibSnapshotAgainstPreviousLookups(lookupStorage, LazySnapshotLoadingMetrics.OnClasspathDiffComputation)
        reporter.debug {
            "Shrunk current klib snapshot for diffing, retained ${shrunkCurrentSnapshots.size} / ${currentSnapshots.size} snapshots"
        }

        val shrunkPreviousSnapshots = lazyKlibSnapshot
            .getSavedShrunkKlibSnapshotAgainstPreviousLookups(LazySnapshotLoadingMetrics.OnClasspathDiffComputation)
        reporter.debug { "Loaded shrunk previous klib snapshot for diffing, found ${shrunkPreviousSnapshots.size} snapshots" }

        return reporter.measure(COMPUTE_CHANGED_AND_IMPACTED_SET) {
            computeChangedAndImpactedSet(shrunkCurrentSnapshots, shrunkPreviousSnapshots, reporter)
        }
    }

    /**
     * Computes changes between the current and previous lists of snapshots, plus unchanged elements that are impacted by the changes.
     *
     * A snapshot is unchanged if the other build has a snapshot with the same content hash. Each snapshot can be matched to only one
     * snapshot of the other build. The package name is part of the hashed content, so snapshots of different packages never match.
     */
    fun computeChangedAndImpactedSet(
        currentSnapshots: List<KlibFileSnapshot>,
        previousSnapshots: List<KlibFileSnapshot>,
        reporter: ClasspathSnapshotBuildReporter,
    ): ProgramSymbolSet {
        val currentSnapshotsByHash = currentSnapshots.groupBy { it.contentHash }
        val previousSnapshotsByHash = previousSnapshots.groupBy { it.contentHash }

        val changedCurrentSnapshots = currentSnapshotsByHash.flatMap { [hash, snapshots] ->
            snapshots.drop(previousSnapshotsByHash[hash]?.size ?: 0)
        }
        val changedPreviousSnapshots = previousSnapshotsByHash.flatMap { [hash, snapshots] ->
            snapshots.drop(currentSnapshotsByHash[hash]?.size ?: 0)
        }

        val changedSet = reporter.measure(COMPUTE_CLASS_CHANGES) {
            computeKlibFileChanges(changedCurrentSnapshots, changedPreviousSnapshots)
        }
        reporter.reportVerboseWithLimit { "Changed set = ${changedSet.toDebugString()}" }

        if (changedSet.isEmpty()) {
            return changedSet
        }

        val changedAndImpactedSet = reporter.measure(COMPUTE_IMPACTED_SET) {
            // Over-approximate like on the JVM: compute the impact over the previous snapshots plus the changed current ones
            // (see `ClasspathChangesComputer.computeChangedAndImpactedSet`).
            computeImpactedSymbols(
                changes = changedSet,
                allSnapshots = (previousSnapshots.asSequence() + changedCurrentSnapshots.asSequence()).asIterable(),
            )
        }
        reporter.reportVerboseWithLimit { "Impacted classes = ${changedAndImpactedSet.classes - changedSet.classes}" }

        return changedAndImpactedSet
    }

    /**
     * Computes changes between the current and previous lists of changed snapshots. The result does not need to include elements that
     * are impacted by the changes.
     *
     * All classes and package members of a changed snapshot are reported, also for snapshots with class-member-level data.
     */
    // TODO(KT-92173): Compute fine-grained changes for snapshots with `classMemberLevelSnapshot`
    private fun computeKlibFileChanges(
        currentSnapshots: List<KlibFileSnapshot>,
        previousSnapshots: List<KlibFileSnapshot>,
    ): ProgramSymbolSet {
        return ProgramSymbolSet.Collector().run {
            (currentSnapshots + previousSnapshots).forEach {
                addClasses(it.classInfos.map { classInfo -> classInfo.classId })
                addPackageMembers(it.packageName, it.packageMemberNames)
            }
            getResult()
        }
    }

    /**
     * Computes the set of symbols that are *transitively* impacted by [changes], e.g. subclasses of a changed class.
     *
     * The returned set is *inclusive* (it contains [changes] + the impacted symbols).
     */
    private fun computeImpactedSymbols(changes: ProgramSymbolSet, allSnapshots: Iterable<KlibFileSnapshot>): ProgramSymbolSet {
        val impactedSymbolsResolver = AllImpacts.getResolver(allSnapshots)

        return ProgramSymbolSet.Collector().apply {
            addClasses(findReachableNodes(changes.classes, impactedSymbolsResolver::getImpactedClasses))

            // Changed package members do not impact other symbols. Unlike the JVM, klibs have no package facade classes, so
            // impacted classes never imply impacted package members.
            changes.packageMembers.forEach { [packageFqName, memberNames] ->
                addPackageMembers(packageFqName, memberNames)
            }
        }.getResult()
    }
}
