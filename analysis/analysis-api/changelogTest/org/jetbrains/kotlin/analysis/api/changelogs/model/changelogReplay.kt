/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

import com.intellij.openapi.util.Version

/** The state of a declaration after replaying a changelog: added in [addedIn] and, unless removed in [removedIn], present. */
internal data class DeclarationState(
    val markers: Set<ApiMarker>,
    val deprecation: DeprecationLevel?,
    val addedIn: Version,
    val removedIn: Version?,
) {
    val isPresent: Boolean
        get() = removedIn == null
}

/** A replayed entry contradicting the state recorded by the entries before it. */
internal class InconsistentEntryException(
    val release: ProductReleaseChangelog,
    val entry: ChangelogEntry,
    message: String,
) : RuntimeException(message)

/**
 * Replays [releases], given newest first like [ProductChangelog.releases], from the oldest one,
 * and returns the state of every declaration they mention.
 * An entry which does not describe a change of the state recorded before it
 * (an addition of a present declaration, a removal of an absent one, a marker or a deprecation level already in place)
 * throws an [InconsistentEntryException].
 */
internal fun replay(releases: List<ProductReleaseChangelog>): Map<DeclarationId, DeclarationState> {
    val states = HashMap<DeclarationId, DeclarationState>()
    for (release in releases.asReversed()) {
        for (entry in release.entries) {
            val state = states[entry.id]
            fun requireConsistent(condition: Boolean, message: String) {
                if (!condition) throw InconsistentEntryException(release, entry, message)
            }
            if (entry.kind == ChangelogEntryKind.ADDED) {
                requireConsistent(state?.isPresent != true, "the declaration is already present since ${state?.addedIn?.toCompactString()}")
                states[entry.id] = DeclarationState(entry.markers, entry.deprecation, addedIn = release.version, removedIn = null)
                continue
            }
            if (state == null || !state.isPresent) throw InconsistentEntryException(release, entry, "the declaration is not present")
            states[entry.id] = when (entry.kind) {
                ChangelogEntryKind.REMOVED -> {
                    for (inner in states.entries) {
                        if (inner.value.isPresent && inner.key.isInside(entry.id)) {
                            inner.setValue(inner.value.copy(removedIn = release.version))
                        }
                    }
                    state.copy(removedIn = release.version)
                }
                ChangelogEntryKind.MARKED -> {
                    val marker = requireNotNull(entry.marker)
                    requireConsistent(marker !in state.markers, "the declaration is already ${marker.qualifier}")
                    state.copy(markers = state.markers + marker)
                }
                ChangelogEntryKind.UNMARKED -> {
                    val marker = requireNotNull(entry.marker)
                    requireConsistent(marker in state.markers, "the declaration is not ${marker.qualifier}")
                    requireConsistent(
                        state.markers.any { it.isAudience && it != marker },
                        "no other audience marker stays: 'Made public' is due",
                    )
                    state.copy(markers = state.markers - marker)
                }
                ChangelogEntryKind.STABILIZED -> {
                    requireConsistent(ApiMarker.EXPERIMENTAL in state.markers, "the declaration is not experimental")
                    state.copy(markers = state.markers - ApiMarker.EXPERIMENTAL)
                }
                ChangelogEntryKind.MADE_PUBLIC -> {
                    requireConsistent(state.markers.any { it.isAudience }, "the declaration is already public")
                    state.copy(markers = state.markers.filterNot { it.isAudience }.toSet())
                }
                else -> {
                    val level = entry.kind.deprecationLevel
                    requireConsistent(state.deprecation != level, "the declaration already has this deprecation state")
                    state.copy(deprecation = level)
                }
            }
        }
    }
    return states
}
