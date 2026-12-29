/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testing.npm.internal

/** Orders `major.minor.patch` versions by precedence. A pre-release or build suffix is ignored. */
internal val semVerComparator: java.util.Comparator<String> = Comparator { a, b ->
    a.majorMinorPatch().zip(b.majorMinorPatch()).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
}

/**
 * The major, minor and patch numbers of a version, for example `[1, 2, 3]` for `1.2.3-beta+build`.
 *
 * The pre-release suffix (`-beta`) and build suffix (`+build`) are dropped, and a missing number counts as 0.
 */
private fun String.majorMinorPatch(): List<Int> {
    val groups = majorMinorPatchRegex.find(this)?.groupValues ?: return listOf(0, 0, 0)
    // A missing optional group has the value "".
    return groups.drop(1).map { it.toIntOrNull() ?: 0 }
}

/** Matches the leading `major[.minor[.patch]]` of a version, and so ignores any suffix. */
private val majorMinorPatchRegex = Regex("""^(\d+)(?:\.(\d+))?(?:\.(\d+))?""")
