/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.incremental.classpathDiff.ClassMembers
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ImpactTest {

    private val base = ClassId.fromString("com/example/Base")
    private val sub = ClassId.fromString("com/example/Sub")
    private val subSub = ClassId.fromString("com/example/SubSub")
    private val any = ClassId.fromString("kotlin/Any")

    private val snapshots = listOf(
        snapshot(KlibClassInfo(base, listOf(any))),
        snapshot(KlibClassInfo(sub, listOf(base, any)), KlibClassInfo(subSub, listOf(sub))),
    )

    @Test
    fun testImpactedClasses() {
        val resolver = AllImpacts.getResolver(snapshots)

        assertEquals(setOf(sub), resolver.getImpactedClasses(base))
        assertEquals(setOf(subSub), resolver.getImpactedClasses(sub))
        assertEquals(emptySet(), resolver.getImpactedClasses(subSub))
        assertEquals(emptySet(), resolver.getImpactedClasses(any))
    }

    @Test
    fun testImpactedClassMembers() {
        val resolver = AllImpacts.getResolver(snapshots)

        assertEquals(
            setOf(ClassMembers(sub, setOf("member"))),
            resolver.getImpactedClassMembers(ClassMembers(base, setOf("member"))),
        )
    }

    @Test
    fun testImpactingClasses() {
        val reverseResolver = AllImpacts.getReverseResolver(snapshots)

        assertEquals(setOf(sub), reverseResolver.getImpactingClasses(subSub))
        assertEquals(setOf(base), reverseResolver.getImpactingClasses(sub))
        assertEquals(emptySet(), reverseResolver.getImpactingClasses(base))
    }

    /** Copies of `Sub` in several snapshots extend different classes: the supertypes of all copies count. */
    @Test
    fun testSupertypesOfDuplicateClassesAreMerged() {
        val other = ClassId.fromString("com/example/Other")
        val snapshots = listOf(
            snapshot(KlibClassInfo(base, listOf(any)), KlibClassInfo(sub, listOf(base))),
            snapshot(KlibClassInfo(other, listOf(any)), KlibClassInfo(sub, listOf(other))),
        )

        val resolver = AllImpacts.getResolver(snapshots)
        assertEquals(setOf(sub), resolver.getImpactedClasses(base))
        assertEquals(setOf(sub), resolver.getImpactedClasses(other))

        val reverseResolver = AllImpacts.getReverseResolver(snapshots)
        assertEquals(setOf(base, other), reverseResolver.getImpactingClasses(sub))
    }

    private fun snapshot(vararg classInfos: KlibClassInfo): KlibFileSnapshot =
        KlibFileSnapshot(
            packageName = FqName("com.example"),
            contentHash = 0,
            classInfos = classInfos.toList(),
            packageMemberNames = emptySet(),
            classMemberLevelSnapshot = null,
        )
}
