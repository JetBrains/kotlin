/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import com.intellij.lang.LighterASTNode
import com.intellij.lang.LighterASTTokenNode
import com.intellij.lang.PsiBuilder
import com.intellij.openapi.util.Ref
import com.intellij.psi.TokenType
import com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.ElementTypeUtils.getOperationSymbol
import org.jetbrains.kotlin.KtLightSourceElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.KtNodeTypes.DOT_QUALIFIED_EXPRESSION
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.KtSourceElementKind
import org.jetbrains.kotlin.diagnostics.annotations
import org.jetbrains.kotlin.diagnostics.findChildByType
import org.jetbrains.kotlin.diagnostics.findChildrenByType
import org.jetbrains.kotlin.diagnostics.getAssignmentLhsIfUnwrappable
import org.jetbrains.kotlin.diagnostics.getChildrenArray
import org.jetbrains.kotlin.diagnostics.isExpression
import org.jetbrains.kotlin.diagnostics.nameIdentifier
import org.jetbrains.kotlin.diagnostics.selector
import org.jetbrains.kotlin.diagnostics.userType
import org.jetbrains.kotlin.diagnostics.valOrVarKeyword
import org.jetbrains.kotlin.idea.KotlinLanguage
import org.jetbrains.kotlin.lexer.KtModifierKeywordToken
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.stubs.elements.KtTokenSets
import org.jetbrains.kotlin.toKtLightSourceElement
import org.jetbrains.kotlin.util.getChildren
import org.jetbrains.kotlin.util.getPreviousSibling
import org.jetbrains.kotlin.utils.addToStdlib.runIf

object LightTreeSyntaxService : SyntaxService<KtLightSourceElement>() {
    override fun KtSourceElement.unwrap(): KtLightSourceElement {
        return this as? KtLightSourceElement ?: unwrapError(this@unwrap)
    }

    override val SyntaxId.name: String
        get() {
            @OptIn(KtImplementationDetail::class)
            return elementType().toString()
        }

    override fun KtSourceElement.forEachChildMatching(
        depth: Int,
        reverse: Boolean,
        isTargetType: SyntaxIdPredicate,
        processChild: (KtLightSourceElement) -> Boolean,
    ) {
        val source = unwrap()
        val tree = source.treeStructure
        forEachChildMatching(
            source.lighterASTNode, depth, reverse, isTargetType,
            getSyntaxId = { @OptIn(KtImplementationDetail::class) it.tokenType.syntaxId() },
            getChildren = { it.getChildren(tree) },
        ) {
            processChild(it.toKtLightSourceElement(tree))
        }
    }

    override fun KtSourceElement.extractModifierList(): SourceModifierList? {
        val source = unwrap()
        val tree = source.treeStructure
        val modifierListNode = source.lighterASTNode.getChildren(tree).find { it.tokenType == KtNodeTypes.MODIFIER_LIST }
            ?: return null
        // Keeps the 'padding' of the source element (if its offsets differ from the node's ones) in the modifier sources
        val offsetDelta = source.startOffset - source.lighterASTNode.startOffset
        val modifiers = mutableListOf<SourceModifier>()
        val annotationSources = mutableListOf<KtSourceElement>()
        for (node in modifierListNode.getChildren(tree)) {
            when (val tokenType = node.tokenType) {
                is KtModifierKeywordToken -> modifiers += SourceModifier(
                    tokenType.tokenId,
                    node.toKtLightSourceElement(
                        tree,
                        startOffset = node.startOffset + offsetDelta,
                        endOffset = node.endOffset + offsetDelta,
                    ),
                )
                KtNodeTypes.ANNOTATION_ENTRY -> annotationSources += node.toKtLightSourceElement(tree)
            }
        }
        return SourceModifierList(modifiers, annotationSources)
    }

    /**
     * Invokes [process] for the modifier keywords of the element in source order until it returns `false`.
     */
    private inline fun KtLightSourceElement.forEachModifierNode(process: (modifier: LighterASTNode, tokenId: SyntaxId) -> Boolean) {
        val modifierListNode = treeStructure.findChildByType(lighterASTNode, KtNodeTypes.MODIFIER_LIST) ?: return
        for (child in modifierListNode.getChildren(treeStructure)) {
            val tokenType = child.tokenType
            if (tokenType is KtModifierKeywordToken && !process(child, tokenType.tokenId)) return
        }
    }

    private fun KtLightSourceElement.modifierSource(modifier: LighterASTNode): KtLightSourceElement {
        // Keeps the 'padding' of the source element (if its offsets differ from the node's ones) in the modifier sources
        val offsetDelta = startOffset - lighterASTNode.startOffset
        return modifier.toKtLightSourceElement(
            treeStructure,
            startOffset = modifier.startOffset + offsetDelta,
            endOffset = modifier.endOffset + offsetDelta,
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

    override fun KtSourceElement.findExplicitModifierSource(tokenId: SyntaxId): KtLightSourceElement? {
        val source = unwrap()
        source.forEachModifierNode { modifier, modifierId ->
            if (modifierId == tokenId) return source.modifierSource(modifier)
            true
        }
        return null
    }

    override fun KtSourceElement.forEachExplicitModifier(process: SourceModifierProcessor<KtLightSourceElement>) {
        val source = unwrap()
        source.forEachModifierNode { modifier, modifierId ->
            process.process(modifierId, source.modifierSource(modifier))
        }
    }

    override fun KtSourceElement.findContextParameterListSources(): List<KtLightSourceElement> {
        val source = unwrap()
        val tree = source.treeStructure
        return tree.findChildByType(source.lighterASTNode, KtNodeTypes.MODIFIER_LIST)
            ?.let { tree.findChildrenByType(it, KtNodeTypes.CONTEXT_PARAMETER_LIST) }
            ?.map { it.toKtLightSourceElement(tree) }
            .orEmpty()
    }

    override fun KtSourceElement.findFunctionTypeContextParameterListSource(): KtLightSourceElement? {
        fun LighterASTNode.findContextParameterList(tree: FlyweightCapableTreeStructure<LighterASTNode>): LighterASTNode? {
            return when (tokenType) {
                KtNodeTypes.TYPE_REFERENCE, KtNodeTypes.NULLABLE_TYPE ->
                    tree.findChildByType(this, KtTokenSets.TYPE_ELEMENT_TYPES)?.findContextParameterList(tree)
                KtNodeTypes.FUNCTION_TYPE -> tree.findChildByType(this, KtNodeTypes.CONTEXT_PARAMETER_LIST)
                else -> null
            }
        }

        val source = unwrap()
        val tree = source.treeStructure
        return source.lighterASTNode.findContextParameterList(tree)?.toKtLightSourceElement(tree)
    }

    override fun KtSourceElement.findDefaultValueSource(): KtLightSourceElement? {
        val source = unwrap()
        val tree = source.treeStructure
        var defaultValueOffset = source.startOffset

        for (node in source.lighterASTNode.getChildren(tree)) {
            if (node.isExpression()) {
                return node.toKtLightSourceElement(
                    tree,
                    startOffset = defaultValueOffset,
                    endOffset = defaultValueOffset + node.textLength,
                )
            }
            defaultValueOffset += node.endOffset - node.startOffset
        }
        return null
    }

    override fun KtSourceElement.findValOrVarKeywordSource(): KtLightSourceElement? {
        val source = unwrap()
        val tree = source.treeStructure
        return tree.valOrVarKeyword(source.lighterASTNode)?.toKtLightSourceElement(tree)
    }

    override fun KtSourceElement.findExplicitReceiverOfDotQualifiedSource(): KtLightSourceElement? {
        val source = unwrap()
        val tree = source.treeStructure
        return when {
            source.lighterASTNode.tokenType == DOT_QUALIFIED_EXPRESSION -> source.lighterASTNode.getChildren(tree).firstOrNull()
            else -> null
        }?.toKtLightSourceElement(tree)
    }

    override fun KtSourceElement.findSelectorOfQualifiedSource(): KtLightSourceElement? {
        val source = unwrap()
        val tree = source.treeStructure
        val selector = tree.selector(source.lighterASTNode)
        return runIf(selector != null) {
            val startDelta = tree.getStartOffset(selector) - tree.getStartOffset(source.lighterASTNode)
            val endDelta = tree.getEndOffset(selector) - tree.getEndOffset(source.lighterASTNode)
            KtLightSourceElement(
                selector, source.startOffset + startDelta, source.endOffset + endDelta, tree
            )
        }
    }

    override fun KtSourceElement.findParentSource(newKind: KtSourceElementKind): KtLightSourceElement? {
        val source = unwrap()
        val tree = source.treeStructure
        return tree.getParent(source.lighterASTNode)?.toKtLightSourceElement(tree, newKind)
    }

    override fun KtSourceElement.findOperationReferenceSource(newKind: KtSourceElementKind): KtLightSourceElement? {
        val source = unwrap()
        val tree = source.treeStructure
        return tree.findChildByType(source.lighterASTNode, KtNodeTypes.OPERATION_REFERENCE)?.toKtLightSourceElement(tree, newKind)
    }

    override fun KtSourceElement.hasUnwrappableAsAssignmentLhs(): Boolean {
        val source = unwrap()
        return source.lighterASTNode.getAssignmentLhsIfUnwrappable(source.treeStructure) != null
    }

    override fun KtSourceElement.findParameterNameSource(name: Name): KtLightSourceElement? {
        val source = unwrap()
        val tree = source.treeStructure
        val node = source.lighterASTNode.getChildren(tree).find {
            it.tokenType == KtTokens.IDENTIFIER && tree.toString(it) == name.identifier
        } ?: return null
        return node.toKtLightSourceElement(tree, startOffset = node.startOffset, endOffset = node.endOffset)
    }

    override fun KtSourceElement.getContainingStringTemplateEntriesCount(): Int? {
        val source = unwrap()
        val tree = source.treeStructure
        var parent = tree.getParent(source.lighterASTNode)
        while (parent != null) {
            if (parent.tokenType == KtNodeTypes.STRING_TEMPLATE) {
                return parent.getChildren(tree).count { it is PsiBuilder.Marker }
            }
            parent = tree.getParent(parent)
        }
        return null
    }

    override fun KtSourceElement.isTrailingLambdaOnNewLine(): Boolean {
        val source = unwrap()
        val tree = source.treeStructure
        var parent = tree.getParent(source.lighterASTNode) ?: return false
        if (parent.tokenType == KtNodeTypes.LABELED_EXPRESSION) {
            parent = tree.getParent(parent) ?: return false
        }
        if (parent.tokenType == KtNodeTypes.LAMBDA_ARGUMENT) {
            // Only trivia separates the lambda from the rest of the call, so the walk stops at the first preceding element
            var prevSibling = parent.getPreviousSibling(tree)
            while (prevSibling is LighterASTTokenNode) {
                if (prevSibling.tokenType == TokenType.WHITE_SPACE && prevSibling.text.contains("\n")) {
                    return true
                }
                prevSibling = prevSibling.getPreviousSibling(tree)
            }
        }
        return false
    }

    override fun KtSourceElement.isInConstructorCallee(): Boolean {
        val source = unwrap()
        return source.treeStructure.getParent(source.lighterASTNode)?.tokenType == KtNodeTypes.CONSTRUCTOR_CALLEE
    }

    override fun KtSourceElement.isInTypeConstraint(): Boolean {
        val source = unwrap()
        val tree = source.treeStructure
        return generateSequence(tree.getParent(source.lighterASTNode)) { tree.getParent(it) }
            .find { it.tokenType == KtNodeTypes.TYPE_CONSTRAINT || it.tokenType == KtNodeTypes.TYPE_PARAMETER }
            ?.tokenType == KtNodeTypes.TYPE_CONSTRAINT
    }

    override fun KtSourceElement.getRawIdentifier(): CharSequence? {
        val source = unwrap()
        return source.lighterASTNode.getRawIdentifier(source.treeStructure)
    }

    private fun LighterASTNode.getRawIdentifier(tree: FlyweightCapableTreeStructure<LighterASTNode>): CharSequence? =
        when (tokenType) {
            KtNodeTypes.REFERENCE_EXPRESSION, KtTokens.IDENTIFIER -> toString()
            KtNodeTypes.TYPE_PROJECTION -> getChildren(tree).last().toString()
            KtNodeTypes.DOT_QUALIFIED_EXPRESSION, KtNodeTypes.SAFE_ACCESS_EXPRESSION, KtNodeTypes.ERROR_SAFE_ACCESS_EXPRESSION ->
                getChildren(tree).last().getRawIdentifier(tree)
            else -> null
        }

    override fun KtSourceElement.getRawName(): String? {
        val source = unwrap()
        return source.treeStructure.nameIdentifier(source.lighterASTNode)?.toString()
    }

    override fun KtSourceElement.isRedundantNullable(): Boolean {
        val source = unwrap()
        val tree = source.treeStructure
        val ref = Ref<Array<LighterASTNode?>>()
        val firstChild = source.lighterASTNode.getNullableChild(tree, ref) ?: return false
        return firstChild.getNullableChild(tree, ref) != null
    }

    private fun LighterASTNode.getNullableChild(
        tree: FlyweightCapableTreeStructure<LighterASTNode>,
        ref: Ref<Array<LighterASTNode?>>,
    ): LighterASTNode? {
        tree.getChildren(this, ref)
        val firstChild = ref.get().firstOrNull() ?: return null
        return if (firstChild.tokenType != KtNodeTypes.NULLABLE_TYPE) null else firstChild
    }

    override fun KtSourceElement.hasEnumEntryBody(): Boolean {
        val source = unwrap()
        return source.lighterASTNode.getChildren(source.treeStructure).any { it.tokenType == KtNodeTypes.CLASS_BODY }
    }

    override fun KtSourceElement.hasEnumEntryInitializer(): Boolean {
        val source = unwrap()
        return source.lighterASTNode.getChildren(source.treeStructure).any { it.tokenType == KtNodeTypes.INITIALIZER_LIST }
    }

    override fun KtSourceElement.isAnnotatedBinaryExpressionStatement(): Boolean {
        val source = unwrap()
        val tree = source.treeStructure
        var current = source.lighterASTNode

        if (tree.getChildrenArray(current).firstOrNull()?.tokenType != KtNodeTypes.ANNOTATED_EXPRESSION) return false

        var parent: LighterASTNode? = tree.getParent(current)

        while (parent?.tokenType == KtNodeTypes.BINARY_EXPRESSION) {
            if (tree.getChildrenArray(parent).firstOrNull() != current) {
                return false
            }

            current = parent
            parent = tree.getParent(parent)
        }

        return parent?.isStatementContainer == true
    }

    private val LighterASTNode.isStatementContainer: Boolean
        get() = tokenType == KtNodeTypes.BLOCK
                || tokenType == KtNodeTypes.WHEN_ENTRY
                || isContainerNodeForControlStructureBody

    private val LighterASTNode.isContainerNodeForControlStructureBody: Boolean
        get() = tokenType == KtNodeTypes.BODY
                || tokenType == KtNodeTypes.ELSE
                || tokenType == KtNodeTypes.THEN

    override fun KtSourceElement.findDelegatedSuperTypeEntrySource(): KtLightSourceElement? {
        val source = unwrap()
        val tree = source.treeStructure
        val parent = tree.getParent(source.lighterASTNode) ?: return null
        return runIf(parent.tokenType == KtNodeTypes.DELEGATED_SUPER_TYPE_ENTRY) { parent.toKtLightSourceElement(tree) }
    }

    override fun KtSourceElement.forEachWhenConditionOperation(process: (expression: KtLightSourceElement, operation: SyntaxId) -> Unit) {
        val source = unwrap()
        val tree = source.treeStructure
        val offset = source.startOffset - source.lighterASTNode.startOffset
        for (entry in source.lighterASTNode.getChildren(tree)) {
            if (entry.tokenType != KtNodeTypes.WHEN_ENTRY) continue
            for (node in entry.getChildren(tree)) {
                val expression = when (node.tokenType) {
                    KtNodeTypes.WHEN_CONDITION_EXPRESSION -> node.getChildren(tree).firstOrNull { it.isExpression() }
                    KtNodeTypes.WHEN_CONDITION_IN_RANGE -> node.getChildren(tree)
                        .firstOrNull { it.tokenType != KtNodeTypes.OPERATION_REFERENCE && it.isExpression() }
                    else -> null
                } ?: continue
                val operation = when (expression.tokenType) {
                    KtNodeTypes.IS_EXPRESSION -> KotlinSyntaxNodeTypeIds.IS_EXPRESSION
                    KtNodeTypes.BINARY_EXPRESSION -> {
                        val operationReference = expression.getChildren(tree).first { it.tokenType == KtNodeTypes.OPERATION_REFERENCE }
                        @OptIn(KtImplementationDetail::class)
                        operationReference.getOperationSymbol(tree).syntaxId()
                    }
                    else -> continue
                }
                process(KtLightSourceElement(expression, offset + expression.startOffset, offset + expression.endOffset, tree), operation)
            }
        }
    }

    override fun KtSourceElement.isChildOfForLoop(): Boolean {
        val source = unwrap()
        return source.treeStructure.getParent(source.lighterASTNode)?.tokenType == KtNodeTypes.FOR
    }

    override fun KtSourceElement.getStartOffsetSkippingComments(): Int {
        val unwrap = unwrap()
        val children = unwrap.lighterASTNode.getChildren(unwrap.treeStructure)
        // The solution to find first non comment children will not work here. `treeStructure` can have different root
        // than original program. Because of that `startOffset` is relative and not in absolute value.
        val comments = children.takeWhile { it.tokenType in KtTokens.WHITE_SPACE_OR_COMMENT_BIT_SET }
        return unwrap.startOffset + comments.sumOf { it.textLength }
    }

    override fun KtSourceElement.findUnderscoreTypeArgumentAnnotationSources(typeArgument: KtSourceElement): List<KtLightSourceElement> {
        val source = unwrap()
        val tree = source.treeStructure
        val typeArgumentNode = typeArgument.unwrap().lighterASTNode
        if (!tree.userType(typeArgumentNode).toString().all { it == '_' }) return emptyList()
        val annotations = tree.annotations(typeArgumentNode) ?: return emptyList()
        return annotations.map {
            // Keeps 'padding' of parent node in child node
            val offsetDelta = source.startOffset - source.lighterASTNode.startOffset
            it.toKtLightSourceElement(
                source.treeStructure,
                startOffset = it.startOffset + offsetDelta,
                endOffset = it.endOffset + offsetDelta
            )
        }
    }

    /**
     * Always `null`: `KotlinLightParser.checkOrReportSyntaxErrors` already walks the whole tree in document order right after parsing
     * and reports the problem.
     */
    override fun KtSourceElement.findProhibitedLiteralPrefixSource(): KtLightSourceElement? = null

    /**
     * See [findProhibitedLiteralPrefixSource].
     */
    override fun KtSourceElement.findProhibitedLiteralSuffixSource(): KtLightSourceElement? = null

    override fun KtSourceElement.isInsideFile(fileSource: KtSourceElement): Boolean {
        val source = unwrap()
        val fileNode = fileSource.unwrap().lighterASTNode
        val tree = source.treeStructure
        return generateSequence(tree.getParent(source.lighterASTNode)) { tree.getParent(it) }.any { it == fileNode }
    }

    override fun KtSourceElement.isKotlinSource(): Boolean =
        this is KtLightSourceElement && treeStructure.root.tokenType.language == KotlinLanguage.INSTANCE // TODO: KT-92911
}
