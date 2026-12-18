/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import com.intellij.platform.syntax.syntaxElementTypeSetOf
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.KtSourceElementKind
import org.jetbrains.kotlin.fir.builder.isUnderscore
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.syntaxId
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.syntax.KmpTreeUtils.collectDescendantsOfType
import org.jetbrains.kotlin.syntax.KmpTreeUtils.getAssignmentLhsIfUnwrappable
import org.jetbrains.kotlin.syntax.KmpTreeUtils.getModifierList
import org.jetbrains.kotlin.syntax.KmpTreeUtils.nameIdentifier
import org.jetbrains.kotlin.syntax.KmpTreeUtils.selector
import org.jetbrains.kotlin.utils.addToStdlib.runIf

/** Must not depend on the IntelliJ platform. */
object KmpSyntaxService : SyntaxService<KmpSourceElement>() {
    override fun KtSourceElement.unwrap(): KmpSourceElement {
        return this as? KmpSourceElement ?: unwrapError(this)
    }

    override val SyntaxId.name: String
        get() = KotlinSyntaxElementTypes.getElementType(this).toString()

    override fun KtSourceElement.forEachChildMatching(
        depth: Int,
        reverse: Boolean,
        isTargetType: SyntaxIdPredicate,
        processChild: (KmpSourceElement) -> Boolean,
    ) {
        val (node, tree) = unwrap()
        forEachChildMatching(
            node, depth, reverse, isTargetType,
            getSyntaxId = { tree.getType(it).syntaxId },
            getChildren = { tree.getChildren(it) },
        ) {
            processChild(KmpSourceElement(it, tree))
        }
    }

    override fun KtSourceElement.extractModifierList(): SourceModifierList? {
        val (node, tree, startOffset) = unwrap()
        val modifierListNode = tree.findChildByType(node, KotlinSyntaxElementTypes.MODIFIER_LIST) ?: return null
        // Keeps the 'padding' of the source element (if its offsets differ from the node's ones) in the modifier sources
        val offsetDelta = startOffset - tree.getStartOffset(node)
        val modifiers = mutableListOf<SourceModifier>()
        val annotationSources = mutableListOf<KtSourceElement>()
        for (node in tree.getChildren(modifierListNode)) {
            when (val tokenType = tree.getType(node)) {
                in KotlinSyntaxElementTypes.MODIFIERS -> modifiers += SourceModifier(
                    tokenType.syntaxId,
                    KmpSourceElement(
                        node,
                        tree,
                        startOffset = tree.getStartOffset(node) + offsetDelta,
                        endOffset = tree.getEndOffset(node) + offsetDelta,
                    ),
                )
                KotlinSyntaxElementTypes.ANNOTATION_ENTRY -> annotationSources += KmpSourceElement(node, tree)
            }
        }
        return SourceModifierList(modifiers, annotationSources)
    }

    /**
     * Invokes [process] for the modifier keywords of the element in source order until it returns `false`.
     */
    private inline fun KmpSourceElement.forEachModifierNode(process: (modifier: LightNode, tokenId: SyntaxId) -> Boolean) {
        val modifierListNode = tree.getModifierList(node) ?: return
        val children = tree.getChildren(modifierListNode)
        for (index in children.indices) {
            val child = children[index]
            val tokenType = tree.getType(child)
            if (tokenType in KotlinSyntaxElementTypes.MODIFIERS && !process(child, tokenType.syntaxId)) return
        }
    }

    private fun KmpSourceElement.modifierSource(modifier: LightNode): KmpSourceElement {
        // Keeps the 'padding' of the source element (if its offsets differ from the node's ones) in the modifier sources
        val offsetDelta = startOffset - tree.getStartOffset(node)
        return KmpSourceElement(
            modifier,
            tree,
            startOffset = tree.getStartOffset(modifier) + offsetDelta,
            endOffset = tree.getEndOffset(modifier) + offsetDelta,
        )
    }

    override fun KtSourceElement.hasExplicitModifier(tokenId: SyntaxId): Boolean {
        unwrap().forEachModifierNode { _, modifierId ->
            if (modifierId == tokenId) return true
            true
        }
        return false
    }

    override fun KtSourceElement.hasExplicitModifierMatching(isTargetModifier: SyntaxIdPredicate): Boolean {
        unwrap().forEachModifierNode { _, modifierId ->
            if (isTargetModifier.matches(modifierId)) return true
            true
        }
        return false
    }

    override fun KtSourceElement.findExplicitModifierSource(tokenId: SyntaxId): KmpSourceElement? {
        val source = unwrap()
        source.forEachModifierNode { modifier, modifierId ->
            if (modifierId == tokenId) return source.modifierSource(modifier)
            true
        }
        return null
    }

    override fun KtSourceElement.forEachExplicitModifier(process: SourceModifierProcessor<KmpSourceElement>) {
        val source = unwrap()
        source.forEachModifierNode { modifier, modifierId ->
            process.process(modifierId, source.modifierSource(modifier))
        }
    }

    override fun KtSourceElement.findContextParameterListSources(): List<KmpSourceElement> {
        val (node, tree) = unwrap()
        return tree.findChildByType(node, KotlinSyntaxElementTypes.MODIFIER_LIST)
            ?.let { tree.getChildrenByType(it, KotlinSyntaxElementTypes.CONTEXT_PARAMETER_LIST) }
            ?.map { KmpSourceElement(it, tree) }
            .orEmpty()
    }

    override fun KtSourceElement.findFunctionTypeContextParameterListSource(): KmpSourceElement? {
        val (node, tree) = unwrap()

        fun findContextParameterList(node: LightNode): LightNode? {
            return when (tree.getType(node)) {
                KotlinSyntaxElementTypes.TYPE_REFERENCE, KotlinSyntaxElementTypes.NULLABLE_TYPE ->
                    tree.findChild(node) { it.syntaxId in KotlinSyntaxIdSets.TYPE_ELEMENT_TYPES }
                        ?.let { findContextParameterList(it) }
                KotlinSyntaxElementTypes.FUNCTION_TYPE -> tree.findChildByType(node, KotlinSyntaxElementTypes.CONTEXT_PARAMETER_LIST)
                else -> null
            }
        }

        return findContextParameterList(node)?.let { KmpSourceElement(it, tree) }
    }

    override fun KtSourceElement.findDefaultValueSource(): KmpSourceElement? {
        val (node, tree, startOffset) = unwrap()
        val expressionNode = tree.findChild(node) { it.syntaxId.isExpression() } ?: return null
        // The lengths of the preceding children can't be summed up because the tree has no whitespace nodes.
        // The offset is relative to keep the 'padding' of the source element (if its offsets differ from the node's ones).
        val defaultValueOffset = startOffset + (tree.getStartOffset(expressionNode) - tree.getStartOffset(node))
        return KmpSourceElement(
            expressionNode,
            tree,
            startOffset = defaultValueOffset,
            endOffset = defaultValueOffset + tree.getTextLength(expressionNode),
        )
    }

    override fun KtSourceElement.findValOrVarKeywordSource(): KmpSourceElement? {
        val (node, tree) = unwrap()
        return tree.findChild(node) { it in KotlinSyntaxElementTypes.VAL_VAR }?.let { KmpSourceElement(it, tree) }
    }

    override fun KtSourceElement.findExplicitReceiverOfDotQualifiedSource(): KmpSourceElement? {
        val (node, tree) = unwrap()
        return runIf(tree.getType(node) == KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION) {
            tree.getChildren(node).firstOrNull()?.let { KmpSourceElement(it, tree) }
        }
    }

    override fun KtSourceElement.findSelectorOfQualifiedSource(): KmpSourceElement? {
        val (node, tree, startOffset, endOffset) = unwrap()
        val selector = tree.selector(node)
        return runIf(selector != null) {
            val startDelta = tree.getStartOffset(selector) - tree.getStartOffset(node)
            val endDelta = tree.getEndOffset(selector) - tree.getEndOffset(node)
            // The deltas are applied to the offsets of the source element, which can differ from the node's ones
            KmpSourceElement(selector, tree, startOffset + startDelta, endOffset + endDelta)
        }
    }

    override fun KtSourceElement.findParentSource(newKind: KtSourceElementKind): KmpSourceElement? {
        val (node, tree) = unwrap()
        return tree.getParent(node)?.let { KmpSourceElement(it, tree, kind = newKind) }
    }

    override fun KtSourceElement.findOperationReferenceSource(newKind: KtSourceElementKind): KmpSourceElement? {
        val (node, tree) = unwrap()
        return tree.findChildByType(node, KotlinSyntaxElementTypes.OPERATION_REFERENCE)?.let { KmpSourceElement(it, tree, kind = newKind) }
    }

    override fun KtSourceElement.hasUnwrappableAsAssignmentLhs(): Boolean {
        val (node, tree) = unwrap()
        return tree.getAssignmentLhsIfUnwrappable(node) != null
    }

    override fun KtSourceElement.findParameterNameSource(name: Name): KmpSourceElement? {
        val (node, tree) = unwrap()
        val identifierNode = tree.getChildren(node).firstOrNull {
            tree.getType(it) == KotlinSyntaxElementTypes.IDENTIFIER && tree.textEquals(it, name.identifier)
        } ?: return null
        return KmpSourceElement(
            identifierNode,
            tree,
            startOffset = tree.getStartOffset(identifierNode),
            endOffset = tree.getEndOffset(identifierNode)
        )
    }

    override fun KtSourceElement.getContainingStringTemplateEntriesCount(): Int? {
        val (node, tree) = unwrap()
        var parent = tree.getParent(node)
        while (parent != null) {
            if (tree.getType(parent) == KotlinSyntaxElementTypes.STRING_TEMPLATE) {
                // Only the entries are counted, the quotes and the interpolation prefix are tokens
                return tree.getChildren(parent).count { tree.isComposite(it) }
            }
            parent = tree.getParent(parent)
        }
        return null
    }

    override fun KtSourceElement.isTrailingLambdaOnNewLine(): Boolean {
        val (node, tree) = unwrap()

        fun getPreviousSibling(node: LightNode): LightNode? {
            val parent = tree.getParent(node) ?: return null
            val children = tree.getChildren(parent)
            val index = children.indexOf(node)
            return children.elementAtOrNull(index - 1)
        }

        var parent = tree.getParent(node) ?: return false
        if (tree.getType(parent) == KotlinSyntaxElementTypes.LABELED_EXPRESSION) {
            parent = tree.getParent(parent) ?: return false
        }
        if (tree.getType(parent) == KotlinSyntaxElementTypes.LAMBDA_ARGUMENT) {
            // Only trivia separates the lambda from the rest of the call, so the walk stops at the first preceding element.
            // The tree has no whitespace nodes, so the whitespaces are the gaps between the adjacent siblings.
            // The comments are siblings, that's why a line break inside a comment is not taken into account.
            val text = tree.source
            var current = parent
            while (true) {
                val prevSibling = getPreviousSibling(current)
                val gapStart = when {
                    prevSibling != null -> tree.getEndOffset(prevSibling)
                    else -> tree.getParent(current)?.let { tree.getStartOffset(it) } ?: return false
                }
                for (offset in gapStart until tree.getStartOffset(current)) {
                    if (text[offset] == '\n') return true
                }
                if (prevSibling == null || !tree.isToken(prevSibling)) break
                current = prevSibling
            }
        }

        return false
    }

    override fun KtSourceElement.isInConstructorCallee(): Boolean {
        val (node, tree) = unwrap()
        return tree.getParent(node)?.let { tree.getType(it) == KotlinSyntaxElementTypes.CONSTRUCTOR_CALLEE } == true
    }

    override fun KtSourceElement.isInTypeConstraint(): Boolean {
        val (node, tree) = unwrap()
        return generateSequence(tree.getParent(node)) { tree.getParent(it) }
            .find { tree.getType(it)
                    .let { tokenType -> tokenType == KotlinSyntaxElementTypes.TYPE_CONSTRAINT || tokenType == KotlinSyntaxElementTypes.TYPE_PARAMETER }
            }?.let { tree.getType(it) == KotlinSyntaxElementTypes.TYPE_CONSTRAINT } == true
    }

    override fun KtSourceElement.getRawIdentifier(): CharSequence? {
        val (node, tree) = unwrap()

        fun getRawIdentifierInternal(currentNode: LightNode): CharSequence? =
            when (tree.getType(currentNode)) {
                KotlinSyntaxElementTypes.REFERENCE_EXPRESSION,
                KotlinSyntaxElementTypes.IDENTIFIER -> tree.getText(currentNode)
                KotlinSyntaxElementTypes.TYPE_PROJECTION -> tree.getText(tree.getChildren(currentNode).last())
                KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION,
                KotlinSyntaxElementTypes.SAFE_ACCESS_EXPRESSION,
                KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS_EXPRESSION
                    -> getRawIdentifierInternal(tree.getChildren(currentNode).last())
                else -> null
            }

        return getRawIdentifierInternal(node)
    }

    override fun KtSourceElement.getRawName(): String? {
        val (node, tree) = unwrap()
        return tree.nameIdentifier(node)?.let { tree.getText(it).toString() }
    }

    override fun KtSourceElement.isRedundantNullable(): Boolean {
        val (node, tree) = unwrap()

        fun getNullableChild(currentNode: LightNode): LightNode? {
            val firstChild = tree.getChildren(currentNode).firstOrNull() ?: return null
            return runIf(tree.getType(firstChild) == KotlinSyntaxElementTypes.NULLABLE_TYPE) { firstChild }
        }

        val firstChild = getNullableChild(node) ?: return false
        return getNullableChild(firstChild) != null
    }

    override fun KtSourceElement.hasEnumEntryBody(): Boolean {
        val (node, tree) = unwrap()
        return tree.getChildren(node).any { tree.getType(it) == KotlinSyntaxElementTypes.CLASS_BODY }
    }

    override fun KtSourceElement.hasEnumEntryInitializer(): Boolean {
        val (node, tree) = unwrap()
        return tree.getChildren(node).any { tree.getType(it) == KotlinSyntaxElementTypes.INITIALIZER_LIST }
    }

    private val STATEMENT_OR_NODE_FOR_CONTROL_STRUCTURE_BODY_CONTAINER_SET = syntaxElementTypeSetOf(
        KotlinSyntaxElementTypes.BLOCK,
        KotlinSyntaxElementTypes.WHEN_ENTRY,
        KotlinSyntaxElementTypes.BODY,
        KotlinSyntaxElementTypes.ELSE,
        KotlinSyntaxElementTypes.THEN
    )

    override fun KtSourceElement.isAnnotatedBinaryExpressionStatement(): Boolean {
        val (node, tree) = unwrap()
        var current = node

        val firstChild = tree.getChildren(current).firstOrNull() ?: return false
        if (tree.getType(firstChild) != KotlinSyntaxElementTypes.ANNOTATED_EXPRESSION) return false

        var parent: LightNode = tree.getParent(current) ?: return false

        while (tree.getType(parent) == KotlinSyntaxElementTypes.BINARY_EXPRESSION) {
            if (tree.getChildren(parent).firstOrNull() != current) {
                return false
            }

            current = parent
            parent = tree.getParent(parent) ?: return false
        }

        return tree.getType(parent) in STATEMENT_OR_NODE_FOR_CONTROL_STRUCTURE_BODY_CONTAINER_SET
    }

    override fun KtSourceElement.findDelegatedSuperTypeEntrySource(): KmpSourceElement? {
        val (node, tree) = unwrap()
        val parent = tree.getParent(node) ?: return null
        return runIf(tree.getType(parent) == KotlinSyntaxElementTypes.DELEGATED_SUPER_TYPE_ENTRY) {
            KmpSourceElement(parent, tree)
        }
    }

    override fun KtSourceElement.forEachWhenConditionOperation(process: (expression: KmpSourceElement, operation: SyntaxId) -> Unit) {
        val (node, tree, startOffset) = unwrap()

        val offset = startOffset - tree.getStartOffset(node)
        for (entry in tree.getChildren(node)) {
            if (tree.getType(entry) != KotlinSyntaxElementTypes.WHEN_ENTRY) continue
            for (node in tree.getChildren(entry)) {
                val expression = when (tree.getType(node)) {
                    KotlinSyntaxElementTypes.WHEN_CONDITION_EXPRESSION -> tree.getChildren(node)
                        .firstOrNull { tree.getType(it).syntaxId.isExpression() }
                    KotlinSyntaxElementTypes.WHEN_CONDITION_IN_RANGE -> tree.getChildren(node)
                        .firstOrNull {
                            val type = tree.getType(it)
                            type != KotlinSyntaxElementTypes.OPERATION_REFERENCE && type.syntaxId.isExpression()
                        }
                    else -> null
                } ?: continue
                val operation: SyntaxId = when (tree.getType(expression)) {
                    KotlinSyntaxElementTypes.IS_EXPRESSION -> KotlinSyntaxNodeTypeIds.IS_EXPRESSION
                    KotlinSyntaxElementTypes.BINARY_EXPRESSION -> {
                        val operationReference = tree.getChildren(expression).first {
                            tree.getType(it) == KotlinSyntaxElementTypes.OPERATION_REFERENCE
                        }
                        val operationReferenceToken = tree.getChildren(operationReference).singleOrNull() ?: error(
                            "Expected a single child of an operation reference"
                        )
                        tree.getType(operationReferenceToken).syntaxId
                    }
                    else -> continue
                }
                process(
                    KmpSourceElement(
                        expression,
                        tree,
                        offset + tree.getStartOffset(expression),
                        offset + tree.getEndOffset(expression)
                    ),
                    operation
                )
            }
        }
    }

    override fun KtSourceElement.isChildOfForLoop(): Boolean {
        val (node, tree) = unwrap()
        return tree.getParent(node)?.let { tree.getType(it) == KotlinSyntaxElementTypes.FOR } ?: false
    }

    override fun KtSourceElement.getStartOffsetSkippingComments(): Int {
        val (node, tree, startOffset) = unwrap()

        val children = tree.getChildren(node)
        // The tree has no whitespace nodes, so only the comments are checked, and their lengths can't be summed up.
        // The whitespaces between and after them are skipped as well since the offset of the first other child is used.
        val firstNonComment = children.firstOrNull { tree.getType(it) !in KotlinSyntaxElementTypes.COMMENTS }
        val skippedEndOffset = when {
            firstNonComment != null -> tree.getStartOffset(firstNonComment)
            children.isEmpty() -> return startOffset
            else -> tree.getEndOffset(node)
        }
        // The offset is relative because the offsets of the source element can differ from the node's ones
        return startOffset + (skippedEndOffset - tree.getStartOffset(node))
    }

    override fun KtSourceElement.findUnderscoreTypeArgumentAnnotationSources(typeArgument: KtSourceElement): List<KmpSourceElement> {
        val (node, tree, startOffset) = unwrap()

        fun isUnderscoreInUserType(node: LightNode): Boolean {
            val typeReference = tree.findChildByType(node, KotlinSyntaxElementTypes.TYPE_REFERENCE) ?: return false
            val userType = tree.findChildByType(typeReference, KotlinSyntaxElementTypes.USER_TYPE) ?: return false
            return tree.getText(userType).isUnderscore
        }

        fun getAnnotations(node: LightNode): List<LightNode>? {
            val typeReference = tree.findChildByType(node, KotlinSyntaxElementTypes.TYPE_REFERENCE) ?: return null
            val modifiers = tree.getModifierList(typeReference) ?: return null
            return tree.collectDescendantsOfType(modifiers, KotlinSyntaxElementTypes.ANNOTATION_ENTRY)
        }

        val typeArgumentNode = typeArgument.unwrap().node

        if (!isUnderscoreInUserType(typeArgumentNode)) return emptyList()

        val annotations = getAnnotations(typeArgumentNode) ?: return emptyList()

        return annotations.map {
            // Keeps 'padding' of parent node in child node
            val offsetDelta = startOffset - tree.getStartOffset(node)
            KmpSourceElement(
                it,
                tree,
                startOffset = tree.getStartOffset(it) + offsetDelta,
                endOffset = tree.getEndOffset(it) + offsetDelta,
            )
        }
    }

    override fun KtSourceElement.findProhibitedLiteralPrefixSource(): KmpSourceElement? = null

    override fun KtSourceElement.findProhibitedLiteralSuffixSource(): KmpSourceElement? = null

    /**
     * A tree is built for a single file, so all its nodes (including the file node, which is the root) belong to that file.
     * The check relies on a file having exactly one tree, which holds as long as files are parsed eagerly.
     */
    override fun KtSourceElement.isInsideFile(fileSource: KtSourceElement): Boolean {
        return unwrap().tree === fileSource.unwrap().tree
    }

    override fun KtSourceElement.isKotlinSource(): Boolean = this is KmpSourceElement && tree.isKotlin // TODO: KT-92911
}
