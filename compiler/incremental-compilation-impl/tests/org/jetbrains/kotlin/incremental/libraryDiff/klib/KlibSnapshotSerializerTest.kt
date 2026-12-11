/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.incremental.storage.fromByteArray
import org.jetbrains.kotlin.incremental.storage.toByteArray
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KlibSnapshotSerializerTest {

    @Test
    fun `test KlibSnapshotExternalizer`() {
        val originalSnapshot = KlibFileSnapshot(
            packageName = FqName("com.example"),
            classSnapshots = listOf(
                KlibClassSnapshot(
                    ClassId.fromString("com/example/SomeClass"),
                    contentHash = 1L,
                    supertypes = listOf(ClassId.fromString("com/example/SomeInterface")),
                ),
                KlibClassSnapshot(ClassId.fromString("com/example/Outer.Nested"), contentHash = 2L, supertypes = emptyList()),
            ),
            packageSnapshot = KlibPackageSnapshot(
                FqName("com.example"), contentHash = 3L, packageMemberNames = setOf("topLevelFunction", "topLevelProperty"),
            ),
        )

        val serializedSnapshot = KlibSnapshotExternalizer.toByteArray(originalSnapshot)
        val deserializedSnapshot = KlibSnapshotExternalizer.fromByteArray(serializedSnapshot)

        assertSnapshotEquals(originalSnapshot, deserializedSnapshot)
    }

    private fun assertSnapshotEquals(expected: KlibFileSnapshot, actual: KlibFileSnapshot) {
        assertEquals(expected.packageName, actual.packageName)
        assertEquals(
            expected.classSnapshots.map { Triple(it.classId, it.contentHash, it.supertypes) },
            actual.classSnapshots.map { Triple(it.classId, it.contentHash, it.supertypes) },
        )
        assertEquals(expected.packageSnapshot.packageName, actual.packageSnapshot.packageName)
        assertEquals(expected.packageSnapshot.contentHash, actual.packageSnapshot.contentHash)
        assertEquals(expected.packageSnapshot.packageMemberNames, actual.packageSnapshot.packageMemberNames)
    }
}
