/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.diagnostics

import com.intellij.openapi.util.TextRange
import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import org.jetbrains.kotlin.AbstractKtSourceElement
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.fir.utils.exceptions.withSourceEntry
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.syntaxId
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree
import org.jetbrains.kotlin.syntax.KmpSourceElement
import org.jetbrains.kotlin.syntax.KmpTreeUtils.collectDescendantsOfType
import org.jetbrains.kotlin.syntax.KmpTreeUtils.getModifierList
import org.jetbrains.kotlin.syntax.KmpTreeUtils.nameIdentifier
import org.jetbrains.kotlin.syntax.KmpTreeUtils.selector
import org.jetbrains.kotlin.syntax.KotlinSyntaxIdSets
import org.jetbrains.kotlin.syntax.SyntaxIdSet
import org.jetbrains.kotlin.syntax.isExpression
import org.jetbrains.kotlin.syntax.SyntaxId
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment

/**
 * A positioning strategy for the KMP parse tree.
 */
abstract class KmpPositioningStrategy : PositioningStrategy() {
    @DiagnosticLossRisk
    override fun isValid(element: KtSourceElement): Boolean {
        if (element !is KmpSourceElement) unwrapError(element, diagnosticName = null)
        return !element.tree.hasSyntaxErrors(element.node)
    }

    protected fun KtDiagnosticWithSource.unwrapSource(): KmpSourceElement {
        return element as? KmpSourceElement ?: unwrapError(element, factoryName)
    }

    /**
     * Reports that the strategy got a source element of another parse tree,
     * similarly to `FirSyntaxComponent.unwrapError`.
     */
    private fun unwrapError(actualSourceElement: AbstractKtSourceElement, diagnosticName: String?): Nothing {
        errorWithAttachment(
            "A KMP positioning strategy can't process ${actualSourceElement::class.simpleName}" +
                    (diagnosticName?.let { " of the diagnostic $it" } ?: "") + ". " +
                    "The session's parse tree kind must match the raw FIR builder that produced its sources."
        ) {
            if (actualSourceElement is KtSourceElement) {
                withSourceEntry("source", actualSourceElement)
                withEntry("sourceKind", actualSourceElement.kind::class.simpleName)
            }
        }
    }

    protected fun LightSyntaxTree.markDefault(node: LightNode, startOffset: Int, endOffset: Int): List<TextRange> {
        return when (getType(node)) {
            KotlinSyntaxElementTypes.OBJECT_LITERAL -> {
                val objectDeclaration = findFirstDescendant(node) { it == KotlinSyntaxElementTypes.OBJECT_DECLARATION }!!
                val objectKeyword = objectKeyword(objectDeclaration)!!
                val supertypeList = supertypesList(objectDeclaration)
                markRange(objectKeyword, supertypeList ?: objectKeyword, startOffset, endOffset, node)
            }
            KotlinSyntaxElementTypes.OBJECT_DECLARATION -> {
                val objectKeyword = objectKeyword(node)!!
                markRange(
                    from = objectKeyword,
                    to = nameIdentifier(node) ?: objectKeyword,
                    startOffset, endOffset, node
                )
            }
            KotlinSyntaxElementTypes.CONSTRUCTOR_DELEGATION_CALL -> {
                markSecondaryConstructorDelegationCall(node, startOffset, endOffset)
            }
            else -> {
                markElement(node, startOffset, endOffset)
            }
        }
    }

    protected fun LightSyntaxTree.markSecondaryConstructorDelegationCall(
        node: LightNode,
        startOffset: Int,
        endOffset: Int
    ): List<TextRange> {
        return when (getType(node)) {
            KotlinSyntaxElementTypes.SECONDARY_CONSTRUCTOR -> {
                val valueParameterList = valueParameterList(node)
                if (valueParameterList != null) {
                    markRange(
                        constructorKeyword(node)!!,
                        getChildren(valueParameterList).lastOrNull() ?: valueParameterList,
                        startOffset, endOffset, node
                    )
                } else {
                    markElement(node, startOffset, endOffset)
                }
            }
            KotlinSyntaxElementTypes.CONSTRUCTOR_DELEGATION_CALL -> {
                val delegationReference = findChildByType(node, KotlinSyntaxElementTypes.CONSTRUCTOR_DELEGATION_REFERENCE)
                if (delegationReference != null && getChildren(delegationReference).firstOrNull() == null) {
                    val constructor = findParentOfType(node, KotlinSyntaxElementTypes.SECONDARY_CONSTRUCTOR)!!
                    val valueParameterList = valueParameterList(constructor)
                    if (valueParameterList != null) {
                        markRange(
                            constructorKeyword(constructor)!!,
                            getChildren(valueParameterList).lastOrNull() ?: valueParameterList,
                            startOffset, endOffset, node
                        )
                    } else {
                        markElement(constructor, startOffset, endOffset, node)
                    }
                } else {
                    markElement(delegationReference ?: node, startOffset, endOffset, node)
                }
            }
            else -> error("unexpected element $node")
        }
    }

    protected fun LightSyntaxTree.markNameIdentifier(
        originalNode: LightNode,
        startOffset: Int,
        endOffset: Int,
        nameOnly: Boolean
    ): List<TextRange> {
        val nameIdentifier = nameIdentifier(originalNode)
        return when {
            nameIdentifier != null -> {
                if (!nameOnly && getType(originalNode).let { it == KotlinSyntaxElementTypes.CLASS || it == KotlinSyntaxElementTypes.OBJECT_DECLARATION }) {
                    val startElement = findStartingNodeForDeclarationName(originalNode)
                    markRange(startElement, nameIdentifier, startOffset, endOffset, originalNode)
                } else {
                    markElement(nameIdentifier, startOffset, endOffset, originalNode)
                }
            }
            getType(originalNode) == KotlinSyntaxElementTypes.FUN -> {
                markDeclarationSignature(originalNode, startOffset, endOffset)
            }
            else -> markDefault(originalNode, startOffset, endOffset)
        }
    }

    protected fun LightSyntaxTree.markDeclarationSignature(node: LightNode, startOffset: Int, endOffset: Int): List<TextRange> {
        fun receiverTypeReference(): LightNode? {
            return getChildren(node).firstOrNull {
                val tokenType = getType(it)
                if (tokenType == KotlinSyntaxElementTypes.COLON || tokenType == KotlinSyntaxElementTypes.LPAR) return null
                tokenType == KotlinSyntaxElementTypes.TYPE_REFERENCE
            }
        }

        return when (val nodeType = getType(node)) {
            KotlinSyntaxElementTypes.PRIMARY_CONSTRUCTOR, KotlinSyntaxElementTypes.SECONDARY_CONSTRUCTOR -> {
                val begin = constructorKeyword(node) ?: valueParameterList(node)
                ?: return markElement(node, startOffset, endOffset)
                val end = valueParameterList(node) ?: constructorKeyword(node)
                ?: return markElement(node, startOffset, endOffset)
                markRange(begin, end, startOffset, endOffset, node)
            }
            KotlinSyntaxElementTypes.FUN, KotlinSyntaxElementTypes.FUNCTION_LITERAL -> {
                val endOfSignatureElement =
                    typeReference(node)
                        ?: valueParameterList(node)
                        ?: nameIdentifier(node)
                        ?: node
                val startElement = if (nodeType == KotlinSyntaxElementTypes.FUNCTION_LITERAL) {
                    receiverTypeReference()
                        ?: valueParameterList(node)
                        ?: node
                } else node
                markRange(startElement, endOfSignatureElement, startOffset, endOffset, node)
            }
            KotlinSyntaxElementTypes.PROPERTY -> {
                val endOfSignatureElement = typeReference(node) ?: nameIdentifier(node) ?: node
                markRange(node, endOfSignatureElement, startOffset, endOffset, node)
            }
            KotlinSyntaxElementTypes.PROPERTY_ACCESSOR -> {
                val endOfSignatureElement =
                    typeReference(node)
                        ?: valueParameterList(node)
                        ?: accessorNamePlaceholder(node)

                markRange(node, endOfSignatureElement, startOffset, endOffset, node)
            }
            KotlinSyntaxElementTypes.CLASS -> {
                val nameAsDeclaration = nameIdentifier(node)
                    ?: return markElement(node, startOffset, endOffset)
                val primaryConstructorParameterList =
                    findChildByType(node, KotlinSyntaxElementTypes.PRIMARY_CONSTRUCTOR)?.let { constructor ->
                        valueParameterList(constructor)
                    } ?: return markElement(nameAsDeclaration, startOffset, endOffset, node)
                markRange(nameAsDeclaration, primaryConstructorParameterList, startOffset, endOffset, node)
            }
            KotlinSyntaxElementTypes.OBJECT_DECLARATION -> {
                markNameIdentifier(node, startOffset, endOffset, nameOnly = false)
            }
            KotlinSyntaxElementTypes.CLASS_INITIALIZER -> {
                markElement(findChildByType(node, KotlinSyntaxElementTypes.INIT_KEYWORD)!!, startOffset, endOffset, node)
            }
            else -> {
                markElement(node, startOffset, endOffset)
            }
        }
    }

    protected fun LightSyntaxTree.markOperator(node: LightNode, startOffset: Int, endOffset: Int): List<TextRange> {
        return markElement(operationReference(node) ?: node, startOffset, endOffset, node)
    }

    internal class Modifier(private val modifierIds: SyntaxIdSet) : KmpPositioningStrategy() {
        constructor(vararg modifierId: SyntaxId) : this(SyntaxIdSet.of(*modifierId))

        override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
            val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
            return tree.markModifier(node, startOffset, endOffset, modifierIds)
        }
    }

    internal class ChildOrSelf(private val childType: SyntaxElementType) : KmpPositioningStrategy() {
        override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
            val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
            return tree.markElement(tree.findChildByType(node, childType) ?: node, startOffset, endOffset, node)
        }
    }

    protected fun LightSyntaxTree.markModifier(
        node: LightNode,
        startOffset: Int,
        endOffset: Int,
        modifierIds: SyntaxIdSet
    ): List<TextRange> {
        markExplicitModifier(node, startOffset, endOffset, modifierIds, node)?.let {
            return it
        }

        nameIdentifier(node)?.let {
            return markElement(it, startOffset, endOffset, node)
        }

        return when (getType(node)) {
            KotlinSyntaxElementTypes.OBJECT_DECLARATION -> {
                markElement(objectKeyword(node)!!, startOffset, endOffset, node)
            }
            KotlinSyntaxElementTypes.PROPERTY_ACCESSOR -> {
                markElement(accessorNamePlaceholder(node), startOffset, endOffset, node)
            }
            else -> {
                markElement(node, startOffset, endOffset)
            }
        }
    }

    /** Marks a modifier from [modifierIds] in the modifier list of the [node], returns `null` if there is no such modifier. */
    protected fun LightSyntaxTree.markExplicitModifier(
        node: LightNode,
        startOffset: Int,
        endOffset: Int,
        modifierIds: SyntaxIdSet,
        originalNode: LightNode,
    ): List<TextRange>? {
        val modifierList = getModifierList(node) ?: return null
        val modifier = findChild(modifierList) { it.syntaxId in modifierIds } ?: return null
        return markElement(modifier, startOffset, endOffset, originalNode)
    }

    protected fun LightSyntaxTree.markReference(
        node: LightNode,
        startOffset: Int,
        endOffset: Int,
        locateReferencedName: Boolean
    ): List<TextRange> {
        val tokenType = getType(node)
        if (tokenType == KotlinSyntaxElementTypes.BINARY_EXPRESSION) {
            findFirstDescendant(node) { it.syntaxId in KotlinSyntaxIdSets.AUGMENTED_ASSIGNMENTS }?.let {
                return markElement(it, startOffset, endOffset, node)
            }
        }

        when {
            tokenType == KotlinSyntaxElementTypes.OBJECT_LITERAL -> {
                return markDefault(node, startOffset, endOffset)
            }
            tokenType == KotlinSyntaxElementTypes.BINARY_EXPRESSION && findFirstDescendant(
                node,
                followFunctions = false
            ) { it == KotlinSyntaxElementTypes.EQ } != null -> {
                // Look for reference in LHS of variable assignment.
                findFirstDescendantExpression(node)?.let {
                    return markElement(it, startOffset, endOffset, node)
                }
            }
            tokenType == KotlinSyntaxElementTypes.CALL_EXPRESSION || tokenType == KotlinSyntaxElementTypes.CONSTRUCTOR_DELEGATION_CALL -> {
                return markElement(referenceExpression(node, locateReferencedName) ?: node, startOffset, endOffset, node)
            }
            tokenType == KotlinSyntaxElementTypes.PROPERTY_DELEGATE -> {
                return markElement(findFirstDescendantExpression(node) ?: node, startOffset, endOffset, node)
            }
            tokenType == KotlinSyntaxElementTypes.CONSTRUCTOR_CALLEE && getTextLength(node) == 0 -> {
                val ggParent = getParent(node)?.let { getParent(it) }?.let { getParent(it) }
                if (ggParent?.let { getType(it) == KotlinSyntaxElementTypes.ENUM_ENTRY } == true) {
                    return markReference(ggParent, getStartOffset(ggParent), getEndOffset(ggParent), locateReferencedName)
                }
            }
            tokenType == KotlinSyntaxElementTypes.ANNOTATION_ENTRY || tokenType == KotlinSyntaxElementTypes.SUPER_TYPE_CALL_ENTRY -> {
                val constructorCallee = findFirstDescendant(node) { it == KotlinSyntaxElementTypes.CONSTRUCTOR_CALLEE }

                if (constructorCallee != null && getTextLength(constructorCallee) == 0) {
                    val grandParent = getParent(node)?.let { getParent(it) }
                    if (grandParent != null && getType(grandParent) == KotlinSyntaxElementTypes.ENUM_ENTRY) {
                        return markReference(grandParent, getStartOffset(grandParent), getEndOffset(grandParent), locateReferencedName)
                    }
                }

                return markElement(constructorCallee ?: node, startOffset, endOffset, node)
            }
            tokenType in NODE_TYPES_WITH_OPERATION -> {
                return markElement(operationReference(node) ?: node, startOffset, endOffset, node)
            }
            tokenType == KotlinSyntaxElementTypes.TYPE_REFERENCE -> {
                val nodeToMark =
                    findChildByType(node, KotlinSyntaxElementTypes.NULLABLE_TYPE)
                        ?.let { findChildByType(it, KotlinSyntaxElementTypes.USER_TYPE) }
                        ?: node
                return markElement(nodeToMark, startOffset, endOffset, node)
            }
            tokenType == KotlinSyntaxElementTypes.IMPORT_DIRECTIVE -> {
                val nodeToMark = findChild(node) { it.syntaxId in KotlinSyntaxIdSets.INSIDE_DIRECTIVE_EXPRESSIONS } ?: node
                return markElement(nodeToMark, startOffset, endOffset, node)
            }
            tokenType == KotlinSyntaxElementTypes.CLASS || tokenType == KotlinSyntaxElementTypes.OBJECT_DECLARATION || tokenType == KotlinSyntaxElementTypes.ENUM_ENTRY -> {
                val nameIdentifier = nameIdentifier(node)
                if (nameIdentifier != null) {
                    val startElement = findStartingNodeForDeclarationName(node)
                    return markRange(startElement, nameIdentifier, startOffset, endOffset, node)
                }
            }
            tokenType == KotlinSyntaxElementTypes.DESTRUCTURING_DECLARATION_ENTRY -> {
                val nodeToMark = nameIdentifier(node) ?: node
                return markElement(nodeToMark, startOffset, endOffset, node)
            }
            tokenType != KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION &&
                    tokenType != KotlinSyntaxElementTypes.SAFE_ACCESS_EXPRESSION &&
                    tokenType != KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS_EXPRESSION &&
                    tokenType != KotlinSyntaxElementTypes.CALLABLE_REFERENCE_EXPRESSION -> {
                return markElement(node, startOffset, endOffset)
            }
        }
        val selector = selector(node)
        if (selector != null) {
            when (getType(selector)) {
                KotlinSyntaxElementTypes.REFERENCE_EXPRESSION ->
                    return markElement(selector, startOffset, endOffset, node)
                KotlinSyntaxElementTypes.CALL_EXPRESSION, KotlinSyntaxElementTypes.CONSTRUCTOR_DELEGATION_CALL, KotlinSyntaxElementTypes.SUPER_TYPE_CALL_ENTRY ->
                    return markElement(referenceExpression(selector, locateReferencedName) ?: selector, startOffset, endOffset, node)
            }
        }
        return markElement(node, startOffset, endOffset)
    }

    protected fun LightSyntaxTree.markSelectorByQualifier(node: LightNode, startOffset: Int, endOffset: Int): List<TextRange> {
        fun referencedTypeExpression(node: LightNode): LightNode? {
            return when (getType(node)) {
                KotlinSyntaxElementTypes.USER_TYPE -> findChildByType(node, KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
                    ?: findChildByType(node, KotlinSyntaxElementTypes.ENUM_ENTRY_SUPERCLASS_REFERENCE_EXPRESSION)
                KotlinSyntaxElementTypes.NULLABLE_TYPE -> findChild(node) { it.syntaxId in KotlinSyntaxIdSets.TYPE_ELEMENT_TYPES }
                    ?.let { referencedTypeExpression(it) }
                else -> null
            }
        }

        val tokenType = getType(node)
        if (tokenType == KotlinSyntaxElementTypes.BINARY_EXPRESSION &&
            findFirstDescendant(node) { it.syntaxId in KotlinSyntaxIdSets.ALL_ASSIGNMENTS } != null
        ) {
            findFirstDescendantExpression(node)?.let {
                return markSelectorByQualifier(it, getStartOffset(it), getEndOffset(it))
            }
        }
        if (tokenType.syntaxId in KotlinSyntaxIdSets.QUALIFIED_ACCESS) {
            val selector = selector(node)
            return markElement(selector ?: node, startOffset, endOffset, node)
        }
        if (tokenType == KotlinSyntaxElementTypes.IMPORT_DIRECTIVE) {
            collectDescendantsOfType(node, KotlinSyntaxElementTypes.REFERENCE_EXPRESSION).lastOrNull()?.let {
                return markSelectorByQualifier(it, getStartOffset(it), getEndOffset(it))
            }
        }
        if (tokenType == KotlinSyntaxElementTypes.TYPE_REFERENCE) {
            val typeElement = findChild(node) { it.syntaxId in KotlinSyntaxIdSets.TYPE_ELEMENT_TYPES }
            if (typeElement != null) {
                val referencedTypeExpression = referencedTypeExpression(typeElement)
                if (referencedTypeExpression != null) {
                    return markElement(referencedTypeExpression, startOffset, endOffset, node)
                }
            }
        }
        return markElement(node, startOffset, endOffset)
    }

    protected fun LightSyntaxTree.markSafeAccess(node: LightNode, startOffset: Int, endOffset: Int): List<TextRange> {
        val safeAccess = findChild(node) { it.syntaxId in KotlinSyntaxIdSets.ALL_SAFE_ACCESSES }
        return markElement(safeAccess ?: node, startOffset, endOffset, node)
    }

    protected fun LightSyntaxTree.markImportLastName(node: LightNode, startOffset: Int, endOffset: Int): List<TextRange> {
        val nodeToMark = when {
            getType(node) != KotlinSyntaxElementTypes.IMPORT_DIRECTIVE -> node
            else -> collectDescendantsOfType(node, KotlinSyntaxElementTypes.REFERENCE_EXPRESSION).lastOrNull() ?: node
        }
        return markElement(nodeToMark, startOffset, endOffset, node)
    }

    private fun LightSyntaxTree.findParentOfType(node: LightNode, type: SyntaxElementType): LightNode? {
        var parent = getParent(node)
        while (parent != null) {
            if (getType(parent) == type) return parent
            parent = getParent(parent)
        }
        return null
    }

    protected fun LightSyntaxTree.findFirstDescendantExpression(node: LightNode): LightNode? {
        return findFirstDescendant(node) { it.syntaxId.isExpression() }
    }

    /**
     * Finds the first descendant with the type matching the [predicate].
     * All the children of a node are checked before their descendants, as in the LightTree counterparts (`findDescendantByType`, etc.).
     */
    protected fun LightSyntaxTree.findFirstDescendant(
        node: LightNode,
        followFunctions: Boolean = true,
        predicate: (SyntaxElementType) -> Boolean,
    ): LightNode? {
        val children = getChildren(node)

        children.firstOrNull { predicate(getType(it)) }?.let { return it }

        for (child in children) {
            if (followFunctions || getType(child) != KotlinSyntaxElementTypes.FUN) {
                findFirstDescendant(child, followFunctions, predicate)?.let {
                    return it
                }
            }
        }

        return null
    }

    protected fun LightSyntaxTree.typeReference(node: LightNode): LightNode? {
        return getChildren(node).dropWhile { getType(it) != KotlinSyntaxElementTypes.COLON }.firstOrNull {
            getType(it) == KotlinSyntaxElementTypes.TYPE_REFERENCE
        }
    }

    protected fun LightSyntaxTree.referenceIfShort(node: LightNode): LightNode? {
        return when (getType(node)) {
            KotlinSyntaxElementTypes.CALLABLE_REFERENCE_EXPRESSION -> selector(node)?.let { referenceIfShort(it) }
            KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION,
            KotlinSyntaxElementTypes.SAFE_ACCESS_EXPRESSION,
            KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS_EXPRESSION,
                -> lastChildExpression(node)?.let { referenceIfShort(it) }
            KotlinSyntaxElementTypes.CALL_EXPRESSION -> referenceExpression(node, locateReferencedName = true)
            KotlinSyntaxElementTypes.ARRAY_ACCESS_EXPRESSION -> null
            KotlinSyntaxElementTypes.REFERENCE_EXPRESSION -> node
            KotlinSyntaxElementTypes.COLLECTION_LITERAL_EXPRESSION -> node
            KotlinSyntaxElementTypes.THIS_EXPRESSION -> node
            else -> null
        }
    }

    protected fun LightSyntaxTree.accessorNamePlaceholder(node: LightNode): LightNode =
        findChildByType(node, KotlinSyntaxElementTypes.GET_KEYWORD) ?: findChildByType(node, KotlinSyntaxElementTypes.SET_KEYWORD)!!

    protected fun LightSyntaxTree.isDeclaration(node: LightNode): Boolean {
        return when (getType(node)) {
            KotlinSyntaxElementTypes.PRIMARY_CONSTRUCTOR,
            KotlinSyntaxElementTypes.SECONDARY_CONSTRUCTOR,
            KotlinSyntaxElementTypes.FUN,
            KotlinSyntaxElementTypes.FUNCTION_LITERAL,
            KotlinSyntaxElementTypes.PROPERTY,
            KotlinSyntaxElementTypes.PROPERTY_ACCESSOR,
            KotlinSyntaxElementTypes.CLASS,
            KotlinSyntaxElementTypes.OBJECT_DECLARATION,
            KotlinSyntaxElementTypes.CLASS_INITIALIZER
                ->
                true
            else ->
                false
        }
    }

    protected fun LightSyntaxTree.findStartingNodeForDeclarationName(node: LightNode): LightNode =
        getModifierList(node)?.let { modifierList -> findChildByType(modifierList, KotlinSyntaxElementTypes.ENUM_MODIFIER) }
            ?: findChild(node) { it == KotlinSyntaxElementTypes.CLASS_KEYWORD || it == KotlinSyntaxElementTypes.OBJECT_KEYWORD }
            ?: node

    protected fun LightSyntaxTree.lastChildExpression(node: LightNode): LightNode? {
        return getChildren(node).lastOrNull { getType(it).syntaxId.isExpression() }
    }

    /**
     * @param locateReferencedName whether to remove any nested parentheses while locating the reference element. This is useful for diagnostics
     * on super and unresolved references. For example, with the following, only the part inside the parentheses should be highlighted.
     *
     * ```
     * fun foo() {
     *   (super)()
     *    ^^^^^
     *   (random123)()
     *    ^^^^^^^^^
     * }
     * ```
     */
    protected fun LightSyntaxTree.referenceExpression(node: LightNode, locateReferencedName: Boolean): LightNode? {
        var expressionOrParenthesized = getChildren(node).firstOrNull { child ->
            getType(child).let { it.syntaxId.isExpression() || it == KotlinSyntaxElementTypes.PARENTHESIZED }
        }
        while (locateReferencedName && expressionOrParenthesized != null && getType(expressionOrParenthesized) == KotlinSyntaxElementTypes.PARENTHESIZED) {
            expressionOrParenthesized = referenceExpression(expressionOrParenthesized, locateReferencedName = true)
        }
        return expressionOrParenthesized
    }

    protected fun LightSyntaxTree.parameterDefaultValue(node: LightNode): LightNode? {
        // p : T = v
        return getChildren(node).lastOrNull()?.takeIf {
            val tokenType = getType(it)
            tokenType != KotlinSyntaxElementTypes.TYPE_REFERENCE && tokenType != KotlinSyntaxElementTypes.COLON
        }
    }

    protected fun LightSyntaxTree.valOrVarKeyword(node: LightNode): LightNode? =
        findChild(node) { it in KotlinSyntaxElementTypes.VAL_VAR }

    protected fun LightSyntaxTree.typeParametersList(node: LightNode): LightNode? =
        findChildByType(node, KotlinSyntaxElementTypes.TYPE_PARAMETER_LIST)

    protected fun LightSyntaxTree.objectKeyword(node: LightNode): LightNode? =
        findChildByType(node, KotlinSyntaxElementTypes.OBJECT_KEYWORD)

    protected fun LightSyntaxTree.supertypesList(node: LightNode): LightNode? =
        findChildByType(node, KotlinSyntaxElementTypes.SUPER_TYPE_LIST)

    protected fun LightSyntaxTree.valueParameterList(node: LightNode): LightNode? =
        findChildByType(node, KotlinSyntaxElementTypes.VALUE_PARAMETER_LIST)

    protected fun LightSyntaxTree.constructorKeyword(node: LightNode): LightNode? =
        findChildByType(node, KotlinSyntaxElementTypes.CONSTRUCTOR_KEYWORD)

    protected fun LightSyntaxTree.operationReference(node: LightNode): LightNode? =
        findChildByType(node, KotlinSyntaxElementTypes.OPERATION_REFERENCE)

    protected fun LightSyntaxTree.markElement(
        node: LightNode,
        startOffset: Int,
        endOffset: Int,
        originalNode: LightNode = node,
    ): List<TextRange> = markRange(node, node, startOffset, endOffset, originalNode)

    protected fun LightSyntaxTree.markRange(
        from: LightNode,
        to: LightNode,
        startOffset: Int,
        endOffset: Int,
        originalNode: LightNode
    ): List<TextRange> {
        return listOf(markSingleElement(from, to, startOffset, endOffset, originalNode))
    }

    protected fun LightSyntaxTree.markSingleElement(
        from: LightNode,
        to: LightNode,
        startOffset: Int,
        endOffset: Int,
        originalNode: LightNode
    ): TextRange {
        val betterFrom = nonFillerFirstChildOrSelf(from)
        val betterTo = nonFillerLastChildOrSelf(to)
        val startDelta = getStartOffset(betterFrom) - getStartOffset(originalNode)
        val endDelta = getEndOffset(betterTo) - getEndOffset(originalNode)
        return TextRange(startDelta + startOffset, endDelta + endOffset)
    }

    private fun LightSyntaxTree.nonFillerFirstChildOrSelf(node: LightNode): LightNode =
        getChildren(node).firstOrNull { !isFiller(it) } ?: node

    protected fun LightSyntaxTree.nonFillerLastChildOrSelf(node: LightNode): LightNode =
        getChildren(node).lastOrNull { !isFiller(it) } ?: node

    protected fun LightSyntaxTree.isFiller(node: LightNode): Boolean =
        getType(node).syntaxId in KotlinSyntaxIdSets.WHITE_SPACE_OR_COMMENT_BIT_SET

    protected fun LightSyntaxTree.hasSyntaxErrors(node: LightNode): Boolean {
        if (getType(node) == KotlinSyntaxElementTypes.ERROR_ELEMENT) return true

        val children = getChildren(node)
        return children.lastOrNull {
            val tokenType = getType(it)
            tokenType !in KotlinSyntaxElementTypes.SINGLE_VALUE_TOKENS && tokenType !in DOC_AND_COMMENT_TOKENS
        }?.let { hasSyntaxErrors(it) } == true
    }

    private companion object {
        val NODE_TYPES_WITH_OPERATION = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.IS_EXPRESSION,
            KotlinSyntaxElementTypes.BINARY_WITH_TYPE,
            KotlinSyntaxElementTypes.BINARY_EXPRESSION,
            KotlinSyntaxElementTypes.POSTFIX_EXPRESSION,
            KotlinSyntaxElementTypes.PREFIX_EXPRESSION,
            KotlinSyntaxElementTypes.WHEN_CONDITION_IN_RANGE
        )

        val DOC_AND_COMMENT_TOKENS = syntaxElementTypeSetOf(
            KotlinSyntaxElementTypes.WHITE_SPACE,
            KotlinSyntaxElementTypes.IDENTIFIER,
            KotlinSyntaxElementTypes.EOL_COMMENT,
            KotlinSyntaxElementTypes.BLOCK_COMMENT,
            KotlinSyntaxElementTypes.SHEBANG_COMMENT,
            KotlinSyntaxElementTypes.DOC_COMMENT
        )
    }
}
