/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import org.jetbrains.kotlin.documentation.*

/**
 * Prints the documentation and block tags of every element, and the documentation of embedded
 * type, value, receiver, and context parameters with their paths relative to the element.
 * Empty documentation lists are omitted.
 */
abstract class AbstractKdmDocumentationGoldenTest : AbstractElementDumpGoldenTest() {
    override val extension: String get() = ".txt"

    override fun selectValues(element: KdElement): Map<String, Any?> = buildMap {
        fun putDocumented(path: String, documentation: List<KdDocumentationElement>) {
            if (documentation.isNotEmpty()) put(path, documentation)
        }

        fun typeParameters(typeParameters: List<KdTypeParameter>) =
            typeParameters.forEachIndexed { index, parameter ->
                putDocumented(".typeParameters[$index].documentation", parameter.documentation)
            }

        fun valueParameters(valueParameters: List<KdValueParameter>) =
            valueParameters.forEachIndexed { index, parameter ->
                putDocumented(".valueParameters[$index].documentation", parameter.documentation)
            }

        fun receiverParameter(receiver: KdExtensionReceiverParameter?) {
            if (receiver != null) putDocumented(".extensionReceiverParameter.documentation", receiver.documentation)
        }

        fun contextParameters(contextParameters: List<KdContextParameter>) =
            contextParameters.forEachIndexed { index, parameter ->
                putDocumented(".contextParameters[$index].documentation", parameter.documentation)
            }

        putDocumented(".documentation", element.elementDocumentation())
        val tags = element.elementTags()
        if (tags.isNotEmpty()) put(".tags", tags)

        when (element) {
            is KdClass -> typeParameters(element.typeParameters)
            is KdFunction -> {
                typeParameters(element.typeParameters)
                valueParameters(element.valueParameters)
                receiverParameter(element.extensionReceiverParameter)
                contextParameters(element.contextParameters)
            }
            is KdProperty -> {
                typeParameters(element.typeParameters)
                receiverParameter(element.extensionReceiverParameter)
                contextParameters(element.contextParameters)
            }
            is KdConstructor -> {
                typeParameters(element.typeParameters)
                valueParameters(element.valueParameters)
            }
            is KdTypealias -> typeParameters(element.typeParameters)
            is KdModule, is KdPackage, is KdRefinedElement, is KdInheritedMember -> {}
        }
    }
}

/**
 * Prints only the semantic links of every element, grouped into one list per declaration.
 * Elements without links are omitted.
 */
abstract class AbstractKdmDocumentationLinksGoldenTest : AbstractElementDumpGoldenTest() {
    override val extension: String get() = ".txt"

    override fun selectValues(element: KdElement): Map<String, Any?> {
        val nodes = element.elementDocumentation() + element.elementTags().flatMap { it.content }
        val addresses = nodes.filterIsInstance<KdDocumentationElement.Link>()
            .map { it.target.render() }
        return if (addresses.isEmpty()) emptyMap() else mapOf(".documentation.links" to addresses)
    }
}

private fun KdElement.elementDocumentation(): List<KdDocumentationElement> = when (this) {
    is KdModule -> documentation
    is KdPackage -> documentation
    is KdClass -> documentation
    is KdFunction -> documentation
    is KdProperty -> documentation
    is KdConstructor -> documentation
    is KdTypealias -> documentation
    is KdRefinedElement, is KdInheritedMember -> emptyList()
}

private fun KdElement.elementTags(): List<KdDocumentationElement.Tag> = when (this) {
    is KdModule -> tags
    is KdPackage -> tags
    is KdClass -> tags
    is KdFunction -> tags
    is KdProperty -> tags
    is KdConstructor -> tags
    is KdTypealias -> tags
    is KdRefinedElement, is KdInheritedMember -> emptyList()
}

private fun KdDocumentationElement.Link.Target.render(): String = when (this) {
    is KdDocumentationElement.Link.Target.Element -> elementId.value
    KdDocumentationElement.Link.Target.Receiver -> "receiver"
    is KdDocumentationElement.Link.Target.ValueParameter -> "valueParameter[$index]"
    is KdDocumentationElement.Link.Target.ContextParameter -> "contextParameter[$index]"
    is KdDocumentationElement.Link.Target.TypeParameter -> "typeParameter[$index of ${containerElementId.value}]"
    is KdDocumentationElement.Link.Target.Unresolved -> "unresolved[$link]"
}
