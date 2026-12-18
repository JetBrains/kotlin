/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(KtImplementationDetail::class)

package org.jetbrains.kotlin.psi

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.stubs.StubElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.psiUtil.isLegacyContractPresentPsiCheck
import org.jetbrains.kotlin.psi.stubs.KotlinPropertyAccessorStub

/**
 * Represents a property getter or setter accessor.
 *
 * ### Example:
 *
 * ```kotlin
 * val x: Int
 *     get() = 2
 * //  ^_______^
 * ```
 *
 * Note: this class is not intended to be extended and is marked `open` solely for backward compatibility.
 */
@SubclassOptInRequired(KtImplementationDetail::class)
open class KtPropertyAccessor : KtDeclarationStub<StubElement<KtPropertyAccessor>>, KtDeclarationWithBody, KtModifierListOwner,
    KtDeclarationWithInitializer, KtDeclarationWithReturnType {
    @KtImplementationDetail
    constructor(node: ASTNode) : super(node)

    @OptIn(KtIdeApi::class)
    @KtImplementationDetail
    constructor(stub: KotlinPropertyAccessorStub) : super(stub, KtNodeTypes.PROPERTY_ACCESSOR)

    @OptIn(KtIdeApi::class)
    @KtImplementationDetail
    protected override fun getKotlinGreenStub(): KotlinPropertyAccessorStub? = greenStub as KotlinPropertyAccessorStub?

    override fun <R, D> accept(visitor: KtVisitor<R, D>, data: D): R =
        visitor.visitPropertyAccessor(this, data)

    /**
     * `true` if this accessor is a getter (`get`).
     */
    @OptIn(KtIdeApi::class)
    open val isGetter: Boolean
        get() {
            kotlinGreenStub?.let {
                return it.isGetter
            }
            return findChildByType<PsiElement>(KtTokens.GET_KEYWORD) != null
        }

    /**
     * `true` if this accessor is a setter (`set`).
     */
    @OptIn(KtIdeApi::class)
    open val isSetter: Boolean
        get() {
            kotlinGreenStub?.let {
                return !it.isGetter
            }
            return findChildByType<PsiElement>(KtTokens.SET_KEYWORD) != null
        }

    /**
     * The parenthesized parameter list of the accessor. It contains no parameters for a getter (`get()`), contains the value parameter for
     * a setter (`set(value)`), and is `null` when no parameter list is written (as in `private set`).
     */
    open val parameterList: KtParameterList?
        get() =
            getStubOrPsiChild(KtNodeTypes.VALUE_PARAMETER_LIST, KtParameterList::class.java)

    /**
     * The single parameter of a setter (the new value), or `null` for a getter or when it is absent.
     */
    open val parameter: KtParameter?
        get() = parameterList?.parameters?.firstOrNull()

    override fun getValueParameters(): List<KtParameter> =
        listOfNotNull(parameter)

    @OptIn(KtIdeApi::class)
    override fun getBodyExpression(): KtExpression? {
        val stub = kotlinGreenStub
        if (stub != null) {
            if (!stub.hasBody) return null

            expressionFromStub?.let { return it }
        }

        return findChildByClass(KtExpression::class.java)
    }

    @OptIn(KtIdeApi::class)
    override fun getBodyBlockExpression(): KtBlockExpression? {
        kotlinGreenStub?.let {
            if (!(it.hasNoExpressionBody && it.hasBody)) return null
        }

        return findChildByClass(KtExpression::class.java) as? KtBlockExpression
    }

    @OptIn(KtIdeApi::class)
    override fun hasBlockBody(): Boolean {
        kotlinGreenStub?.let {
            return it.hasNoExpressionBody
        }
        return equalsToken == null
    }

    @OptIn(KtIdeApi::class)
    override fun hasBody(): Boolean {
        kotlinGreenStub?.let {
            return it.hasBody
        }
        return getBodyExpression() != null
    }

    override fun getEqualsToken(): PsiElement? =
        findChildByType(KtTokens.EQ)

    override fun getContractDescription(): KtContractEffectList? =
        getStubOrPsiChild(KtNodeTypes.CONTRACT_EFFECT_LIST, KtContractEffectList::class.java)

    /** Always `true`: an accessor's return type is always known (it is the property's type). */
    override fun hasDeclaredReturnType(): Boolean = true

    override fun getTypeReference(): KtTypeReference? =
        getStubOrPsiChild(KtNodeTypes.TYPE_REFERENCE, KtTypeReference::class.java)

    /**
     * The `get` or `set` keyword, which stands in for the accessor's name (an accessor has no name of its own).
     */
    open val namePlaceholder: PsiElement
        get() = findChildByType(KtTokens.GET_KEYWORD) ?: findChildByType(KtTokens.SET_KEYWORD)!!

    // Without a block body, the body is the expression after '='
    override fun getInitializer(): KtExpression? =
        if (hasBlockBody()) null else bodyExpression

    override fun hasInitializer(): Boolean =
        !hasBlockBody() && hasBody()

    /**
     * The property this accessor belongs to.
     */
    open val property: KtProperty
        get() = parent as KtProperty

    override fun getTextOffset(): Int =
        namePlaceholder.textRange.startOffset

    @OptIn(KtImplementationDetail::class, KtIdeApi::class)
    override fun mayHaveContract(): Boolean {
        kotlinGreenStub?.let {
            return it.mayHaveContract
        }
        return isLegacyContractPresentPsiCheck()
    }

    @Suppress("unused")
    @Deprecated(
        message = "Use typeReference instead",
        replaceWith = ReplaceWith("typeReference"),
        level = DeprecationLevel.HIDDEN,
    )
    open val returnTypeReference: KtTypeReference?
        get() = typeReference

    @Suppress("unused")
    @Deprecated(
        message = "use `parameterList?.leftParenthesis`",
        replaceWith = ReplaceWith("parameterList?.leftParenthesis"),
        level = DeprecationLevel.HIDDEN,
    )
    open val leftParenthesis: PsiElement?
        get() = parameterList?.leftParenthesis

    @Suppress("unused")
    @Deprecated(
        message = "use `parameterList?.rightParenthesis`",
        replaceWith = ReplaceWith("parameterList?.rightParenthesis"),
        level = DeprecationLevel.HIDDEN,
    )
    open val rightParenthesis: PsiElement?
        get() = parameterList?.rightParenthesis

    companion object {
        /** A shared empty array, which can be reused to avoid unnecessary allocations. */
        @JvmField
        val EMPTY_ARRAY: Array<KtPropertyAccessor> = emptyArray()
    }
}
