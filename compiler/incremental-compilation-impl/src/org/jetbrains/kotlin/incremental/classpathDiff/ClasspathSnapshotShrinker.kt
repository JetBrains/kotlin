/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.classpathDiff

import org.jetbrains.kotlin.build.report.debug
import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.incremental.ClasspathChanges
import org.jetbrains.kotlin.incremental.ClasspathChanges.ClasspathSnapshotEnabled.IncrementalRun.NoChanges
import org.jetbrains.kotlin.incremental.ClasspathChanges.ClasspathSnapshotEnabled.IncrementalRun.ToBeComputedByIncrementalCompiler
import org.jetbrains.kotlin.incremental.LookupStorage
import org.jetbrains.kotlin.incremental.classpathDiff.BreadthFirstSearch.findReachableNodes
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathSnapshotShrinker.shrinkClasses
import org.jetbrains.kotlin.incremental.snapshots.LazyClasspathSnapshot
import org.jetbrains.kotlin.incremental.snapshots.LazySnapshotLoadingMetrics
import org.jetbrains.kotlin.incremental.storage.ListExternalizer
import org.jetbrains.kotlin.incremental.storage.LookupSymbolKey
import org.jetbrains.kotlin.incremental.storage.saveToFile
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.utils.newHashSetWithExpectedSize

internal object ClasspathSnapshotShrinker {

    /**
     * Shrinks the given classes by retaining only classes that are referenced by the lookup symbols stored in the given [LookupStorage].
     */
    fun shrinkClasspath(
        allClasses: List<AccessibleClassSnapshot>,
        lookupStorage: LookupStorage,
        metrics: MetricsReporter = MetricsReporter()
    ): List<AccessibleClassSnapshot> {
        val lookupSymbols = metrics.getLookupSymbols {
            lookupStorage.lookupSymbols
        }
        return shrinkClasses(allClasses, lookupSymbols, metrics)
    }

    /**
     * Shrinks the given classes by retaining only classes that are referenced by the given lookup symbols.
     *
     * Note: We need to retain both directly and transitively referenced classes to compute the impact of classpath changes correctly (see
     * [ClasspathChangesComputer.computeChangedAndImpactedSet]).
     */
    fun shrinkClasses(
        allClasses: List<AccessibleClassSnapshot>,
        lookupSymbols: Collection<LookupSymbolKey>,
        metrics: MetricsReporter = MetricsReporter(),
    ): List<AccessibleClassSnapshot> {
        val [allClassesIndex, referencedClassIds] = metrics.findReferencedClasses {
            val allClassesIndex = ClasspathShrinkIndex(allClasses)
            allClassesIndex to findReferencedClasses(allClassesIndex, lookupSymbols)
        }
        return metrics.findTransitivelyReferencedClasses {
            findTransitivelyReferencedClasses(allClassesIndex, referencedClassIds)
        }
    }

    /**
     * Finds classes that are *directly* referenced by the given lookup symbols.
     *
     * Note: It's okay to over-approximate the result.
     */
    private fun findReferencedClasses(
        allClasses: ClasspathShrinkIndex,
        lookupSymbols: Collection<LookupSymbolKey>
    ): Set<ClassId> {
        // kotlin.collections -> [listOf, mapOf]
        // org.gradle.api.prodivider -> [Provider, Property]
        // org.gradle.api.prodivider.Provider -> [map]
        val scopeToLookupNames = HashMap<String, MutableSet<String>>()
        lookupSymbols.forEach {
            scopeToLookupNames.getOrPut(it.scope) { HashSet() }.add(it.name)
        }

        val referencedClassIds = mutableSetOf<ClassId>()
        for ([scope, lookupNamesInScope] in scopeToLookupNames) {
            // A class is referenced if one of its members was looked up
            allClasses.forEachCandidate(scope) { clazz ->
                if (clazz.isLookedUpByName() && clazz.classId.asSingleFqName().asString() == scope) {
                    referencedClassIds.add(clazz.classId)
                }
            }
            // ... or if the class itself was looked up
            for (lookupName in lookupNamesInScope) {
                allClasses.forEachCandidate(if (scope.isEmpty()) lookupName else "$scope.$lookupName") { clazz ->
                    if (clazz.isLookedUpByName()) {
                        val fqName = clazz.classId.asSingleFqName()
                        if (fqName.shortName().asString() == lookupName && fqName.parent().asString() == scope) {
                            referencedClassIds.add(clazz.classId)
                        }
                    }
                }
            }
            allClasses.forEachPackageLevelClass(scope) { clazz ->
                val isReferenced = when (clazz) {
                    is PackageFacadeKotlinClassSnapshot -> clazz.packageMemberNames.any { it in lookupNamesInScope }
                    is MultifileClassKotlinClassSnapshot -> clazz.constantNames.any { it in lookupNamesInScope }
                    is PackageInfoClassSnapshot -> {
                        // Anything looked up in the package may be affected by its package-level annotations.
                        // Additionally, PackageInfoImpact retains it transitively whenever a class of the package is retained.
                        true
                    }
                    is RegularKotlinClassSnapshot, is JavaClassSnapshot, is ModuleInfoClassSnapshot -> {
                        error("Unexpected class at the package level: ${clazz.classId}")
                    }
                }
                if (isReferenced) {
                    referencedClassIds.add(clazz.classId)
                }
            }
            // Anything looked up in a package of the module may be affected by its descriptor (e.g., a dropped `exports`).
            // Additionally, ModuleInfoImpact retains it transitively whenever a class of the module is retained.
            allClasses.forEachModuleInfoOfPackage(scope) { moduleInfo ->
                referencedClassIds.add(moduleInfo.classId)
            }
        }
        return referencedClassIds
    }

    private fun AccessibleClassSnapshot.isLookedUpByName(): Boolean = this is RegularKotlinClassSnapshot || this is JavaClassSnapshot

    /**
     * Finds classes that are *transitively* referenced from the given classes. For example, if a subclass is referenced, its supertypes
     * will be transitively referenced.
     *
     * The returned list is *inclusive* (it contains the given classes + the transitively referenced ones), and it has the same order as
     * the classes in [allClasses].
     */
    private fun findTransitivelyReferencedClasses(
        allClasses: ClasspathShrinkIndex,
        referencedClassIds: Set<ClassId>
    ): List<AccessibleClassSnapshot> {
        if (referencedClassIds.isEmpty()) return emptyList()

        val impactingClassesResolver = AllImpacts.getReverseResolver(allClasses)
        val transitivelyReferencedClassIds: Set<ClassId> =
            findReachableNodes(referencedClassIds, impactingClassesResolver::getImpactingClasses)

        return allClasses.getClassesWithIds(transitivelyReferencedClassIds)
    }

    /**
     * Helper class to allow the caller of [ClasspathSnapshotShrinker] to provide a list of [BuildMetric]s as different callers may want to
     * record different [BuildMetric]s (because the [BuildMetric.parent]s are different).
     */
    class MetricsReporter(
        private val metrics: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>? = null,
        private val getLookupSymbols: GradleBuildTimeMetric? = null,
        private val findReferencedClasses: GradleBuildTimeMetric? = null,
        private val findTransitivelyReferencedClasses: GradleBuildTimeMetric? = null
    ) {
        fun <T> getLookupSymbols(fn: () -> T) = metrics?.measure(getLookupSymbols!!, fn) ?: fn()
        fun <T> findReferencedClasses(fn: () -> T) = metrics?.measure(findReferencedClasses!!, fn) ?: fn()
        fun <T> findTransitivelyReferencedClasses(fn: () -> T) = metrics?.measure(findTransitivelyReferencedClasses!!, fn) ?: fn()
    }
}

/**
 * Removes duplicate classes and [InaccessibleClassSnapshot]s from the given [ClasspathSnapshot].
 *
 * To see why removing duplicate classes is important, consider this example:
 *   - Current classpath: (Unchanged) jar2!/com/example/A.class containing A.foo, (Added) jar3!/com/example/A.class containing A.bar
 *   - Previous classpath: (Removed) jar1!/com/example/A.class containing A.bar, (Unchanged) jar2!/com/example/A.class containing A.foo
 * Without removing duplicates, we might report that there are no changes (both the current classpath and previous classpath have A.foo and
 * A.bar). However, the correct report should be that A.bar is removed and A.foo is added because the second A class on each classpath does
 * not have any effect.
 *
 * It's also important to remove duplicate classes first before removing [InaccessibleClassSnapshot]s. For example, if
 * jar1!/com/example/A.class is inaccessible and jar2!/com/example/A.class is accessible, removing inaccessible classes first would mean
 * that jar2!/com/example/A.class would be kept whereas it shouldn't be since it is a duplicate class (keeping a duplicate class can
 * lead to incorrect change reports as shown in the previous example).
 *
 * That is also why we cannot remove inaccessible classes from each classpath entry in isolation (i.e., during classpath entry
 * snapshotting), even though it seems more efficient to do so. For correctness, we need to look at the entire classpath first, remove
 * duplicate classes, and then remove inaccessible classes.
 */
internal fun ClasspathSnapshot.removeDuplicateAndInaccessibleClasses(): List<AccessibleClassSnapshot> {
    val classCount = classpathEntrySnapshots.sumOf { it.classSnapshots.size }
    val nonDuplicateClasses = newHashSetWithExpectedSize<String>(classCount)
    val nonDuplicateAccessibleClassSnapshots = ArrayList<AccessibleClassSnapshot>(classCount)
    for (classpathEntrySnapshot in classpathEntrySnapshots) {
        for ([unixStyleRelativePath, classSnapshot] in classpathEntrySnapshot.classSnapshots) {
            // If there are duplicate classes on the classpath, retain only the first one to match the compiler's behavior.
            // Module descriptors are an exception: every modular entry stores its [ModuleInfoClassSnapshot] under the same
            // `module-info.class` path, but the descriptors of different modules are not duplicates of each other, so they are keyed by
            // the module name instead (two entries declaring the same module are still deduplicated, the first one wins).
            val key = if (classSnapshot is ModuleInfoClassSnapshot) "${classSnapshot.classId}" else unixStyleRelativePath
            if (nonDuplicateClasses.add(key) && classSnapshot is AccessibleClassSnapshot) {
                nonDuplicateAccessibleClassSnapshots.add(classSnapshot)
            }
        }
    }
    return nonDuplicateAccessibleClassSnapshots
}

/** Used by [shrinkAndSaveClasspathSnapshot]. */
private sealed class ShrinkMode {
    object UnchangedLookupsUnchangedClasspath : ShrinkMode()

    class UnchangedLookupsChangedClasspath(
        val currentClasspathSnapshot: List<AccessibleClassSnapshot>,
        val shrunkCurrentClasspathAgainstPreviousLookups: List<AccessibleClassSnapshot>
    ) : ShrinkMode()

    sealed class ChangedLookups : ShrinkMode() {
        abstract val addedLookupSymbols: Set<LookupSymbolKey>
    }

    class ChangedLookupsUnchangedClasspath(
        override val addedLookupSymbols: Set<LookupSymbolKey>
    ) : ChangedLookups()

    class ChangedLookupsChangedClasspath(
        override val addedLookupSymbols: Set<LookupSymbolKey>,
        val shrunkCurrentClasspathAgainstPreviousLookups: List<AccessibleClassSnapshot>
    ) : ChangedLookups()

    object NonIncremental : ShrinkMode()
}

private fun chooseShrinkMode(
    compilationWasIncremental: Boolean,
    classpathChanges: ClasspathChanges.ClasspathSnapshotEnabled,
    lazyClasspathSnapshot: LazyClasspathSnapshot,
    lookupStorage: LookupStorage
): ShrinkMode {
    return if (!compilationWasIncremental) {
        ShrinkMode.NonIncremental
    } else when (classpathChanges) {
        is NoChanges -> {
            val addedLookupSymbols = lookupStorage.addedLookupSymbols
            if (addedLookupSymbols.isEmpty()) {
                ShrinkMode.UnchangedLookupsUnchangedClasspath
            } else {
                ShrinkMode.ChangedLookupsUnchangedClasspath(addedLookupSymbols)
            }
        }
        is ToBeComputedByIncrementalCompiler -> {
            val addedLookupSymbols = lookupStorage.addedLookupSymbols
            val [currentSnapshot, shrunkSnapshotAgainstPreviousLookups] = lazyClasspathSnapshot
                .getLazyClasspathState(lookupStorage, LazySnapshotLoadingMetrics.AssertThatDataIsAlreadyComputed)
            if (addedLookupSymbols.isEmpty()) {
                ShrinkMode.UnchangedLookupsChangedClasspath(currentSnapshot, shrunkSnapshotAgainstPreviousLookups)
            } else {
                ShrinkMode.ChangedLookupsChangedClasspath(
                    addedLookupSymbols, shrunkSnapshotAgainstPreviousLookups
                )
            }
        }
        is NotAvailableDueToMissingClasspathSnapshot -> ShrinkMode.NonIncremental
        is NotAvailableForNonIncrementalRun -> error("NotAvailableForNonIncrementalRun is not expected as compilationWasIncremental==true")
    }
}

private fun LazyClasspathSnapshot.getLazyClasspathState(
    lookupStorage: LookupStorage,
    metricsMode: LazySnapshotLoadingMetrics
): Pair<List<AccessibleClassSnapshot>, List<AccessibleClassSnapshot>> {
    val snapshot = getCurrentClasspathSnapshot(metricsMode)
    val shrunkClasspath = getComputedShrunkClasspathAgainstPreviousLookups(lookupStorage, metricsMode)
    return snapshot to shrunkClasspath
}

internal fun shrinkAndSaveClasspathSnapshot(
    compilationWasIncremental: Boolean,
    classpathChanges: ClasspathChanges.ClasspathSnapshotEnabled,
    lookupStorage: LookupStorage,
    lazyClasspathSnapshot: LazyClasspathSnapshot,
    reporter: ClasspathSnapshotBuildReporter
) {
    // In the following, we'll try to shrink the classpath snapshot incrementally when possible.
    // For incremental shrinking, we currently use only lookupStorage.addedLookupSymbols, not lookupStorage.removedLookupSymbols. It is
    // because updating the shrunk classpath snapshot for removedLookupSymbols is expensive. Therefore, the shrunk classpath snapshot may be
    // larger than necessary (and non-deterministic), but it is okay for it to be an over-approximation.
    val shrinkMode = chooseShrinkMode(compilationWasIncremental, classpathChanges, lazyClasspathSnapshot, lookupStorage)

    // Shrink current classpath against current lookups
    val [currentClasspath: List<AccessibleClassSnapshot>?, shrunkCurrentClasspath: List<AccessibleClassSnapshot>?] = when (shrinkMode) {
        is ShrinkMode.UnchangedLookupsUnchangedClasspath -> {
            // There are no changes in the lookups and classpath, so there will be no changes in the shrunk classpath snapshot compared to
            // the previous run. Return null here as we don't need to compute this.
            null to null
        }
        is ShrinkMode.UnchangedLookupsChangedClasspath -> {
            // There are no changes in the lookups, so
            // shrunkCurrentClasspathAgainst[*Current*]Lookups == shrunkCurrentClasspathAgainst[*Previous*]Lookups
            shrinkMode.currentClasspathSnapshot to shrinkMode.shrunkCurrentClasspathAgainstPreviousLookups
        }
        is ShrinkMode.ChangedLookups -> reporter.measure(INCREMENTAL_SHRINK_CURRENT_CLASSPATH_SNAPSHOT) {
            // There are changes in the lookups, so we will shrink incrementally.
            val currentClasspath = lazyClasspathSnapshot.getCurrentClasspathSnapshot(LazySnapshotLoadingMetrics.OnIncrementalShrunkClasspathUpdate)
            val shrunkCurrentClasspathAgainstPrevLookups = when (shrinkMode) {
                is ShrinkMode.ChangedLookupsUnchangedClasspath -> {
                    // There are no changes in the classpath, so
                    // shrunk[*Current*]ClasspathAgainstPreviousLookups == shrunk[*Previous*]ClasspathAgainstPreviousLookups
                    lazyClasspathSnapshot.getSavedShrunkClasspathAgainstPreviousLookups(LazySnapshotLoadingMetrics.OnIncrementalShrunkClasspathUpdate)
                }
                is ShrinkMode.ChangedLookupsChangedClasspath -> shrinkMode.shrunkCurrentClasspathAgainstPreviousLookups
            }

            val shrunkClasses = shrunkCurrentClasspathAgainstPrevLookups.mapTo(mutableSetOf()) { it.classId }
            val notYetShrunkClasses = currentClasspath.filter { it.classId !in shrunkClasses }
            val shrunkRemainingClassesAgainstNewLookups = shrinkClasses(notYetShrunkClasses, shrinkMode.addedLookupSymbols)

            val shrunkCurrentClasspath = shrunkCurrentClasspathAgainstPrevLookups + shrunkRemainingClassesAgainstNewLookups
            currentClasspath to shrunkCurrentClasspath
        }
        is ShrinkMode.NonIncremental -> {
            // Changes in the lookups and classpath are not available, so we will shrink non-incrementally.
            lazyClasspathSnapshot.getLazyClasspathState(lookupStorage, LazySnapshotLoadingMetrics.OnNonIncrementalShrunkClasspathUpdate)
        }
    }

    if (shrinkMode == ShrinkMode.UnchangedLookupsUnchangedClasspath) {
        // There are no changes in the lookups and classpath, so there will be no changes in the shrunk classpath snapshot compared to the
        // previous run. Just double-check that the file still exists.
        check(classpathChanges.classpathSnapshotFiles.shrunkPreviousClasspathSnapshotFile.isFile) {
            "File '${classpathChanges.classpathSnapshotFiles.shrunkPreviousClasspathSnapshotFile.path}' does not exist"
        }
    } else {
        reporter.measure(SAVE_SHRUNK_CURRENT_CLASSPATH_SNAPSHOT) {
            ListExternalizer(AccessibleClassSnapshotExternalizer).saveToFile(
                classpathChanges.classpathSnapshotFiles.shrunkPreviousClasspathSnapshotFile,
                shrunkCurrentClasspath!!
            )
        }
    }

    reporter.debug {
        "Shrunk current classpath snapshot after compilation (shrink mode = ${shrinkMode::class.simpleName})" + when (shrinkMode) {
            is ShrinkMode.UnchangedLookupsUnchangedClasspath -> ", no updates since previous run"
            else -> ", retained ${shrunkCurrentClasspath!!.size} / ${currentClasspath!!.size} classes"
        }
    }

    if (!reporter.isEnabled) return

    reporter.addMetric(SHRINK_AND_SAVE_CLASSPATH_SNAPSHOT_EXECUTION_COUNT, 1)
    reporter.addMetric(
        CLASSPATH_ENTRY_COUNT,
        classpathChanges.classpathSnapshotFiles.currentClasspathEntrySnapshotFiles.size.toLong()
    )
    reporter.addMetric(
        CLASSPATH_SNAPSHOT_SIZE,
        classpathChanges.classpathSnapshotFiles.currentClasspathEntrySnapshotFiles.sumOf { it.length() }
    )
    reporter.addMetric(
        SHRUNK_CLASSPATH_SNAPSHOT_SIZE,
        classpathChanges.classpathSnapshotFiles.shrunkPreviousClasspathSnapshotFile.length()
    )
}
