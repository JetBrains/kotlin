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
import org.jetbrains.kotlin.incremental.libraryDiff.klib.util.KlibSnapshotTestCommon
import org.jetbrains.kotlin.resolve.sam.SAM_LOOKUP_NAME
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedClass
import org.junit.jupiter.params.provider.EnumSource
import java.io.File
import kotlin.test.fail

/**
 * The testData sources are copied from `KotlinOnlyClasspathChangesComputerTest`. Differences from its expectations:
 *   - With [CLASS_LEVEL] snapshots, a changed fragment reports all its classes and all top-level members of its package.
 *   - Every copy of a duplicate class counts, not only the one the compiler uses, so changes of later copies are reported too.
 */
@ParameterizedClass(name = "{0}")
@EnumSource(ClassSnapshotGranularity::class)
class KlibChangesComputerTest(private val granularity: ClassSnapshotGranularity) : KlibSnapshotTestCommon() {

    private val testDataDir = File(klibTestDataDir, "KlibChangesComputerTest")

    @Test
    fun testAbiVersusNonAbiChanges() {
        expected(
            classLevel = Changes(
                lookupSymbols = setOf(LookupSymbol(name = "SomeClass", scope = "com.example")),
                fqNames = setOf("com.example.SomeClass")
            ),
            classMemberLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "publicPropertyChangedType", scope = "com.example.SomeClass"),
                    LookupSymbol(name = "publicFunctionChangedSignature", scope = "com.example.SomeClass"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.SomeClass"),
                ),
                fqNames = setOf("com.example.SomeClass")
            ),
        ).assertEquals(computeChanges("testAbiVersusNonAbiChanges"))
    }

    @Test
    fun testModifiedAddedRemovedElements() {
        expected(
            classLevel = Changes(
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
            ),
            classMemberLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "ModifiedClassUnchangedMembers", scope = "com.example"),
                    LookupSymbol(name = "modifiedProperty", scope = "com.example.ModifiedClassChangedMembers"),
                    LookupSymbol(name = "addedProperty", scope = "com.example.ModifiedClassChangedMembers"),
                    LookupSymbol(name = "removedProperty", scope = "com.example.ModifiedClassChangedMembers"),
                    LookupSymbol(name = "modifiedFunction", scope = "com.example.ModifiedClassChangedMembers"),
                    LookupSymbol(name = "addedFunction", scope = "com.example.ModifiedClassChangedMembers"),
                    LookupSymbol(name = "removedFunction", scope = "com.example.ModifiedClassChangedMembers"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.ModifiedClassChangedMembers"),
                    LookupSymbol(name = "AddedClass", scope = "com.example"),
                    LookupSymbol(name = "RemovedClass", scope = "com.example"),
                ),
                fqNames = setOf(
                    "com.example.ModifiedClassUnchangedMembers",
                    "com.example.ModifiedClassChangedMembers",
                    "com.example.AddedClass",
                    "com.example.RemovedClass",
                )
            ),
        ).assertEquals(computeChanges("testModifiedAddedRemovedElements"))
    }

    /** A SAM conversion looks up only `<SAM-CONSTRUCTOR>`, not `run`. */
    @Test
    fun testSamConversion() {
        expected(
            classLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "Action", scope = "com.example"),
                    LookupSymbol(name = "takesAction", scope = "com.example"),
                ),
                fqNames = setOf("com.example.Action", "com.example")
            ),
            classMemberLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "run", scope = "com.example.Action"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.Action"),
                ),
                fqNames = setOf("com.example.Action")
            ),
        ).assertEquals(computeChanges("testSamConversion"))
    }

    /** With [CLASS_LEVEL] snapshots, all top-level members of a changed fragment are reported, also the unchanged ones. */
    @Test
    fun testTopLevelMembers() {
        expected(classLevel = allTopLevelMembersChanged, classMemberLevel = changedTopLevelMembersChanged)
            .assertEquals(computeChanges("testTopLevelMembers"))
    }

    @Test
    fun testClassAndTopLevelMembersInOneFile() {
        expected(
            classLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "ChangedClass", scope = "com.example"),
                    LookupSymbol(name = "UnchangedClass", scope = "com.example"),
                    LookupSymbol(name = "changedTopLevelProperty", scope = "com.example"),
                    LookupSymbol(name = "unchangedTopLevelProperty", scope = "com.example"),
                ),
                fqNames = setOf("com.example.ChangedClass", "com.example.UnchangedClass", "com.example")
            ),
            classMemberLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "changedMember", scope = "com.example.ChangedClass"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.ChangedClass"),
                    LookupSymbol(name = "changedTopLevelProperty", scope = "com.example"),
                ),
                fqNames = setOf("com.example.ChangedClass", "com.example")
            ),
        ).assertEquals(computeChanges("testClassAndTopLevelMembersInOneFile"))
    }

    /** All changed fragments of a package are reported, not just one of them. */
    @Test
    fun testSeveralChangedFilesInOnePackage() {
        expected(
            classLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "FirstClass", scope = "com.example"),
                    LookupSymbol(name = "SecondClass", scope = "com.example"),
                    LookupSymbol(name = "changedFirstTopLevelFunction", scope = "com.example"),
                    LookupSymbol(name = "unchangedFirstTopLevelFunction", scope = "com.example"),
                    LookupSymbol(name = "changedSecondTopLevelFunction", scope = "com.example"),
                    LookupSymbol(name = "unchangedSecondTopLevelFunction", scope = "com.example"),
                ),
                fqNames = setOf("com.example.FirstClass", "com.example.SecondClass", "com.example")
            ),
            classMemberLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "changedMember", scope = "com.example.FirstClass"),
                    LookupSymbol(name = "changedMember", scope = "com.example.SecondClass"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.FirstClass"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.SecondClass"),
                    LookupSymbol(name = "changedFirstTopLevelFunction", scope = "com.example"),
                    LookupSymbol(name = "changedSecondTopLevelFunction", scope = "com.example"),
                ),
                fqNames = setOf("com.example.FirstClass", "com.example.SecondClass", "com.example")
            ),
        ).assertEquals(computeChanges("testSeveralChangedFilesInOnePackage"))
    }

    /**
     * The same fragments in the same order give no changes. Otherwise, with [CLASS_LEVEL] snapshots, all members of the package in both
     * builds are reported, also the ones that stay on the classpath through `unchangedKlib`.
     */
    @Test
    fun testDuplicateSnapshotsAcrossKlibs() {
        val previous = snapshot("testTopLevelMembers", "previous")
        val current = snapshot("testTopLevelMembers", "current")
        val unchangedKlib = snapshot("testTopLevelMembers", "previous")

        Changes(lookupSymbols = emptySet(), fqNames = emptySet())
            .assertEquals(computeChanges(previous = previous + unchangedKlib, current = unchangedKlib + previous))
        expected(classLevel = allTopLevelMembersChanged, classMemberLevel = changedTopLevelMembersChanged)
            .assertEquals(computeChanges(previous = previous + unchangedKlib, current = unchangedKlib + current))
    }

    /** Klibs with different fragments of one package swap places. */
    @Test
    fun testPackageMembers_ClasspathOrderChanged() {
        val libA = snapshot("testPackageMembers_ClasspathOrderChanged", "libA")
        val libB = snapshot("testPackageMembers_ClasspathOrderChanged", "libB")

        expected(
            classLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "functionA", scope = "com.example"),
                    LookupSymbol(name = "functionB", scope = "com.example"),
                ),
                fqNames = setOf("com.example"),
            ),
            classMemberLevel = Changes(lookupSymbols = emptySet(), fqNames = emptySet()),
        ).assertEquals(computeChanges(previous = libA + libB, current = libB + libA))
    }

    @Test
    fun testGranularityChanged() {
        Changes(
            lookupSymbols = setOf(LookupSymbol(name = "SomeClass", scope = "com.example")),
            fqNames = setOf("com.example.SomeClass")
        ).assertEquals(
            computeChanges(
                previous = snapshot("testAbiVersusNonAbiChanges", "previous"),
                current = snapshot("testAbiVersusNonAbiChanges", "current", otherGranularity),
            )
        )
    }

    /** The changed klib has the other granularity, so with [CLASS_MEMBER_LEVEL] the member-level diff would not see it. */
    @Test
    fun testMixedGranularitiesInOnePackage() {
        val unchangedKlib = snapshot("testTopLevelMembers", "previous")

        allTopLevelMembersChanged.assertEquals(
            computeChanges(
                previous = unchangedKlib + snapshot("testTopLevelMembers", "previous", otherGranularity),
                current = unchangedKlib + snapshot("testTopLevelMembers", "current", otherGranularity),
            )
        )
    }

    private val allTopLevelMembersChanged = Changes(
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
    )

    private val changedTopLevelMembersChanged = Changes(
        lookupSymbols = setOf(
            LookupSymbol(name = "modifiedTopLevelProperty", scope = "com.example"),
            LookupSymbol(name = "addedTopLevelProperty", scope = "com.example"),
            LookupSymbol(name = "removedTopLevelProperty", scope = "com.example"),
            LookupSymbol(name = "modifiedTopLevelFunction", scope = "com.example"),
            LookupSymbol(name = "addedTopLevelFunction", scope = "com.example"),
            LookupSymbol(name = "removedTopLevelFunction", scope = "com.example"),
        ),
        fqNames = setOf("com.example")
    )

    @Test
    fun testImpactComputation_SupertypesInheritors() {
        expected(
            classLevel = Changes(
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
            ),
            classMemberLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "changedProperty", scope = "com.example.ChangedSuperClass"),
                    LookupSymbol(name = "changedProperty", scope = "com.example.SubClassOfChangedSuperClass"),
                    LookupSymbol(name = "changedProperty", scope = "com.example.SubSubClassOfChangedSuperClass"),
                    LookupSymbol(name = "changedFunction", scope = "com.example.ChangedSuperClass"),
                    LookupSymbol(name = "changedFunction", scope = "com.example.SubClassOfChangedSuperClass"),
                    LookupSymbol(name = "changedFunction", scope = "com.example.SubSubClassOfChangedSuperClass"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.ChangedSuperClass"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.SubClassOfChangedSuperClass"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.SubSubClassOfChangedSuperClass"),
                ),
                fqNames = setOf(
                    "com.example.ChangedSuperClass",
                    "com.example.SubClassOfChangedSuperClass",
                    "com.example.SubSubClassOfChangedSuperClass",
                )
            ),
        ).assertEquals(computeChanges("testImpactComputation_SupertypesInheritors"))
    }

    /** A later copy of `Sub` with another supertype does not hide that the used copy extends the changed `Base`. */
    @Test
    fun testImpactComputation_ShadowedSubclass() {
        val otherKlib = shadowedSubclassKlib("otherKlib")

        expected(classLevel = baseAndSubChanged, classMemberLevel = baseAndSubMemberChanged).assertEquals(
            computeChanges(
                previous = shadowedSubclassKlib("previous") + otherKlib,
                current = shadowedSubclassKlib("current") + otherKlib,
            )
        )
    }

    /** The impact follows the supertypes of every copy: `Sub` is reported, although the copy the compiler uses extends `Other`. */
    @Test
    fun testImpactComputation_ShadowedSubclass_OtherCopyFirst() {
        val otherKlib = shadowedSubclassKlib("otherKlib")

        expected(classLevel = baseAndSubChanged, classMemberLevel = baseAndSubMemberChanged).assertEquals(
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

        expected(
            classLevel = baseAndSubChanged,
            classMemberLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "changedFunction", scope = "com.example.Base"),
                    LookupSymbol(name = "Sub", scope = "com.example"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.Base"),
                ),
                fqNames = setOf("com.example.Base", "com.example.Sub"),
            ),
        ).assertEquals(
            computeChanges(
                previous = shadowedSubclassKlib("previous") + otherKlib,
                current = otherKlib + shadowedSubclassKlib("current"),
            )
        )
    }

    private fun shadowedSubclassKlib(version: String) = snapshot("testShadowedSubclass", version)

    private val baseAndSubChanged = Changes(
        lookupSymbols = setOf(
            LookupSymbol(name = "Base", scope = "com.example"),
            LookupSymbol(name = "Sub", scope = "com.example"),
        ),
        fqNames = setOf("com.example.Base", "com.example.Sub"),
    )

    private val baseAndSubMemberChanged = Changes(
        lookupSymbols = setOf(
            LookupSymbol(name = "changedFunction", scope = "com.example.Base"),
            LookupSymbol(name = "changedFunction", scope = "com.example.Sub"),
            LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.Base"),
            LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.Sub"),
        ),
        fqNames = setOf("com.example.Base", "com.example.Sub"),
    )

    /** Both copies change. */
    @Test
    fun testDuplicateClasses() {
        expected(
            classLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "DuplicateClass", scope = "com.example"),
                    LookupSymbol(name = "otherKlibFunction", scope = "com.example"),
                ),
                fqNames = setOf("com.example.DuplicateClass", "com.example"),
            ),
            classMemberLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "changedFunction", scope = "com.example.DuplicateClass"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.DuplicateClass"),
                    LookupSymbol(name = "otherKlibFunction", scope = "com.example"),
                ),
                fqNames = setOf("com.example.DuplicateClass", "com.example"),
            ),
        ).assertEquals(
            computeChanges(
                previous = duplicateClassKlib("previous") + duplicateClassKlib("otherKlibPrevious"),
                current = duplicateClassKlib("current") + duplicateClassKlib("otherKlibCurrent"),
            )
        )
    }

    @Test
    fun testDuplicateClasses_ClasspathOrderChanged() {
        val a1 = duplicateClassKlib("previous")
        val a2 = duplicateClassKlib("current")

        expected(classLevel = duplicateClassChanged, classMemberLevel = duplicateClassMemberChanged)
            .assertEquals(computeChanges(previous = a1 + a2, current = a2 + a1))
    }

    @Test
    fun testDuplicateClasses_FirstCopyRemovedEqualCopyAddedLater() {
        val a1 = duplicateClassKlib("previous")
        val a2 = duplicateClassKlib("current")
        val b1 = duplicateClassKlib("otherKlibPrevious")

        expected(
            classLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "DuplicateClass", scope = "com.example"),
                    LookupSymbol(name = "otherKlibFunction", scope = "com.example"),
                ),
                fqNames = setOf("com.example.DuplicateClass", "com.example"),
            ),
            classMemberLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "changedFunction", scope = "com.example.DuplicateClass"),
                    LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.DuplicateClass"),
                    LookupSymbol(name = "otherKlibFunction", scope = "com.example"),
                ),
                fqNames = setOf("com.example.DuplicateClass", "com.example"),
            ),
        ).assertEquals(computeChanges(previous = a1 + a2, current = a2 + b1))
    }

    /** A change of a later copy is reported, although the compiler uses the first one. */
    @Test
    fun testDuplicateClasses_OnlyLaterCopyChanged() {
        val b1 = duplicateClassKlib("otherKlibPrevious")
        val a1 = duplicateClassKlib("previous")
        val a2 = duplicateClassKlib("current")

        expected(
            classLevel = Changes(
                lookupSymbols = setOf(
                    LookupSymbol(name = "DuplicateClass", scope = "com.example"),
                    LookupSymbol(name = "otherKlibFunction", scope = "com.example"),
                ),
                fqNames = setOf("com.example.DuplicateClass", "com.example"),
            ),
            classMemberLevel = duplicateClassMemberChanged,
        ).assertEquals(computeChanges(previous = b1 + a1, current = b1 + a2))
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

    private val duplicateClassMemberChanged = Changes(
        lookupSymbols = setOf(
            LookupSymbol(name = "changedFunction", scope = "com.example.DuplicateClass"),
            LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.DuplicateClass"),
        ),
        fqNames = setOf("com.example.DuplicateClass"),
    )

    private val otherGranularity: ClassSnapshotGranularity
        get() = when (granularity) {
            CLASS_LEVEL -> CLASS_MEMBER_LEVEL
            CLASS_MEMBER_LEVEL -> CLASS_LEVEL
        }

    private fun expected(classLevel: Changes, classMemberLevel: Changes = classLevel): Changes =
        when (granularity) {
            CLASS_LEVEL -> classLevel
            CLASS_MEMBER_LEVEL -> classMemberLevel
        }

    private fun snapshot(
        testName: String,
        version: String,
        granularity: ClassSnapshotGranularity = this.granularity,
    ): List<KlibFileSnapshot> =
        snapshotKlib(File(testDataDir, "$testName/src/$version"), granularity).klibFileSnapshots

    private fun computeChanges(testName: String): Changes =
        computeChanges(snapshot(testName, "previous"), snapshot(testName, "current"))
}

/** Tests that mix both granularities, so they are not parameterized like [KlibChangesComputerTest]. */
class KlibChangesComputerMixedGranularitiesTest : KlibSnapshotTestCommon() {

    private val testDataDir = File(klibTestDataDir, "KlibChangesComputerTest")

    @Test
    fun testMixedGranularities() {
        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "CoarseGrainedFirstBuild_CoarseGrainedSecondBuild_Class", scope = "com.example"),
                LookupSymbol(name = "CoarseGrainedFirstBuild_FineGrainedSecondBuild_Class", scope = "com.example"),
                LookupSymbol(name = "FineGrainedFirstBuild_CoarseGrainedSecondBuild_Class", scope = "com.example"),
                LookupSymbol(name = "modifiedProperty", scope = "com.example.FineGrainedFirstBuild_FineGrainedSecondBuild_Class"),
                LookupSymbol(name = "modifiedFunction", scope = "com.example.FineGrainedFirstBuild_FineGrainedSecondBuild_Class"),
                LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.FineGrainedFirstBuild_FineGrainedSecondBuild_Class"),
            ),
            fqNames = setOf(
                "com.example.CoarseGrainedFirstBuild_CoarseGrainedSecondBuild_Class",
                "com.example.CoarseGrainedFirstBuild_FineGrainedSecondBuild_Class",
                "com.example.FineGrainedFirstBuild_CoarseGrainedSecondBuild_Class",
                "com.example.FineGrainedFirstBuild_FineGrainedSecondBuild_Class",
            )
        ).assertEquals(
            computeChanges(previous = snapshotWithMixedGranularities("previous"), current = snapshotWithMixedGranularities("current"))
        )
    }

    @Test
    fun testGranularityTransition_CoarseToFineToFine() {
        val build1 = snapshot("testGranularityTransition", "previous", CLASS_LEVEL)
        val build2 = snapshot("testGranularityTransition", "current", CLASS_MEMBER_LEVEL)
        coarseGrainedOuterChanges.assertEquals(computeChanges(previous = build1, current = build2))

        val build3 = snapshot("testGranularityTransition", "previous", CLASS_MEMBER_LEVEL)
        Changes(
            lookupSymbols = setOf(
                LookupSymbol(name = "companionFunction", scope = "com.example.Outer.Companion"),
                LookupSymbol(name = SAM_LOOKUP_NAME.asString(), scope = "com.example.Outer.Companion"),
            ),
            fqNames = setOf("com.example.Outer.Companion")
        ).assertEquals(computeChanges(previous = build2, current = build3))
    }

    @Test
    fun testGranularityTransition_FineToCoarseToCoarseToFine() {
        val build1 = snapshot("testGranularityTransition", "previous", CLASS_MEMBER_LEVEL)
        val build2 = snapshot("testGranularityTransition", "current", CLASS_LEVEL)
        coarseGrainedOuterChanges.assertEquals(computeChanges(previous = build1, current = build2))

        val build3 = snapshot("testGranularityTransition", "previous", CLASS_LEVEL)
        coarseGrainedOuterChanges.assertEquals(computeChanges(previous = build2, current = build3))

        val build4 = snapshot("testGranularityTransition", "current", CLASS_MEMBER_LEVEL)
        coarseGrainedOuterChanges.assertEquals(computeChanges(previous = build3, current = build4))
    }

    private val coarseGrainedOuterChanges = Changes(
        lookupSymbols = setOf(
            LookupSymbol(name = "Outer", scope = "com.example"),
            LookupSymbol(name = "Companion", scope = "com.example.Outer"),
        ),
        fqNames = setOf("com.example.Outer", "com.example.Outer.Companion")
    )

    private fun snapshot(testName: String, version: String, granularity: ClassSnapshotGranularity): List<KlibFileSnapshot> =
        snapshotKlib(File(testDataDir, "$testName/src/$version"), granularity).klibFileSnapshots

    /**
     * Granularity is set per klib, so take each source file's snapshot from the klib snapshotted with the granularity encoded in the
     * file name (`<previous build granularity>FirstBuild_<current build granularity>SecondBuild_Class`).
     */
    private fun snapshotWithMixedGranularities(version: String): List<KlibFileSnapshot> {
        val coarse = snapshot("testMixedClassSnapshotGranularities", version, CLASS_LEVEL).associateBy { it.sourceFilePath }
        val fineMarker = if (version == "previous") "FineGrainedFirstBuild" else "FineGrainedSecondBuild"
        return snapshot("testMixedClassSnapshotGranularities", version, CLASS_MEMBER_LEVEL)
            .map { if (fineMarker in it.sourceFilePath) it else coarse.getValue(it.sourceFilePath) }
    }
}

private fun computeChanges(previous: List<KlibFileSnapshot>, current: List<KlibFileSnapshot>): Changes =
    KlibChangesComputer.computeChangedAndImpactedSet(previous, current, ClasspathSnapshotBuildReporter(DoNothingBuildReporter))
        .toChanges()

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
