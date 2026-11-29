/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import org.jetbrains.kotlin.documentation.*

/**
 * Prints the raw [KdDocumentation] of every element: the flat Markdown/HTML content runs interleaved
 * with links and JavaDoc inline tags, and the block tags. The documentations of embedded type,
 * value, receiver, and context parameters are printed with their paths relative to the element.
 * Empty documentations are omitted.
 */
abstract class AbstractKdmDocumentationGoldenTest : AbstractElementDumpGoldenTest<KdDocumentation>(
    serializer = KdDocumentation.serializer(),
    fieldName = "documentation",
) {
    // the placeholder documentation of undocumented declarations is omitted
    private fun DumpScope<KdDocumentation>.putDocumented(documentation: KdDocumentation) {
        if (documentation.hasContent()) put(documentation)
    }

    override fun DumpScope<KdDocumentation>.element(element: KdElement) = putDocumented(elementDocumentation(element))
    override fun DumpScope<KdDocumentation>.typeParameter(parameter: KdTypeParameter) = putDocumented(parameter.documentation)
    override fun DumpScope<KdDocumentation>.extensionReceiver(receiver: KdExtensionReceiver) = putDocumented(receiver.documentation)
    override fun DumpScope<KdDocumentation>.contextParameter(parameter: KdContextParameter) = putDocumented(parameter.documentation)
    override fun DumpScope<KdDocumentation>.valueParameter(parameter: KdValueParameter) = putDocumented(parameter.documentation)
}

/**
 * Prints only the KDoc links of every element: the [KdDocumentationLink] nodes extracted from the
 * description and the block tags, grouped into one list per declaration.
 * Elements without links are omitted.
 */
abstract class AbstractKdmDocumentationLinksGoldenTest : AbstractElementDumpGoldenTest<List<String>>(
    serializer = ListSerializer(String.serializer()),
    fieldName = "documentation.links",
) {
    override fun DumpScope<List<String>>.element(element: KdElement) {
        val documentation = elementDocumentation(element)
        val nodes = documentation.content + documentation.tags.flatMap { it.content }
        // the resolved target element ID, or "unresolved" when the link target could not be resolved
        val addresses = nodes.filterIsInstance<KdDocumentationLink>()
            .map { it.address?.value ?: "unresolved" }
        if (addresses.isNotEmpty()) put(addresses)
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

private fun KdDocumentation.hasContent(): Boolean = content.isNotEmpty() || tags.isNotEmpty()
