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
import org.jetbrains.kotlin.documentation.KdDocumentationElement

/** Documentation content and block tags produced by the KDM documentation providers. */
internal data class KdParsedDocumentation(
    val content: List<KdDocumentationElement> = emptyList(),
    val tags: List<KdDocumentationElement.Tag> = emptyList(),
)

/**
 * The KDM documentation of a [Documentable], per source set, embedded as a Dokka extra. Attached
 * by the symbols translator in parallel to the fully parsed Dokka documentation.
 */
internal class KdDocumentationExtra(
    val content: SourceSetDependent<List<KdDocumentationElement>>,
    val tags: SourceSetDependent<List<KdDocumentationElement.Tag>>,
) : ExtraProperty<Documentable> {
    companion object : ExtraProperty.Key<Documentable, KdDocumentationExtra> {
        override fun mergeStrategyFor(left: KdDocumentationExtra, right: KdDocumentationExtra): MergeStrategy<Documentable> =
            MergeStrategy.Replace(
                KdDocumentationExtra(
                    content = left.content + right.content,
                    tags = left.tags + right.tags,
                )
            )
    }

    override val key: ExtraProperty.Key<Documentable, *> = KdDocumentationExtra

    override fun equals(other: Any?): Boolean =
        other is KdDocumentationExtra && other.content == content && other.tags == tags

    override fun hashCode(): Int = content.hashCode() * 31 + tags.hashCode()
}

internal fun SourceSetDependent<KdParsedDocumentation>.toKdDocumentationExtra(): KdDocumentationExtra =
    KdDocumentationExtra(
        content = mapValues { it.value.content },
        tags = mapValues { it.value.tags },
    )

/** The KDM documentation attached to a Documentable in the given source set via [KdDocumentationExtra]. */
internal fun Documentable.kdDocumentationIn(sourceSet: DokkaConfiguration.DokkaSourceSet): KdParsedDocumentation {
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
    return KdParsedDocumentation(
        content = extra?.content?.get(sourceSet).orEmpty(),
        tags = extra?.tags?.get(sourceSet).orEmpty(),
    )
}
