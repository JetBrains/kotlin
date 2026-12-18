/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.renderer

import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.quoteIfNeeded
import org.jetbrains.kotlin.psi.stubs.KotlinModifierListStub
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withPsiEntry

/**
 * Renders types, modifiers, annotation entries and the expressions allowed in annotation arguments to Kotlin code.
 *
 * Only the stub-aware accessors of the elements are used, so stub-based elements are rendered without loading their AST.
 * Whitespace, comments and redundant parentheses are not preserved: the result is a normalized text.
 *
 * @param nameStyle how the names of user types are rendered.
 * @param renderTypeAnnotations whether the annotations of types are rendered.
 * @param decorator adds text that the PSI elements don't hold to the rendered types, or `null` if there is no such text.
 */
@KtImplementationDetail
class KtStubPsiRenderer(
    private val nameStyle: NameStyle,
    private val renderTypeAnnotations: Boolean,
    private val decorator: TypeDecorator?,
) {
    /**
     * How the names of user types are rendered.
     */
    @KtImplementationDetail
    enum class NameStyle {
        /** With the qualifiers the type has, and their type arguments, as in `a.Outer<X>.Inner<Y>`. */
        QUALIFIED,

        /** Only the last name and its type arguments, as in `Inner<Y>` for `a.Outer<X>.Inner<Y>`. */
        SHORT,
        ;
    }

    /**
     * Adds text to the rendered types.
     */
    @KtImplementationDetail
    interface TypeDecorator {
        /**
         * Whether [unionType] has to be wrapped in parentheses, as some text follows it.
         */
        @OptIn(KtExperimentalApi::class)
        fun requiresParentheses(unionType: KtUnionType): Boolean

        /**
         * Appends to [builder] the text that directly follows [typeElement], a [KtUserType] or a [KtUnionType].
         */
        fun appendSuffix(builder: StringBuilder, typeElement: KtTypeElement)

        /**
         * Appends to [builder] the text that follows [typeElement] and, for the inner type of a [KtNullableType], its `?`.
         */
        fun appendTrailer(builder: StringBuilder, typeElement: KtTypeElement)
    }

    /**
     * The syntactic position of a rendered type reference, which defines the parentheses required around the type.
     */
    @KtImplementationDetail
    enum class TypeReferencePosition {
        /** Any position without special requirements, for example, the type of a parameter. */
        REGULAR,

        /** The receiver type of a function or a property declaration. */
        DECLARATION_RECEIVER,

        /** The receiver type of a function type. */
        FUNCTION_TYPE_RECEIVER,

        /** A context parameter without a name, of a declaration or a function type. */
        CONTEXT_PARAMETER_WITHOUT_NAME,

        /** A component of a union type. */
        UNION_COMPONENT,
        ;
    }

    /**
     * Renders [typeReference] with its annotations and modifiers, adding the parentheses that [position] requires.
     */
    fun renderTypeReference(typeReference: KtTypeReference, position: TypeReferencePosition): String =
        buildString { appendTypeReference(typeReference, position) }

    /**
     * Renders [annotationEntry] with its use-site target and arguments.
     */
    fun renderAnnotationEntry(annotationEntry: KtAnnotationEntry): String =
        buildString { appendAnnotationEntry(annotationEntry) }

    /**
     * Renders the modifier keywords of [modifierList], without its annotations, separated by spaces.
     */
    fun renderModifiers(modifierList: KtModifierList): String =
        buildString { appendModifiers(listOf(modifierList)) }

    /**
     * Renders [expression], one of the expressions allowed in annotation arguments and as constant initializers.
     * Other expressions are rendered as a comment with the name of their class.
     */
    fun renderExpression(expression: KtExpression): String =
        buildString { appendExpression(expression) }

    @OptIn(KtExperimentalApi::class)
    private fun StringBuilder.appendTypeReference(typeReference: KtTypeReference, position: TypeReferencePosition) {
        // A modified type in parentheses after an annotation, as in `@A (suspend () -> Unit)`, adds a second modifier list
        val modifierLists = typeReference.allModifierLists
        val typeElement = typeReference.typeElement
        val danglingContextParameterList = typeReference.danglingContextParameterList
        val danglingFunctionTypeReceiver = typeReference.danglingFunctionTypeReceiver

        // An incomplete type may have nothing after its modifiers
        val modifierSeparator = if (typeElement != null || danglingContextParameterList != null || danglingFunctionTypeReceiver != null) {
            " "
        } else {
            ""
        }

        val closeParenthesisIsRequired = when (position) {
            TypeReferencePosition.REGULAR -> {
                withSuffix(modifierSeparator) { appendModifierLists(modifierLists) }
                false
            }

            TypeReferencePosition.CONTEXT_PARAMETER_WITHOUT_NAME -> {
                val openParenthesisIsAdded = hasPrinted {
                    withPrefix("(") {
                        withSuffix(" ") {
                            appendAnnotations(modifierLists)
                        }
                    }
                }

                withSuffix(" ") {
                    appendModifiers(modifierLists)
                }

                openParenthesisIsAdded
            }

            TypeReferencePosition.DECLARATION_RECEIVER -> {
                val annotationCallAmbiguityIsImpossible = typeElement is KtUserType ||
                        typeElement is KtNullableType && typeElement.innerType is KtUserType && typeElement.modifierList == null

                val parenthesisIsAddedWithModifier = hasPrinted {
                    withSuffix(" ") {
                        withPrefix(if (annotationCallAmbiguityIsImpossible) "" else "(") {
                            appendModifierLists(modifierLists)
                        }
                    }
                } && !annotationCallAmbiguityIsImpossible

                val parenthesisIsRequired = typeElement.requiresParenthesesAsReceiver()
                if (!parenthesisIsAddedWithModifier && parenthesisIsRequired) {
                    append('(')
                }

                parenthesisIsAddedWithModifier || parenthesisIsRequired
            }

            TypeReferencePosition.FUNCTION_TYPE_RECEIVER -> {
                val hasModifier = hasPrinted {
                    withSuffix(" ") {
                        withPrefix("(") {
                            appendModifierLists(modifierLists)
                        }
                    }
                }

                val parenthesisIsRequired = typeElement.requiresParenthesesAsReceiver()
                if (!hasModifier && parenthesisIsRequired) {
                    append('(')
                }

                hasModifier || parenthesisIsRequired
            }

            TypeReferencePosition.UNION_COMPONENT -> {
                // A function type would take the rest of the union as its return type, and a union would merge into this one
                val parenthesisIsRequired = typeElement is KtFunctionType || typeElement is KtUnionType
                if (parenthesisIsRequired) {
                    append('(')
                }

                withSuffix(modifierSeparator) { appendModifierLists(modifierLists) }
                parenthesisIsRequired
            }
        }

        withSuffix(if (typeElement != null || danglingFunctionTypeReceiver != null) " " else "") {
            danglingContextParameterList?.let { appendContextParameterList(it) }
        }

        danglingFunctionTypeReceiver?.let { appendDanglingReceiver(it) }
        appendTypeElement(typeElement, appendTrailer = true)
        if (closeParenthesisIsRequired) {
            append(')')
        }
    }

    @OptIn(KtExperimentalApi::class)
    private fun KtTypeElement?.requiresParenthesesAsReceiver(): Boolean =
        this is KtFunctionType || this is KtIntersectionType || this is KtUnionType

    @OptIn(KtExperimentalApi::class)
    private fun StringBuilder.appendTypeElement(typeElement: KtTypeElement?, appendTrailer: Boolean) {
        when (typeElement) {
            null -> {}
            is KtUserType -> {
                if (nameStyle == NameStyle.QUALIFIED) {
                    withSuffix(".") { appendTypeElement(typeElement.qualifier, appendTrailer = true) }
                }

                typeElement.referencedName?.let { append(it.quoteIfNeeded()) }
                appendCollection(typeElement.typeArguments, prefix = "<", postfix = ">", skipIfEmpty = true) {
                    appendTypeProjection(it)
                }

                decorator?.appendSuffix(this, typeElement)
            }

            is KtFunctionType -> {
                withSuffix(" ") { typeElement.contextParameterList?.let { appendContextParameterList(it) } }

                withSuffix(".") {
                    typeElement.receiverTypeReference?.let {
                        appendTypeReference(it, TypeReferencePosition.FUNCTION_TYPE_RECEIVER)
                    }
                }

                appendCollection(typeElement.parameters, prefix = "(", postfix = ")") { parameter ->
                    withSuffix(": ") {
                        parameter.name?.let { append(it.quoteIfNeeded()) }
                    }

                    parameter.typeReference?.let { appendTypeReference(it, TypeReferencePosition.REGULAR) }
                }

                typeElement.returnTypeReference?.let { returnType ->
                    append(" -> ")
                    appendTypeReference(returnType, TypeReferencePosition.REGULAR)
                }
            }

            is KtIntersectionType -> {
                appendJoined(
                    separator = " & ",
                    first = {
                        typeElement.getLeftTypeRef()?.let {
                            appendTypeReference(it, TypeReferencePosition.FUNCTION_TYPE_RECEIVER)
                        }
                    },
                    second = {
                        typeElement.getRightTypeRef()?.let {
                            appendTypeReference(it, TypeReferencePosition.FUNCTION_TYPE_RECEIVER)
                        }
                    },
                )
            }

            is KtNullableType -> {
                val openParenthesisIsAdded = hasPrinted {
                    withPrefix("(") {
                        withSuffix(" ") {
                            appendModifierLists(typeElement.allModifierLists)
                        }
                    }
                }

                val innerType = typeElement.innerType
                // `?` after a function, intersection or union type would belong to its last part, and a dangling context list or
                // receiver would belong to the type reference
                val openParenthesisIsRequired = innerType == null ||
                        innerType is KtFunctionType || innerType is KtIntersectionType || innerType is KtUnionType ||
                        typeElement.danglingContextParameterList != null || typeElement.danglingFunctionTypeReceiver != null
                val closeParenthesisIsRequired = openParenthesisIsAdded || openParenthesisIsRequired
                if (!openParenthesisIsAdded && openParenthesisIsRequired) {
                    append('(')
                }

                withSuffix(if (innerType != null || typeElement.danglingFunctionTypeReceiver != null) " " else "") {
                    typeElement.danglingContextParameterList?.let { appendContextParameterList(it) }
                }

                typeElement.danglingFunctionTypeReceiver?.let { appendDanglingReceiver(it) }
                appendTypeElement(innerType, appendTrailer = false)
                if (closeParenthesisIsRequired) {
                    append(')')
                }

                append('?')
                if (innerType != null) {
                    decorator?.appendTrailer(this, innerType)
                }
            }

            is KtUnionType -> {
                // Annotations and modifiers before the union would belong to its first component, and a text after it would read
                // as a part of its last component
                val modifierLists = when (val parent = typeElement.parent) {
                    is KtTypeReference -> parent.allModifierLists
                    is KtNullableType -> parent.allModifierLists
                    else -> emptyList()
                }

                val hasPrefix = modifierLists.isNotEmpty() && (renderTypeAnnotations || modifierLists.any { it.hasAnyModifierKeyword() })
                val parenthesisIsRequired = hasPrefix || decorator?.requiresParentheses(typeElement) == true
                appendCollection(
                    typeElement.types,
                    separator = " | ",
                    prefix = if (parenthesisIsRequired) "(" else "",
                    postfix = if (parenthesisIsRequired) ")" else "",
                ) {
                    appendTypeReference(it, TypeReferencePosition.UNION_COMPONENT)
                }

                decorator?.appendSuffix(this, typeElement)
            }

            is KtDynamicType -> append("dynamic")
            else -> errorWithAttachment("Unsupported type ${typeElement::class.simpleName}") {
                withPsiEntry("typeElement", typeElement)
            }
        }

        if (appendTrailer && typeElement != null) {
            decorator?.appendTrailer(this, typeElement)
        }
    }

    /**
     * Appends the context parameter list of a function type, or of an incomplete one, which has no function type to belong to.
     */
    private fun StringBuilder.appendContextParameterList(list: KtContextParameterList) {
        appendCollection(list.contextParameters, prefix = "context(", postfix = ")") { parameter ->
            val name = parameter.name
            if (name != null) {
                append(name.quoteIfNeeded())
                append(": ")
                parameter.typeReference?.let { appendTypeReference(it, TypeReferencePosition.REGULAR) }
            } else {
                parameter.typeReference?.let { appendTypeReference(it, TypeReferencePosition.CONTEXT_PARAMETER_WITHOUT_NAME) }
            }
        }
    }

    /**
     * Appends the receiver of an incomplete function type, which has no parameter list after the dot.
     */
    private fun StringBuilder.appendDanglingReceiver(receiver: KtFunctionTypeReceiver) {
        // Without parentheses, the receiver would read as the qualifier of a user type
        append('(')
        appendTypeReference(receiver.typeReference, TypeReferencePosition.REGULAR)
        append(").")
    }

    private fun StringBuilder.appendTypeProjection(projection: KtTypeProjection) {
        appendJoined(
            separator = " ",
            first = { projection.projectionKind.token?.value?.let { append(it) } },
            second = { projection.typeReference?.let { appendTypeReference(it, TypeReferencePosition.REGULAR) } },
        )
    }

    /**
     * Appends the annotations of [modifierLists] and then their modifier keywords, as if they were one modifier list.
     */
    private fun StringBuilder.appendModifierLists(modifierLists: List<KtModifierList>) {
        appendJoined(
            separator = " ",
            first = { appendAnnotations(modifierLists) },
            second = { appendModifiers(modifierLists) },
        )
    }

    private fun StringBuilder.appendAnnotations(modifierLists: List<KtModifierList>) {
        if (!renderTypeAnnotations) return

        appendCollection(modifierLists.flatMap { it.annotationEntries }, separator = " ", skipIfEmpty = true) {
            appendAnnotationEntry(it)
        }
    }

    @OptIn(KtIdeApi::class)
    private fun KtModifierList.hasAnyModifierKeyword(): Boolean {
        val stub = stub as KotlinModifierListStub?
        return if (stub != null) stub.hasAnyModifier() else getModifier(KtTokens.MODIFIER_KEYWORDS) != null
    }

    /**
     * Appends the modifier keywords of [modifierLists], each once.
     */
    private fun StringBuilder.appendModifiers(modifierLists: List<KtModifierList>) {
        val modifierListsWithKeywords = modifierLists.filter { it.hasAnyModifierKeyword() }
        if (modifierListsWithKeywords.isEmpty()) return

        var hadValue = false
        for (modifier in KtTokens.MODIFIER_KEYWORDS_ARRAY) {
            if (modifierListsWithKeywords.none { it.hasModifier(modifier) }) continue
            if (hadValue) {
                append(' ')
            } else {
                hadValue = true
            }

            append(modifier.value)
        }
    }

    private fun StringBuilder.appendAnnotationEntry(annotationEntry: KtAnnotationEntry) {
        append('@')
        annotationEntry.useSiteTarget?.getAnnotationUseSiteTarget()?.let {
            append(it.renderName)
            append(':')
        }

        annotationEntry.typeReference?.let { appendTypeReference(it, TypeReferencePosition.REGULAR) }
        annotationEntry.valueArgumentList?.let { appendValueArgumentList(it) }
    }

    private fun StringBuilder.appendValueArgumentList(list: KtValueArgumentList) {
        appendCollection(list.arguments, prefix = "(", postfix = ")") { argument ->
            withSuffix(" = ") { argument.getArgumentName()?.referenceExpression?.let { appendExpression(it) } }
            argument.getArgumentExpression()?.let { appendExpression(it) }
        }
    }

    private fun StringBuilder.appendExpression(expression: KtExpression) {
        when (expression) {
            is KtConstantExpression -> append(expression.text)
            is KtStringTemplateExpression -> {
                append('"')
                for (entry in expression.entries) {
                    append(entry.text)
                }

                append('"')
            }

            is KtPrefixExpression -> {
                append(expression.operationReference.getReferencedName())
                expression.baseExpression?.let { appendExpression(it) }
            }

            is KtBinaryExpression -> {
                expression.left?.let { appendExpression(it) }
                append(' ')
                append(expression.operationReference.getReferencedName())
                append(' ')
                expression.right?.let { appendExpression(it) }
            }

            is KtParenthesizedExpression -> {
                append('(')
                expression.expression?.let { appendExpression(it) }
                append(')')
            }

            is KtDotQualifiedExpression -> {
                appendExpression(expression.receiverExpression)
                append('.')
                expression.selectorExpression?.let { appendExpression(it) }
            }

            is KtCallExpression -> {
                expression.calleeExpression?.let { appendExpression(it) }
                expression.typeArgumentList?.let { typeArgumentList ->
                    appendCollection(typeArgumentList.arguments, prefix = "<", postfix = ">") { appendTypeProjection(it) }
                }

                expression.valueArgumentList?.let { appendValueArgumentList(it) }
            }

            is KtClassLiteralExpression -> {
                expression.receiverExpression?.let { appendExpression(it) }
                append("::class")
            }

            is KtCollectionLiteralExpression -> {
                appendCollection(expression.getInnerExpressions(), prefix = "[", postfix = "]") { appendExpression(it) }
            }

            is KtSimpleNameExpression -> append(expression.getReferencedName().quoteIfNeeded())
            else -> append("/* !${expression::class.simpleName}! */")
        }
    }
}

private inline fun StringBuilder.hasPrinted(block: StringBuilder.() -> Unit): Boolean {
    val initialLength = length
    block()
    return length != initialLength
}

/**
 * Appends [prefix] before the text appended by [block], or nothing if [block] appends nothing.
 */
private inline fun StringBuilder.withPrefix(prefix: String, block: StringBuilder.() -> Unit) {
    val initialLength = length
    append(prefix)
    val lengthWithPrefix = length
    block()
    if (length == lengthWithPrefix) {
        setLength(initialLength)
    }
}

/**
 * Appends [suffix] after the text appended by [block], or nothing if [block] appends nothing.
 */
private inline fun StringBuilder.withSuffix(suffix: String, block: StringBuilder.() -> Unit) {
    if (hasPrinted(block)) {
        append(suffix)
    }
}

private inline fun <T> StringBuilder.appendCollection(
    collection: List<T>,
    separator: String = ", ",
    prefix: String = "",
    postfix: String = "",
    skipIfEmpty: Boolean = false,
    renderItem: StringBuilder.(T) -> Unit,
) {
    if (skipIfEmpty && collection.isEmpty()) {
        return
    }

    append(prefix)
    for (index in collection.indices) {
        if (index > 0) {
            append(separator)
        }

        renderItem(collection[index])
    }

    append(postfix)
}

/**
 * Appends the texts of [first] and [second], with [separator] between them if both append something.
 */
private inline fun StringBuilder.appendJoined(
    separator: String,
    first: StringBuilder.() -> Unit,
    second: StringBuilder.() -> Unit,
) {
    if (hasPrinted(first)) {
        withPrefix(separator, second)
    } else {
        second()
    }
}
