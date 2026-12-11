/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.libraryDiff.klib

import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName

class KlibEntrySnapshot(
    val klibFileSnapshots: List<KlibFileSnapshot>,
)

/**
 * A snapshot of one package fragment of a klib.
 *
 * [packageName] is not unique: a package may have several fragments, also across klibs.
 *
 * [classSnapshots] includes only accessible classes, and [KlibPackageSnapshot.packageMemberNames] only non-private package members.
 */
class KlibFileSnapshot(
    val packageName: FqName,
    val classSnapshots: List<KlibClassSnapshot>,
    val packageSnapshot: KlibPackageSnapshot,
) {
    // TODO(KT-92173): Compute hash from proto
    val contentHash: Long = packageSnapshot.contentHash + classSnapshots.sumOf { it.contentHash }
}

class KlibClassSnapshot(
    val classId: ClassId,
    val contentHash: Long,
    val supertypes: List<ClassId>,
)

class KlibPackageSnapshot(
    val packageName: FqName,
    val contentHash: Long,
    val packageMemberNames: Set<String>,
)
