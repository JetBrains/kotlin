/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

import com.intellij.openapi.util.Version
import java.util.TreeMap

/** How the sources date a declaration for one product. */
internal sealed class ShapeAvailability {
    /**
     * The version of a valid `@since` tag: the declaration's own, which wins over the changelog,
     * or, when [isInherited], the tag of a containing class or object,
     * which dates a new declaration only together with the container (see [reconcile]).
     */
    class Since(val version: Version, val isInherited: Boolean = false) : ShapeAvailability()

    /** No tag anywhere: the changelog is the truth, and a declaration it does not know yet is added in the current release. */
    object Untagged : ShapeAvailability()

    /** A malformed or too new tag, own or inherited, reported by the test: the changelog is left as it is for the declaration. */
    object Invalid : ShapeAvailability()
}

/** A public declaration of the sources as the changelog of one product sees it. */
internal class DeclarationShape(
    val id: DeclarationId,
    val availability: ShapeAvailability,
    val markers: Set<ApiMarker>,
    val deprecation: DeprecationLevel?,
)

/**
 * Returns this changelog brought in line with [declarations], the public declarations of the sources:
 *
 * - The releases after the first one are released.
 *   A declaration recorded there in a release other than the one of its `@since` tag has all its lines moved to the file of the tag
 *   (created if absent); a change recorded in between contradicts the tag and is reported to [problems] instead.
 * - The first release, the current one, is rebuilt from the difference between the released state and the sources:
 *   the lines still describing a change keep their order, the others go, and the new ones follow, sorted.
 *   A declaration released for the product gets its marker and deprecation changes and its removal there
 *   (a removed class takes its members along).
 *   A declaration not released yet gets a single `Added` line, qualified by its markers and deprecation level,
 *   in the release of its own `@since` tag.
 *   Dated by the tag of a container, it is added together with the container when the container is new too,
 *   and in the current release as a new member of a recorded container.
 *   Without a tag anywhere, it is added in the current release.
 * - A declaration whose `@since` tag is invalid, or which contradicts the recorded history, is left as recorded.
 *
 * The input is left as it is. A changelog contradicting itself throws an [InconsistentEntryException].
 */
internal fun ProductChangelog.reconcile(
    declarations: List<DeclarationShape>,
    problems: SinceTagProblemSink,
): ProductChangelog = Reconciliation(this, declarations, problems).run()

/** One run of [reconcile], in three steps over copies of the released files. */
private class Reconciliation(
    changelog: ProductChangelog,
    declarations: List<DeclarationShape>,
    private val problems: SinceTagProblemSink,
) {
    private val product = changelog.product
    private val current = changelog.currentVersion

    /** The entries of the released files by release, newest first, which the moves and the appends change. */
    private val released = TreeMap<Version, MutableList<ChangelogEntry>>(reverseOrder()).apply {
        for (release in changelog.releases.drop(1)) put(release.version, release.entries.toMutableList())
    }

    /** The entries of the current release as recorded. */
    private val recordedCurrentEntries: List<ChangelogEntry> = changelog.releases.first().entries

    private val declarations: List<DeclarationShape> = declarations.sortedBy { it.id }

    /** The declarations left as recorded: contradicting the history, or dated by an invalid tag. */
    private val frozen = HashSet<DeclarationId>()

    /** The state after the released files, replayed again once the moves are done. */
    private var states: Map<DeclarationId, DeclarationState> = emptyMap()

    /** The entries the current release has to hold, in the order they are decided. */
    private val currentEntries = mutableListOf<ChangelogEntry>()

    /** The `Added` entries of the declarations tagged with a released release, by release. */
    private val appends = TreeMap<Version, MutableList<ChangelogEntry>>()

    fun run(): ProductChangelog {
        moveTaggedDeclarations()
        collectChanges()
        return assemble()
    }

    private fun releasedChangelogs(): List<ProductReleaseChangelog> =
        released.map { [version, entries] -> ProductReleaseChangelog(product, version, entries.toList()) }

    /**
     * The move rule: the lines of a released declaration whose `@since` tag names another release move to the file of the tag,
     * or out of the released files when the tag names the current release.
     * A change recorded between the two releases contradicts the tag: the declaration is reported and frozen instead.
     * A file left without lines disappears, and the state is replayed again.
     */
    private fun moveTaggedDeclarations() {
        states = replay(releasedChangelogs())
        for (declaration in declarations) {
            val since = (declaration.availability as? ShapeAvailability.Since)?.version ?: continue
            val state = states[declaration.id]?.takeIf { it.isPresent } ?: continue
            val recorded = state.addedIn
            if (recorded == since) continue

            val laterChange = released.entries.firstOrNull { [version, entries] ->
                version > recorded && version <= since && entries.any { it.id == declaration.id }
            }?.key
            if (laterChange != null) {
                problems.register(
                    SinceTagProblem.TagAfterRecordedChange(declaration.id, product, taggedVersion = since, changedIn = laterChange)
                )
                frozen += declaration.id
                continue
            }
            val source = released.getValue(recorded)
            val moved = source.filter { it.id == declaration.id }
            source.removeAll(moved)
            if (since < current) {
                released.getOrPut(since) { mutableListOf() } += moved
            }
        }
        released.values.removeAll { it.isEmpty() }
        states = replay(releasedChangelogs())
    }

    /**
     * The changes of the current release and the `Added` entries of backports.
     * Each declaration is added to `known` before a frozen one is skipped, so a frozen declaration is never taken for a removed one.
     * A declaration not released yet is added in the release of its own tag, where its container is added, or in the current release;
     * a released one gets its marker and deprecation changes;
     * a recorded declaration that the sources no longer have is removed, a class with everything inside it;
     * the lines of the frozen declarations stay as they are.
     */
    private fun collectChanges() {
        val known = HashSet<DeclarationId>()
        val placed = HashMap<DeclarationId, Version>()
        for (declaration in declarations) {
            known += declaration.id
            if (declaration.id in frozen) continue
            val since = when (val availability = declaration.availability) {
                is ShapeAvailability.Since -> when {
                    availability.isInherited -> versionForInheritedTag(declaration.id, availability.version, placed)
                    else -> availability.version
                }
                ShapeAvailability.Untagged -> current
                ShapeAvailability.Invalid -> {
                    frozen += declaration.id
                    continue
                }
            }
            val state = states[declaration.id]
            if (state == null || !state.isPresent) {
                val removedIn = state?.removedIn
                if (removedIn != null && since <= removedIn) {
                    problems.register(SinceTagProblem.TagNotAfterRemoval(declaration.id, product, removedIn))
                    frozen += declaration.id
                    continue
                }
                val added = ChangelogEntry(ChangelogEntryKind.ADDED, declaration.id, declaration.markers, declaration.deprecation)
                placed[declaration.id] = since
                if (since < current) appends.getOrPut(since) { mutableListOf() } += added else currentEntries += added
            } else {
                currentEntries += markerChanges(declaration.id, state.markers, declaration.markers)
                if (state.deprecation != declaration.deprecation) {
                    currentEntries += ChangelogEntry(ChangelogEntryKind.forDeprecation(declaration.deprecation), declaration.id)
                }
            }
        }
        val missing = states.filter { (key, value) -> value.isPresent && key !in known }.keys
        for (id in missing) {
            if (missing.none { it != id && id.isInside(it) }) currentEntries += ChangelogEntry(ChangelogEntryKind.REMOVED, id)
        }
        currentEntries += recordedCurrentEntries.filter { it.id in frozen }
    }

    /**
     * The version of the release a new declaration dated by the tag of a container is added in:
     * the one of the closest container added by the same reconciliation,
     * the current one when a container is recorded already (the declaration is new to it), else [inheritedVersion], the one of the tag.
     */
    private fun versionForInheritedTag(id: DeclarationId, inheritedVersion: Version, placed: Map<DeclarationId, Version>): Version {
        var container = containerIdCandidate(id)
        while (container != null) {
            placed[container]?.let { return it }
            if (states[container]?.isPresent == true) return current
            container = containerIdCandidate(container)
        }
        return inheritedVersion
    }

    /**
     * The id [id]'s container would have as a class or object: the last segment of the container name, declared in the rest of it.
     * It is only a candidate: the container can be a package, whose segments no declaration is recorded for.
     * `null` for a container name without dots.
     */
    private fun containerIdCandidate(id: DeclarationId): DeclarationId? = id.container.takeIf { '.' in it }?.let { container ->
        DeclarationId(signature = container.substringAfterLast('.'), container = container.substringBeforeLast('.'))
    }

    /** The current release from the kept lines in their order and the new ones sorted, and the appends to the released files. */
    private fun assemble(): ProductChangelog {
        val entryOrder = compareBy<ChangelogEntry>({ it.id }, { it.kind }, { it.marker })
        val desired = currentEntries.toSet()
        val kept = recordedCurrentEntries.filter { it in desired }.distinct()
        val currentChangelog = ProductReleaseChangelog(product, current, kept + (desired - kept.toSet()).sortedWith(entryOrder))
        for ((key, value) in appends) {
            released.getOrPut(key) { mutableListOf() } += value.sortedWith(entryOrder)
        }
        return ProductChangelog(product, listOf(currentChangelog) + releasedChangelogs())
    }
}

/** The lines recording that the markers of a declaration changed from [before] to [after]. */
private fun markerChanges(id: DeclarationId, before: Set<ApiMarker>, after: Set<ApiMarker>): List<ChangelogEntry> = buildList {
    for (marker in ApiMarker.entries) {
        if (marker in after && marker !in before) add(ChangelogEntry(ChangelogEntryKind.MARKED, id, marker = marker))
    }
    if (ApiMarker.EXPERIMENTAL in before && ApiMarker.EXPERIMENTAL !in after) add(ChangelogEntry(ChangelogEntryKind.STABILIZED, id))
    val droppedAudience = ApiMarker.entries.filter { it.isAudience && it in before && it !in after }
    if (droppedAudience.isNotEmpty()) {
        if (after.none { it.isAudience }) {
            add(ChangelogEntry(ChangelogEntryKind.MADE_PUBLIC, id))
        } else {
            for (marker in droppedAudience) add(ChangelogEntry(ChangelogEntryKind.UNMARKED, id, marker = marker))
        }
    }
}
