/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.analysis.api.components

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.KaContextParameterApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtDeclarationWithReturnType
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFunction

/**
 * The session component which provides the [types of expressions][expressionType], the [return types][returnType] of declarations,
 * and the [expected types][expectedType] of positions.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Session components are an implementation detail of the legacy 'KaSession' API. Use the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaSessionComponentImplementationDetail
@SubclassOptInRequired(KaSessionComponentImplementationDetail::class)
public interface KaExpressionTypeProvider : KaLifetimeOwner {
    /**
     * The type of the given [KtExpression], or `null` if it does not have a type.
     *
     * In particular:
     *
     * - A not-null type for valued expressions (e.g., a variable, a function call, a lambda expression).
     * - [Unit] for statements (e.g., assignments, loops).
     * - `null` for [KtExpression]s that are not a part of the expression tree (e.g., expressions in import or package statements).
     *
     * ### Expression vs. expected type
     *
     * The Analysis API distinguishes between an expression's type and its expected type, which represent different aspects of the Kotlin
     * type system.
     *
     * The expression type represents the actual type of an expression after it has been resolved. It reflects the result of type inference,
     * smart casts, and implicit conversions.
     *
     * The expected type represents the type that is expected for an expression at a specific location in the code. This is determined by
     * the context in which the expression appears, such as a variable type for its initializer, or a parameter type for a function call.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.expressions.expressionType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.expressionType",
            imports = [
                "org.jetbrains.kotlin.analysis.api.expressions.expressionType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KtExpression.expressionType: KaType?

    /**
     * The return type of the given [KtDeclarationWithReturnType].
     *
     * Note: For a `vararg foo: T` parameter, the resulting type is the full `Array<out T>` type (unlike
     * [KaValueParameterSymbol.returnType][org.jetbrains.kotlin.analysis.api.symbols.KaValueParameterSymbol.returnType],
     * which is `T`).
     *
     * The reasoning behind this is that [KaCallableSymbol.returnType] sees the parameter from the declaration's semantic perspective,
     * representing the signature of the parameter, which contains just the element type. In this paradigm, `vararg` arrays are
     * constructed separately under the hood.
     *
     * At the same time, [KtDeclaration.returnType][org.jetbrains.kotlin.analysis.api.components.KaExpressionTypeProvider.returnType]
     * from [KaExpressionTypeProvider][org.jetbrains.kotlin.analysis.api.components.KaExpressionTypeProvider.returnType] represents a
     * use-site perspective, which has to desugar `vararg` parameters because they are consumed as array types.
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.expressions.returnType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.returnType",
            imports = [
                "org.jetbrains.kotlin.analysis.api.expressions.returnType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KtDeclarationWithReturnType.returnType: KaType

    /**
     * The return type of the given [KtDeclaration].
     *
     * Note: this property throws an exception if the declaration _can't_ have a return type
     * (i.e., it is not a [KtDeclarationWithReturnType]).
     */
    @Deprecated("Use `KtDeclarationWithReturnType.returnType` overload instead", level = DeprecationLevel.HIDDEN)
    public val KtDeclaration.returnType: KaType
        get() = (this as KtDeclarationWithReturnType).returnType

    /**
     * The function type of the given [KtFunction].
     *
     * For a regular function, the result is a `kotlin.FunctionN<P1, P2, ..., R>` type where:
     *
     * - `N` is the number of value parameters in the function.
     * - `Px` is the type of the x-th value parameter.
     * - `R` is the return type of the function.
     *
     * Depending on the function's attributes, such as `suspend` or reflective access, a different functional type such as
     * `SuspendFunction`, `KFunction`, or `KSuspendFunction` will be constructed.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.expressions.functionType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.functionType",
            imports = [
                "org.jetbrains.kotlin.analysis.api.expressions.functionType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KtFunction.functionType: KaType

    /**
     * The expected [KaType] for the given [PsiElement] if it is an expression, or `null` if the element does not have an expected type.
     * The expected type represents the type that is expected for an expression at a specific location in the code.
     *
     * See [expressionType] for a discussion about the expression type vs. the expected type.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.expressions.expectedType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.expectedType",
            imports = [
                "org.jetbrains.kotlin.analysis.api.expressions.expectedType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val PsiElement.expectedType: KaType?

    /**
     * Whether this expression is *definitely null*, based on the declared nullability and smart cast types derived from data-flow analysis
     * facts.
     *
     * Only nullability from stable smart casts is considered. See the [smart cast sink stability](https://kotlinlang.org/spec/type-inference.html#smart-cast-sink-stability)
     * section of the Kotlin specification for more information.
     *
     * #### Examples
     *
     * ```
     *   public fun <T : Any> foo(t: T, nt: T?, s: String, ns: String?) {
     *     t     // t.isDefinitelyNull()  == false && t.isDefinitelyNotNull()  == true
     *     nt    // nt.isDefinitelyNull() == false && nt.isDefinitelyNotNull() == false
     *     s     // s.isDefinitelyNull()  == false && s.isDefinitelyNotNull()  == true
     *     ns    // ns.isDefinitelyNull() == false && ns.isDefinitelyNotNull() == false
     *
     *     if (ns != null) {
     *       ns  // ns.isDefinitelyNull() == false && ns.isDefinitelyNotNull() == true
     *     } else {
     *       ns  // ns.isDefinitelyNull() == true  && ns.isDefinitelyNotNull() == false
     *     }
     *
     *     ns!!  // From this point on: ns.isDefinitelyNull() == false && ns.isDefinitelyNotNull() == true
     *   }
     * ```
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.expressions.isDefinitelyNull' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isDefinitelyNull",
            imports = [
                "org.jetbrains.kotlin.analysis.api.expressions.isDefinitelyNull",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KtExpression.isDefinitelyNull: Boolean

    /**
     * Whether this expression is *definitely not null*.
     *
     * @see isDefinitelyNull
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.expressions.isDefinitelyNotNull' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isDefinitelyNotNull",
            imports = [
                "org.jetbrains.kotlin.analysis.api.expressions.isDefinitelyNotNull",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KtExpression.isDefinitelyNotNull: Boolean
}

/**
 * The type of the given [KtExpression], or `null` if it does not have a type.
 *
 * In particular:
 *
 * - A not-null type for valued expressions (e.g., a variable, a function call, a lambda expression).
 * - [Unit] for statements (e.g., assignments, loops).
 * - `null` for [KtExpression]s that are not a part of the expression tree (e.g., expressions in import or package statements).
 *
 * ### Expression vs. expected type
 *
 * The Analysis API distinguishes between an expression's type and its expected type, which represent different aspects of the Kotlin
 * type system.
 *
 * The expression type represents the actual type of an expression after it has been resolved. It reflects the result of type inference,
 * smart casts, and implicit conversions.
 *
 * The expected type represents the type that is expected for an expression at a specific location in the code. This is determined by
 * the context in which the expression appears, such as a variable type for its initializer, or a parameter type for a function call.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.expressions' endpoint instead.",
    replaceWith = ReplaceWith("this.expressionType", "org.jetbrains.kotlin.analysis.api.expressions.expressionType"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KtExpression.expressionType: KaType?
    get() = with(session) { expressionType }

/**
 * The return type of the given [KtDeclarationWithReturnType].
 *
 * Note: For a `vararg foo: T` parameter, the resulting type is the full `Array<out T>` type (unlike
 * [KaValueParameterSymbol.returnType][org.jetbrains.kotlin.analysis.api.symbols.KaValueParameterSymbol.returnType],
 * which is `T`).
 *
 * The reasoning behind this is that [KaCallableSymbol.returnType] sees the parameter from the declaration's semantic perspective,
 * representing the signature of the parameter, which contains just the element type. In this paradigm, `vararg` arrays are
 * constructed separately under the hood.
 *
 * At the same time, [KtDeclaration.returnType][org.jetbrains.kotlin.analysis.api.components.KaExpressionTypeProvider.returnType]
 * from [KaExpressionTypeProvider][org.jetbrains.kotlin.analysis.api.components.KaExpressionTypeProvider.returnType] represents a
 * use-site perspective, which has to desugar `vararg` parameters because they are consumed as array types.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.expressions' endpoint instead.",
    replaceWith = ReplaceWith("this.returnType", "org.jetbrains.kotlin.analysis.api.expressions.returnType"),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KtDeclarationWithReturnType.returnType: KaType
    get() = with(session) { returnType }

/**
 * The return type of the given [KtDeclaration].
 *
 * Note: this property throws an exception if the declaration _can't_ have a return type
 * (i.e., it is not a [KtDeclarationWithReturnType]).
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated("Use `KtDeclarationWithReturnType.returnType` overload instead", level = DeprecationLevel.HIDDEN)
@KaContextParameterApi
context(session: KaSession)
public val KtDeclaration.returnType: KaType
    get() = with(session) { (this@returnType as KtDeclarationWithReturnType).returnType }

/**
 * The function type of the given [KtFunction].
 *
 * For a regular function, the result is a `kotlin.FunctionN<P1, P2, ..., R>` type where:
 *
 * - `N` is the number of value parameters in the function.
 * - `Px` is the type of the x-th value parameter.
 * - `R` is the return type of the function.
 *
 * Depending on the function's attributes, such as `suspend` or reflective access, a different functional type such as
 * `SuspendFunction`, `KFunction`, or `KSuspendFunction` will be constructed.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.expressions' endpoint instead.",
    replaceWith = ReplaceWith("this.functionType", "org.jetbrains.kotlin.analysis.api.expressions.functionType"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KtFunction.functionType: KaType
    get() = with(session) { functionType }

/**
 * The expected [KaType] for the given [PsiElement] if it is an expression, or `null` if the element does not have an expected type.
 * The expected type represents the type that is expected for an expression at a specific location in the code.
 *
 * See [expressionType] for a discussion about the expression type vs. the expected type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.expressions' endpoint instead.",
    replaceWith = ReplaceWith("this.expectedType", "org.jetbrains.kotlin.analysis.api.expressions.expectedType"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val PsiElement.expectedType: KaType?
    get() = with(session) { expectedType }

/**
 * Whether this expression is *definitely null*, based on the declared nullability and smart cast types derived from data-flow analysis
 * facts.
 *
 * Only nullability from stable smart casts is considered. See the [smart cast sink stability](https://kotlinlang.org/spec/type-inference.html#smart-cast-sink-stability)
 * section of the Kotlin specification for more information.
 *
 * #### Examples
 *
 * ```
 *   public fun <T : Any> foo(t: T, nt: T?, s: String, ns: String?) {
 *     t     // t.isDefinitelyNull()  == false && t.isDefinitelyNotNull()  == true
 *     nt    // nt.isDefinitelyNull() == false && nt.isDefinitelyNotNull() == false
 *     s     // s.isDefinitelyNull()  == false && s.isDefinitelyNotNull()  == true
 *     ns    // ns.isDefinitelyNull() == false && ns.isDefinitelyNotNull() == false
 *
 *     if (ns != null) {
 *       ns  // ns.isDefinitelyNull() == false && ns.isDefinitelyNotNull() == true
 *     } else {
 *       ns  // ns.isDefinitelyNull() == true  && ns.isDefinitelyNotNull() == false
 *     }
 *
 *     ns!!  // From this point on: ns.isDefinitelyNull() == false && ns.isDefinitelyNotNull() == true
 *   }
 * ```
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.expressions' endpoint instead.",
    replaceWith = ReplaceWith("this.isDefinitelyNull", "org.jetbrains.kotlin.analysis.api.expressions.isDefinitelyNull"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KtExpression.isDefinitelyNull: Boolean
    get() = with(session) { isDefinitelyNull }

/**
 * Whether this expression is *definitely not null*.
 *
 * @see isDefinitelyNull
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.expressions' endpoint instead.",
    replaceWith = ReplaceWith("this.isDefinitelyNotNull", "org.jetbrains.kotlin.analysis.api.expressions.isDefinitelyNotNull"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KtExpression.isDefinitelyNotNull: Boolean
    get() = with(session) { isDefinitelyNotNull }
