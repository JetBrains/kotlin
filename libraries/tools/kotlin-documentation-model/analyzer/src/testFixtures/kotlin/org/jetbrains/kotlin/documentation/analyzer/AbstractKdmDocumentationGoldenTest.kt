/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import org.jetbrains.kotlin.documentation.*

/**
 * Prints the raw [KdDocumentation] of every element: the flat Markdown/HTML content runs interleaved
 * with links and JavaDoc inline tags, and the block tags. Empty documentations are omitted.
 */
abstract class AbstractKdmDocumentationGoldenTest : AbstractElementFieldGoldenTest(
    "documentation",
    { element ->
        val documentation = elementDocumentation(element)
        // the placeholder documentation of undocumented declarations is omitted
        documentation.takeIf { it.content.isNotEmpty() || it.tags.isNotEmpty() }
    },
)

/**
 * Prints only the KDoc links of every element: the [KdDocumentationLink] nodes extracted from the
 * description and the block tags, one line per link. Elements without links are omitted.
 */
abstract class AbstractKdmDocumentationLinksGoldenTest : AbstractElementDumpGoldenTest() {
    override val extension: String get() = ".txt"

    override fun selectValues(element: KdElement): Map<String, Any?> {
        val documentation = elementDocumentation(element)
        val nodes = documentation.content + documentation.tags.flatMap { it.content }
        // the resolved target element ID, or "unresolved" when the link target could not be resolved
        val addresses = nodes.filterIsInstance<KdDocumentationLink>()
            .map { it.address?.value ?: "unresolved" }
        return addresses.mapIndexed { index, address -> ".documentation.links[$index]" to address }.toMap()
    }
}

private fun elementDocumentation(element: KdElement): KdDocumentation = when (element) {
    is KdModule -> element.documentation
    is KdPackage -> element.documentation
    is KdClass -> element.documentation
    is KdFunction -> element.documentation
    is KdProperty -> element.documentation
    is KdConstructor -> element.documentation
    is KdTypealias -> element.documentation
    is KdRefinedElement, is KdInheritedMember -> KdDocumentation.EMPTY
}
