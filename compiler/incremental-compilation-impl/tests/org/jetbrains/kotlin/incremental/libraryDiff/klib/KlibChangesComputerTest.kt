/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.build.report.DoNothingBuildReporter
import org.jetbrains.kotlin.incremental.ChangesEither
import org.jetbrains.kotlin.incremental.LookupSymbol
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathSnapshotBuildReporter
import org.jetbrains.kotlin.incremental.classpathDiff.ProgramSymbolSet
import org.jetbrains.kotlin.incremental.classpathDiff.toChangesEither
import org.jetbrains.kotlin.incremental.libraryDiff.klib.util.KlibSnapshotTestCommon
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.fail

/**
 * The testData sources are copied from `KotlinOnlyClasspathChangesComputerTest`. Differences from its expectations:
 *   - No `<SAM-CONSTRUCTOR>` lookups: on the JVM they come from `DirtyData`, which the klib diff does not use.
 *   - Changes are computed per class and per fragment's package members. The hashes cover the fragment's shared name tables, so a
 *     change of a name in a file reports all its classes and top-level members.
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

    /**
     * Equal fragments match however many copies either build has. Here the previous fragments stay on the classpath through
     * `unchangedKlib`, so their members are not reported as removed.
     */
    @Test
    fun testDuplicateSnapshotsAcrossKlibs() {
        val previous = snapshot("testTopLevelMembers", "previous")
        val current = snapshot("testTopLevelMembers", "current")
        val unchangedKlib = snapshot("testTopLevelMembers", "previous")

        Changes(lookupSymbols = emptySet(), fqNames = emptySet())
            .assertEquals(computeChanges(previous = previous + unchangedKlib, current = unchangedKlib + previous))
        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "unchangedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "modifiedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "addedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "movedTopLevelProperty", scope = "com.example"),
                LookupSymbol(name = "unchangedTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "modifiedTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "addedTopLevelFunction", scope = "com.example"),
                LookupSymbol(name = "movedTopLevelFunction", scope = "com.example"),
            ),
            fqNames = setOf("com.example")
        ).assertEquals(computeChanges(previous = previous + unchangedKlib, current = unchangedKlib + current))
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

    /** A later copy of `Sub` with another supertype does not hide that the used copy extends the changed `Base`. */
    @Test
    fun testImpactComputation_ShadowedSubclass() {
        val otherKlib = shadowedSubclassKlib("otherKlib")

        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "Base", scope = "com.example"),
                LookupSymbol(name = "Sub", scope = "com.example"),
            ),
            fqNames = setOf("com.example.Base", "com.example.Sub"),
        ).assertEquals(
            computeChanges(
                previous = shadowedSubclassKlib("previous") + otherKlib,
                current = shadowedSubclassKlib("current") + otherKlib,
            )
        )
    }

    /** The impact follows the supertypes of the copy the compiler uses (the first one), not those of a later copy. */
    @Test
    fun testImpactComputation_ShadowedSubclass_OtherCopyFirst() {
        val otherKlib = shadowedSubclassKlib("otherKlib")

        Changes(
            lookupSymbols = setOf(LookupSymbol(name = "Base", scope = "com.example")),
            fqNames = setOf("com.example.Base"),
        ).assertEquals(
            computeChanges(
                previous = otherKlib + shadowedSubclassKlib("previous"),
                current = otherKlib + shadowedSubclassKlib("current"),
            )
        )
    }

    /** The used copy of `Sub` changes to one with another supertype, so `Sub` is reported. `Other` itself does not change. */
    @Test
    fun testImpactComputation_ShadowedSubclass_ClasspathOrderChanged() {
        val otherKlib = shadowedSubclassKlib("otherKlib")

        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "Base", scope = "com.example"),
                LookupSymbol(name = "Sub", scope = "com.example"),
            ),
            fqNames = setOf("com.example.Base", "com.example.Sub"),
        ).assertEquals(
            computeChanges(
                previous = shadowedSubclassKlib("previous") + otherKlib,
                current = otherKlib + shadowedSubclassKlib("current"),
            )
        )
    }

    private fun shadowedSubclassKlib(version: String) = snapshot("testShadowedSubclass", version)

    @Test
    fun testDuplicateClasses_ClasspathOrderChanged() {
        val a1 = duplicateClassKlib("previous")
        val a2 = duplicateClassKlib("current")

        duplicateClassChanged.assertEquals(computeChanges(previous = a1 + a2, current = a2 + a1))
    }

    @Test
    fun testDuplicateClasses_FirstCopyRemovedEqualCopyAddedLater() {
        val a1 = duplicateClassKlib("previous")
        val a2 = duplicateClassKlib("current")
        val b1 = duplicateClassKlib("otherKlibPrevious")

        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "DuplicateClass", scope = "com.example"),
                LookupSymbol(name = "otherKlibFunction", scope = "com.example"),
            ),
            fqNames = setOf("com.example.DuplicateClass", "com.example"),
        ).assertEquals(computeChanges(previous = a1 + a2, current = a2 + b1))
    }

    @Test
    fun testDuplicateClasses_OnlyLaterCopyChanged() {
        val b1 = duplicateClassKlib("otherKlibPrevious")
        val a1 = duplicateClassKlib("previous")
        val a2 = duplicateClassKlib("current")

        Changes(lookupSymbols = emptySet(), fqNames = emptySet())
            .assertEquals(computeChanges(previous = b1 + a1, current = b1 + a2))
    }

    @Test
    fun testDuplicateClasses_DifferentCopyPrepended() {
        val a1 = duplicateClassKlib("previous")
        val a2 = duplicateClassKlib("current")

        duplicateClassChanged.assertEquals(computeChanges(previous = a1, current = a2 + a1))
    }

    @Test
    fun testDuplicateClasses_FirstCopyRemoved() {
        val a1 = duplicateClassKlib("previous")
        val a2 = duplicateClassKlib("current")

        duplicateClassChanged.assertEquals(computeChanges(previous = a1 + a2, current = a2))
    }

    /** The used copy of `Sub` moves to another file, so only `Sub` is reported: the other classes of both files do not change. */
    @Test
    fun testDuplicateClasses_UsedCopyMovesBetweenFiles() {
        val libA = snapshot("testDuplicateClasses_UsedCopyMovesBetweenFiles", "libA")
        val libB = snapshot("testDuplicateClasses_UsedCopyMovesBetweenFiles", "libB")

        Changes(
            lookupSymbols = setOf(LookupSymbol(name = "Sub", scope = "com.example")),
            fqNames = setOf("com.example.Sub"),
        ).assertEquals(computeChanges(previous = libA + libB, current = libB + libA))
    }

    private fun duplicateClassKlib(version: String): List<KlibFileSnapshot> = snapshot("testDuplicateClasses", version)

    private val duplicateClassChanged = Changes(
        lookupSymbols = setOf(LookupSymbol(name = "DuplicateClass", scope = "com.example")),
        fqNames = setOf("com.example.DuplicateClass"),
    )

    private fun snapshot(testName: String, version: String): List<KlibFileSnapshot> =
        snapshotKlib(File(testDataDir, "$testName/src/$version")).klibFileSnapshots

    private fun computeChanges(testName: String): Changes =
        computeChanges(snapshot(testName, "previous"), snapshot(testName, "current"))

    private fun computeChanges(previous: List<KlibFileSnapshot>, current: List<KlibFileSnapshot>): Changes =
        KlibChangesComputer.computeChangedAndImpactedSet(
            removeDuplicateClasses(previous), removeDuplicateClasses(current), ClasspathSnapshotBuildReporter(DoNothingBuildReporter)
        )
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
