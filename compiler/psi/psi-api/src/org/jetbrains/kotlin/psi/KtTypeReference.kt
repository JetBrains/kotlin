/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.lexer.KtTokens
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
class KtTypeReference : KtModifierListOwnerStub<KotlinPlaceHolderStub<KtTypeReference>>,
    KtAnnotated, KtAnnotationsContainer, KtResolvable {

    @KtImplementationDetail
    constructor(node: ASTNode) : super(node)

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
     * Returns fully qualified presentable text for the underlying type based on stubs when provided.
     * No decompilation happens if [KtTypeReference] represents compiled code.
     */
    @Suppress("unused") // Used in IntelliJ IDEA
    fun getTypeText(): String {
        return stub?.let { getTypeText(typeElement, ::getQualifiedName) } ?: text
    }

    /**
     * Returns short names presentable text, for `() -> kotlin.Boolean` result would be `() -> Boolean`
     * No decompilation happens if [KtTypeReference] represents compiled code.
     */
    fun getShortTypeText(): String {
        return stub?.let { getTypeText(typeElement) { it.referencedName } } ?: text
    }

    private fun getQualifiedName(userType: KtUserType): String? {
        val qualifier = userType.qualifier ?: return userType.referencedName
        return getQualifiedName(qualifier) + "." + userType.referencedName
    }

    @OptIn(KtExperimentalApi::class)
    private fun getTypeText(typeElement: KtTypeElement?, nameFunction: (KtUserType) -> String?): String? {
        return when (typeElement) {
            is KtUserType -> buildString {
                append(nameFunction(typeElement))
                val args = typeElement.typeArguments
                if (args.isNotEmpty()) {
                    append(args.joinToString(", ", "<", ">") {
                        val projection = when (it.projectionKind) {
                            KtProjectionKind.IN -> "in "
                            KtProjectionKind.OUT -> "out "
                            KtProjectionKind.STAR -> "*"
                            KtProjectionKind.NONE -> ""
                        }
                        projection + (getTypeText(it.typeReference?.typeElement, nameFunction) ?: "")
                    })
                }
            }
            is KtFunctionType -> buildString {
                // `suspend` belongs to the type reference or the nullable type of this function type
                if ((typeElement.parent as? KtModifierListOwner)?.hasModifier(KtTokens.SUSPEND_KEYWORD) == true) {
                    append("suspend ")
                }
                val contextParameters = typeElement.contextParameterList?.contextParameters.orEmpty()
                if (contextParameters.isNotEmpty()) {
                    append(contextParameters.joinToString(", ", "context(", ")") { param ->
                        getTypeText(param.typeReference?.typeElement, nameFunction).orEmpty()
                    })
                }
                typeElement.receiverTypeReference?.let {
                    // Unlike a union component, a receiver needs parentheses around a definitely non-null type too
                    val receiver = it.typeElement
                    val receiverText = getParenthesizedTypeText(receiver, nameFunction)
                    append(if (receiver is KtIntersectionType) "($receiverText)" else receiverText)
                    append(".")
                }
                append(typeElement.parameters.joinToString(", ", "(", ")") { param ->
                    param.name?.let { "$it: " }.orEmpty() + getTypeText(param.typeReference?.typeElement, nameFunction).orEmpty()
                })
                typeElement.returnTypeReference?.let { returnType ->
                    append(" -> ")
                    append(getTypeText(returnType.typeElement, nameFunction))
                }
            }
            is KtIntersectionType -> getTypeText(
                typeElement.getLeftTypeRef()?.typeElement,
                nameFunction
            ) + " & " + getTypeText(typeElement.getRightTypeRef()?.typeElement, nameFunction)
            is KtUnionType -> typeElement.types.joinToString(" | ") { getParenthesizedTypeText(it.typeElement, nameFunction) }
            is KtNullableType -> getParenthesizedTypeText(typeElement.innerType, nameFunction) + "?"
            is KtDynamicType -> "dynamic"
            null -> null
            else -> error("Unsupported type $typeElement")
        }
    }

    @OptIn(KtExperimentalApi::class)
    private fun getParenthesizedTypeText(typeElement: KtTypeElement?, nameFunction: (KtUserType) -> String?): String {
        val text = getTypeText(typeElement, nameFunction).orEmpty()
        return if (typeElement is KtFunctionType || typeElement is KtUnionType) "($text)" else text
    }

    companion object {
        /** A shared empty array, which can be reused to avoid unnecessary allocations. */
        @JvmField
        val EMPTY_ARRAY: Array<KtTypeReference> = emptyArray()
    }
}
