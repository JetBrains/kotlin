/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.test

import com.intellij.openapi.util.Version
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationId
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiMarker
import org.jetbrains.kotlin.analysis.api.changelogs.model.Product
import org.jetbrains.kotlin.analysis.api.changelogs.model.ProductChangelog
import org.jetbrains.kotlin.analysis.api.changelogs.model.ShapeAvailability
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationShape
import org.jetbrains.kotlin.analysis.api.changelogs.model.parseChangelog

/** Builds changelogs in memory for the tests of the model, on the Kotlin product. */
internal object ChangelogFixtures {
    val product: Product = Product.KOTLIN

    fun version(text: String): Version = requireNotNull(product.parseVersion(text)) { "Not a release: $text" }

    /** The text of the file of the release [version] with [lines] as its entries, each indented by the caller as it would be rendered. */
    fun file(version: String, vararg lines: String): String =
        product.title(version(version)) + "\n" + if (lines.isEmpty()) "" else "\n" + lines.joinToString("") { "$it\n" }

    /** The changelog parsed from [files], the `<release>.md` names and the texts of the files of the directory `dir`. */
    fun changelog(vararg files: Pair<String, String>): ProductChangelog = parseChangelog(product, "dir", files.toMap())

    fun id(signature: String, container: String = "pkg"): DeclarationId = DeclarationId(signature, container)

    fun since(text: String, inherited: Boolean = false): ShapeAvailability = ShapeAvailability.Since(version(text), inherited)

    fun declaration(
        id: DeclarationId,
        availability: ShapeAvailability,
        markers: Set<ApiMarker> = emptySet(),
        deprecation: DeprecationLevel? = null,
    ): DeclarationShape = DeclarationShape(id, availability, markers, deprecation)
}
