/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.test

import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiMarker
import org.jetbrains.kotlin.analysis.api.changelogs.model.ProductChangelog
import org.jetbrains.kotlin.analysis.api.changelogs.model.ShapeAvailability
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationShape
import org.jetbrains.kotlin.analysis.api.changelogs.model.SinceTagProblem
import org.jetbrains.kotlin.analysis.api.changelogs.model.reconcile
import org.jetbrains.kotlin.analysis.api.changelogs.model.replay
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.changelog
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.declaration
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.file
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.id
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.product
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.since
import org.jetbrains.kotlin.analysis.api.changelogs.test.ChangelogFixtures.version
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ChangelogReconciliationTest {
    private val f = id("f(): Unit")
    private val g = id("g(): Unit")

    @Test
    fun testAddsUntagged() {
        val changelog = changelog("2.5.20.md" to "", "2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`"))
        val result = reconcile(changelog, listOf(declaration(f, since("2.5")), declaration(g, ShapeAvailability.Untagged)))
        assertEquals(
            mapOf("2.5.20.md" to file("2.5.20", "- Added `g(): Unit` in `pkg`"), "2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`")),
            result.render(),
        )
    }

    @Test
    fun testAddsTagged() {
        val changelog = changelog("2.5.20.md" to "", "2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`"))
        val result = reconcile(changelog, listOf(declaration(f, since("2.5")), declaration(g, since("2.4"))))
        assertEquals(
            mapOf(
                "2.5.20.md" to file("2.5.20"),
                "2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`"),
                "2.4.md" to file("2.4", "- Added `g(): Unit` in `pkg`"),
            ),
            result.render(),
        )
    }

    @Test
    fun testAddsMemberOfNewClass() {
        val changelog = changelog("2.5.20.md" to "", "2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`"))
        val declarations = listOf(
            declaration(f, since("2.5")),
            declaration(id("Fresh"), since("2.4")),
            declaration(id("fm(): Unit", "pkg.Fresh"), since("2.4", inherited = true)),
        )
        val result = reconcile(changelog, declarations)
        assertEquals(
            mapOf(
                "2.5.20.md" to file("2.5.20"),
                "2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`"),
                "2.4.md" to file("2.4", "- Added `Fresh` in `pkg`", "    - Added `fm(): Unit` in `pkg.Fresh`"),
            ),
            result.render(),
        )
        assertStable(result, declarations)
    }

    @Test
    fun testAddsMemberOfRecordedClass() {
        val changelog = changelog(
            "2.5.20.md" to "",
            "2.5.md" to file("2.5", "- Added `Outer` in `pkg`", "    - Added `m(): Unit` in `pkg.Outer`"),
        )
        val declarations = listOf(
            declaration(id("Outer"), since("2.5")),
            declaration(id("m(): Unit", "pkg.Outer"), since("2.5", inherited = true)),
            declaration(id("m2(): Unit", "pkg.Outer"), since("2.5", inherited = true)),
        )
        val result = reconcile(changelog, declarations)
        assertEquals(
            mapOf(
                "2.5.20.md" to file("2.5.20", "- Added `m2(): Unit` in `pkg.Outer`"),
                "2.5.md" to file("2.5", "- Added `Outer` in `pkg`", "    - Added `m(): Unit` in `pkg.Outer`"),
            ),
            result.render(),
        )
        assertStable(result, declarations)
    }

    @Test
    fun testRemovesClassWithMembers() {
        val changelog = changelog(
            "2.5.20.md" to "",
            "2.5.md" to file(
                "2.5",
                "- Added `Outer` in `pkg`",
                "    - Added `m(): Unit` in `pkg.Outer`",
                "    - Added `Inner` in `pkg.Outer`",
                "        - Added `deep(): Unit` in `pkg.Outer.Inner`",
                "- Added `other(): Unit` in `pkg`",
            ),
        )
        val result = reconcile(changelog, listOf(declaration(id("other(): Unit"), since("2.5"))))
        assertEquals(file("2.5.20", "- Removed `Outer` in `pkg`"), result.render().getValue("2.5.20.md"))
    }

    @Test
    fun testRecordsMarkerChanges() {
        val changelog = changelog(
            "2.5.20.md" to "",
            "2.5.md" to file(
                "2.5",
                "- Added experimental non-public `f(): Unit` in `pkg`",
                "- Added non-public IDE-only `g(): Unit` in `pkg`",
            ),
        )
        val declarations = listOf(
            declaration(f, since("2.5")),
            declaration(g, since("2.5"), markers = setOf(ApiMarker.IDE_ONLY, ApiMarker.PLATFORM)),
        )
        val result = reconcile(changelog, declarations)
        assertEquals(
            file(
                "2.5.20",
                "- Stabilized `f(): Unit` in `pkg`",
                "- Made public `f(): Unit` in `pkg`",
                "- Marked platform `g(): Unit` in `pkg`",
                "- Unmarked non-public `g(): Unit` in `pkg`",
            ),
            result.render().getValue("2.5.20.md"),
        )
        assertStable(result, declarations)
    }

    @Test
    fun testRecordsDeprecation() {
        val changelog = changelog("2.5.20.md" to "", "2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`"))
        val declarations = listOf(declaration(f, since("2.5"), deprecation = DeprecationLevel.ERROR))
        val result = reconcile(changelog, declarations)
        assertEquals(file("2.5.20", "- Deprecated with error `f(): Unit` in `pkg`"), result.render().getValue("2.5.20.md"))
        assertStable(result, declarations)
    }

    @Test
    fun testKeepsCurrentOrder() {
        val changelog = changelog(
            "2.5.20.md" to file("2.5.20", "- Added `z(): Unit` in `pkg`", "- Added `a(): Unit` in `pkg`"),
            "2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`"),
        )
        val declarations = listOf(
            declaration(id("z(): Unit"), ShapeAvailability.Untagged),
            declaration(id("a(): Unit"), ShapeAvailability.Untagged),
            declaration(id("m(): Unit"), ShapeAvailability.Untagged),
            declaration(f, since("2.5")),
        )
        val result = reconcile(changelog, declarations)
        assertEquals(
            file("2.5.20", "- Added `z(): Unit` in `pkg`", "- Added `a(): Unit` in `pkg`", "- Added `m(): Unit` in `pkg`"),
            result.render().getValue("2.5.20.md"),
        )
    }

    @Test
    fun testDropsStaleLines() {
        val changelog = changelog(
            "2.5.20.md" to file("2.5.20", "- Deprecated `f(): Unit` in `pkg`"),
            "2.5.md" to file("2.5", "- Added `f(): Unit` in `pkg`"),
        )
        val result = reconcile(changelog, listOf(declaration(f, since("2.5"))))
        assertEquals(file("2.5.20"), result.render().getValue("2.5.20.md"))
    }

    @Test
    fun testMovesToTaggedRelease() {
        val changelog = changelog(
            "2.5.20.md" to "",
            "2.5.md" to file("2.5", "- Added `g(): Unit` in `pkg`"),
            "2.4.md" to file("2.4", "- Added `f(): Unit` in `pkg`", "- Added `k(): Unit` in `pkg`"),
        )
        val before = changelog.render()
        val declarations = listOf(declaration(f, since("2.5")), declaration(g, since("2.5")), declaration(id("k(): Unit"), since("2.4")))
        val result = reconcile(changelog, declarations)
        assertEquals(
            mapOf(
                "2.5.20.md" to file("2.5.20"),
                "2.5.md" to file("2.5", "- Added `g(): Unit` in `pkg`", "- Added `f(): Unit` in `pkg`"),
                "2.4.md" to file("2.4", "- Added `k(): Unit` in `pkg`"),
            ),
            result.render(),
        )
        assertEquals(before, changelog.render(), "the input is left as it is")
    }

    @Test
    fun testDropsEmptiedRelease() {
        val changelog = changelog(
            "2.5.20.md" to "",
            "2.5.md" to file("2.5", "- Added `g(): Unit` in `pkg`"),
            "2.4.md" to file("2.4", "- Added `f(): Unit` in `pkg`"),
        )
        val toReleased = reconcile(changelog, listOf(declaration(f, since("2.5")), declaration(g, since("2.5"))))
        assertEquals(
            mapOf("2.5.20.md" to file("2.5.20"), "2.5.md" to file("2.5", "- Added `g(): Unit` in `pkg`", "- Added `f(): Unit` in `pkg`")),
            toReleased.render(),
        )
        val toCurrent = reconcile(changelog, listOf(declaration(f, since("2.5.20")), declaration(g, since("2.5"))))
        assertEquals(
            mapOf("2.5.20.md" to file("2.5.20", "- Added `f(): Unit` in `pkg`"), "2.5.md" to file("2.5", "- Added `g(): Unit` in `pkg`")),
            toCurrent.render(),
        )
    }

    @Test
    fun testTagAfterRecordedChange() {
        val changelog = changelog(
            "2.5.20.md" to "",
            "2.4.md" to file("2.4", "- Deprecated `f(): Unit` in `pkg`"),
            "2.3.md" to file("2.3", "- Added `f(): Unit` in `pkg`"),
        )
        val problems = mutableListOf<SinceTagProblem>()
        val result = changelog.reconcile(listOf(declaration(f, since("2.5"), deprecation = DeprecationLevel.WARNING)), problems::add)
        assertEquals(listOf<SinceTagProblem>(SinceTagProblem.TagAfterRecordedChange(f, product, version("2.5"), version("2.4"))), problems)
        assertEquals(changelog.render(), result.render())
    }

    @Test
    fun testReadditionAfterRemoval() {
        val changelog = changelog(
            "2.5.20.md" to "",
            "2.4.md" to file("2.4", "- Removed `f(): Unit` in `pkg`"),
            "2.3.md" to file("2.3", "- Added `f(): Unit` in `pkg`"),
        )
        val problems = mutableListOf<SinceTagProblem>()
        val unchanged = changelog.reconcile(listOf(declaration(f, since("2.4"))), problems::add)
        assertEquals(listOf<SinceTagProblem>(SinceTagProblem.TagNotAfterRemoval(f, product, version("2.4"))), problems)
        assertEquals(changelog.render(), unchanged.render())

        val readded = reconcile(changelog, listOf(declaration(f, since("2.5"))))
        assertEquals(file("2.5", "- Added `f(): Unit` in `pkg`"), readded.render().getValue("2.5.md"))
    }

    @Test
    fun testInvalidTag() {
        val changelog = changelog(
            "2.5.20.md" to file("2.5.20", "- Added `f(): Unit` in `pkg`"),
            "2.5.md" to file("2.5", "- Added `g(): Unit` in `pkg`"),
        )
        val declarations = listOf(
            declaration(f, ShapeAvailability.Invalid),
            declaration(g, ShapeAvailability.Invalid),
            declaration(id("h(): Unit"), ShapeAvailability.Invalid),
        )
        val problems = mutableListOf<SinceTagProblem>()
        assertEquals(changelog.render(), changelog.reconcile(declarations, problems::add).render())
        assertEquals(emptyList(), problems)
    }

    private fun reconcile(changelog: ProductChangelog, declarations: List<DeclarationShape>): ProductChangelog {
        val problems = mutableListOf<SinceTagProblem>()
        val result = changelog.reconcile(declarations, problems::add)
        assertEquals(emptyList(), problems)
        return result
    }

    /** The result reconciles to itself, as it is and once the untagged and inherited availabilities are the recorded releases. */
    private fun assertStable(result: ProductChangelog, declarations: List<DeclarationShape>) {
        val expected = result.render()
        val reparsed = changelog(*expected.entries.map { it.key to it.value }.toTypedArray())
        assertEquals(expected, reconcile(reparsed, declarations).render())

        val states = replay(reparsed.releases)
        val afterInsertion = declarations.map { declaration ->
            val availability = declaration.availability
            val addedIn = states[declaration.id]?.takeIf { it.isPresent }?.addedIn
            if (availability is ShapeAvailability.Since && !availability.isInherited || addedIn == null) {
                declaration
            } else {
                DeclarationShape(declaration.id, ShapeAvailability.Since(addedIn), declaration.markers, declaration.deprecation)
            }
        }
        assertEquals(expected, reconcile(reparsed, afterInsertion).render())
    }
}
