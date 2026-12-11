/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.jetbrains.kotlin.buildtools.internal.klib.KlibFileSnapshotImpl
import org.jetbrains.kotlin.buildtools.internal.klib.KlibSnapshotImpl
import org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibEntrySnapshot
import org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibFileSnapshot
import org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibPackageSnapshot
import org.jetbrains.kotlin.name.FqName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class KlibSnapshotImplTest {
    @Test
    fun testEqualSnapshotsHaveSameHashCode() {
        val snapshot1 = createSnapshot("com.example" to 42L, "com.example.b" to 100L)
        val snapshot2 = createSnapshot("com.example" to 42L, "com.example.b" to 100L)

        assertEquals(snapshot1, snapshot2)
        assertEquals(snapshot1.hashCode(), snapshot2.hashCode())
    }

    @Test
    fun testHashCodeAndEqualsAreOrderIndependent() {
        val snapshot1 = createSnapshot("com.example.a" to 1L, "com.example.b" to 2L)
        val snapshot2 = createSnapshot("com.example.b" to 2L, "com.example.a" to 1L)

        assertEquals(snapshot1, snapshot2)
        assertEquals(snapshot1.hashCode(), snapshot2.hashCode())
    }

    @Test
    fun testEmptySnapshots() {
        val snapshot1 = createSnapshot()
        val snapshot2 = createSnapshot()

        assertEquals(snapshot1, snapshot2)
        assertEquals(snapshot1.hashCode(), snapshot2.hashCode())
    }

    @Test
    fun testSamePackageInSeveralFiles() {
        val snapshot1 = createSnapshot("com.example" to 1L, "com.example" to 2L)
        val snapshot2 = createSnapshot("com.example" to 2L, "com.example" to 1L)

        assertEquals(snapshot1, snapshot2)
        assertEquals(snapshot1.hashCode(), snapshot2.hashCode())
    }

    @Test
    fun testDuplicateFilesAreCounted() {
        val snapshot1 = createSnapshot("com.example" to 1L, "com.example" to 1L, "com.example" to 2L)
        val snapshot2 = createSnapshot("com.example" to 1L, "com.example" to 2L, "com.example" to 2L)

        assertNotEquals(snapshot1, snapshot2)
    }

    @Test
    fun testDifferentContentHashProducesDifferentSnapshot() {
        val snapshot1 = createSnapshot("com.example" to 42L)
        val snapshot2 = createSnapshot("com.example" to 99L)

        assertNotEquals(snapshot1, snapshot2)
    }

    @Test
    fun testDifferentPackageProducesDifferentSnapshot() {
        val snapshot1 = createSnapshot("com.example.a" to 42L)
        val snapshot2 = createSnapshot("com.example.b" to 42L)

        assertNotEquals(snapshot1, snapshot2)
    }

    @Test
    fun testSnapshotIsNotEqualToSnapshotWithFewerFiles() {
        val snapshot1 = createSnapshot("com.example.a" to 1L, "com.example.b" to 2L)
        val snapshot2 = createSnapshot("com.example.a" to 1L)

        assertNotEquals(snapshot1, snapshot2)
    }

    @Test
    fun testKlibFileSnapshots() {
        val snapshot = createSnapshot("com.example" to 42L, "" to 7L)

        assertEquals(
            listOf(KlibFileSnapshotImpl("com.example", 42L), KlibFileSnapshotImpl("", 7L)),
            snapshot.klibFileSnapshots,
        )
    }

    @Test
    fun testToString() {
        assertEquals("KlibSnapshot(fileCount=2)", createSnapshot("com.example" to 42L, "com.example.b" to 100L).toString())
    }

    @Test
    fun testToStringEmptySnapshot() {
        assertEquals("KlibSnapshot(fileCount=0)", createSnapshot().toString())
    }

    @Test
    fun testKlibFileSnapshotImplEquals() {
        val a = KlibFileSnapshotImpl("com.example", 42L)
        val b = KlibFileSnapshotImpl("com.example", 42L)
        val c = KlibFileSnapshotImpl("com.example", 99L)
        val d = KlibFileSnapshotImpl("com.example.b", 42L)

        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
        assertNotEquals(a, d)
    }

    @Test
    fun testKlibFileSnapshotImplToString() {
        assertEquals(
            "KlibFileSnapshot(packageName=com.example, contentHash=42)",
            KlibFileSnapshotImpl("com.example", 42L).toString(),
        )
    }

    private fun createSnapshot(vararg files: Pair<String, Long>): KlibSnapshotImpl {
        val fileSnapshots = files.map {
            KlibFileSnapshot(
                packageName = FqName(it.first),
                classSnapshots = emptyList(),
                packageSnapshot = KlibPackageSnapshot(FqName(it.first), contentHash = it.second, packageMemberNames = emptySet()),
            )
        }
        return KlibSnapshotImpl(KlibEntrySnapshot(fileSnapshots))
    }
}
