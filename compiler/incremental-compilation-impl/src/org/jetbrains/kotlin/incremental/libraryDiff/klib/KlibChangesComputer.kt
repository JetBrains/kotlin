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
import org.jetbrains.kotlin.incremental.DifferenceCalculatorForClass
import org.jetbrains.kotlin.incremental.DifferenceCalculatorForPackageFacadeList
import org.jetbrains.kotlin.incremental.LookupStorage
import org.jetbrains.kotlin.incremental.classpathDiff.BreadthFirstSearch.findReachableNodes
import org.jetbrains.kotlin.incremental.classpathDiff.ClassMembers
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathSnapshotBuildReporter
import org.jetbrains.kotlin.incremental.classpathDiff.ProgramSymbolSet
import org.jetbrains.kotlin.incremental.snapshots.LazySnapshotLoadingMetrics
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.sam.SAM_LOOKUP_NAME

// TODO(KT-92167): Use `ProgramSymbolSet`, `ClassMembers` and `BreadthFirstSearch` from libraryDiff instead of classpathDiff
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

    /**
     * Computes changes between the previous and current lists of snapshots, plus unchanged elements that are impacted by the changes.
     *
     * Classes are compared copy by copy, in classpath order: a class is changed if one of its copies was added or removed, or has
     * a different content hash. Package members are compared per package, in classpath order: if the combined content hashes of
     * the package's snapshots differ, all members of the package in both builds are changed. If all compared snapshots have
     * member-level snapshots, only the changed members are changed, unless a class is affected as a whole.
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

                    // An added or removed copy has a null hash on one side, so it never matches.
                    if (previousSnapshot?.contentHash == currentSnapshot?.contentHash) continue

                    val previousInfo = previousSnapshot?.classMemberLevelSnapshot
                    val currentInfo = currentSnapshot?.classMemberLevelSnapshot

                    if (previousInfo == null || currentInfo == null) {
                        addClass(classId)
                    } else {
                        addClassMemberLevelChanges(classId, previousInfo, currentInfo)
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

    private fun ProgramSymbolSet.Collector.addClassMemberLevelChanges(
        classId: ClassId,
        previousInfo: KlibFileInfo,
        currentInfo: KlibFileInfo,
    ) {
        (val isClassAffected, val changedMembersNames) = DifferenceCalculatorForClass(
            previousInfo.classProtoData.getValue(classId),
            currentInfo.classProtoData.getValue(classId),
        ).difference()

        when {
            isClassAffected -> addClass(classId)
            changedMembersNames.isNotEmpty() -> addClassMembers(classId, changedMembersNames + SAM_LOOKUP_NAME.asString())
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

                if (previousSnapshots.combinedHash() == currentSnapshots.combinedHash()) continue

                val previousInfos = previousSnapshots.mapNotNull { it.classMemberLevelSnapshot }
                val currentInfos = currentSnapshots.mapNotNull { it.classMemberLevelSnapshot }

                if (previousInfos.size != previousSnapshots.size || currentInfos.size != currentSnapshots.size) {
                    addPackageMembers(packageName, previousSnapshots)
                    addPackageMembers(packageName, currentSnapshots)
                } else {
                    addPackageMemberLevelChanges(packageName, previousInfos, currentInfos)
                }
            }
            getResult()
        }
    }

    private fun List<KlibFileSnapshot>.associateByPackageName(): Map<FqName, List<KlibFileSnapshot>> =
        buildMap<FqName, MutableList<KlibFileSnapshot>> {
            for (snapshot in this@associateByPackageName) {
                getOrPut(snapshot.packageName) { mutableListOf() }.add(snapshot)
            }
        }

    /**
     * Combines the content hashes of the snapshots.
     * The result depends on the order of the snapshots: the same snapshots in a different order give a different hash.
     */
    private fun List<KlibFileSnapshot>.combinedHash(): Long =
        fold(0L) { hash, snapshot -> 31 * hash + snapshot.contentHash }

    private fun ProgramSymbolSet.Collector.addPackageMembers(packageName: FqName, snapshots: List<KlibFileSnapshot>) =
        addPackageMembers(packageName, snapshots.flatMap { it.packageMemberNames })

    // TODO(KT-92614): If several klibs declare the same top-level member, the compiler uses the first copy, which can change when the klib
    //  order changes, even if no snapshot changes. Like on the JVM, this is not detected.
    private fun ProgramSymbolSet.Collector.addPackageMemberLevelChanges(
        packageName: FqName,
        previousInfos: List<KlibFileInfo>,
        currentInfos: List<KlibFileInfo>,
    ) {
        (val changedMembersNames) = DifferenceCalculatorForPackageFacadeList(
            previousInfos.map { it.packagePartProtoData },
            currentInfos.map { it.packagePartProtoData },
        ).difference()

        addPackageMembers(packageName, changedMembersNames)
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
