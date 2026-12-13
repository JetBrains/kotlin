/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

/**
 * Applies a unified diff to a text — the `patch` form of the source-submission control
 * RPC (`POST /hot/source`). Only the hunks matter here: the `---`/`+++` header lines are
 * skipped (the target path comes from the request itself), and `\ No newline at end of
 * file` markers are tolerated without changing the file's trailing-newline state.
 *
 * Deliberately small: exact context matching, hard errors on mismatch. A patch that does
 * not apply must never silently produce broken sources for the daemon to compile.
 */
internal object HotPatch {

    fun apply(current: String, patch: String): String {
        val hasTrailingNewline = current.isEmpty() || current.endsWith('\n')
        val lines = current.split('\n').toMutableList()
        if (hasTrailingNewline && lines.isNotEmpty()) lines.removeAt(lines.lastIndex)

        var position = 0 // 0-based index into `lines`
        var index = 0
        val patchLines = patch.split('\n')
        var hunkCount = 0

        while (index < patchLines.size) {
            val line = patchLines[index]
            if (line.startsWith("@@")) {
                val hunkOutcome = applyHunk(lines, position, patchLines, index)
                position = hunkOutcome.first
                index += hunkOutcome.second
                hunkCount++
                continue
            }
            require(line.isBlank() || line.startsWith("---") || line.startsWith("+++") || line.startsWith("diff ")) {
                "Unexpected line outside a hunk (offset $index): \"$line\""
            }
            index++
        }
        require(hunkCount > 0) { "The patch contains no hunk (\"@@ ... @@\")" }

        return if (lines.isEmpty()) "" else lines.joinToString("\n") + if (hasTrailingNewline && lines.isNotEmpty()) "\n" else ""
    }

    /** Applies one hunk starting at [start] (a `@@ -a,b +c,d @@` line); returns (new position, lines consumed). */
    private fun applyHunk(
        lines: MutableList<String>,
        start: Int,
        patchLines: List<String>,
        hunkHeaderIndex: Int,
    ): Pair<Int, Int> {
        val header = parseHunkHeader(patchLines[hunkHeaderIndex], hunkHeaderIndex)
        var position = (header.oldStart - 1).coerceIn(0, lines.size)
        var index = hunkHeaderIndex + 1

        while (index < patchLines.size) {
            val line = patchLines[index]
            when {
                line.startsWith("@@") || (line.startsWith("--- ") && looksLikeHeader(patchLines, index)) -> break
                line.startsWith("diff ") -> break
                line.startsWith(" ") -> {
                    val expected = line.substring(1).removeSuffix("\r")
                    require(position < lines.size && lines[position] == expected) {
                        hunkMismatch(hunkHeaderIndex, index, expected, lines.getOrNull(position))
                    }
                    position++
                    index++
                }
                line.startsWith("-") -> {
                    val expected = line.substring(1).removeSuffix("\r")
                    require(position < lines.size && lines[position] == expected) {
                        hunkMismatch(hunkHeaderIndex, index, expected, lines.getOrNull(position))
                    }
                    lines.removeAt(position)
                    index++
                }
                line.startsWith("+") -> {
                    lines.add(position, line.substring(1).removeSuffix("\r"))
                    position++
                    index++
                }
                line.startsWith("\\") -> index++ // "No newline at end of file" — tolerated, not applied
                line.isEmpty() -> {
                    // An empty line in a hunk is an empty context line.
                    require(position < lines.size && lines[position].isEmpty()) {
                        hunkMismatch(hunkHeaderIndex, index, "", lines.getOrNull(position))
                    }
                    position++
                    index++
                }
                else -> throw IllegalArgumentException("Unexpected hunk line (offset $index): \"$line\"")
            }
        }
        return position to (index - hunkHeaderIndex)
    }

    private fun hunkMismatch(headerIndex: Int, lineIndex: Int, expected: String, actual: String?): String =
        "The patch does not apply: expected \"$expected\" but the file has " +
                (actual?.let { "\"$it\"" } ?: "nothing more") +
                " (hunk at patch offset $headerIndex, mismatch at offset $lineIndex)"

    /** `--- ` may legitimately appear as a deleted context line; a header follows a hunk it belongs to. */
    private fun looksLikeHeader(patchLines: List<String>, index: Int): Boolean {
        val next = patchLines.getOrNull(index + 1) ?: return false
        return next.startsWith("+++")
    }

    private class HunkHeader(val oldStart: Int)

    private fun parseHunkHeader(line: String, offset: Int): HunkHeader {
        val match = Regex("""^@@\s-(\d+)(?:,\d+)?\s+\+\d+(?:,\d+)?\s*@@""").find(line)
            ?: throw IllegalArgumentException("Malformed hunk header (offset $offset): \"$line\"")
        return HunkHeader(match.groupValues[1].toInt())
    }
}
