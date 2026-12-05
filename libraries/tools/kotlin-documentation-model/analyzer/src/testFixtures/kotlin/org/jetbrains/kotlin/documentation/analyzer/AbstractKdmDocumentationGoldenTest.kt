/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import org.jetbrains.kotlin.documentation.*

/**
 * Prints the raw [KdDocumentation] of every element: the flat Markdown/HTML content runs interleaved
 * with links and JavaDoc inline tags, and the block tags. The documentations of embedded type,
 * value, receiver, and context parameters are printed with their paths relative to the element.
 * Empty documentations are omitted.
 */
abstract class AbstractKdmDocumentationGoldenTest : AbstractElementDumpGoldenTest() {
    override val extension: String get() = ".txt"

    override fun selectValues(element: KdElement): Map<String, Any?> = buildMap {
        fun putDocumented(path: String, documentation: KdDocumentation) {
            // the placeholder documentation of undocumented declarations is omitted
            if (documentation.hasContent()) put(path, documentation)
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

        putDocumented(".documentation", elementDocumentation(element))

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
 * Prints only the KDoc links of every element: the [KdDocumentationLink] nodes extracted from the
 * description and the block tags, grouped into one list per declaration.
 * Elements without links are omitted.
 */
abstract class AbstractKdmDocumentationLinksGoldenTest : AbstractElementDumpGoldenTest() {
    override val extension: String get() = ".txt"

    override fun selectValues(element: KdElement): Map<String, Any?> {
        val documentation = elementDocumentation(element)
        val nodes = documentation.content + documentation.tags.flatMap { it.content }
        // the resolved target element ID, or "unresolved" when the link target could not be resolved
        val addresses = nodes.filterIsInstance<KdDocumentationLink>()
            .map { it.address?.value ?: "unresolved" }
        return if (addresses.isEmpty()) emptyMap() else mapOf(".documentation.links" to addresses)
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
