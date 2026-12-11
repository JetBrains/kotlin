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
     * Computes changes between the previous and current klib snapshots, plus unchanged elements that are impacted by the changes.
     *
     * Like on the JVM, the shrunk snapshot saved by the previous build is compared with the current snapshot, shrunk against the lookups
     * of the previous build.
     */
    fun computeKlibChanges(
        lookupStorage: LookupStorage,
        lazyKlibSnapshot: LazyKlibSnapshot,
        // TODO(KT-92165): Use a klib reporter and klib metrics instead of `OnClasspathDiffComputation` and the classpath reporter
        reporter: ClasspathSnapshotBuildReporter,
    ): ProgramSymbolSet {
        val shrunkPreviousSnapshots = lazyKlibSnapshot
            .getSavedShrunkKlibSnapshotAgainstPreviousLookups(LazySnapshotLoadingMetrics.OnClasspathDiffComputation)
        reporter.debug { "Loaded shrunk previous klib snapshot for diffing, found ${shrunkPreviousSnapshots.size} snapshots" }

        val currentSnapshots = lazyKlibSnapshot.getCurrentKlibSnapshot(LazySnapshotLoadingMetrics.OnClasspathDiffComputation)
        val shrunkCurrentSnapshots = lazyKlibSnapshot
            .getComputedShrunkKlibSnapshotAgainstPreviousLookups(lookupStorage, LazySnapshotLoadingMetrics.OnClasspathDiffComputation)
        reporter.debug {
            "Shrunk current klib snapshot for diffing, retained ${shrunkCurrentSnapshots.size} / ${currentSnapshots.size} snapshots"
        }

        return reporter.measure(COMPUTE_CHANGED_AND_IMPACTED_SET) {
            computeChangedAndImpactedSet(shrunkPreviousSnapshots, shrunkCurrentSnapshots, reporter)
        }
    }

    /** Both lists must have no duplicate classes (see [removeDuplicateClasses]). */
    fun computeChangedAndImpactedSet(
        previousSnapshots: List<KlibFileSnapshot>,
        currentSnapshots: List<KlibFileSnapshot>,
        reporter: ClasspathSnapshotBuildReporter,
    ): ProgramSymbolSet {
        val changedPreviousSnapshots = previousSnapshots.notMatchedIn(currentSnapshots) { it.packageName to it.contentHash }
        val changedCurrentSnapshots = currentSnapshots.notMatchedIn(previousSnapshots) { it.packageName to it.contentHash }

        val changedSet = reporter.measure(COMPUTE_CLASS_CHANGES) {
            computeKlibFileChanges(changedPreviousSnapshots, changedCurrentSnapshots)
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

    // TODO(KT-92173): Compute fine-grained changes of class and package members
    private fun computeKlibFileChanges(
        previousSnapshots: List<KlibFileSnapshot>,
        currentSnapshots: List<KlibFileSnapshot>,
    ): ProgramSymbolSet {
        val previousClassSnapshots = previousSnapshots.flatMap { it.classSnapshots }
        val currentClassSnapshots = currentSnapshots.flatMap { it.classSnapshots }
        val changedPreviousClassSnapshots = previousClassSnapshots.notMatchedIn(currentClassSnapshots) { it.classId to it.contentHash }
        val changedCurrentClassSnapshots = currentClassSnapshots.notMatchedIn(previousClassSnapshots) { it.classId to it.contentHash }

        val previousPackageSnapshots = previousSnapshots.map { it.packageSnapshot }
        val currentPackageSnapshots = currentSnapshots.map { it.packageSnapshot }
        val changedPreviousPackageSnapshots =
            previousPackageSnapshots.notMatchedIn(currentPackageSnapshots) { it.packageName to it.contentHash }
        val changedCurrentPackageSnapshots =
            currentPackageSnapshots.notMatchedIn(previousPackageSnapshots) { it.packageName to it.contentHash }

        return ProgramSymbolSet.Collector().run {
            (changedPreviousClassSnapshots + changedCurrentClassSnapshots)
                .forEach { addClass(it.classId) }
            (changedPreviousPackageSnapshots + changedCurrentPackageSnapshots)
                .forEach { addPackageMembers(it.packageName, it.packageMemberNames) }
            getResult()
        }
    }

    private inline fun <T> List<T>.notMatchedIn(otherSnapshots: List<T>, key: (T) -> Any): List<T> {
        val otherKeys = otherSnapshots.mapTo(HashSet(), key)
        return filterNot { key(it) in otherKeys }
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
