/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.build.report.DoNothingBuildReporter
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity.CLASS_LEVEL
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity.CLASS_MEMBER_LEVEL
import org.jetbrains.kotlin.incremental.ChangesEither
import org.jetbrains.kotlin.incremental.LookupSymbol
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathSnapshotBuildReporter
import org.jetbrains.kotlin.incremental.classpathDiff.ProgramSymbolSet
import org.jetbrains.kotlin.incremental.classpathDiff.toChangesEither
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.fail

/**
 * The testData sources are copied from `KotlinOnlyClasspathChangesComputerTest`. Differences from its expectations:
 *   - No `<SAM-CONSTRUCTOR>` lookups: on the JVM they come from `DirtyData`, which the klib diff does not use.
 *   - Changes are computed per package fragment, so all classes and top-level members of a changed fragment are reported.
 */
class KlibChangesComputerTest : KlibSnapshotTestCommon() {

    private val testDataDir = File(klibTestDataDir, "KlibChangesComputerTest")

    @Test
    fun testAbiVersusNonAbiChanges() {
        Changes(
            lookupSymbols = setOf(LookupSymbol(name = "SomeClass", scope = "com.example")),
            fqNames = setOf("com.example.SomeClass")
        ).assertEquals(computeChanges("testAbiVersusNonAbiChanges"))
    }

    @Test
    fun testModifiedAddedRemovedElements() {
        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "ModifiedClassUnchangedMembers", scope = "com.example"),
                LookupSymbol(name = "ModifiedClassChangedMembers", scope = "com.example"),
                LookupSymbol(name = "AddedClass", scope = "com.example"),
                LookupSymbol(name = "RemovedClass", scope = "com.example"),
            ),
            fqNames = setOf(
                "com.example.ModifiedClassUnchangedMembers",
                "com.example.ModifiedClassChangedMembers",
                "com.example.AddedClass",
                "com.example.RemovedClass",
            )
        ).assertEquals(computeChanges("testModifiedAddedRemovedElements"))
    }

    /** All top-level members of a changed fragment are reported, also the unchanged ones. */
    @Test
    fun testTopLevelMembers() {
        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "unchangedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "modifiedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "addedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "removedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "movedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "unchangedTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "modifiedTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "addedTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "removedTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "movedTopLevelFunction", scope = "com.example"),
            ),
            fqNames = setOf("com.example")
        ).assertEquals(computeChanges("testTopLevelMembers"))
    }

    @Test
    fun testClassAndTopLevelMembersInOneFile() {
        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "ChangedClass", scope = "com.example"),
                LookupSymbol(name = "UnchangedClass", scope = "com.example"),
                LookupSymbol(name = "changedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "unchangedTopLevelProperty", scope = "com.example"),
            ),
            fqNames = setOf("com.example.ChangedClass", "com.example.UnchangedClass", "com.example")
        ).assertEquals(computeChanges("testClassAndTopLevelMembersInOneFile"))
    }

    /** All changed fragments of a package are reported, not just one of them. */
    @Test
    fun testSeveralChangedFilesInOnePackage() {
        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "FirstClass", scope = "com.example"),
                LookupSymbol(name = "SecondClass", scope = "com.example"),
                LookupSymbol(name = "changedFirstTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "unchangedFirstTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "changedSecondTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "unchangedSecondTopLevelFunction", scope = "com.example"),
            ),
            fqNames = setOf("com.example.FirstClass", "com.example.SecondClass", "com.example")
        ).assertEquals(computeChanges("testSeveralChangedFilesInOnePackage"))
    }

    /** Equal fragments in two klibs are matched by content hash, each to one fragment of the other build. */
    @Test
    fun testDuplicateSnapshotsAcrossKlibs() {
        val previous = snapshot("testTopLevelMembers", "previous")
        val current = snapshot("testTopLevelMembers", "current")
        val unchangedKlib = snapshot("testTopLevelMembers", "previous")

        Changes(lookupSymbols = emptySet(), fqNames = emptySet())
            .assertEquals(computeChanges(current = unchangedKlib + previous, previous = previous + unchangedKlib))
        computeChanges("testTopLevelMembers")
            .assertEquals(computeChanges(current = unchangedKlib + current, previous = previous + unchangedKlib))
    }

    @Test
    fun testImpactComputation_SupertypesInheritors() {
        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "ChangedSuperClass", scope = "com.example"),
                LookupSymbol(name = "SubClassOfChangedSuperClass", scope = "com.example"),
                LookupSymbol(name = "SubSubClassOfChangedSuperClass", scope = "com.example"),
            ),
            fqNames = setOf(
                "com.example.ChangedSuperClass",
                "com.example.SubClassOfChangedSuperClass",
                "com.example.SubSubClassOfChangedSuperClass",
            )
        ).assertEquals(computeChanges("testImpactComputation_SupertypesInheritors"))
    }

    /** Class-member-level data is not used yet: changes are the same as for class-level snapshots. */
    @Test
    fun testClassMemberLevelSnapshot() {
        computeChanges("testModifiedAddedRemovedElements")
            .assertEquals(computeChanges("testModifiedAddedRemovedElements", CLASS_MEMBER_LEVEL))
    }

    private fun snapshot(testName: String, version: String, granularity: ClassSnapshotGranularity = CLASS_LEVEL): List<KlibFileSnapshot> =
        snapshotKlib(File(testDataDir, "$testName/src/$version"), granularity).klibFileSnapshots

    private fun computeChanges(testName: String, granularity: ClassSnapshotGranularity = CLASS_LEVEL): Changes =
        computeChanges(snapshot(testName, "current", granularity), snapshot(testName, "previous", granularity))

    private fun computeChanges(current: List<KlibFileSnapshot>, previous: List<KlibFileSnapshot>): Changes =
        KlibChangesComputer.computeChangedAndImpactedSet(current, previous, ClasspathSnapshotBuildReporter(DoNothingBuildReporter))
            .toChanges()
}

private data class Changes(val lookupSymbols: Set<LookupSymbol>, val fqNames: Set<String>)

private fun ProgramSymbolSet.toChanges(): Changes {
    val changes: ChangesEither.Known = toChangesEither()
    return Changes(changes.lookupSymbols.toSet(), changes.fqNames.map { it.asString() }.toSet())
}

private fun Changes.assertEquals(actual: Changes) {
    listOfNotNull(
        compare(expected = this.lookupSymbols, actual = actual.lookupSymbols),
        compare(expected = this.fqNames, actual = actual.fqNames)
    ).also {
        if (it.isNotEmpty()) {
            fail(it.joinToString("\n"))
        }
    }
}

private fun compare(expected: Set<*>, actual: Set<*>): String? {
    return if (expected != actual) {
        "Two sets differ:\n" +
                "Elements in expected set but not in actual set: ${expected - actual}\n" +
                "Elements in actual set but not in expected set: ${actual - expected}"
    } else null
}
