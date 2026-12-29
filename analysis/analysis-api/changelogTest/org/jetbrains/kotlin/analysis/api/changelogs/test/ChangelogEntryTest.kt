/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.test

import org.jetbrains.kotlin.analysis.api.changelogs.model.ChangelogEntry
import org.jetbrains.kotlin.analysis.api.changelogs.model.ChangelogEntryKind
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationId
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiMarker
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChangelogEntryTest {
    private val function = DeclarationId("name(): Type", "package.Class")
    private val clazz = DeclarationId("Class", "package")

    @Test
    fun testValidLines() {
        fun test(line: String, entry: ChangelogEntry) {
            assertEquals(line, entry.render())
            assertEquals(entry, ChangelogEntry.parse(line), line)
        }

        test("- Added `name(): Type` in `package.Class`", ChangelogEntry(ChangelogEntryKind.ADDED, function))
        test("- Added experimental `Class` in `package`", ChangelogEntry(ChangelogEntryKind.ADDED, clazz, setOf(ApiMarker.EXPERIMENTAL)))
        test(
            "- Added experimental non-public IDE-only platform deprecated with error `Class` in `package`",
            ChangelogEntry(ChangelogEntryKind.ADDED, clazz, ApiMarker.entries.toSet(), DeprecationLevel.ERROR),
        )
        test(
            "- Added IDE-only hidden `name(): Type` in `package.Class`",
            ChangelogEntry(ChangelogEntryKind.ADDED, function, setOf(ApiMarker.IDE_ONLY), DeprecationLevel.HIDDEN),
        )
        test(
            "- Added non-public deprecated `name(): Type` in `package.Class`",
            ChangelogEntry(ChangelogEntryKind.ADDED, function, setOf(ApiMarker.NON_PUBLIC), DeprecationLevel.WARNING),
        )
        test("- Removed `Class` in `package`", ChangelogEntry(ChangelogEntryKind.REMOVED, clazz))
        test(
            "- Marked experimental `name(): Type` in `package.Class`",
            ChangelogEntry(ChangelogEntryKind.MARKED, function, marker = ApiMarker.EXPERIMENTAL),
        )
        test(
            "- Marked platform `name(): Type` in `package.Class`",
            ChangelogEntry(ChangelogEntryKind.MARKED, function, marker = ApiMarker.PLATFORM),
        )
        test(
            "- Unmarked non-public `name(): Type` in `package.Class`",
            ChangelogEntry(ChangelogEntryKind.UNMARKED, function, marker = ApiMarker.NON_PUBLIC),
        )
        test(
            "- Unmarked IDE-only `name(): Type` in `package.Class`",
            ChangelogEntry(ChangelogEntryKind.UNMARKED, function, marker = ApiMarker.IDE_ONLY),
        )
        test("- Stabilized `name(): Type` in `package.Class`", ChangelogEntry(ChangelogEntryKind.STABILIZED, function))
        test("- Made public `name(): Type` in `package.Class`", ChangelogEntry(ChangelogEntryKind.MADE_PUBLIC, function))
        test("- Deprecated `name(): Type` in `package.Class`", ChangelogEntry(ChangelogEntryKind.DEPRECATED, function))
        test(
            "- Deprecated with error `name(): Type` in `package.Class`",
            ChangelogEntry(ChangelogEntryKind.DEPRECATED_WITH_ERROR, function),
        )
        test("- Hidden `name(): Type` in `package.Class`", ChangelogEntry(ChangelogEntryKind.HIDDEN, function))
        test("- Undeprecated `name(): Type` in `package.Class`", ChangelogEntry(ChangelogEntryKind.UNDEPRECATED, function))
    }

    @Test
    fun testInvalidLines() {
        val lines = listOf(
            // Only an audience marker can be unmarked; dropping the experimental one is `Stabilized`.
            "- Unmarked experimental `name(): Type` in `package.Class`",

            // The markers come before the deprecation level, in the declaration order of `ApiMarker`.
            "- Added deprecated experimental `name(): Type` in `package.Class`",

            // No container.
            "- Added experimental `name(): Type`",

            // Nothing follows the container.
            "- Added `name(): Type` in `package.Class` and more",

            // `Marked` needs a qualifier.
            "- Marked `name(): Type` in `package.Class`",

            // No such verb.
            "- Changed `name(): Type` in `package.Class`",

            // Not a list item.
            "Added `name(): Type` in `package.Class`",
        )
        for (line in lines) {
            assertNull(ChangelogEntry.parse(line), line)
        }
    }
}
