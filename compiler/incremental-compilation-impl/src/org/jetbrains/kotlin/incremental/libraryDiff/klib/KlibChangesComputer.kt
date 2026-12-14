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
import org.jetbrains.kotlin.incremental.classpathDiff.ClassMembers
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathSnapshotBuildReporter
import org.jetbrains.kotlin.incremental.classpathDiff.ProgramSymbolSet
import org.jetbrains.kotlin.incremental.snapshots.LazySnapshotLoadingMetrics
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName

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
     * Classes are compared copy by copy, in classpath order: a class is changed if one of its copies was added or removed, or has
     * a different content hash. Package members are compared per package, in classpath order: if the combined content hashes of
     * the package's snapshots differ, all members of the package in both builds are changed.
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
            // Over-approximate like on the JVM (see `ClasspathChangesComputer.computeChangedAndImpactedSet`): compute the impact over
            // the previous snapshots plus all current ones, not only the changed ones.
            computeImpactedSymbols(
                changes = changedSet,
                allSnapshots = (previousSnapshots + currentSnapshots).distinctBy { it.contentHash }.asIterable(),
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
        val previousSnapshotsByClassId = previousSnapshots.associateByClassId()
        val currentSnapshotsByClassId = currentSnapshots.associateByClassId()

        return ProgramSymbolSet.Collector().run {
            for (classId in previousSnapshotsByClassId.keys + currentSnapshotsByClassId.keys) {
                val previousSnapshots = previousSnapshotsByClassId[classId].orEmpty()
                val currentSnapshots = currentSnapshotsByClassId[classId].orEmpty()

                for (i in 0 until maxOf(previousSnapshots.size, currentSnapshots.size)) {
                    val previousSnapshot = previousSnapshots.getOrNull(i)
                    val currentSnapshot = currentSnapshots.getOrNull(i)

                    when {
                        previousSnapshot == null || currentSnapshot == null -> {
                            addClass(classId)
                        }
                        previousSnapshot.contentHash != currentSnapshot.contentHash -> {
                            addClass(classId)
                        }
                    }
                }
            }
            getResult()
        }
    }

    /**
     * Keeps every copy of a class that several klibs declare. The copies stay in classpath order only if the snapshots are in
     * classpath order.
     */
    private fun List<KlibFileSnapshot>.associateByClassId(): Map<ClassId, List<KlibFileSnapshot>> =
        buildMap<ClassId, MutableList<KlibFileSnapshot>> {
            for (snapshot in this@associateByClassId) {
                for (classInfo in snapshot.classInfos) {
                    getOrPut(classInfo.classId) { mutableListOf() }.add(snapshot)
                }
            }
        }

    private fun computePackageChanges(
        previousSnapshots: List<KlibFileSnapshot>,
        currentSnapshots: List<KlibFileSnapshot>,
    ): ProgramSymbolSet {
        val previousSnapshotsByPackage = previousSnapshots.associateByPackageName()
        val currentSnapshotsByPackage = currentSnapshots.associateByPackageName()

        return ProgramSymbolSet.Collector().run {
            for (packageName in previousSnapshotsByPackage.keys + currentSnapshotsByPackage.keys) {
                val previousSnapshots = previousSnapshotsByPackage[packageName].orEmpty()
                val currentSnapshots = currentSnapshotsByPackage[packageName].orEmpty()

                if (previousSnapshots.combinedHash() != currentSnapshots.combinedHash()) {
                    addPackageMembers(packageName, previousSnapshots.flatMap { it.packageMemberNames })
                    addPackageMembers(packageName, currentSnapshots.flatMap { it.packageMemberNames })
                }
            }
            getResult()
        }
    }

    /**
     * Combines the content hashes of the snapshots.
     * The result depends on the order of the snapshots: the same snapshots in a different order give a different hash.
     */
    private fun List<KlibFileSnapshot>.combinedHash(): Long =
        fold(0L) { hash, snapshot -> 31 * hash + snapshot.contentHash }

    private fun List<KlibFileSnapshot>.associateByPackageName(): Map<FqName, List<KlibFileSnapshot>> =
        buildMap<FqName, MutableList<KlibFileSnapshot>> {
            for (snapshot in this@associateByPackageName) {
                getOrPut(snapshot.packageName) { mutableListOf() }.add(snapshot)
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
