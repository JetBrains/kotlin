/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(KtImplementationDetail::class)

package org.jetbrains.kotlin.psi

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.stubs.StubElement
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.stubs.KotlinBackingFieldStub

/**
 * Represents an explicit backing field declaration for a property.
 *
 * ### Example:
 *
 * ```kotlin
 * var counter: Int = 0
 *     field = 0
 * //  ^_______^
 * ```
 *
 * Note: this class is not intended to be extended and is marked `open` solely for backward compatibility.
 */
@SubclassOptInRequired(KtImplementationDetail::class)
open class KtBackingField : KtDeclarationStub<StubElement<KtBackingField>>, KtModifierListOwner, KtDeclarationWithInitializer,
    KtDeclarationWithReturnType {
    @KtImplementationDetail
    constructor(node: ASTNode) : super(node)

    @KtImplementationDetail
    constructor(stub: KotlinBackingFieldStub) : super(stub, KtNodeTypes.BACKING_FIELD)

    @KtImplementationDetail
    protected override fun getKotlinGreenStub(): KotlinBackingFieldStub? = greenStub as KotlinBackingFieldStub?

    override fun <R, D> accept(visitor: KtVisitor<R, D>, data: D): R =
        visitor.visitBackingField(this, data)

    /**
     * The `=` token preceding the initializer, or `null` if the backing field has no initializer.
     */
    open val equalsToken: PsiElement?
        get() = findChildByType(KtTokens.EQ)

    override fun getTypeReference(): KtTypeReference? =
        getStubOrPsiChild(KtNodeTypes.TYPE_REFERENCE, KtTypeReference::class.java)

    /**
     * The `field` keyword that stands in for the declaration's name, or the element itself if the keyword is absent.
     */
    open val namePlaceholder: PsiElement
        get() = fieldKeyword ?: node.psi

    override fun getInitializer(): KtExpression? {
        val stub = kotlinGreenStub
        if (stub != null && !stub.hasInitializer) {
            return null
        }

        return PsiTreeUtil.getNextSiblingOfType(equalsToken, KtExpression::class.java)
    }

    override fun hasInitializer(): Boolean {
        kotlinGreenStub?.let {
            return it.hasInitializer
        }

        return getInitializer() != null
    }

    override fun getTextOffset(): Int =
        namePlaceholder.textRange.startOffset

    /**
     * The property this backing field belongs to.
     */
    val property: KtProperty
        get() = parent as KtProperty

    /**
     * The `field` keyword introducing this backing field declaration, or `null` if it is absent in incomplete code.
     */
    open val fieldKeyword: PsiElement?
        get() = findChildByType(KtTokens.FIELD_KEYWORD)

    @Suppress("unused")
    @Deprecated(
        message = "Use typeReference instead",
        replaceWith = ReplaceWith("typeReference"),
        level = DeprecationLevel.HIDDEN,
    )
    open val returnTypeReference: KtTypeReference?
        get() = typeReference
}
