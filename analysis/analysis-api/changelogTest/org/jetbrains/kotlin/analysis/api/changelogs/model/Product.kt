/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

import com.intellij.openapi.util.Version
import com.intellij.util.VersionUtil
import java.util.regex.Pattern

/** A product the Analysis API ships in, with a shape changelog of its own under `api/`: a directory with a file per release. */
internal enum class Product(
    val displayName: String,
    val changelogDirectory: String,
    versionRegex: String,
    val exampleVersion: String,
) {
    /** Feature and tooling releases (`2.4`, `2.4.20`): `2.4.0` is written as `2.4`, and bugfix releases do not introduce API. */
    KOTLIN("Kotlin", "api/changelog-kotlin", "[1-9]\\.(?:0|[1-9][0-9]{0,2})(?:\\.[1-9][0-9]{0,2})?", "2.5.20"),
    INTELLIJ_IDEA("IntelliJ IDEA", "api/changelog-intellij", "20[0-9]{2}\\.[1-3]", "2026.2"),
    ;

    /** The whole text is the version (`\z`, unlike `$`, allows no line terminator after it); its numbers fit an `Int`. */
    private val versionPattern: Pattern = Pattern.compile("^($versionRegex)\\z")

    /**
     * The release [text] names, or `null` unless [text] is a release as written for the product:
     * `2.5`, `2.5.20`, `2026.2`, which is also how [Version.toCompactString] renders it.
     */
    fun parseVersion(text: String): Version? = VersionUtil.parseVersion(text, versionPattern)

    /** The title line of the file of a release. */
    fun title(version: Version): String = "# Analysis API Shape Changelog for $displayName ${version.toCompactString()}"
}
