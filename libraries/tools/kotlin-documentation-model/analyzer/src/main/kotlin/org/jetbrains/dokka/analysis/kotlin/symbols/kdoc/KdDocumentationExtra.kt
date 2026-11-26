/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.kdoc

import org.jetbrains.dokka.DokkaConfiguration
import org.jetbrains.dokka.model.DAnnotation
import org.jetbrains.dokka.model.DClass
import org.jetbrains.dokka.model.DEnum
import org.jetbrains.dokka.model.DEnumEntry
import org.jetbrains.dokka.model.DFunction
import org.jetbrains.dokka.model.DInterface
import org.jetbrains.dokka.model.DModule
import org.jetbrains.dokka.model.DObject
import org.jetbrains.dokka.model.DPackage
import org.jetbrains.dokka.model.DParameter
import org.jetbrains.dokka.model.DProperty
import org.jetbrains.dokka.model.DTypeAlias
import org.jetbrains.dokka.model.DTypeParameter
import org.jetbrains.dokka.model.Documentable
import org.jetbrains.dokka.model.SourceSetDependent
import org.jetbrains.dokka.model.properties.ExtraProperty
import org.jetbrains.dokka.model.properties.MergeStrategy
import org.jetbrains.kotlin.documentation.KdDocumentation

/**
 * The [org.jetbrains.kotlin.documentation.KdDocumentation] of a [Documentable], per source set,
 * embedded as a Dokka extra. Attached by the symbols translator in parallel to the
 * `documentation` field (which holds the fully parsed Dokka documentation).
 */
internal class KdDocumentationExtra(
    val content: SourceSetDependent<KdDocumentation>
) : ExtraProperty<Documentable> {
    companion object : ExtraProperty.Key<Documentable, KdDocumentationExtra> {
        override fun mergeStrategyFor(left: KdDocumentationExtra, right: KdDocumentationExtra): MergeStrategy<Documentable> =
            MergeStrategy.Replace(KdDocumentationExtra(left.content + right.content))
    }

    override val key: ExtraProperty.Key<Documentable, *> = KdDocumentationExtra

    override fun equals(other: Any?): Boolean = other is KdDocumentationExtra && other.content == content
    override fun hashCode(): Int = content.hashCode()
}

internal fun SourceSetDependent<KdDocumentation>.toKdDocumentationExtra(): KdDocumentationExtra = KdDocumentationExtra(this)

/**
 * The [KdDocumentation] attached to a Documentable in the given source set via [KdDocumentationExtra],
 * or `null` when there is none.
 */
internal fun Documentable.kdDocumentationIn(sourceSet: DokkaConfiguration.DokkaSourceSet): KdDocumentation? {
    val extra = when (this) {
        is DModule -> extra[KdDocumentationExtra]
        is DPackage -> extra[KdDocumentationExtra]
        is DClass -> extra[KdDocumentationExtra]
        is DEnum -> extra[KdDocumentationExtra]
        is DEnumEntry -> extra[KdDocumentationExtra]
        is DAnnotation -> extra[KdDocumentationExtra]
        is DInterface -> extra[KdDocumentationExtra]
        is DObject -> extra[KdDocumentationExtra]
        is DFunction -> extra[KdDocumentationExtra]
        is DProperty -> extra[KdDocumentationExtra]
        is DParameter -> extra[KdDocumentationExtra]
        is DTypeParameter -> extra[KdDocumentationExtra]
        is DTypeAlias -> extra[KdDocumentationExtra]
        else -> null
    }
    return extra?.content?.get(sourceSet)
}
