/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.base.transformers.documentables

import org.jetbrains.dokka.model.Annotations
import org.jetbrains.dokka.model.Documentable
import org.jetbrains.dokka.model.properties.WithExtraProperties
import org.jetbrains.dokka.plugability.DokkaContext
import org.jetbrains.dokka.transformers.documentation.sourceSet
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.documentation.analyzer.ids.unescapeName

internal class SuppressedByAnnotationsDocumentableFilterTransformer(
    context: DokkaContext
) : SuppressedByConditionDocumentableFilterTransformer(context) {

    private fun declarationIdToPackageName(declarationId: KdElementId): String {
        val packageId = declarationId.value.substringBefore('/').substringBefore('#')
            .let { if (it.isEmpty()) return "" else it }
        return packageId.split('.').joinToString(".") { unescapeName(it) }
    }

    private fun declarationIdToClassNames(declarationId: KdElementId): String? {
        val relative = declarationId.value.substringBefore('#').substringAfter('/', "")
        if (relative.isEmpty()) return null
        return relative.split('.').joinToString(".") { unescapeName(it) }
    }


    override fun shouldBeSuppressed(d: Documentable): Boolean {
        val suppressAnnotatedWith = sourceSet(d).suppressAnnotatedWith
        if (suppressAnnotatedWith.isEmpty()) return false

        val annotations = (d as? WithExtraProperties<*>)?.annotations() ?: return false
        return annotations.any { annotation ->
            val fqName = listOfNotNull(
                declarationIdToPackageName(annotation.classLikeId).ifEmpty { null },
                declarationIdToClassNames(annotation.classLikeId)
            ).joinToString(".")
            fqName in suppressAnnotatedWith
        }
    }

    private fun WithExtraProperties<*>.annotations(): List<Annotations.Annotation>? {
        return this.extra.allOfType<Annotations>().flatMap { annotations ->
            annotations.directAnnotations.values.singleOrNull() ?: emptyList()
        }.takeIf { it.isNotEmpty() }
    }
}
