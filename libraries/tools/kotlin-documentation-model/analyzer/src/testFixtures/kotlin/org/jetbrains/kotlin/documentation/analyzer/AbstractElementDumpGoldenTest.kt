/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.documentation.*

/**
 * Golden tests printing selected parts of every [KdElement] in every fragment, including embedded declarations.
 * Each entry is printed as `signature [element ID]<path>:` followed by a JSON dump of the value.
 *
 * Each test prints values of one type [T], encoded with [serializer], usually the [fieldName] field of every element and of the parts nested in it.
 * The test walks each element and the parts nested in it (type, extension receiver, context, and value parameters),
 * calling the matching hook with [DumpScope] scoped to that part's path,
 * e.g. `.valueParameters[0]`. Nested parts are visited before the element's own values.
 */
abstract class AbstractElementDumpGoldenTest<T : Any>(
    private val serializer: KSerializer<T>,
    private val fieldName: String?,
) : AbstractKdmGoldenTest() {
    protected class DumpScope<T : Any>(
        private val path: String,
        private val fieldName: String?,
        private val values: MutableMap<String, T?>,
    ) {
        fun put(value: T?): Unit = put(fieldName, value)

        fun put(name: String?, value: T?) {
            val key = path + name?.let { ".$it" }.orEmpty()
            check(key !in values) { "Value at path '$key' is already put" }
            values[key] = value
        }

        fun putEach(name: String, values: List<T>): Unit = values.forEachIndexed { i, value -> put("$name[$i]", value) }

        internal fun nested(name: String): DumpScope<T> = DumpScope("$path.$name", fieldName, values)
    }

    protected open fun DumpScope<T>.element(element: KdElement) {}
    protected open fun DumpScope<T>.typeParameter(parameter: KdTypeParameter) {}
    protected open fun DumpScope<T>.extensionReceiver(receiver: KdExtensionReceiver) {}
    protected open fun DumpScope<T>.contextParameter(parameter: KdContextParameter) {}
    protected open fun DumpScope<T>.valueParameter(parameter: KdValueParameter) {}

    private fun selectValues(element: KdElement): Map<String, T?> =
        mutableMapOf<String, T?>().also { DumpScope("", fieldName, it).visit(element) }

    private fun DumpScope<T>.visit(element: KdElement) {
        fun typeParameters(parameters: List<KdTypeParameter>) =
            parameters.forEachIndexed { i, parameter -> nested("typeParameters[$i]").typeParameter(parameter) }

        fun extensionReceiver(receiver: KdExtensionReceiver?) =
            receiver?.let { nested("extensionReceiver").extensionReceiver(it) }

        fun contextParameters(parameters: List<KdContextParameter>) =
            parameters.forEachIndexed { i, parameter -> nested("contextParameters[$i]").contextParameter(parameter) }

        fun valueParameters(parameters: List<KdValueParameter>) =
            parameters.forEachIndexed { i, parameter -> nested("valueParameters[$i]").valueParameter(parameter) }

        when (element) {
            is KdClass -> typeParameters(element.typeParameters)
            is KdFunction -> {
                typeParameters(element.typeParameters)
                extensionReceiver(element.extensionReceiver)
                contextParameters(element.contextParameters)
                valueParameters(element.valueParameters)
            }
            is KdProperty -> {
                typeParameters(element.typeParameters)
                extensionReceiver(element.extensionReceiver)
                contextParameters(element.contextParameters)
            }
            is KdConstructor -> {
                typeParameters(element.typeParameters)
                valueParameters(element.valueParameters)
            }
            is KdTypealias -> typeParameters(element.typeParameters)
            is KdModule, is KdPackage, is KdRefinedElement, is KdInheritedMember -> {}
        }
        element(element)
    }

    fun runTest(testDataFilePath: String) {
        val file = ForTestCompileRuntime.transformTestDataPath(testDataFilePath)
        val bundle = generateDocumentationBundleFromTestData(file)
        val nullableSerializer = serializer.nullable
        val actual = buildString {
            for (fragment in bundle.fragments) {
                appendLine("fragment ${fragment.name}")
                for ([mapName, elements] in listOf("elements" to fragment.elements, "embeddedElements" to fragment.embeddedElements)) {
                    for ([id, element] in elements) {
                        val values = selectValues(element)
                        if (values.isEmpty()) continue
                        val signature = element.compactSignature()
                        val prefix = if (mapName == "embeddedElements") "$mapName: " else ""
                        for ([path, value] in values) {
                            appendLine("$prefix$signature [${id.value}]$path:")
                            appendLine(json.encodeToString(nullableSerializer, value))
                        }
                        appendLine()
                    }
                }
            }
        }
        assertMatchesGoldenTextFile(actual, file, ".txt")
    }
}

abstract class AbstractAnnotationsGoldenTest : AbstractElementDumpGoldenTest<List<KdAnnotation>>(
    serializer = ListSerializer(KdAnnotation.serializer()),
    fieldName = "annotations",
) {
    override fun DumpScope<List<KdAnnotation>>.element(element: KdElement): Unit = put(
        when (element) {
            is KdModule -> element.annotations
            is KdPackage -> element.annotations
            is KdClass -> element.annotations
            is KdFunction -> element.annotations
            is KdProperty -> element.annotations
            is KdConstructor -> element.annotations
            is KdTypealias -> element.annotations
            is KdRefinedElement, is KdInheritedMember -> return
        }
    )

    override fun DumpScope<List<KdAnnotation>>.typeParameter(parameter: KdTypeParameter) = put(parameter.annotations)
    override fun DumpScope<List<KdAnnotation>>.extensionReceiver(receiver: KdExtensionReceiver) = put(receiver.annotations)
    override fun DumpScope<List<KdAnnotation>>.contextParameter(parameter: KdContextParameter) = put(parameter.annotations)
    override fun DumpScope<List<KdAnnotation>>.valueParameter(parameter: KdValueParameter) = put(parameter.annotations)
}

abstract class AbstractDeprecatedGoldenTest : AbstractElementDumpGoldenTest<KdDeprecated>(
    serializer = KdDeprecated.serializer(),
    fieldName = "deprecated",
) {
    override fun DumpScope<KdDeprecated>.element(element: KdElement): Unit = put(
        when (element) {
            is KdClass -> element.deprecated
            is KdFunction -> element.deprecated
            is KdProperty -> element.deprecated
            is KdConstructor -> element.deprecated
            is KdTypealias -> element.deprecated
            is KdModule, is KdPackage, is KdRefinedElement, is KdInheritedMember -> return
        }
    )
}

abstract class AbstractSinceGoldenTest : AbstractElementDumpGoldenTest<String>(
    serializer = String.serializer(),
    fieldName = "since",
) {
    override fun DumpScope<String>.element(element: KdElement): Unit = put(
        when (element) {
            is KdClass -> element.since
            is KdFunction -> element.since
            is KdProperty -> element.since
            is KdConstructor -> element.since
            is KdTypealias -> element.since
            is KdModule, is KdPackage, is KdRefinedElement, is KdInheritedMember -> return
        }
    )

    override fun DumpScope<String>.valueParameter(parameter: KdValueParameter) = put(parameter.since)
}

abstract class AbstractThrowsGoldenTest : AbstractElementDumpGoldenTest<List<KdThrows>>(
    serializer = ListSerializer(KdThrows.serializer()),
    fieldName = "throws",
) {
    override fun DumpScope<List<KdThrows>>.element(element: KdElement): Unit = put(
        when (element) {
            is KdFunction -> element.throws
            is KdProperty -> element.throws
            is KdConstructor -> element.throws
            is KdModule, is KdPackage, is KdClass, is KdTypealias, is KdRefinedElement, is KdInheritedMember -> return
        }
    )
}

abstract class AbstractOverridensGoldenTest : AbstractElementDumpGoldenTest<List<KdElementId>>(
    serializer = ListSerializer(KdElementId.serializer()),
    fieldName = "overridens",
) {
    override fun DumpScope<List<KdElementId>>.element(element: KdElement): Unit = put(
        when (element) {
            is KdFunction -> element.overridens
            is KdProperty -> element.overridens
            is KdModule, is KdPackage, is KdClass, is KdConstructor, is KdTypealias, is KdRefinedElement, is KdInheritedMember -> return
        }
    )
}

abstract class AbstractTypesGoldenTest : AbstractElementDumpGoldenTest<KdType>(
    serializer = KdType.serializer(),
    fieldName = "type",
) {
    override fun DumpScope<KdType>.element(element: KdElement) {
        when (element) {
            is KdClass -> putEach("superTypes", element.superTypes)
            is KdFunction -> put("returnType", element.returnType)
            is KdProperty -> put(element.type)
            is KdTypealias -> put("underlyingType", element.underlyingType)
            is KdModule, is KdPackage, is KdConstructor, is KdRefinedElement, is KdInheritedMember -> {}
        }
    }

    override fun DumpScope<KdType>.typeParameter(parameter: KdTypeParameter) = putEach("upperBounds", parameter.upperBounds)
    override fun DumpScope<KdType>.extensionReceiver(receiver: KdExtensionReceiver) = put(receiver.type)
    override fun DumpScope<KdType>.contextParameter(parameter: KdContextParameter) = put(parameter.type)
    override fun DumpScope<KdType>.valueParameter(parameter: KdValueParameter) = put(parameter.type)
}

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
