/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs

import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationId
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiMarker
import org.jetbrains.kotlin.analysis.api.changelogs.model.Product
import org.jetbrains.kotlin.analysis.api.changelogs.model.ShapeAvailability
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationShape
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import java.io.File

/**
 * A public declaration of the sources.
 * [id] is `null` for an override, which inherits its availability, and for a companion object;
 * neither is recorded in the changelogs, but the members of a companion object are.
 * [canCarryTag] is `false` for a property of a public primary constructor, which shares the releases of its class.
 */
internal class ApiDeclaration(
    val declaration: KtDeclaration,
    val file: File,
    val container: ApiDeclaration?,
    val id: DeclarationId?,
    val ownTag: SinceTagStatus,
    val canCarryTag: Boolean,
    val markers: Set<ApiMarker>,
    val deprecation: DeprecationLevel?,
) {
    val presentableName: String = declaration.presentableName()

    /** How the sources date the declaration: by its [ownTag], or else as its container. */
    val status: SinceTagStatus = if (ownTag == SinceTagStatus.Untagged) container?.status ?: SinceTagStatus.Untagged else ownTag

    /** The declaration as the changelog of [product] sees it; the declaration has to have an [id]. */
    fun forProduct(product: Product): DeclarationShape = DeclarationShape(
        id = requireNotNull(id),
        availability = when (val status = status) {
            is SinceTagStatus.Tagged -> ShapeAvailability.Since(
                version = status.availability.versionOf(product),
                isInherited = ownTag !is SinceTagStatus.Tagged,
            )
            SinceTagStatus.Untagged -> ShapeAvailability.Untagged
            SinceTagStatus.Invalid -> ShapeAvailability.Invalid
        },
        markers = markers,
        deprecation = deprecation,
    )
}

/** The declaration in messages: its fully qualified name, or its first line. */
internal fun KtDeclaration.presentableName(): String = when (this) {
    is KtNamedDeclaration -> "'${fqName ?: name}'"
    else -> "'${text.lineSequence().first()}'"
}
