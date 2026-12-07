/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.klib

import org.jetbrains.kotlin.buildtools.api.klib.KlibFileSnapshot
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshot
import org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibEntrySnapshot
import org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibEntrySnapshotExternalizer
import org.jetbrains.kotlin.incremental.storage.saveToFile
import org.jetbrains.kotlin.name.FqName
import java.nio.file.Path

internal class KlibSnapshotImpl(
    private val origin: KlibEntrySnapshot,
) : KlibSnapshot {
    override val klibFileSnapshots: List<KlibFileSnapshot>
        get() = origin.klibFileSnapshots.map { KlibFileSnapshotImpl(it.packageName.asString(), it.contentHash) }

    override fun saveSnapshot(path: Path) {
        KlibEntrySnapshotExternalizer.saveToFile(path.toFile(), origin)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is KlibSnapshotImpl) return false
        return contentEquals(origin.klibFileSnapshots, other.origin.klibFileSnapshots)
    }

    override fun hashCode(): Int = contentHashCode(origin.klibFileSnapshots)

    override fun toString(): String = "KlibSnapshot(fileCount=${origin.klibFileSnapshots.size})"
}

internal class KlibFileSnapshotImpl(override val packageName: String, override val contentHash: Long) : KlibFileSnapshot {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is KlibFileSnapshot) return false
        return packageName == other.packageName && contentHash == other.contentHash
    }

    override fun hashCode(): Int = 31 * packageName.hashCode() + contentHash.hashCode()

    override fun toString(): String = "KlibFileSnapshot(packageName=$packageName, contentHash=$contentHash)"
}

/**
 * Computes content-based equality for internal klib file snapshot lists without creating API wrapper objects.
 * Two snapshots are equal if they have the same (package name, content hash) pairs, regardless of order.
 * A package may have several files, so pairs are compared with their counts.
 */
private fun contentEquals(
    a: List<org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibFileSnapshot>,
    b: List<org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibFileSnapshot>,
): Boolean = a.size == b.size && a.contentCounts() == b.contentCounts()

/**
 * Computes content-based hash code for internal klib file snapshot lists without creating API wrapper objects.
 */
private fun contentHashCode(snapshots: List<org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibFileSnapshot>): Int {
    var result = 0
    for (snapshot in snapshots) {
        result += snapshot.packageName.hashCode() xor snapshot.contentHash.hashCode()
    }
    return result
}

private fun List<org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibFileSnapshot>.contentCounts(): Map<Pair<FqName, Long>, Int> =
    groupingBy { it.packageName to it.contentHash }.eachCount()
