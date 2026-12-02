/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.diagnostics

import com.intellij.openapi.util.TextRange
import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds.*
import org.jetbrains.kotlin.fir.syntax.KmpSourceElement
import org.jetbrains.kotlin.fir.syntax.KmpTreeUtils.collectDescendantsOfType
import org.jetbrains.kotlin.fir.syntax.KmpTreeUtils.getAssignmentLhsIfUnwrappable
import org.jetbrains.kotlin.fir.syntax.KmpTreeUtils.getModifierList
import org.jetbrains.kotlin.fir.syntax.KmpTreeUtils.nameIdentifier
import org.jetbrains.kotlin.fir.syntax.KmpTreeUtils.selector
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.syntaxId
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree
import org.jetbrains.kotlin.syntax.KotlinSyntaxIdSets
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds
import org.jetbrains.kotlin.syntax.SyntaxIdSet
import org.jetbrains.kotlin.syntax.isExpression
import org.jetbrains.kotlin.utils.addToStdlib.runIf

/**
 * The KMP parse tree implementations of all [PositioningStrategyKinds], registered in the order of their declaration there
 * (it's checked by `KmpPositioningStrategiesRegistrationTest`).
 */
object KmpPositioningStrategies : PositioningStrategyRegistry<KmpPositioningStrategy>() {
    private fun register(kind: PositioningStrategyKind, strategy: KmpPositioningStrategy) {
        strategy.registerAs(kind)
    }

    init {
        register(DEFAULT, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markDefault(node, startOffset, endOffset)
            }
        })

        register(SYNTAX_ERROR, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markDefault(node, startOffset, endOffset)
            }
        })

        register(VAL_OR_VAR_NODE, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val target = tree.valOrVarKeyword(node) ?: node
                return tree.markElement(target, startOffset, endOffset, node)
            }
        })

        register(FUN_INTERFACE, object : KmpPositioningStrategy() {
            private val FUN_MODIFIER_SET = SyntaxIdSet.of(KotlinSyntaxTokenIds.FUN_MODIFIER)
            private val SUSPEND_OR_FUN_MODIFIER_SET =
                SyntaxIdSet.of(KotlinSyntaxTokenIds.SUSPEND_MODIFIER, KotlinSyntaxTokenIds.FUN_MODIFIER)

            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return when (tree.getType(node)) {
                    KotlinSyntaxElementTypes.CLASS -> tree.markModifier(node, startOffset, endOffset, FUN_MODIFIER_SET)
                    KotlinSyntaxElementTypes.PROPERTY -> tree.markElement(tree.valOrVarKeyword(node) ?: node, startOffset, endOffset, node)
                    KotlinSyntaxElementTypes.FUN -> {
                        val typeParametersList = tree.typeParametersList(node)
                        if (typeParametersList != null) {
                            tree.markElement(typeParametersList, startOffset, endOffset, node)
                        } else {
                            tree.markModifier(node, startOffset, endOffset, SUSPEND_OR_FUN_MODIFIER_SET)
                        }
                    }
                    else -> tree.markDefault(node, startOffset, endOffset)
                }
            }
        })

        register(COMPANION_OBJECT, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val target = tree.getModifierList(node)?.let {
                    tree.findChildByType(it, KotlinSyntaxElementTypes.COMPANION_MODIFIER)
                } ?: node
                return tree.markElement(target, startOffset, endOffset, node)
            }
        })

        register(SECONDARY_CONSTRUCTOR_DELEGATION_CALL, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markSecondaryConstructorDelegationCall(node, startOffset, endOffset)
            }
        })

        register(DECLARATION_RETURN_TYPE, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markElement(tree.getElementToMark(node), startOffset, endOffset, node)
            }

            @OptIn(DiagnosticLossRisk::class)
            override fun isValid(element: KtSourceElement): Boolean {
                val (node, tree) = element as KmpSourceElement
                val elementToMark = tree.getElementToMark(node)
                return !tree.hasSyntaxErrors(elementToMark)
            }

            private fun LightSyntaxTree.getElementToMark(node: LightNode): LightNode {
                val tokenType = getType(node)
                return when {
                    tokenType == KotlinSyntaxElementTypes.PROPERTY_ACCESSOR ->
                        typeReference(node) ?: accessorNamePlaceholder(node)
                    isDeclaration(node) || tokenType == KotlinSyntaxElementTypes.VALUE_PARAMETER ->
                        typeReference(node) ?: nameIdentifier(node) ?: node
                    else ->
                        node
                }
            }
        })

        register(CONTEXT_KEYWORD, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.findFirstDescendant(node) { it == KotlinSyntaxElementTypes.CONTEXT_PARAMETER_LIST }
                    ?.let { contextParameterList ->
                        tree.getChildren(contextParameterList).firstOrNull()?.let {
                            tree.markElement(it, startOffset, endOffset, node)
                        }
                    } ?: tree.markElement(node, startOffset, endOffset)
            }
        })

        register(DECLARATION_NAME, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return if (tree.getType(node) == KotlinSyntaxElementTypes.PROPERTY_ACCESSOR) {
                    tree.markElement(tree.accessorNamePlaceholder(node), startOffset, endOffset, node)
                } else {
                    tree.markNameIdentifier(node, startOffset, endOffset, nameOnly = false)
                }
            }
        })

        register(DECLARATION_NAME_ONLY, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markNameIdentifier(node, startOffset, endOffset, nameOnly = true)
            }
        })

        register(DECLARATION_SIGNATURE, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markDeclarationSignature(node, startOffset, endOffset)
            }
        })

        register(CALLABLE_DECLARATION_SIGNATURE_NO_MODIFIERS, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return when (tree.getType(node)) {
                    KotlinSyntaxElementTypes.FUN -> {
                        val startElement = tree.findChildByType(node, KotlinSyntaxElementTypes.FUN_MODIFIER) ?: node
                        val endOfSignatureElement =
                            tree.typeReference(node)
                                ?: tree.valueParameterList(node)
                                ?: tree.nameIdentifier(node)
                                ?: node
                        tree.markRange(startElement, endOfSignatureElement, startOffset, endOffset, node)
                    }
                    KotlinSyntaxElementTypes.PROPERTY -> {
                        val start = tree.valOrVarKeyword(node) ?: node
                        val endOfSignatureElement = tree.typeReference(node) ?: tree.nameIdentifier(node) ?: node
                        tree.markRange(start, endOfSignatureElement, startOffset, endOffset, node)
                    }
                    KotlinSyntaxElementTypes.PROPERTY_ACCESSOR -> {
                        val endOfSignatureElement =
                            tree.typeReference(node)
                                ?: tree.valueParameterList(node)
                                ?: tree.accessorNamePlaceholder(node)

                        tree.markRange(tree.accessorNamePlaceholder(node), endOfSignatureElement, startOffset, endOffset, node)
                    }
                    else -> {
                        tree.markDeclarationSignature(node, startOffset, endOffset)
                    }
                }
            }
        })

        register(DECLARATION_SIGNATURE_OR_DEFAULT, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return if (tree.isDeclaration(node)) {
                    tree.markDeclarationSignature(node, startOffset, endOffset)
                } else {
                    tree.markDefault(node, startOffset, endOffset)
                }
            }
        })

        register(VISIBILITY_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxIdSets.VISIBILITY_MODIFIERS))

        register(MODALITY_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxIdSets.MODALITY_MODIFIERS))

        register(ABSTRACT_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.ABSTRACT_MODIFIER))

        register(OPEN_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.OPEN_MODIFIER))

        register(OVERRIDE_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.OVERRIDE_MODIFIER))

        register(PRIVATE_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.PRIVATE_MODIFIER))

        register(LATEINIT_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.LATEINIT_MODIFIER))

        register(VARIANCE_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.IN_MODIFIER, KotlinSyntaxTokenIds.OUT_MODIFIER))

        register(CONST_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.CONST_MODIFIER))

        register(
            INLINE_OR_VALUE_MODIFIER,
            KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.INLINE_MODIFIER, KotlinSyntaxTokenIds.VALUE_MODIFIER)
        )

        register(VALUE_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.VALUE_MODIFIER))

        register(INNER_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.INNER_MODIFIER))

        register(FUN_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.FUN_MODIFIER))

        register(SUSPEND_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.SUSPEND_MODIFIER))

        register(DATA_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.DATA_MODIFIER))

        register(
            EXPECT_ACTUAL_MODIFIER,
            KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.EXPECT_MODIFIER, KotlinSyntaxTokenIds.ACTUAL_MODIFIER)
        )

        register(OBJECT_KEYWORD, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val objectKeyword = tree.objectKeyword(node)
                return if (objectKeyword != null) {
                    tree.markElement(objectKeyword, startOffset, endOffset, node)
                } else {
                    tree.markDefault(node, startOffset, endOffset)
                }
            }
        })

        register(OPERATOR, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markOperator(node, startOffset, endOffset)
            }
        })

        register(REFERENCE_OR_OPERATOR, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                if (tree.getType(node) == KotlinSyntaxElementTypes.BINARY_EXPRESSION) {
                    val lastChild = tree.lastChildExpression(node)
                    if (lastChild != null) {
                        tree.referenceIfShort(lastChild)?.let {
                            return tree.markElement(it, startOffset, endOffset, node)
                        }
                    }
                }
                return tree.markOperator(node, startOffset, endOffset)
            }
        })

        register(PARAMETER_DEFAULT_VALUE, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val defaultValueElement = tree.parameterDefaultValue(node) ?: node
                return tree.markElement(defaultValueElement, startOffset, endOffset, node)
            }
        })

        register(PARAMETERS_WITH_DEFAULT_VALUE, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()

                val valueParameters =
                    tree.valueParameterList(node)?.let { tree.getChildrenByType(it, KotlinSyntaxElementTypes.VALUE_PARAMETER) }.orEmpty()
                val newNodes = valueParameters.filter { tree.parameterDefaultValue(it) != null }.takeIf(List<*>::isNotEmpty)
                    ?: tree.valueParameterList(node)?.let(::listOf)
                    ?: tree.nameIdentifier(node)?.let(::listOf)
                    ?: listOf(node)
                return newNodes.flatMap { tree.markElement(it, startOffset, endOffset, node) }
            }
        })

        register(PARAMETER_VARARG_MODIFIER, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val modifier = tree.getModifierList(node)
                    ?.let { modifierList -> tree.findChildByType(modifierList, KotlinSyntaxElementTypes.VARARG_MODIFIER) }
                return tree.markElement(modifier ?: node, startOffset, endOffset, node)
            }
        })

        register(NAME_OF_NAMED_ARGUMENT, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.VALUE_ARGUMENT_NAME))

        register(VALUE_ARGUMENTS_LIST, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.VALUE_ARGUMENT_LIST))

        register(SUPERTYPES_LIST, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val target = tree.supertypesList(node) ?: node
                return tree.markElement(target, startOffset, endOffset, node)
            }
        })

        register(DOT_BY_QUALIFIED, object : KmpPositioningStrategy() {
            private val DOT_OR_SAFE_ACCESSES = KotlinSyntaxIdSets.ALL_SAFE_ACCESSES + KotlinSyntaxTokenIds.DOT

            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()

                fun dotOrSafeAccess(node: LightNode): LightNode? =
                    tree.findChild(node) { it.syntaxId in DOT_OR_SAFE_ACCESSES }

                val tokenType = tree.getType(node)
                if (tokenType == KotlinSyntaxElementTypes.BINARY_EXPRESSION &&
                    tree.findFirstDescendant(node) { it.syntaxId in KotlinSyntaxIdSets.ALL_ASSIGNMENTS } != null
                ) {
                    tree.findFirstDescendant(node) { it == KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION }?.let {
                        return tree.markElement(dotOrSafeAccess(it) ?: it, startOffset, endOffset, node)
                    }
                }
                if (tokenType.syntaxId in KotlinSyntaxIdSets.QUALIFIED_ACCESS) {
                    return tree.markElement(dotOrSafeAccess(node) ?: node, startOffset, endOffset, node)
                }
                // Fallback to mark the callee reference.
                return tree.markReference(node, startOffset, endOffset, locateReferencedName = false)
            }
        })

        register(SELECTOR_BY_QUALIFIED, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markSelectorByQualifier(node, startOffset, endOffset)
            }
        })

        register(REFERENCE_BY_QUALIFIED, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markReference(node, startOffset, endOffset, locateReferencedName = false)
            }
        })

        register(REFERENCED_NAME_BY_QUALIFIED, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markReference(node, startOffset, endOffset, locateReferencedName = true)
            }
        })

        register(RECEIVER_OF_DOT_QUALIFIED, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                if (tree.getType(node) == KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION) {
                    tree.findChild(node) { it.syntaxId.isExpression() }?.let {
                        return tree.markElement(it, startOffset, endOffset, node)
                    }
                }
                return tree.markElement(node, startOffset, endOffset)
            }
        })

        register(DEPRECATION, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return if (tree.getType(node) == KotlinSyntaxElementTypes.TYPE_REFERENCE) {
                    tree.markSelectorByQualifier(node, startOffset, endOffset)
                } else {
                    tree.markReference(node, startOffset, endOffset, locateReferencedName = true)
                }
            }
        })

        register(WHEN_EXPRESSION, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.WHEN_KEYWORD))

        register(WHEN_GUARD, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.WHEN_ENTRY_GUARD))

        register(IF_EXPRESSION, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.IF_KEYWORD))

        register(TRY_KEYWORD, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.TRY_KEYWORD))

        register(ELSE_ENTRY, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.ELSE_KEYWORD))

        register(ARRAY_ACCESS, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markElement(tree.findChildByType(node, KotlinSyntaxElementTypes.INDICES)!!, startOffset, endOffset, node)
            }
        })

        register(SAFE_ACCESS, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markSafeAccess(node, startOffset, endOffset)
            }
        })

        val operationToEnd = object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markRange(
                    tree.operationReference(node) ?: node,
                    tree.getChildren(node).lastOrNull() ?: node,
                    startOffset, endOffset, node
                )
            }
        }

        register(AS_TYPE, operationToEnd)

        register(USELESS_ELVIS, operationToEnd)

        register(USELESS_ELVIS_LEFT, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markRange(
                    tree.getChildren(node).firstOrNull() ?: node,
                    tree.operationReference(node) ?: node,
                    startOffset, endOffset, node
                )
            }
        })

        register(RETURN_WITH_LABEL, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val labelQualifier = tree.findChildByType(node, KotlinSyntaxElementTypes.LABEL_QUALIFIER)
                return if (labelQualifier != null) {
                    tree.markRange(node, labelQualifier, startOffset, endOffset, node)
                } else {
                    tree.markElement(
                        tree.findChildByType(node, KotlinSyntaxElementTypes.RETURN_KEYWORD) ?: node,
                        startOffset,
                        endOffset,
                        node
                    )
                }
            }
        })

        register(VARIABLE_INITIALIZER, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()

                val nodeToMark = tree.lastChildExpression(node)?.let { tree.referenceIfShort(it) }
                    ?: tree.findChildByType(node, KotlinSyntaxElementTypes.EQ)
                    ?: tree.nonFillerLastChildOrSelf(node)
                return tree.markElement(nodeToMark, startOffset, endOffset, node)
            }
        })

        register(WHOLE_ELEMENT, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markElement(node, startOffset, endOffset)
            }
        })

        register(LONG_LITERAL_SUFFIX, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return if (tree.getType(node) == KotlinSyntaxElementTypes.INTEGER_CONSTANT) {
                    listOf(TextRange.create(endOffset - 1, endOffset))
                } else {
                    tree.markElement(node, startOffset, endOffset)
                }
            }
        })

        register(REIFIED_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.REIFIED_MODIFIER))

        register(TYPE_PARAMETERS_LIST, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markElement(tree.typeParametersList(node) ?: node, startOffset, endOffset, node)
            }
        })

        register(FUNCTION_TYPE_RECEIVER, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val target = node.takeIf { tree.getType(it) == KotlinSyntaxElementTypes.VALUE_PARAMETER }
                    ?.let { tree.findChildByType(it, KotlinSyntaxElementTypes.TYPE_REFERENCE) }
                    ?.let { tree.getChildren(it).firstOrNull() }?.takeIf { tree.getType(it) == KotlinSyntaxElementTypes.FUNCTION_TYPE }
                    ?.let { tree.findChildByType(it, KotlinSyntaxElementTypes.FUNCTION_TYPE_RECEIVER) }
                    ?: node
                return tree.markElement(target, startOffset, endOffset, node)
            }
        })

        register(NAME_IDENTIFIER, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val nameIdentifier = tree.nameIdentifier(node)
                if (nameIdentifier != null) {
                    return tree.markElement(nameIdentifier, startOffset, endOffset, node)
                }
                return when (tree.getType(node)) {
                    KotlinSyntaxElementTypes.LABEL_QUALIFIER -> tree.markElement(node, startOffset, endOffset - 1)
                    KotlinSyntaxElementTypes.PACKAGE_DIRECTIVE -> tree.getChildren(node).lastOrNull()?.let {
                        tree.markElement(it, startOffset, endOffset, node)
                    }
                    else -> null
                } ?: tree.markDefault(node, startOffset, endOffset)
            }
        })

        register(REDUNDANT_NULLABLE, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                var current: LightNode? = node
                var lastQuest: LightNode? = null
                var prevQuest: LightNode? = null
                var quest: LightNode? = null
                while (current != null) {
                    val children = tree.getChildren(current)
                    current = children.firstOrNull()?.takeIf { tree.getType(it) == KotlinSyntaxElementTypes.NULLABLE_TYPE }
                    prevQuest = quest
                    quest = children.getOrNull(1)
                    if (lastQuest == null) {
                        lastQuest = quest
                    }
                }
                return tree.markRange(prevQuest ?: lastQuest ?: node, lastQuest ?: node, startOffset, endOffset, node)
            }
        })

        register(QUESTION_MARK_BY_TYPE, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val question = runIf(tree.getType(node) == KotlinSyntaxElementTypes.TYPE_REFERENCE) {
                    tree.findChildByType(node, KotlinSyntaxElementTypes.NULLABLE_TYPE)
                        ?.let { tree.findChildByType(it, KotlinSyntaxElementTypes.QUEST) }
                }
                return tree.markElement(question ?: node, startOffset, endOffset, node)
            }
        })

        register(ANNOTATION_USE_SITE, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.ANNOTATION_TARGET))

        register(IMPORT_LAST_NAME, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return tree.markImportLastName(node, startOffset, endOffset)
            }
        })

        register(IMPORT_LAST_BUT_ONE_NAME, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val references = tree.collectDescendantsOfType(node, KotlinSyntaxElementTypes.REFERENCE_EXPRESSION)
                val nodeToMark = references.getOrNull(references.size - 2) ?: node
                return tree.markElement(nodeToMark, startOffset, endOffset, node)
            }
        })

        register(SPREAD_OPERATOR, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.MUL))

        register(DECLARATION_WITH_BODY, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val blockNode =
                    if (tree.getType(node) != KotlinSyntaxElementTypes.BLOCK) tree.findChildByType(node, KotlinSyntaxElementTypes.BLOCK)
                    else node
                val bracket = tree.getChildren(blockNode ?: node).lastOrNull { tree.getType(it) == KotlinSyntaxElementTypes.RBRACE }
                return when {
                    bracket != null -> tree.markElement(bracket, startOffset, endOffset, node)
                    // The same fallback as in the LightTree strategy: mark the last symbol of a block without the closing brace
                    blockNode != null -> tree.markElement(blockNode, startOffset, endOffset, node).map(::lastSymbol)
                    else -> tree.markElement(node, startOffset, endOffset)
                }
            }

            private fun lastSymbol(range: TextRange): TextRange =
                if (range.isEmpty) range else TextRange.create(range.endOffset - 1, range.endOffset)
        })

        register(COMMAS, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return buildList {
                    for (child in tree.getChildren(node)) {
                        if (tree.getType(child) == KotlinSyntaxElementTypes.COMMA) {
                            add(tree.markSingleElement(child, child, startOffset, endOffset, node))
                        }
                    }
                }
            }

            @OptIn(DiagnosticLossRisk::class)
            override fun isValid(element: KtSourceElement): Boolean = true
        })

        register(UNREACHABLE_CODE, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()

                @Suppress("UNCHECKED_CAST")
                val (reachable = a, unreachable = b) =
                    diagnostic as KtDiagnosticWithParameters2<Set<KmpSourceElement>, Set<KmpSourceElement>>
                val reachableNodes = reachable.mapTo(mutableSetOf()) { it.node }
                val unreachableNodes = unreachable.mapTo(mutableSetOf()) { it.node }
                if (!tree.hasDescendantIn(node, reachableNodes)) {
                    return tree.markElement(node, startOffset, endOffset)
                }

                val nodes = buildList { tree.collectLeavesOrReachableDescendants(node, reachableNodes, unreachableNodes, this) }
                val isRemoved = tree.findReachableNodesWithMeaninglessSiblings(nodes, reachableNodes)

                // Unlike the LightTree, the KMP parse tree has no whitespace nodes, so the ranges of the adjacent nodes can't be merged
                // by their offsets. Instead, a single range is marked for every sequence of the nodes that go in a row.
                return buildList {
                    var index = 0
                    while (index < nodes.size) {
                        if (isRemoved[index]) {
                            index++
                            continue
                        }
                        val firstIndex = index
                        while (index < nodes.size && !isRemoved[index]) {
                            index++
                        }
                        add(tree.markSingleElement(nodes[firstIndex], nodes[index - 1], startOffset, endOffset, node))
                    }
                }.ifEmpty { tree.markElement(node, startOffset, endOffset) }
            }

            private fun LightSyntaxTree.hasDescendantIn(node: LightNode, nodes: Set<LightNode>): Boolean =
                getChildren(node).any { it in nodes || hasDescendantIn(it, nodes) }

            private fun LightSyntaxTree.collectLeavesOrReachableDescendants(
                node: LightNode,
                reachable: Set<LightNode>,
                unreachable: Set<LightNode>,
                result: MutableList<LightNode>,
            ) {
                for (child in getChildren(node)) {
                    val isReachable = child in reachable && !hasDescendantIn(child, unreachable)
                    if (isReachable || getChildren(child).isEmpty()) {
                        result.add(child)
                    } else {
                        collectLeavesOrReachableDescendants(child, reachable, unreachable, result)
                    }
                }
            }

            /** Returns the flags of the [nodes] that shouldn't be marked: the reachable ones and the fillers and commas around them. */
            private fun LightSyntaxTree.findReachableNodesWithMeaninglessSiblings(
                nodes: List<LightNode>,
                reachable: Set<LightNode>,
            ): BooleanArray {
                val isRemoved = BooleanArray(nodes.size)

                fun removeMeaninglessSiblings(nodeIndex: Int, direction: Int) {
                    var index = nodeIndex + direction
                    while (index in nodes.indices && nodes[index].let { isFiller(it) || getType(it) == KotlinSyntaxElementTypes.COMMA }) {
                        isRemoved[index] = true
                        index += direction
                    }
                }

                for ([index, node] in nodes.withIndex()) {
                    if (node in reachable) {
                        isRemoved[index] = true
                        removeMeaninglessSiblings(index, -1)
                        removeMeaninglessSiblings(index, 1)
                    }
                }
                return isRemoved
            }
        })

        register(ACTUAL_DECLARATION_NAME, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val nameIdentifier = tree.nameIdentifier(node)
                return if (nameIdentifier != null) {
                    tree.markElement(nameIdentifier, startOffset, endOffset, node)
                } else {
                    tree.markDefault(node, startOffset, endOffset)
                }
            }
        })

        register(LABEL, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val nodeToMark = tree.findChildByType(node, KotlinSyntaxElementTypes.LABEL_QUALIFIER) ?: node
                return tree.markElement(nodeToMark, startOffset, endOffset, node)
            }
        })

        register(NOT_SUPPORTED_IN_INLINE_MOST_RELEVANT, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val nodeToMark = when (tree.getType(node)) {
                    KotlinSyntaxElementTypes.CLASS ->
                        tree.findChildByType(node, KotlinSyntaxElementTypes.CLASS_KEYWORD)
                    KotlinSyntaxElementTypes.OBJECT_DECLARATION ->
                        tree.objectKeyword(node)
                    KotlinSyntaxElementTypes.FUN ->
                        tree.getModifierList(node)?.let { tree.findChildByType(it, KotlinSyntaxElementTypes.INLINE_MODIFIER) }
                            ?: tree.findChildByType(node, KotlinSyntaxElementTypes.FUN_MODIFIER)
                    else -> node
                }
                return tree.markElement(nodeToMark ?: node, startOffset, endOffset, node)
            }
        })

        register(
            INLINE_PARAMETER_MODIFIER,
            KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.NOINLINE_MODIFIER, KotlinSyntaxTokenIds.CROSSINLINE_MODIFIER)
        )

        register(INLINE_FUN_MODIFIER, object : KmpPositioningStrategy() {
            private val INLINE_MODIFIER_SET = SyntaxIdSet.of(KotlinSyntaxTokenIds.INLINE_MODIFIER)

            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()

                fun markAccessorModifier(accessorKeyword: SyntaxElementType): List<TextRange>? {
                    val accessor = tree.getChildren(node).firstOrNull {
                        tree.getType(it) == KotlinSyntaxElementTypes.PROPERTY_ACCESSOR && tree.hasChildOfType(it, accessorKeyword)
                    } ?: return null
                    return tree.markExplicitModifier(accessor, startOffset, endOffset, INLINE_MODIFIER_SET, node)
                }

                if (tree.getType(node) == KotlinSyntaxElementTypes.PROPERTY) {
                    (markAccessorModifier(KotlinSyntaxElementTypes.GET_KEYWORD)
                        ?: markAccessorModifier(KotlinSyntaxElementTypes.SET_KEYWORD))
                        ?.let { return it }
                }
                return tree.markModifier(node, startOffset, endOffset, INLINE_MODIFIER_SET)
            }
        })

        register(OPERATOR_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.OPERATOR_MODIFIER))

        register(INFIX_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.INFIX_MODIFIER))

        register(
            NON_FINAL_MODIFIER_OR_NAME, KmpPositioningStrategy.Modifier(
                KotlinSyntaxTokenIds.ABSTRACT_MODIFIER,
                KotlinSyntaxTokenIds.OPEN_MODIFIER,
                KotlinSyntaxTokenIds.SEALED_MODIFIER,
            )
        )

        register(ENUM_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.ENUM_MODIFIER))

        register(FIELD_KEYWORD, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val fieldKeyword = tree.findChildByType(node, KotlinSyntaxElementTypes.FIELD_KEYWORD)
                return if (fieldKeyword != null) {
                    tree.markElement(fieldKeyword, startOffset, endOffset, node)
                } else {
                    tree.markDefault(node, startOffset, endOffset)
                }
            }
        })

        register(TAILREC_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.TAILREC_MODIFIER))

        register(EXTERNAL_MODIFIER, KmpPositioningStrategy.Modifier(KotlinSyntaxTokenIds.EXTERNAL_MODIFIER))

        register(PROPERTY_DELEGATE, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.PROPERTY_DELEGATE))

        register(IMPORT_ALIAS, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val aliasIdentifier = tree.findChildByType(node, KotlinSyntaxElementTypes.IMPORT_ALIAS)?.let { tree.nameIdentifier(it) }
                return if (aliasIdentifier != null) {
                    tree.markElement(aliasIdentifier, startOffset, endOffset, node)
                } else {
                    tree.markImportLastName(node, startOffset, endOffset)
                }
            }
        })

        register(DECLARATION_START_TO_NAME, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val startNode = tree.firstNonCommentNonAnnotationLeaf(node) ?: node
                val nameIdentifier = tree.nameIdentifier(node)
                return if (nameIdentifier != null) {
                    tree.markRange(startNode, nameIdentifier, startOffset, endOffset, node)
                } else {
                    val endNode = when (tree.getType(node)) {
                        KotlinSyntaxElementTypes.PRIMARY_CONSTRUCTOR, KotlinSyntaxElementTypes.SECONDARY_CONSTRUCTOR -> tree.constructorKeyword(
                            node
                        )
                        KotlinSyntaxElementTypes.OBJECT_DECLARATION -> tree.objectKeyword(node)
                        else -> return tree.markDefault(node, startOffset, endOffset)
                    }
                    tree.markRange(startNode, endNode ?: node, startOffset, endOffset, node)
                }
            }

            private fun LightSyntaxTree.firstNonCommentNonAnnotationLeaf(node: LightNode): LightNode? {
                val children = getChildren(node)
                if (children.isEmpty()) {
                    // this is leaf
                    return node
                }

                for (child in children) {
                    if (getType(child).let { it !in KotlinSyntaxElementTypes.WHITE_SPACE_OR_COMMENT_BIT_SET && it != KotlinSyntaxElementTypes.ANNOTATION_ENTRY }) {
                        firstNonCommentNonAnnotationLeaf(child)?.let { return it }
                    }
                }
                return null
            }
        })

        register(DELEGATED_SUPERTYPE_BY_KEYWORD, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val byKeyword = tree.getParent(node)
                    ?.takeIf { tree.getType(it) == KotlinSyntaxElementTypes.DELEGATED_SUPER_TYPE_ENTRY }
                    ?.let { tree.findChildByType(it, KotlinSyntaxElementTypes.BY_KEYWORD) }
                return tree.markElement(byKeyword ?: node, startOffset, endOffset, node)
            }
        })

        register(PROPERTY_DELEGATE_BY_KEYWORD, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val byKeyword = tree.getParent(node)?.let { tree.findChildByType(it, KotlinSyntaxElementTypes.BY_KEYWORD) }
                return tree.markElement(byKeyword ?: node, startOffset, endOffset, node)
            }
        })

        register(CALL_ELEMENT_WITH_DOT, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                // Both strategies always mark a single range
                val callElementRange = tree.markSelectorByQualifier(node, startOffset, endOffset).single()
                val dotRange = tree.markSafeAccess(node, startOffset, endOffset).single()
                return listOf(TextRange(dotRange.startOffset, callElementRange.endOffset))
            }
        })

        register(TYPEALIAS_TYPE_REFERENCE, KmpPositioningStrategy.ChildOrSelf(KotlinSyntaxElementTypes.TYPE_REFERENCE))

        register(SUPERTYPE_INITIALIZED_IN_EXPECTED_CLASS_DIAGNOSTIC, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()

                fun getParentIfTypeIs(currentNode: LightNode, tokenType: SyntaxElementType): LightNode? {
                    return tree.getParent(currentNode)?.takeIf { tree.getType(it) == tokenType }
                }

                val nodeToMark = when (tree.getType(node)) {
                    KotlinSyntaxElementTypes.ENUM_ENTRY -> {
                        tree.findChildByType(node, KotlinSyntaxElementTypes.INITIALIZER_LIST) ?: node
                    }
                    KotlinSyntaxElementTypes.TYPE_REFERENCE -> {
                        val valueArgList = getParentIfTypeIs(node, KotlinSyntaxElementTypes.CONSTRUCTOR_CALLEE)?.let { constructorCallee ->
                            getParentIfTypeIs(constructorCallee, KotlinSyntaxElementTypes.SUPER_TYPE_CALL_ENTRY)?.let {
                                tree.findChildByType(it, KotlinSyntaxElementTypes.VALUE_ARGUMENT_LIST)
                            }
                        }
                        valueArgList ?: node
                    }
                    else -> node
                }
                return tree.markElement(nodeToMark, startOffset, endOffset, node)
            }
        })

        register(TYPE_ARGUMENT_LIST_OR_SELF, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val nodeToMark = tree.findChildByType(tree.selector(node) ?: node, KotlinSyntaxElementTypes.TYPE_ARGUMENT_LIST) ?: node
                return tree.markElement(nodeToMark, startOffset, endOffset, node)
            }
        })

        register(TYPE_ARGUMENT_LIST_OR_WITHOUT_RECEIVER, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val selector = tree.selector(node)
                val nodeToMark =
                    tree.findChildByType(selector ?: node, KotlinSyntaxElementTypes.TYPE_ARGUMENT_LIST) ?: selector ?: node
                return tree.markElement(nodeToMark, startOffset, endOffset, node)
            }
        })

        register(PACKAGE_DIRECTIVE_NAME_EXPRESSION, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                return if (tree.getType(node) == KotlinSyntaxElementTypes.PACKAGE_DIRECTIVE) {
                    val expression = tree.findChildByType(node, KotlinSyntaxElementTypes.DOT_QUALIFIED_EXPRESSION) ?: node
                    tree.markElement(expression, tree.getStartOffset(expression), tree.getEndOffset(expression))
                } else {
                    tree.markElement(node, startOffset, endOffset)
                }
            }
        })

        register(OUTERMOST_PARENTHESES_IN_ASSIGNMENT_LHS, object : KmpPositioningStrategy() {
            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val parenthesized = tree.getAssignmentLhsIfUnwrappable(node)
                return if (parenthesized != null) {
                    tree.markElement(parenthesized, tree.getStartOffset(parenthesized), tree.getEndOffset(parenthesized))
                } else {
                    tree.markElement(node, startOffset, endOffset)
                }
            }
        })

        register(DESTRUCTURING_DECLARATION_ENTRIES, object : KmpPositioningStrategy() {
            private val DESTRUCTURING_OPENING_BRACKETS =
                syntaxElementTypeSetOf(KotlinSyntaxElementTypes.LPAR, KotlinSyntaxElementTypes.LBRACKET)
            private val DESTRUCTURING_CLOSING_BRACKETS =
                syntaxElementTypeSetOf(KotlinSyntaxElementTypes.RPAR, KotlinSyntaxElementTypes.RBRACKET)

            override fun markDiagnostic(diagnostic: KtDiagnosticWithSource): List<TextRange> {
                val (node, tree, startOffset, endOffset) = diagnostic.unwrapSource()
                val opening = tree.findChild(node) { it in DESTRUCTURING_OPENING_BRACKETS }
                    ?: return tree.markElement(node, startOffset, endOffset)
                val closing = tree.findChild(node) { it in DESTRUCTURING_CLOSING_BRACKETS }
                    ?: tree.getChildren(node).lastOrNull { tree.getType(it) == KotlinSyntaxElementTypes.DESTRUCTURING_DECLARATION_ENTRY }
                    ?: opening
                return tree.markRange(opening, closing, startOffset, endOffset, node)
            }
        })
    }
}
