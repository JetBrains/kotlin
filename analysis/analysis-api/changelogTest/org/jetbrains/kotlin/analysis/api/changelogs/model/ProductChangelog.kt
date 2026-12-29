/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

import com.intellij.openapi.util.Version

/** The changes shipped in one release of [product]: the content of its file in the changelog directory of the product. */
internal class ProductReleaseChangelog(val product: Product, val version: Version, val entries: List<ChangelogEntry>) {
    /** The name of the file of the release in the changelog directory of the product, `<release>.md`. */
    val fileName: String
        get() = "${version.toCompactString()}.md"

    /** The title line of the file of the release. */
    val title: String
        get() = product.title(version)

    /**
     * The text of the file of the release: the title line and, after an empty line, the entries.
     * The entries of the declarations inside a class which follow the entries of the class are indented under them, one level per class.
     */
    fun render(): String = buildString {
        appendLine(title)
        if (entries.isEmpty()) return@buildString
        appendLine()
        val openClasses = ArrayList<DeclarationId>()
        for (entry in entries) {
            while (openClasses.isNotEmpty() && !entry.id.isInside(openClasses.last())) openClasses.removeAt(openClasses.lastIndex)
            appendLine(INDENT.repeat(openClasses.size) + entry.render())
            if (entry.id.isClassLike) openClasses += entry.id
        }
    }

    private companion object {
        const val INDENT = "    "
    }
}

/**
 * The shape changelog of one [product]: the [releases], newest first,
 * each kept in the file `<release>.md` of the changelog directory of the product as the title line naming the release
 * and, after an empty line, one change per line,
 * like ``- Added `isNotDefault: Boolean` in `org.jetbrains.kotlin.analysis.api.symbols.KaBackingFieldSymbol` ``
 * (see [parseChangelog]).
 * The first release is the one the current branch is bundled into, and the only one which can have no entries.
 * The entries of the declarations inside a class which follow the entries of the class are indented under them.
 */
internal class ProductChangelog(val product: Product, val releases: List<ProductReleaseChangelog>) {
    init {
        require(releases.all { it.product == product }) { "The releases of the $product changelog belong to another product" }
    }

    /** The version of the release the current branch is bundled into: the newest one. */
    val currentVersion: Version
        get() = releases.first().version

    /** The texts of the files of the releases, by file name. */
    fun render(): Map<String, String> = releases.associate { it.fileName to it.render() }
}
