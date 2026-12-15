/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import org.jetbrains.kotlin.documentation.*

/**
 * Prints the documentation and block tags of every element, and the documentation of embedded
 * type, value, receiver, and context parameters with their paths relative to the element.
 * Empty documentation lists are omitted.
 */
abstract class AbstractKdmDocumentationGoldenTest : AbstractElementDumpGoldenTest<List<KdDocumentationNode>>(
    serializer = ListSerializer(KdDocumentationNode.serializer()),
    fieldName = "documentation",
) {
    private fun DumpScope<List<KdDocumentationNode>>.putDocumented(documentation: List<KdDocumentationNode>) {
        if (documentation.isNotEmpty()) put(documentation)
    }

    override fun DumpScope<List<KdDocumentationNode>>.element(element: KdElement) {
        putDocumented(element.elementDocumentation())
        val tags = element.elementTags()
        if (tags.isNotEmpty()) put("tags", tags)
    }

    override fun DumpScope<List<KdDocumentationNode>>.typeParameter(parameter: KdTypeParameter) =
        putDocumented(parameter.documentation)

    override fun DumpScope<List<KdDocumentationNode>>.extensionReceiver(receiver: KdExtensionReceiver) =
        putDocumented(receiver.documentation)

    override fun DumpScope<List<KdDocumentationNode>>.contextParameter(parameter: KdContextParameter) =
        putDocumented(parameter.documentation)

    override fun DumpScope<List<KdDocumentationNode>>.valueParameter(parameter: KdValueParameter) =
        putDocumented(parameter.documentation)
}

/**
 * Prints only the semantic links of every element, grouped into one list per declaration.
 * Elements without links are omitted.
 */
abstract class AbstractKdmDocumentationLinksGoldenTest : AbstractElementDumpGoldenTest<List<String>>(
    serializer = ListSerializer(String.serializer()),
    fieldName = "documentation.links",
) {
    override fun DumpScope<List<String>>.element(element: KdElement) {
        val nodes = element.elementDocumentation() + element.elementTags().flatMap { it.content }
        val addresses = nodes.filterIsInstance<KdDocumentationNode.Link>()
            .map { it.target.render() }
        if (addresses.isNotEmpty()) put(addresses)
    }
}

private fun KdElement.elementDocumentation(): List<KdDocumentationNode> = when (this) {
    is KdModule -> documentation
    is KdPackage -> documentation
    is KdClass -> documentation
    is KdFunction -> documentation
    is KdProperty -> documentation
    is KdConstructor -> documentation
    is KdTypealias -> documentation
    is KdRefinedElement, is KdInheritedMember -> emptyList()
}

private fun KdElement.elementTags(): List<KdDocumentationNode.Tag> = when (this) {
    is KdModule -> tags
    is KdPackage -> tags
    is KdClass -> tags
    is KdFunction -> tags
    is KdProperty -> tags
    is KdConstructor -> tags
    is KdTypealias -> tags
    is KdRefinedElement, is KdInheritedMember -> emptyList()
}

private fun KdDocumentationLinkTarget.render(): String = when (this) {
    is KdDocumentationLinkTarget.Element -> elementId.value
    KdDocumentationLinkTarget.Receiver -> "receiver"
    is KdDocumentationLinkTarget.ValueParameter -> "valueParameter[$index]"
    is KdDocumentationLinkTarget.ContextParameter -> "contextParameter[$index]"
    is KdDocumentationLinkTarget.TypeParameter -> "typeParameter[$index of ${containerElementId.value}]"
}
