/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.test

import org.jetbrains.kotlin.analysis.api.changelogs.model.ChangelogEntry
import org.jetbrains.kotlin.analysis.api.changelogs.model.ChangelogEntryKind
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationId
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationState
import org.jetbrains.kotlin.analysis.api.changelogs.model.InconsistentEntryException
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiMarker
import org.jetbrains.kotlin.analysis.api.changelogs.model.replay
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.changelog
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.file
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.id
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.version
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChangelogReplayTest {
    private val experimental = file("2.4", "- Added experimental `f(): Unit` in `pkg`")

    @Test
    fun testRemovesClassWithMembers() {
        val states = replayed(
            "2.5.md" to file("2.5", "- Removed `Outer` in `pkg`"),
            "2.4.md" to file(
                "2.4",
                "- Added `Outer` in `pkg`",
                "    - Added `member: Int` in `pkg.Outer`",
                "    - Added `Inner` in `pkg.Outer`",
                "        - Added `deep(): Unit` in `pkg.Outer.Inner`",
                "- Added `other(): Unit` in `pkg`",
            ),
        )
        val inside = listOf(id("Outer"), id("member: Int", "pkg.Outer"), id("Inner", "pkg.Outer"), id("deep(): Unit", "pkg.Outer.Inner"))
        for (removed in inside) {
            val state = states.getValue(removed)
            assertFalse(state.isPresent, removed.toString())
            assertEquals(version("2.5"), state.removedIn, removed.toString())
        }
        val other = states.getValue(id("other(): Unit"))
        assertTrue(other.isPresent)
        assertEquals(version("2.4"), other.addedIn)
        assertNull(other.removedIn)
    }

    @Test
    fun testMarks() {
        val state = stateOfF(
            "2.5.md" to file("2.5", "- Marked experimental `f(): Unit` in `pkg`"),
            "2.4.md" to file("2.4", "- Added `f(): Unit` in `pkg`"),
        )
        assertEquals(setOf(ApiMarker.EXPERIMENTAL), state.markers)
    }

    @Test
    fun testUnmarks() {
        val state = stateOfF(
            "2.5.md" to file("2.5", "- Unmarked non-public `f(): Unit` in `pkg`"),
            "2.4.md" to file("2.4", "- Added non-public IDE-only `f(): Unit` in `pkg`"),
        )
        assertEquals(setOf(ApiMarker.IDE_ONLY), state.markers)
    }

    @Test
    fun testMakesPublic() {
        val state = stateOfF(
            "2.5.md" to file("2.5", "- Made public `f(): Unit` in `pkg`"),
            "2.4.md" to file("2.4", "- Added platform `f(): Unit` in `pkg`"),
        )
        assertEquals(emptySet(), state.markers)
    }

    @Test
    fun testStabilizes() {
        val (markers, deprecation) = stateOfF(
            "2.5.md" to file("2.5", "- Stabilized `f(): Unit` in `pkg`"),
            "2.4.md" to file("2.4", "- Added experimental deprecated `f(): Unit` in `pkg`"),
        )
        assertEquals(emptySet(), markers)
        assertEquals(DeprecationLevel.WARNING, deprecation)
    }

    @Test
    fun testUndeprecates() {
        val state = stateOfF(
            "2.5.md" to file("2.5", "- Undeprecated `f(): Unit` in `pkg`"),
            "2.4.md" to file("2.4", "- Deprecated with error `f(): Unit` in `pkg`"),
            "2.3.md" to file("2.3", "- Added deprecated `f(): Unit` in `pkg`"),
        )
        assertNull(state.deprecation)
    }

    @Test
    fun testHides() {
        val state = stateOfF(
            "2.5.md" to file("2.5", "- Hidden `f(): Unit` in `pkg`"),
            "2.4.md" to file("2.4", "- Deprecated `f(): Unit` in `pkg`"),
            "2.3.md" to file("2.3", "- Added `f(): Unit` in `pkg`"),
        )
        assertEquals(DeprecationLevel.HIDDEN, state.deprecation)
    }

    @Test
    fun testInconsistentEntries() {
        assertEquals(
            "the declaration is already present since 2.4",
            failureOf("2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`"), "2.4.md" to file("2.4", "- Added `f(): Unit` in `pkg`")),
        )
        assertEquals("the declaration is not present", failureOf("2.5.md" to file("2.5", "- Deprecated `f(): Unit` in `pkg`")))
        assertEquals(
            "the declaration is already experimental",
            failureOf("2.5.md" to file("2.5", "- Marked experimental `f(): Unit` in `pkg`"), "2.4.md" to experimental),
        )
        assertEquals(
            "the declaration is not non-public",
            failureOf("2.5.md" to file("2.5", "- Unmarked non-public `f(): Unit` in `pkg`"), "2.4.md" to experimental),
        )
        assertEquals(
            "no other audience marker stays: 'Made public' is due",
            failureOf(
                "2.5.md" to file("2.5", "- Unmarked IDE-only `f(): Unit` in `pkg`"),
                "2.4.md" to file("2.4", "- Added IDE-only `f(): Unit` in `pkg`"),
            ),
        )
        assertEquals(
            "the declaration is not experimental",
            failureOf(
                "2.5.md" to file("2.5", "- Stabilized `f(): Unit` in `pkg`"),
                "2.4.md" to file("2.4", "- Added `f(): Unit` in `pkg`"),
            ),
        )
        assertEquals(
            "the declaration is already public",
            failureOf("2.5.md" to file("2.5", "- Made public `f(): Unit` in `pkg`"), "2.4.md" to experimental),
        )
        assertEquals(
            "the declaration already has this deprecation state",
            failureOf(
                "2.5.md" to file("2.5", "- Deprecated `f(): Unit` in `pkg`"),
                "2.4.md" to file("2.4", "- Added deprecated `f(): Unit` in `pkg`"),
            ),
        )
    }

    @Test
    fun testInconsistencyLocation() {
        val e = assertFailsWith<InconsistentEntryException> {
            replayed("2.5.md" to file("2.5", "- Removed `f(): Unit` in `pkg`"))
        }
        assertEquals(version("2.5"), e.release.version)
        assertEquals(ChangelogEntry(ChangelogEntryKind.REMOVED, id("f(): Unit")), e.entry)
    }

    private fun failureOf(vararg files: Pair<String, String>): String =
        requireNotNull(assertFailsWith<InconsistentEntryException> { replayed(*files) }.message)

    /** The states replaying the changelog of [files] gives. */
    private fun replayed(vararg files: Pair<String, String>): Map<DeclarationId, DeclarationState> =
        replay(changelog(*files).releases)

    private fun stateOfF(vararg files: Pair<String, String>): DeclarationState = replayed(*files).getValue(id("f(): Unit"))
}
