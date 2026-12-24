/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

import com.intellij.openapi.util.Version

/**
 * A changelog directory or file deviating from the layout and the format [ProductChangelog.render] produces;
 * the message names the place.
 */
internal class ChangelogFormatException(message: String) : RuntimeException(message)

/**
 * Parses the changelog of [product] from [files], the name and the text of every file of its directory [directory]
 * (used in messages), throwing a [ChangelogFormatException] on any deviation from the layout and the format
 * [ProductChangelog.render] produces:
 * a file `<release>.md` per release holding the title line and, after an empty line, the entries.
 * The file of the newest release can be empty, even without the title, which the update then writes.
 */
internal fun parseChangelog(product: Product, directory: String, files: Map<String, String>): ProductChangelog {
    if (files.isEmpty()) {
        throw ChangelogFormatException(
            "$directory has no changelog files; add an empty '<release>.md' for the ${product.displayName} release this branch " +
                    "is bundled into"
        )
    }
    val versions = files.keys.associateWith { name ->
        name.removeSuffix(".md").takeIf { name.endsWith(".md") }?.let(product::parseVersion)
            ?: throw ChangelogFormatException(
                "$directory/$name: expected a file '<release>.md' named after a ${product.displayName} release " +
                        "like '${product.exampleVersion}.md'"
            )
    }
    val releases = versions.entries
        .sortedByDescending { it.value }
        .map { (key, value) -> parseRelease(product, value, "$directory/$key", files.getValue(key)) }
    // Distinct file names name distinct releases: a release has a single canonical form (`Product.parseVersion`)
    for (release in releases.drop(1)) {
        if (release.entries.isEmpty()) {
            throw ChangelogFormatException(
                "$directory/${release.fileName}: the file has no entries; " +
                        "only the one of the newest release may be empty"
            )
        }
    }
    return ProductChangelog(product, releases)
}

/** Parses the file at [path] of the release [version]; see [parseChangelog]. */
private fun parseRelease(product: Product, version: Version, path: String, text: String): ProductReleaseChangelog {
    if (text.isEmpty()) return ProductReleaseChangelog(product, version, emptyList())

    val lines = text.split('\n')
    fun fail(line: Int, message: String): Nothing = throw ChangelogFormatException("$path:$line: $message")

    val title = product.title(version)
    if (lines.first() != title) fail(1, "expected the title '$title'")
    val entries = mutableListOf<ChangelogEntry>()
    for (index in 1 until lines.size) {
        val line = lines[index]
        val lineNumber = index + 1
        val content = line.trimStart(' ')
        when {
            line.isEmpty() -> {}
            content.startsWith("- ") -> {
                entries += ChangelogEntry.parse(content)
                    ?: fail(lineNumber, "expected an entry such as '- Added experimental `name(): Type` in `package.or.Class`'")
            }
            else -> fail(lineNumber, "unexpected line '$line'")
        }
    }

    val release = ProductReleaseChangelog(product, version, entries)
    val rendered = release.render()
    if (rendered != text) {
        val renderedLines = rendered.split('\n')
        val firstDifference = lines.indices.firstOrNull { it >= renderedLines.size || lines[it] != renderedLines[it] } ?: lines.size
        val indentationOnly = firstDifference < lines.size && firstDifference < renderedLines.size &&
                lines[firstDifference].trimStart(' ') == renderedLines[firstDifference].trimStart(' ')
        val message = if (indentationOnly) {
            "unexpected indentation; an entry after the entries of its class is indented four spaces deeper than they are, " +
                    "and other entries are not indented"
        } else {
            "unexpected formatting; the only empty line is the one after the title, and the file ends with a newline"
        }
        fail(firstDifference + 1, message)
    }
    return release
}
