/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.stubs.StubElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.psi.psiUtil.getTrailingCommaByClosingElement
import org.jetbrains.kotlin.psi.renderer.KtStubPsiRenderer
import org.jetbrains.kotlin.psi.renderer.KtStubPsiRenderer.TypeReferencePosition
import org.jetbrains.kotlin.psi.stubs.KotlinPlaceHolderStub
import org.jetbrains.kotlin.psi.stubs.elements.KtTokenSets
import org.jetbrains.kotlin.resolution.KtResolvable

/**
 * Represents a type reference.
 *
 * ### Example:
 *
 * ```kotlin
 * val x: String = ""
 * //     ^____^
 * ```
 */
@OptIn(KtImplementationDetail::class)
class KtTypeReference : KtModifierListOwnerStub<StubElement<KtTypeReference>>,
    KtAnnotated, KtAnnotationsContainer, KtResolvable {

    @KtImplementationDetail
    constructor(node: ASTNode) : super(node)

    @OptIn(KtIdeApi::class)
    @KtImplementationDetail
    constructor(stub: KotlinPlaceHolderStub<KtTypeReference>) : super(stub, KtNodeTypes.TYPE_REFERENCE)

    override fun <R, D> accept(visitor: KtVisitor<R, D>, data: D): R {
        return visitor.visitTypeReference(this, data)
    }

    /**
     * `true` if this reference is the underscore placeholder type `_` (used, for example, in partially specified generic type arguments
     * where the rest is inferred).
     */
    val isPlaceholder: Boolean
        get() = ((typeElement as? KtUserType)?.referenceExpression as? KtNameReferenceExpression)?.isPlaceholder == true

    /**
     * The actual type syntax this reference wraps (for example, a [KtUserType] or a [KtFunctionType]), stripped of leading annotations and
     * modifiers, or `null` if it is absent in incomplete code.
     */
    val typeElement: KtTypeElement?
        get() = KtStubbedPsiUtil.getStubOrPsiChild(this, KtTokenSets.TYPE_ELEMENT_TYPES, KtTypeElement.ARRAY_FACTORY)

    /**
     * The context parameter list of an incomplete function type, or `null` if there is none.
     *
     * In valid code, the context parameter list belongs to the [KtFunctionType] (see [KtFunctionType.getContextParameterList]). When no
     * function type follows the list, the parser leaves the list directly under the type reference, and the [typeElement] (if any) is the
     * type after the list. In a nullable type like `(context(Int))?`, the list is under the [KtNullableType] instead
     * (see [KtNullableType.getDanglingContextParameterList]).
     *
     * ### Example:
     *
     * ```kotlin
     * val x: context(Int) String
     * //     ^__________^
     * ```
     */
    val danglingContextParameterList: KtContextParameterList?
        get() = getStubOrPsiChild(KtNodeTypes.CONTEXT_PARAMETER_LIST, KtContextParameterList::class.java)

    /**
     * The receiver of an incomplete function type, or `null` if there is none.
     *
     * In valid code, the receiver belongs to the [KtFunctionType] (see [KtFunctionType.getReceiver]). When no parameter list follows the
     * dot after the receiver type, the parser leaves the receiver directly under the type reference. In a nullable type like
     * `(context(Int) (String).)?`, the receiver is under the [KtNullableType] instead
     * (see [KtNullableType.getDanglingFunctionTypeReceiver]).
     *
     * ### Example:
     *
     * ```kotlin
     * val x: context(Int) (String).
     * //                  ^______^
     * ```
     */
    val danglingFunctionTypeReceiver: KtFunctionTypeReceiver?
        get() = getStubOrPsiChild(KtNodeTypes.FUNCTION_TYPE_RECEIVER, KtFunctionTypeReceiver::class.java)

    override fun getAnnotations(): List<KtAnnotation> {
        return modifierList?.annotations.orEmpty()
    }

    override fun getAnnotationEntries(): List<KtAnnotationEntry> {
        return modifierList?.annotationEntries.orEmpty()
    }

    /**
     * Returns `true` if this type reference is wrapped in parentheses (as in `(Int) -> String` written as `((Int)) -> String`, or a
     * parenthesized nullable function type).
     */
    @Suppress("unused") // Used in IntelliJ IDEA
    fun hasParentheses(): Boolean {
        return findChildByType<PsiElement>(KtTokens.LPAR) != null && findChildByType<PsiElement>(KtTokens.RPAR) != null
    }

    /**
     * Returns the short name of this type if it is a user type, as `C` for `a.b.C<T>`, or `null` otherwise, e.g., for a nullable type.
     *
     * The short name was the implicit label of a context receiver of this type, as in `this@Logger` for `context(Logger)`.
     */
    @Deprecated(
        message = "Use the short name of the user type instead: context receivers are parsed as context parameters without names.",
        replaceWith = ReplaceWith("(typeElement as? KtUserType)?.referencedName", "org.jetbrains.kotlin.psi.KtUserType"),
        level = DeprecationLevel.WARNING,
    )
    fun nameForReceiverLabel(): String? = (typeElement as? KtUserType)?.referencedName

    /**
     * Returns the text of the type.
     *
     * For a stub-based type reference, whose AST is not loaded, the text is computed without loading the AST and is normalized: it has
     * no annotations, comments, redundant parentheses or extra whitespace. The names are fully qualified for compiled code; source code
     * keeps them as written. Otherwise, the result is the [text] of the type reference.
     */
    @Suppress("unused") // Used in IntelliJ IDEA
    fun getTypeText(): String {
        return if (stub != null)
            qualifiedTypeRenderer.renderTypeReference(this, TypeReferencePosition.REGULAR)
        else
            getTextWithoutTrailingCommas()
    }

    private fun getTextWithoutTrailingCommas(): String {
        val typeText = text
        if (',' !in typeText) return typeText

        val trailingCommas = collectDescendantsOfType<PsiElement> {
            when (it.node.elementType) {
                KtTokens.RPAR, KtTokens.GT, KtTokens.RBRACKET -> true
                else -> false
            }
        }.mapNotNull(::getTrailingCommaByClosingElement)
        if (trailingCommas.isEmpty()) return typeText

        val startOffset = textRange.startOffset
        return StringBuilder(typeText).apply {
            for (comma in trailingCommas.asReversed()) {
                deleteCharAt(comma.textRange.startOffset - startOffset)
            }
        }.toString()
    }

    /**
     * Returns the text of the type with the short names of user types: for `() -> kotlin.Boolean`, the result is `() -> Boolean`.
     *
     * For a stub-based type reference, whose AST is not loaded, the text is computed without loading the AST and is normalized as in
     * [getTypeText]. Otherwise, the result is the [text] of the type reference, with the names as written.
     */
    fun getShortTypeText(): String {
        return if (stub != null)
            shortTypeRenderer.renderTypeReference(this, TypeReferencePosition.REGULAR)
        else
            getTextWithoutTrailingCommas()
    }

    companion object {
        /** A shared empty array, which can be reused to avoid unnecessary allocations. */
        @JvmField
        val EMPTY_ARRAY: Array<KtTypeReference> = emptyArray()

        private val qualifiedTypeRenderer = KtStubPsiRenderer(
            nameStyle = KtStubPsiRenderer.NameStyle.QUALIFIED,
            renderTypeAnnotations = false,
            decorator = null,
        )

        private val shortTypeRenderer = KtStubPsiRenderer(
            nameStyle = KtStubPsiRenderer.NameStyle.SHORT,
            renderTypeAnnotations = false,
            decorator = null,
        )
    }
}
