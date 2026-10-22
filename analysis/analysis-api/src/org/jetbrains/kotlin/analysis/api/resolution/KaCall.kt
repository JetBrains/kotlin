/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.analysis.api.resolution

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.signatures.KaCallableSignature
import org.jetbrains.kotlin.analysis.api.signatures.KaFunctionSignature
import org.jetbrains.kotlin.analysis.api.signatures.KaVariableSignature
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtExpression

/**
 * A call to a function, a simple/compound access to a property, or a simple/compound access through `get` and `set` convention.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.resolution.KaSimpleOrMultiCall' instead." +
            " See https://analysis-api.kotlinlang.org/topics/Migrating-Resolution-API/.",
    level = DeprecationLevel.WARNING,
)
public sealed interface KaCall : KaLifetimeOwner

/**
 * A call to a function, or a simple/compound access to a property.
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.resolution.KaSimpleCall' instead." +
            " See https://analysis-api.kotlinlang.org/topics/Migrating-Resolution-API/.",
    level = DeprecationLevel.WARNING,
)
public sealed interface KaCallableMemberCall<S : KaCallableSymbol, C : KaCallableSignature<S>> : KaCall {
    /**
     * A symbol wrapper for the callee, containing a substituted declaration signature (parameter types for functions, return type for
     * functions and properties), and the actual dispatch receiver.
     */
    @Deprecated(
        message = "Use 'signature' and other members of 'org.jetbrains.kotlin.analysis.api.resolution.KaSimpleCall' instead." +
                " See https://analysis-api.kotlinlang.org/topics/Migrating-Resolution-API/.",
        level = DeprecationLevel.WARNING,
    )
    public val partiallyAppliedSymbol: KaPartiallyAppliedSymbol<S, C>

    /**
     * A map of inferred type arguments. If type placeholders were used, the actual inferred type will be used as a value. The keys for this
     * map are from [partiallyAppliedSymbol]'s type parameters.
     *
     * In case of a resolution or inference error, the map might be empty.
     */
    public val typeArgumentsMapping: Map<KaTypeParameterSymbol, KaType>
}

/**
 * The [KaCallableSymbol] of the [KaCallableMemberCall]'s callee.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Use the 'symbol' of 'org.jetbrains.kotlin.analysis.api.resolution.KaSimpleCall' instead." +
            " See https://analysis-api.kotlinlang.org/topics/Migrating-Resolution-API/.",
    level = DeprecationLevel.WARNING,
)
@Suppress("INVISIBLE_REFERENCE")
@kotlin.internal.LowPriorityInOverloadResolution
public val <S : KaCallableSymbol, C : KaCallableSignature<S>> KaCallableMemberCall<S, C>.symbol: S
    get() = partiallyAppliedSymbol.symbol

/**
 * A call to a function within Kotlin code. This includes calls to regular functions, constructors, constructors of superclasses, and
 * annotations.
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaFunctionCall<S : KaFunctionSymbol> : KaSimpleCall<S, KaFunctionSignature<S>>,
    KaCallableMemberCall<S, KaFunctionSignature<S>> {

    /**
     * A mapping from the call's argument expressions to their associated parameter symbols in a stable order. In case of `vararg`
     * parameters, multiple arguments may be mapped to the same [KaValueParameterSymbol].
     *
     * @see contextArgumentMapping
     * @see combinedArgumentMapping
     *
     * @since Kotlin 2.4 and IntelliJ IDEA 2026.1
     */
    public val valueArgumentMapping: Map<KtExpression, KaVariableSignature<KaValueParameterSymbol>>

    /**
     * A mapping from the call's [explicit context argument](https://github.com/Kotlin/KEEP/blob/main/proposals/KEEP-0448-explicit-context-arguments.md)
     * expressions to their associated context parameter symbols in a stable order.
     *
     * #### Example
     *
     * ```kotlin
     * context(a: A, b: B)
     * fun foo() { ... }
     *
     * fun test() {
     *     with(A()) {
     *         foo(b = B())  // explicit context argument `b = B()`
     *     }
     * }
     * ```
     *
     * For the `foo(b = B())` call, `contextArgumentMapping` contains a single entry mapping the `B()` expression
     * to the context parameter `b: B`.
     *
     * @see valueArgumentMapping
     * @see combinedArgumentMapping
     *
     * @since Kotlin 2.4 and IntelliJ IDEA 2026.1
     */
    public val contextArgumentMapping: Map<KtExpression, KaVariableSignature<KaContextParameterSymbol>>

    /**
     * A combined mapping from the call's argument expressions to their associated parameter symbols in a stable order.
     * This includes both [value arguments][valueArgumentMapping] and [context arguments][contextArgumentMapping].
     *
     * In case of `vararg` parameters, multiple arguments may be mapped to the same [KaValueParameterSymbol].
     *
     * @see valueArgumentMapping
     * @see contextArgumentMapping
     *
     * @since Kotlin 2.4 and IntelliJ IDEA 2026.1
     */
    public val combinedArgumentMapping: Map<KtExpression, KaVariableSignature<KaParameterSymbol>>

    /**
     * A mapping from the call's argument expressions to their associated parameter symbols in a stable order. In case of `vararg`
     * parameters, multiple arguments may be mapped to the same [KaValueParameterSymbol].
     */
    @Deprecated(
        "Use 'valueArgumentMapping' or 'combinedArgumentMapping' instead",
        ReplaceWith("valueArgumentMapping"),
        level = DeprecationLevel.HIDDEN,
    )
    public val argumentMapping: Map<KtExpression, KaVariableSignature<KaValueParameterSymbol>>
        get() = valueArgumentMapping

    @Deprecated("Use the content of the `partiallyAppliedSymbol` directly instead", level = DeprecationLevel.HIDDEN)
    override val partiallyAppliedSymbol: KaPartiallyAppliedSymbol<S, KaFunctionSignature<S>>
}

/**
 * A simple, direct call to a function, without any delegation or special syntax involved.
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Use 'KaFunctionCall' instead",
    replaceWith = ReplaceWith(
        expression = "KaFunctionCall<*>",
        imports = ["org.jetbrains.kotlin.analysis.api.resolution.KaFunctionCall"],
    ),
    level = DeprecationLevel.HIDDEN,
)
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaSimpleFunctionCall : KaFunctionCall<KaFunctionSymbol> {
    /**
     * Whether this function call is an [implicit invoke call](https://kotlinlang.org/docs/operator-overloading.html#invoke-operator) on a
     * value that has an `invoke` member function.
     */
    @Deprecated(
        message = "Check whether the call is instance of the 'KaImplicitInvokeCall' instead",
        replaceWith = ReplaceWith(
            "this is KaImplicitInvokeCall",
            imports = ["org.jetbrains.kotlin.analysis.api.resolution.KaImplicitInvokeCall"]
        ),
        level = DeprecationLevel.HIDDEN,
    )
    public val isImplicitInvoke: Boolean
}

/**
 * A call to an [implicit invoke call](https://kotlinlang.org/docs/operator-overloading.html#invoke-operator).
 *
 * ### Example
 *
 * ```kotlin
 * interface Foo {
 *     operator fun <T> invoke(t: T)
 * }
 *
 * fun test(f: Foo) {
 *     f("str")
 * //  ^^^^^^^^
 * }
 * ```
 *
 * `f("str")` is the implicit form of `f.invoke("")`
 *
 * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaImplicitInvokeCall : KaFunctionCall<KaNamedFunctionSymbol>

/**
 * A call to an [annotation constructor](https://kotlinlang.org/docs/annotations.html#constructors).
 *
 * #### Example
 *
 * ```kotlin
 * @Deprecated("foo") // call to the annotation constructor `Foo` with single argument `"foo"`
 * fun foo() {}
 * ```
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaAnnotationCall : KaFunctionCall<KaConstructorSymbol>

/**
 * A call to another constructor within the same class, or to a superclass constructor. This corresponds to the use of `this(...)` or
 * `super(...)` within a constructor's body to delegate initialization to another constructor.
 *
 * #### Example
 *
 * ```kotlin
 * open class SuperClass(i: Int)
 *
 * class SubClass1 : SuperClass(1)      // a call to the constructor of `SuperClass` with a single argument `1`
 *
 * class SubClass2 : SuperClass {
 *   constructor(i: Int) : super(i) {}  // a call to the constructor of `SuperClass` with a single argument `i`
 *   constructor() : this(2) {}         // a call to the constructor of `SubClass2` with a single argument `2`
 * }
 * ```
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaDelegatedConstructorCall : KaFunctionCall<KaConstructorSymbol> {
    /**
     * Determines whether the constructor call is a [`super(...)`][Kind.SUPER_CALL] call or a [`this(...)`][Kind.THIS_CALL] call.
     */
    public val kind: Kind

    public enum class Kind {
        /**
         * A `super(...)` constructor delegation to a superclass constructor.
         */
        SUPER_CALL,

        /**
         * A `this(...)` constructor delegation to another constructor of the same class.
         */
        THIS_CALL,
    }
}

/**
 * Access to variables (including properties).
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaVariableAccessCall : KaSimpleCall<KaVariableSymbol, KaVariableSignature<KaVariableSymbol>>,
    KaCallableMemberCall<KaVariableSymbol, KaVariableSignature<KaVariableSymbol>> {

    @Deprecated("Use the content of the `partiallyAppliedSymbol` directly instead", level = DeprecationLevel.HIDDEN)
    override val partiallyAppliedSymbol: KaPartiallyAppliedSymbol<KaVariableSymbol, KaVariableSignature<KaVariableSymbol>>

    /**
     * Whether the call was resolved using the [context-sensitive resolution](https://github.com/Kotlin/KEEP/issues/379) feature
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    @KaExperimentalApi
    public val isContextSensitive: Boolean

    /**
     * The kind of access to the variable (read or write), alongside additional information
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    public val kind: Kind

    /**
     * Determines the kind of access to the [variable][KaVariableAccessCall] (read or write), alongside additional information
     *
     * @see KaVariableAccessCall
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    public sealed interface Kind {
        /**
         * The [variable access][KaVariableAccessCall] reads the variable.
         */
        @SubclassOptInRequired(KaImplementationDetail::class)
        public interface Read : Kind

        /**
         * The [variable access][KaVariableAccessCall] writes to the variable.
         */
        @SubclassOptInRequired(KaImplementationDetail::class)
        public interface Write : Kind {
            /**
             * A [KtExpression] that represents the new value which is assigned to this variable, or `null` if the assignment is incomplete and
             * lacks the new value.
             */
            public val value: KtExpression?
        }
    }
}

/**
 * A simple read or write to a variable or property.
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Use 'KaVariableAccessCall' instead",
    replaceWith = ReplaceWith(
        expression = "KaVariableAccessCall",
        imports = ["org.jetbrains.kotlin.analysis.api.resolution.KaVariableAccessCall"],
    ),
    level = DeprecationLevel.HIDDEN,
)
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaSimpleVariableAccessCall : KaVariableAccessCall {
    /**
     * The kind of access to the variable (read or write), alongside additional information.
     */
    @Deprecated("Use 'kind' instead", ReplaceWith("kind"), level = DeprecationLevel.HIDDEN)
    public val simpleAccess: @Suppress("DEPRECATION_ERROR") KaSimpleVariableAccess
}

/**
 * A [callable reference](https://kotlinlang.org/docs/reflection.html#function-references) to a function,
 * a property, or a constructor.
 *
 * #### Example
 *
 * ```kotlin
 * class A { fun foo() {} }
 *
 * val unbound = A::foo            // unbound reference to a member function
 * val bound = A()::foo            // bound reference with a dispatch receiver
 * fun topLevel() {}
 * val topLevelRef = ::topLevel    // reference to a top-level function
 * val ctor = ::A                  // reference to a constructor
 * ```
 *
 * Each of the references above is represented as a [KaCallableReferenceCall].
 *
 * Unlike [KaFunctionCall] or [KaVariableAccessCall], a callable reference does not actually invoke
 * the callable, so it has no value-argument mapping nor a read/write access kind — only the
 * [signature][KaSimpleCall.signature] of the referenced callable, the bound
 * [dispatch][KaSimpleCall.dispatchReceiver]/[extension][KaSimpleCall.extensionReceiver]/[context][KaSimpleCall.contextArguments]
 * receivers, and the [type-argument mapping][KaSimpleCall.typeArgumentsMapping].
 *
 * @see KtCallableReferenceExpression.resolveSuccessfulCall
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaCallableReferenceCall<S : KaCallableSymbol, C : KaCallableSignature<S>> : KaSimpleCall<S, C>

/**
 * A compound access of a [variable][KaCompoundVariableAccessCall] or an [array][KaCompoundArrayAccessCall].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaCompoundAccessCall {
    /**
     * The corresponding [compound operation][KaCompoundOperation].
     *
     * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
     */
    public val compoundOperation: KaCompoundOperation

    /**
     * Represents a call of the operator
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    public val operationCall: KaFunctionCall<KaNamedFunctionSymbol>
        get() = compoundOperation.operationCall
}

/**
 * A compound access of a mutable variable. Such accesses combine reading, modifying, and writing to the variable in a single expression,
 * using operators like `+=`, `-=`, `++`, or `--`.
 *
 * #### Example
 *
 * ```kotlin
 * fun test() {
 *   var i = 0
 *   i += 1
 *   // variableCall: {
 *   //   symbol: `i`
 *   //   dispatchReceiver: null
 *   //   extensionReceiver: null
 *   // }
 *   // compoundOperation: KaCompoundAssignOperation {
 *   //   kind: PLUS_ASSIGN
 *   //   operand: 1
 *   //   operationCall: Int.plus()
 *   // }
 *
 *   i++
 *   // variableCall: {
 *   //   symbol: `i`
 *   //   dispatchReceiver: null
 *   //   extensionReceiver: null
 *   // }
 *   // compoundOperation: KaCompoundUnaryOperation {
 *   //   kind: INC
 *   //   precedence: POSTFIX
 *   //   operationCall: Int.inc()
 *   // }
 * }
 * ```
 *
 * ### `<op>Assign` function calls
 *
 * If the variable has an [`<op>Assign` operator](https://kotlinlang.org/docs/operator-overloading.html#augmented-assignments), then it's
 * represented as a simple [KaFunctionCall]:
 *
 * ```kotlin
 * fun test(m: MutableList<String>) {
 *   m += "a" //
 * }
 * ```
 *
 * `m += "a"` is a simple `KaFunctionCall` to `MutableList.plusAssign`, not a `KaCompoundVariableAccessCall`. However, the dispatch receiver
 * of this call, `m`, is a simple read access represented as a `KaVariableAccessCall`.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaCompoundVariableAccessCall : KaMultiCall, KaCall, KaCompoundAccessCall {
    /**
     * Represents a symbol of the mutated variable.
     */
    @Deprecated("Use 'variableCall' instead", level = DeprecationLevel.HIDDEN)
    public val variablePartiallyAppliedSymbol: KaPartiallyAppliedVariableSymbol<KaVariableSymbol>

    /**
     * Represents a call of the mutated variable
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    public val variableCall: KaVariableAccessCall
}

/**
 * A compound access using the array access convention, involving calls to both the `get()` and `set()` functions. For example,
 * `a[1] += "foo"` is such an array compound access.
 *
 * #### Example
 *
 * ```kotlin
 * fun test(m: MutableMap<String, String>) {
 *   m["a"] += "b"
 *   // indexArguments: ["a"]
 *   // getterCall: {
 *   //   symbol: Map.get()
 *   //   dispatchReceiver: `m`
 *   //   extensionReceiver: null
 *   // }
 *   // setterCall: {
 *   //   symbol: MutableMap.set()
 *   //   dispatchReceiver: null
 *   //   extensionReceiver: `m`
 *   // }
 *   // compoundOperation: KaCompoundAssignOperation {
 *   //   kind: PLUS_ASSIGN
 *   //   operand: "b"
 *   //   operationCall: String?.plus()
 *   // }
 * }
 * ```
 *
 * Such a call always involves both calls to the `get` and `set` functions. With the example above, a call to `String?.plus` is sandwiched
 * between a `get` and a `set` call to compute the new value passed to `set`.
 *
 * ### `<op>Assign` function calls
 *
 * Simple access using the array access convention is not captured by this class. If the collection has an [`<op>Assign` operator](https://kotlinlang.org/docs/operator-overloading.html#augmented-assignments),
 * the call is represented as a simple [KaFunctionCall].
 *
 * For example, assuming `ThrowingMap` throws in case of an absent key instead of returning `null`:
 *
 * ```kotlin
 * fun test(m: ThrowingMap<String, MutableList<String>>) {
 *   m["a"] += "b"
 * }
 * ```
 *
 * The above call is represented as a simple `KaFunctionCall` to `MutableList.plusAssign`, with the dispatch receiver referencing the
 * expression `m["a"]`, which is again a simple `KaFunctionCall` to `ThrowingMap.get`.
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaCompoundArrayAccessCall : KaMultiCall, KaCall, KaCompoundAccessCall {
    /**
     * The arguments representing the indices in the [index access operator](https://kotlinlang.org/docs/operator-overloading.html#indexed-access-operator)
     * call.
     *
     * #### Example
     *
     * ```kotlin
     * m1["a"] += "b"   // A single index argument `"a"`.
     * m2[1, 5] += 12   // Two index arguments, `1` and `5`.
     * ```
     */
    public val indexArguments: List<KtExpression>

    /**
     * The `get` function that's invoked when reading values corresponding to the given [indexArguments].
     */
    @Deprecated("Use 'getterCall' instead", level = DeprecationLevel.HIDDEN)
    public val getPartiallyAppliedSymbol: KaPartiallyAppliedFunctionSymbol<KaNamedFunctionSymbol>

    /**
     * A call of the `get` function that's invoked when reading values corresponding to the given [indexArguments].
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    public val getterCall: KaFunctionCall<KaNamedFunctionSymbol>

    /**
     * The `set` function that's invoked when writing values corresponding to the given [indexArguments] and the computed value from the
     * operation.
     */
    @Deprecated("Use 'setterCall' instead", level = DeprecationLevel.HIDDEN)
    public val setPartiallyAppliedSymbol: KaPartiallyAppliedFunctionSymbol<KaNamedFunctionSymbol>

    /**
     * A call of the `set` function that's invoked when writing values corresponding to the given [indexArguments] and the computed value from the
     * operation
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    public val setterCall: KaFunctionCall<KaNamedFunctionSymbol>
}
