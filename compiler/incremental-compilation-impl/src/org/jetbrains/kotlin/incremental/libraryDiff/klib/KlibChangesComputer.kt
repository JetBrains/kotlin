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
import org.jetbrains.kotlin.incremental.*
import org.jetbrains.kotlin.incremental.classpathDiff.BreadthFirstSearch.findReachableNodes
import org.jetbrains.kotlin.incremental.classpathDiff.ClassMembers
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathSnapshotBuildReporter
import org.jetbrains.kotlin.incremental.classpathDiff.ProgramSymbolSet
import org.jetbrains.kotlin.incremental.snapshots.LazySnapshotLoadingMetrics
import org.jetbrains.kotlin.name.ClassId

// TODO(KT-92167): Use `ProgramSymbolSet`, `ClassMembers` and `BreadthFirstSearch` from libraryDiff instead of classpathDiff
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
            computeChangedAndImpactedSet(shrunkPreviousSnapshots, shrunkCurrentSnapshots, reporter)
        }
    }

    /**
     * Computes changes between the current and previous lists of snapshots, plus unchanged elements that are impacted by the changes.
     *
     * Classes are compared by their first copy in each list. Package members are compared only in changed snapshots: a snapshot is
     * unchanged if the other build has a snapshot with the same content hash. Each snapshot can be matched to only one snapshot of the
     * other build. The package name is part of the hashed content, so snapshots of different packages never match.
     */
    fun computeChangedAndImpactedSet(
        previousSnapshots: List<KlibFileSnapshot>,
        currentSnapshots: List<KlibFileSnapshot>,
        reporter: ClasspathSnapshotBuildReporter,
    ): ProgramSymbolSet {
        val changedSet = reporter.measure(COMPUTE_CLASS_CHANGES) {
            computeClassChanges(previousSnapshots, currentSnapshots) + computePackageChanges(previousSnapshots, currentSnapshots)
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
                allSnapshots = (previousSnapshots.asSequence() + currentSnapshots.unmatchedIn(previousSnapshots).asSequence()).asIterable(),
            )
        }
        reporter.reportVerboseWithLimit {
            "Impacted classes = " +
                    (changedAndImpactedSet.run { classes + classMembers.keys } - changedSet.run { classes + classMembers.keys })
        }

        return changedAndImpactedSet
    }

    private fun computeClassChanges(
        previousSnapshots: List<KlibFileSnapshot>,
        currentSnapshots: List<KlibFileSnapshot>,
    ): ProgramSymbolSet {
        val previousClassSnapshots = previousSnapshots.associateFirstSnapshotByClassId()
        val currentClassSnapshots = currentSnapshots.associateFirstSnapshotByClassId()

        return ProgramSymbolSet.Collector().run {
            for (classId in previousClassSnapshots.keys + currentClassSnapshots.keys) {
                val previousSnapshot = previousClassSnapshots[classId]
                val currentSnapshot = currentClassSnapshots[classId]

                when {
                    previousSnapshot == null || currentSnapshot == null -> {
                        // class was added or removed
                        addClass(classId)
                    }
                    previousSnapshot.contentHash == currentSnapshot.contentHash -> {
                        // no changes, do nothing
                    }
                    previousSnapshot.classMemberLevelSnapshot == null || currentSnapshot.classMemberLevelSnapshot == null -> {
                        // coarse-grained changes
                        addClass(classId)
                    }
                    else -> {
                        // fine-grained changes
                        (val isClassAffected, val changedMembersNames) = DifferenceCalculatorForClass(
                            previousSnapshot.classMemberLevelSnapshot.getClassProtoData(classId),
                            currentSnapshot.classMemberLevelSnapshot.getClassProtoData(classId)
                        ).difference()

                        if (isClassAffected) {
                            addClass(classId)
                        }

                        addClassMembers(classId, changedMembersNames)
                    }
                }
            }
            getResult()
        }
    }

    /**
     * If several klibs declare the same class, the compiler uses the copy from the first klib, so only that copy matters.
     * This relies on the snapshots being in classpath order.
     */
    // TODO(KT-92304): Verify how duplicates are handled in klibs
    private fun List<KlibFileSnapshot>.associateFirstSnapshotByClassId(): Map<ClassId, KlibFileSnapshot> =
        buildMap {
            for (snapshot in this@associateFirstSnapshotByClassId) {
                for (classInfo in snapshot.classInfos) {
                    putIfAbsent(classInfo.classId, snapshot)
                }
            }
        }

    // TODO(KT-92614): If several klibs declare the same top-level member, the compiler uses the first copy, which can change when the klib
    //  order changes, even if no snapshot changes. Like on the JVM, this is not detected.
    private fun computePackageChanges(
        previousSnapshots: List<KlibFileSnapshot>,
        currentSnapshots: List<KlibFileSnapshot>,
    ): ProgramSymbolSet {
        val changedPreviousSnapshotsByPackage = previousSnapshots.unmatchedIn(currentSnapshots).groupBy { it.packageName }
        val changedCurrentSnapshotsByPackage = currentSnapshots.unmatchedIn(previousSnapshots).groupBy { it.packageName }

        return ProgramSymbolSet.Collector().run {
            for (packageName in changedPreviousSnapshotsByPackage.keys + changedCurrentSnapshotsByPackage.keys) {
                val changedPreviousSnapshots = changedPreviousSnapshotsByPackage[packageName]
                val changedCurrentSnapshots = changedCurrentSnapshotsByPackage[packageName]

                when {
                    changedPreviousSnapshots == null && changedCurrentSnapshots != null -> {
                        // only added snapshots
                        changedCurrentSnapshots.forEach { addPackageMembers(packageName, it.packageMemberNames) }
                    }
                    changedPreviousSnapshots != null && changedCurrentSnapshots == null -> {
                        // only removed snapshots
                        changedPreviousSnapshots.forEach { addPackageMembers(packageName, it.packageMemberNames) }
                    }
                    (changedPreviousSnapshots!! + changedCurrentSnapshots!!).any { it.classMemberLevelSnapshot == null } -> {
                        // coarse-grained changes
                        (changedPreviousSnapshots + changedCurrentSnapshots).forEach {
                            addPackageMembers(packageName, it.packageMemberNames)
                        }
                    }
                    else -> {
                        // fine-grained changes
                        DifferenceCalculatorForPackageFacades(
                            changedPreviousSnapshots.map { it.classMemberLevelSnapshot!!.getPackagePartProtoData() },
                            changedCurrentSnapshots.map { it.classMemberLevelSnapshot!!.getPackagePartProtoData() },
                        ).difference().let {
                            addPackageMembers(packageName, it.changedMembersNames)
                        }
                    }
                }
            }
            getResult()
        }
    }

    /**
     * Returns the snapshots that have no snapshot with the same content hash in [otherSnapshots], in their original order.
     *
     * Each snapshot of [otherSnapshots] can match only one snapshot. E.g. if this list has three snapshots with some hash and
     * [otherSnapshots] has one, the first one is matched and the other two are returned.
     */
    private fun List<KlibFileSnapshot>.unmatchedIn(otherSnapshots: List<KlibFileSnapshot>): List<KlibFileSnapshot> {
        val remainingMatchesByHash = otherSnapshots.groupingBy { it.contentHash }.eachCountTo(HashMap())

        fun tryMatch(hash: Long): Boolean {
            val remainingMatches = remainingMatchesByHash[hash] ?: return false
            if (remainingMatches == 1) remainingMatchesByHash.remove(hash) else remainingMatchesByHash[hash] = remainingMatches - 1
            return true
        }

        return filterNot { tryMatch(it.contentHash) }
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

            val classMembers = changes.classMembers.map { [classId, memberNames] -> ClassMembers(classId, memberNames) }
            findReachableNodes(classMembers, impactedSymbolsResolver::getImpactedClassMembers).forEach {
                addClassMembers(it.classId, it.memberNames)
            }

            // Changed package members do not impact other symbols. Unlike the JVM, klibs have no package facade classes, so
            // impacted classes never imply impacted package members.
            changes.packageMembers.forEach { [packageFqName, memberNames] ->
                addPackageMembers(packageFqName, memberNames)
            }
        }.getResult()
    }
}
