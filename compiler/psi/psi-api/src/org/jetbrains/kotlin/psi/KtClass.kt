/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(KtIdeApi::class)

package org.jetbrains.kotlin.psi

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.stubs.KotlinClassStub

/**
 * Represents a class or interface declaration.
 *
 * ### Example:
 *
 * ```kotlin
 *    class Foo(val x: Int) {
 *        fun bar() {}
 *    }
 * // ^________________^
 * // The entire class
 * ```
 */
@SubclassOptInRequired(KtImplementationDetail::class)
open class KtClass : KtClassOrObject {
    private val classInterfaceTokenSet = TokenSet.create(KtTokens.CLASS_KEYWORD, KtTokens.INTERFACE_KEYWORD)

    @KtImplementationDetail
    constructor(node: ASTNode) : super(node)

    @KtImplementationDetail
    constructor(stub: KotlinClassStub) : super(stub, KtNodeTypes.CLASS)

    @KtImplementationDetail
    constructor(stub: KotlinClassStub, nodeType: IElementType) : super(stub, nodeType)

    override fun <R, D> accept(visitor: KtVisitor<R, D>, data: D): R {
        return visitor.visitClass(this, data)
    }

    private val _stub: KotlinClassStub?
        get() = greenStub as? KotlinClassStub

    /**
     * Returns the properties declared directly in this class body, in source order; empty if there are none.
     */
    fun getProperties(): List<KtProperty> = body?.properties.orEmpty()

    /**
     * Returns `true` if this declaration is an interface (declared with `interface`) rather than a class.
     */
    fun isInterface(): Boolean =
        _stub?.isInterface ?: (findChildByType<PsiElement>(KtTokens.INTERFACE_KEYWORD) != null)

    /**
     * Returns `true` if this declaration has the `enum` modifier.
     */
    fun isEnum(): Boolean = hasModifier(KtTokens.ENUM_KEYWORD)

    /**
     * Returns `true` if this declaration has the `sealed` modifier.
     */
    fun isSealed(): Boolean = hasModifier(KtTokens.SEALED_KEYWORD)

    /**
     * Returns `true` if this declaration has the `inner` modifier.
     */
    fun isInner(): Boolean = hasModifier(KtTokens.INNER_KEYWORD)

    /**
     * Returns `true` if this declaration has the `inline` modifier.
     */
    fun isInline(): Boolean = hasModifier(KtTokens.INLINE_KEYWORD)

    /**
     * Returns `true` if this declaration has the `value` modifier (that is, it declares a value class).
     */
    fun isValue(): Boolean = hasModifier(KtTokens.VALUE_KEYWORD)

    override fun getCompanionObjects(): List<KtObjectDeclaration> = body?.allCompanionObjects.orEmpty()

    /**
     * Returns the `class` or `interface` keyword introducing this declaration, or `null` if it is absent in incomplete code.
     */
    @Suppress("unused") // Used in IntelliJ IDEA
    fun getClassOrInterfaceKeyword(): PsiElement? = findChildByType(classInterfaceTokenSet)

    /**
     * Returns the `class` keyword, or `null` if this declaration is an interface or the keyword is absent.
     */
    fun getClassKeyword(): PsiElement? = findChildByType(KtTokens.CLASS_KEYWORD)

    /**
     * Returns the `fun` keyword of a functional (SAM) interface (`fun interface`), or `null` if this declaration is not a
     * functional interface.
     */
    @Suppress("unused") // Used in IntelliJ IDEA
    fun getFunKeyword(): PsiElement? = modifierList?.getModifier(KtTokens.FUN_KEYWORD)
}

@Deprecated(
    message = "Use getOrCreatePrimaryConstructor() instead",
    replaceWith = ReplaceWith(
        "this.getOrCreatePrimaryConstructor()",
        "org.jetbrains.kotlin.idea.base.psi.getOrCreatePrimaryConstructor",
    ),
    level = DeprecationLevel.HIDDEN,
)
fun KtClass.createPrimaryConstructorIfAbsent(): KtPrimaryConstructor =
    KtPsiMutationService.getInstance().getOrCreatePrimaryConstructor(this)

@Deprecated(
    message = "Use getOrCreatePrimaryConstructorParameterList() instead",
    replaceWith = ReplaceWith(
        "this.getOrCreatePrimaryConstructorParameterList()",
        "org.jetbrains.kotlin.idea.base.psi.getOrCreatePrimaryConstructorParameterList",
    ),
    level = DeprecationLevel.HIDDEN,
)
fun KtClass.createPrimaryConstructorParameterListIfAbsent(): KtParameterList =
    KtPsiMutationService.getInstance().getOrCreatePrimaryConstructorParameterList(this)
