/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

/** A kind of change a changelog line records; the declaration order is the order of the lines of one declaration in a release. */
internal enum class ChangelogEntryKind(val verb: String) {
    /** Qualified by the markers and the deprecation level the declaration is added with, e.g. `Added experimental deprecated`. */
    ADDED("Added"),

    /** A removal of a class or object takes its members along. */
    REMOVED("Removed"),

    /** `Marked <qualifier>`. */
    MARKED("Marked"),

    /** `Unmarked <qualifier>`: one audience marker dropped while another stays. */
    UNMARKED("Unmarked"),

    /** The experimental marker dropped. */
    STABILIZED("Stabilized"),

    /** The last audience marker dropped. */
    MADE_PUBLIC("Made public"),

    DEPRECATED("Deprecated"),
    DEPRECATED_WITH_ERROR("Deprecated with error"),
    HIDDEN("Hidden"),
    UNDEPRECATED("Undeprecated"),
    ;

    /** The deprecation level a deprecation entry records, `null` for [UNDEPRECATED]. */
    val deprecationLevel: DeprecationLevel?
        get() = when (this) {
            DEPRECATED -> DeprecationLevel.WARNING
            DEPRECATED_WITH_ERROR -> DeprecationLevel.ERROR
            HIDDEN -> DeprecationLevel.HIDDEN
            UNDEPRECATED -> null
            else -> error("Not a deprecation entry: $this")
        }

    companion object {
        /** The kind recording that a declaration now has the deprecation [level], or none for `null`. */
        fun forDeprecation(level: DeprecationLevel?): ChangelogEntryKind = when (level) {
            null -> UNDEPRECATED
            DeprecationLevel.WARNING -> DEPRECATED
            DeprecationLevel.ERROR -> DEPRECATED_WITH_ERROR
            DeprecationLevel.HIDDEN -> HIDDEN
        }
    }
}

/** The qualifier of a deprecation level in an `Added` line. */
private fun DeprecationLevel.qualifier(): String = when (this) {
    DeprecationLevel.WARNING -> "deprecated"
    DeprecationLevel.ERROR -> "deprecated with error"
    DeprecationLevel.HIDDEN -> "hidden"
}

/**
 * One line of a release changelog.
 * [markers] and [deprecation] qualify an [ChangelogEntryKind.ADDED] entry;
 * [marker] is the one a [ChangelogEntryKind.MARKED] or [ChangelogEntryKind.UNMARKED] entry names.
 */
internal data class ChangelogEntry(
    val kind: ChangelogEntryKind,
    val id: DeclarationId,
    val markers: Set<ApiMarker> = emptySet(),
    val deprecation: DeprecationLevel? = null,
    val marker: ApiMarker? = null,
) {
    /** The line, without indentation: ``- <verb phrase> `<signature>` in `<container>` ``. */
    fun render(): String = "- $verbPhrase $id"

    private val verbPhrase: String
        get() = when (kind) {
            ChangelogEntryKind.ADDED -> buildString {
                append(kind.verb)
                for (candidate in ApiMarker.entries) {
                    if (candidate in markers) append(' ').append(candidate.qualifier)
                }
                deprecation?.let { append(' ').append(it.qualifier()) }
            }
            ChangelogEntryKind.MARKED, ChangelogEntryKind.UNMARKED -> "${kind.verb} ${requireNotNull(marker).qualifier}"
            else -> kind.verb
        }

    companion object {
        private val LINE_REGEX = Regex("- ([^`]+?) `([^`]+)` in `([^`]+)`")

        /**
         * Every entry a line can hold, with a placeholder id, by the verb phrase [render] writes for it,
         * so that a line parses exactly when it is written as [render] writes it.
         */
        private val ENTRIES_BY_VERB_PHRASE: Map<String, ChangelogEntry> = run {
            val placeholder = DeclarationId(signature = "", container = "")
            val markerSets = (0 until (1 shl ApiMarker.entries.size)).map { mask ->
                ApiMarker.entries.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.toSet()
            }
            buildList {
                for (markers in markerSets) {
                    for (deprecation in listOf(null) + DeprecationLevel.entries) {
                        add(ChangelogEntry(ChangelogEntryKind.ADDED, placeholder, markers, deprecation))
                    }
                }
                for (marker in ApiMarker.entries) {
                    add(ChangelogEntry(ChangelogEntryKind.MARKED, placeholder, marker = marker))
                    if (marker.isAudience) add(ChangelogEntry(ChangelogEntryKind.UNMARKED, placeholder, marker = marker))
                }
                for (kind in ChangelogEntryKind.entries) {
                    if (kind != ChangelogEntryKind.ADDED && kind != ChangelogEntryKind.MARKED && kind != ChangelogEntryKind.UNMARKED) {
                        add(ChangelogEntry(kind, placeholder))
                    }
                }
            }.associateBy { it.verbPhrase }
        }

        /** The entry [line] renders, or `null` unless [line] is a line as [render] writes it. */
        fun parse(line: String): ChangelogEntry? {
            val match = LINE_REGEX.matchEntire(line) ?: return null
            val [_, phrase, signature, container] = match.groupValues
            return ENTRIES_BY_VERB_PHRASE[phrase]?.copy(id = DeclarationId(signature, container))
        }
    }
}
