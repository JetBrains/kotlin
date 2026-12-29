/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.test

import org.jetbrains.kotlin.analysis.api.changelogs.model.ChangelogEntry
import org.jetbrains.kotlin.analysis.api.changelogs.model.ChangelogEntryKind
import org.jetbrains.kotlin.analysis.api.changelogs.model.ChangelogFormatException
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiMarker
import org.jetbrains.kotlin.analysis.api.changelogs.model.ProductReleaseChangelog
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.changelog
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.file
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.id
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.product
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.version
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ChangelogFormatTest {
    private val nested = file(
        "2.5",
        "- Added `top(): Unit` in `pkg`",
        "- Added experimental `Outer` in `pkg`",
        "    - Added `member: Int` in `pkg.Outer`",
        "    - Added `Inner` in `pkg.Outer`",
        "        - Added `deep(): Unit` in `pkg.Outer.Inner`",
        "- Deprecated `other(): Unit` in `pkg`",
    )

    @Test
    fun testIndentsNestedMembers() {
        val release = ProductReleaseChangelog(
            product,
            version("2.5"),
            listOf(
                ChangelogEntry(ChangelogEntryKind.ADDED, id("top(): Unit")),
                ChangelogEntry(ChangelogEntryKind.ADDED, id("Outer"), setOf(ApiMarker.EXPERIMENTAL)),
                ChangelogEntry(ChangelogEntryKind.ADDED, id("member: Int", "pkg.Outer")),
                ChangelogEntry(ChangelogEntryKind.ADDED, id("Inner", "pkg.Outer")),
                ChangelogEntry(ChangelogEntryKind.ADDED, id("deep(): Unit", "pkg.Outer.Inner")),
                ChangelogEntry(ChangelogEntryKind.DEPRECATED, id("other(): Unit")),
            ),
        )
        assertEquals(nested, release.render())
    }

    @Test
    fun testRoundTrip() {
        val changelog = changelog("2.5.20.md" to file("2.5.20", "- Added `last(): Unit` in `pkg`"), "2.5.md" to nested)
        assertEquals(listOf("2.5.20", "2.5"), changelog.releases.map { it.version.toCompactString() })
        assertEquals(version("2.5.20"), changelog.currentVersion)
        assertEquals(mapOf("2.5.20.md" to file("2.5.20", "- Added `last(): Unit` in `pkg`"), "2.5.md" to nested), changelog.render())
    }

    @Test
    fun testEmptyNewestFile() {
        val changelog = changelog("2.5.20.md" to "", "2.5.md" to nested)
        assertEquals(version("2.5.20"), changelog.currentVersion)
        assertEquals(emptyList(), changelog.releases.first().entries)
        assertEquals("# Analysis API Shape Changelog for Kotlin 2.5.20\n", changelog.render().getValue("2.5.20.md"))
    }

    @Test
    fun testNoFiles() {
        assertEquals(
            "dir has no changelog files; add an empty '<release>.md' for the Kotlin release this branch is bundled into",
            failureOf(),
        )
    }

    @Test
    fun testInvalidFileNames() {
        assertEquals(
            "dir/notes.md: expected a file '<release>.md' named after a Kotlin release like '2.5.20.md'",
            failureOf("notes.md" to "# Notes\n", "2.5.md" to nested),
        )
        assertEquals(
            "dir/2.5.0.md: expected a file '<release>.md' named after a Kotlin release like '2.5.20.md'",
            failureOf("2.5.0.md" to nested),
        )
        assertEquals(
            "dir/2.2147483648.md: expected a file '<release>.md' named after a Kotlin release like '2.5.20.md'",
            failureOf("2.2147483648.md" to nested),
        )
        assertEquals(
            "dir/2.5\n.md: expected a file '<release>.md' named after a Kotlin release like '2.5.20.md'",
            failureOf("2.5.md" to nested, "2.5\n.md" to nested),
        )
    }

    @Test
    fun testEmptyOlderFile() {
        assertEquals(
            "dir/2.4.md: the file has no entries; only the one of the newest release may be empty",
            failureOf("2.5.md" to nested, "2.4.md" to ""),
        )
    }

    @Test
    fun testInvalidTitle() {
        assertEquals(
            "dir/2.5.md:1: expected the title '# Analysis API Shape Changelog for Kotlin 2.5'",
            failureOf("2.5.md" to "# Analysis API Shape Changelog for Kotlin 2.5.0\n"),
        )
    }

    @Test
    fun testInvalidLines() {
        assertEquals(
            "dir/2.5.md:3: expected an entry such as '- Added experimental `name(): Type` in `package.or.Class`'",
            failureOf("2.5.md" to file("2.5", "- Added experimentally `top(): Unit` in `pkg`")),
        )
        assertEquals("dir/2.5.md:3: unexpected line 'top'", failureOf("2.5.md" to file("2.5", "top")))
    }

    @Test
    fun testInvalidIndentation() {
        assertEquals(
            "dir/2.5.md:4: unexpected indentation; an entry after the entries of its class is indented four spaces deeper than " +
                    "they are, and other entries are not indented",
            failureOf("2.5.md" to file("2.5", "- Added `Outer` in `pkg`", "- Added `member: Int` in `pkg.Outer`")),
        )
        assertEquals(
            "dir/2.5.md:3: unexpected indentation; an entry after the entries of its class is indented four spaces deeper than " +
                    "they are, and other entries are not indented",
            failureOf("2.5.md" to file("2.5", "    - Added `top(): Unit` in `pkg`")),
        )
    }

    @Test
    fun testInvalidLineBreaks() {
        assertEquals(
            "dir/2.5.md:4: unexpected formatting; the only empty line is the one after the title, and the file ends with a newline",
            failureOf("2.5.md" to file("2.5", "- Added `top(): Unit` in `pkg`").trimEnd('\n')),
        )
        assertEquals(
            "dir/2.5.md:2: unexpected formatting; the only empty line is the one after the title, and the file ends with a newline",
            failureOf("2.5.md" to file("2.5", "- Added `top(): Unit` in `pkg`").replace("\n\n", "\n")),
        )
    }

    private fun failureOf(vararg files: Pair<String, String>): String =
        requireNotNull(assertFailsWith<ChangelogFormatException> { changelog(*files) }.message)
}
