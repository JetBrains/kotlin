/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.analysis.api.components

import org.jetbrains.kotlin.analysis.api.*
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.lifetime.withValidityAssertion
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassifierSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaValueParameterSymbol
import org.jetbrains.kotlin.analysis.api.types.KaFlexibleType
import org.jetbrains.kotlin.analysis.api.types.KaStarTypeProjection
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.psi.KtDoubleColonExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtTypeReference

/**
 * The session component which provides the [built-in types][builtinTypes], type approximation,
 * and the types of declarations and type references.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Session components are an implementation detail of the legacy 'KaSession' API. Use the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaSessionComponentImplementationDetail
@SubclassOptInRequired(KaSessionComponentImplementationDetail::class)
public interface KaTypeProvider : KaLifetimeOwner {
    /**
     * [KaType] instances for built-in types.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.builtinTypes' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    public val builtinTypes: KaBuiltinTypes

    /**
     * Approximates [KaType] to a [denotable][KaTypeInformationProvider.isDenotable] supertype.
     *
     * The function returns `null` if the type is already denotable and does not need approximation. Otherwise, for a type `T`, returns a
     * denotable type `S` such that `T <: S`, with all type arguments of `S` also being denotable.
     *
     * @param allowLocalDenotableTypes Whether locally declared types should be approximated to local supertypes instead of non-local ones.
     * Local type approximation is sensible when the resulting [KaType] is analyzed in the same local context.
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSupertype' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.approximateToDenotableSupertype(allowLocalDenotableTypes)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSupertype",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaType.approximateToDenotableSupertype(allowLocalDenotableTypes: Boolean): KaType?

    /**
     * Approximates [KaType] to a [denotable][KaTypeInformationProvider.isDenotable] supertype, or returns the given type itself if it is
     * already denotable.
     *
     * @see approximateToDenotableSupertype
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSupertypeOrSelf'" +
                " from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.approximateToDenotableSupertypeOrSelf(allowLocalDenotableTypes)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSupertypeOrSelf",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaType.approximateToDenotableSupertypeOrSelf(allowLocalDenotableTypes: Boolean): KaType = withValidityAssertion {
        return approximateToDenotableSupertype(allowLocalDenotableTypes) ?: this
    }

    /**
     * Approximates [KaType] to a [denotable][KaTypeInformationProvider.isDenotable] subtype.
     *
     * The function returns `null` if the type is already denotable and does not need approximation. Otherwise, for a type `T`, returns a
     * denotable type `S` such that `S <: T`, with all type arguments of `S` also being denotable.
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSubtype' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.approximateToDenotableSubtype()",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSubtype",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaType.approximateToDenotableSubtype(): KaType?

    /**
     * Approximates [KaType] to a [denotable][KaTypeInformationProvider.isDenotable] subtype, or returns the given type itself if it is
     * already denotable.
     *
     * @see approximateToDenotableSupertype
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSubtypeOrSelf'" +
                " from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.approximateToDenotableSubtypeOrSelf()",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSubtypeOrSelf",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaType.approximateToDenotableSubtypeOrSelf(): KaType = withValidityAssertion {
        return approximateToDenotableSubtype() ?: this
    }

    /**
     * Approximates [KaType] to a [denotable][KaTypeInformationProvider.isDenotable] supertype based on the given [position].
     *
     * This [position] is used when approximating local types.
     * If the given type is local, then the function returns the first supertype, which is visible from the given [position].
     * Note that [position] is required to be within [KaAnalysisScopeProvider.analysisScope],
     * otherwise, an exception is thrown.
     *
     * The function returns `null` if the type is already denotable and does not need approximation.
     * Otherwise, for a type `T`, returns a
     * denotable type `S` such that `T <: S`, with all type arguments of `S` also being denotable.
     *
     * Example:
     * ```kotlin
     * <position_1>
     * fun foo() {
     *     open class <position_2> A
     *
     *     fun bar() = <expr>object: A() {}</expr>
     * }
     * ```
     *
     * In the example above we are trying to approximate the type of `object: A() {}` expression,
     * which is a local type `<anonymous>: A`.
     * When this type is approximated using `<position_2>` the function returns `A`, as this type is visible from this position.
     * However, when approximating from `<position_1>`, the function returns `Any`, as `A` is not visible from this position,
     * so the only option left is `Any`.
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSupertype' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.approximateToDenotableSupertype(position)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSupertype",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaType.approximateToDenotableSupertype(position: KtElement): KaType?

    /**
     * Approximates [KaType] to a [denotable][KaTypeInformationProvider.isDenotable] subtype based on the given [position],
     * or returns the given type itself if it is already denotable.
     *
     * @see approximateToDenotableSupertype
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSupertypeOrSelf'" +
                " from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.approximateToDenotableSupertypeOrSelf(position)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSupertypeOrSelf",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaType.approximateToDenotableSupertypeOrSelf(position: KtElement): KaType = withValidityAssertion {
        return approximateToDenotableSupertype(position) ?: this
    }

    /**
     * A [KaType] derived from the given type by enforcing warning-level nullability annotations.
     * If the derived type doesn't differ from the original type, the original type is used.
     *
     * In general, Java type enhancement allows the Kotlin compiler to infer a more specific nullability for a Java type based on its
     * [nullability annotations](https://kotlinlang.org/docs/java-interop.html#nullability-annotations). Normally,
     * only [strict][org.jetbrains.kotlin.load.java.ReportLevel.STRICT]
     * nullability annotations have an impact on a resolved type's nullability.
     * These annotations are already taken into account in [KaType].
     *
     * However, there are also [warning-level][org.jetbrains.kotlin.load.java.ReportLevel.WARN] nullability annotations,
     * such as Android's `RecentlyNullable` and `RecentlyNonNull`.
     * These annotations have weaker constraints and don't affect a resolved type's nullability.
     * [augmentedByWarningLevelAnnotations] is a [KaType] with weak annotations treated as strict ones.
     *
     * See the list of default report levels for different nullability annotations in
     * [NULLABILITY_ANNOTATION_SETTINGS][org.jetbrains.kotlin.load.java.NULLABILITY_ANNOTATION_SETTINGS]
     *
     * ### Examples
     *
     * - For `@androidx.annotation.RecentlyNullable X!` [augmentedByWarningLevelAnnotations] is `X?`.
     * - For `@androidx.annotation.RecentlyNonNull X!` [augmentedByWarningLevelAnnotations] is `X`.
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.augmentedByWarningLevelAnnotations'" +
                " from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "augmentedByWarningLevelAnnotations",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.augmentedByWarningLevelAnnotations",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public val KaType.augmentedByWarningLevelAnnotations: KaType

    /**
     * The representation of [this] in terms of [KaType].
     *
     * Type parameters are substituted with matching type parameter types, e.g. `List<T>` for the `List` class.
     *
     * @see KaTypeCreator
     *
     * @since Kotlin 2.1.20 and IntelliJ IDEA 2024.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.defaultType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "defaultType",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.defaultType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaClassifierSymbol.defaultType: KaType

    /**
     * The representation of [this] in terms of [KaType].
     *
     * Type parameters are substituted with [KaStarTypeProjection], e.g. `List<*>` for the `List` class.
     *
     * @see KaTypeCreator
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.defaultTypeWithStarProjections' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "defaultTypeWithStarProjections",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.defaultTypeWithStarProjections",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public val KaClassifierSymbol.defaultTypeWithStarProjections: KaType

    /**
     * The array type that represents the list of arguments passed to this parameter if [this] is a
     * [vararg](https://kotlinlang.org/docs/functions.html#variable-number-of-arguments-varargs) parameter.
     *
     * If [KaValueParameterSymbol.returnType] is a non-nullable primitive or unsigned integer type,
     * [varargArrayType] is the corresponding primitive or unsigned array type, e.g., `IntArray` for `vararg x: Int`.
     * Otherwise, it is [Array] with an `out`-projected element type, e.g., `Array<out T>` for `vararg t: T`.
     *
     * If [this] is not a `vararg` parameter, [varargArrayType] is `null`.
     * If [this] is an invalid (e.g., in case of multiple `vararg` parameters) or useless (in anonymous functions) `vararg` parameter,
     * [varargArrayType] still contains a type for it.
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.varargArrayType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "varargArrayType",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.varargArrayType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaValueParameterSymbol.varargArrayType: KaType?

    /**
     * The common supertype of the given [KaType]s.
     *
     * @throws IllegalArgumentException If the collection of types is empty.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.commonSupertype' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "commonSupertype",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.commonSupertype",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val Iterable<KaType>.commonSupertype: KaType

    /**
     * The common supertype of the given [KaType]s.
     *
     * @throws IllegalArgumentException If the array of types is empty.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.commonSupertype' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "commonSupertype",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.commonSupertype",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val Array<KaType>.commonSupertype: KaType
        get() = asList().commonSupertype

    /**
     * Resolves the given [KtTypeReference] to its corresponding [KaType].
     *
     * This may raise an exception if the resolution ends up with an unexpected result.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.type' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "type",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.type",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KtTypeReference.type: KaType

    /**
     * Resolves the given [KtDoubleColonExpression] to the [KaType] of its receiver.
     *
     * The result may be `null` if the resolution fails or the resolved callable reference is not a reflection type.
     *
     * #### Example
     *
     * ```kotlin
     * class Foo {
     *     fun bar() { }
     * }
     *
     * val foo = Foo()
     * foo::bar
     * ```
     *
     * Here, `receiverType` for `foo::bar` is `Foo` (the type of `foo`).
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.receiverType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "receiverType",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.receiverType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KtDoubleColonExpression.receiverType: KaType?

    /**
     * Creates a new [KaType] based on the given type with the updated nullability specified by [isMarkedNullable].
     *
     * @since Kotlin 2.2.20 and IntelliJ IDEA 2025.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.withNullability' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.withNullability(isMarkedNullable)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.withNullability",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public fun KaType.withNullability(isMarkedNullable: Boolean): KaType

    /**
     * Returns the [KaFlexibleType]'s upper bound, or the type itself if it is not flexible.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.upperBoundIfFlexible' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.upperBoundIfFlexible()",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.upperBoundIfFlexible",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public fun KaType.upperBoundIfFlexible(): KaType = withValidityAssertion {
        (this as? KaFlexibleType)?.upperBound ?: this
    }

    /**
     * Returns the [KaFlexibleType]'s lower bound, or the type itself if it is not flexible.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.lowerBoundIfFlexible' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.lowerBoundIfFlexible()",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.lowerBoundIfFlexible",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public fun KaType.lowerBoundIfFlexible(): KaType = withValidityAssertion {
        (this as? KaFlexibleType)?.lowerBound ?: this
    }

    /**
     * Checks whether this [KaType] is compatible with [that] other type. If they are compatible, the types can have a common subtype.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.hasCommonSubtypeWith' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.hasCommonSubtypeWith(that)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.hasCommonSubtypeWith",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public fun KaType.hasCommonSubtypeWith(that: KaType): Boolean

    /**
     * Collects all the implicit receiver types available at the given [position]. The resulting list is ordered from the outermost to the
     * innermost receiver type.
     */
    @Deprecated(
        message = "The API is obsolete. Use `scopeContext` instead.",
        replaceWith = ReplaceWith(
            expression = "position.containingKtFile.scopeContext(position).implicitReceivers.map { it.type }",
        ),
        level = DeprecationLevel.ERROR,
    )
    public fun collectImplicitReceiverTypes(position: KtElement): List<KaType>

    /**
     * Returns the direct supertypes of the given [KaType].
     *
     * For flexible types, direct supertypes of both the upper and lower bounds are returned. If that's not desirable, use
     * [directSupertypes] on [KaFlexibleType.upperBound] or [KaFlexibleType.lowerBound].
     *
     * #### Example
     *
     * Given `MutableList<String>`, [directSupertypes] returns `List<String>` and `MutableCollection<String>`
     *
     * @param shouldApproximate Whether to approximate [non-denotable][KaTypeInformationProvider.isDenotable] types. For example, the
     * supertype of `List<out String>` is `Collection<CAPTURED out String>`. With approximation set to `true`, `Collection<out String>` is
     * returned instead.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.directSupertypes' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.directSupertypes(shouldApproximate)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.directSupertypes",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public fun KaType.directSupertypes(shouldApproximate: Boolean): Sequence<KaType>

    /**
     * The direct supertypes of the given [KaType].
     *
     * For flexible types, direct supertypes of both the upper and lower bounds are included. If that's not desirable, use
     * [directSupertypes] on [KaFlexibleType.upperBound] or [KaFlexibleType.lowerBound].
     *
     * [Denotable][KaTypeInformationProvider.isDenotable] types are not approximated.
     *
     * #### Example
     *
     * Given `MutableList<String>`, [directSupertypes] contains `List<String>` and `MutableCollection<String>`
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.directSupertypes' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "directSupertypes",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.directSupertypes",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.directSupertypes: Sequence<KaType>
        get() = directSupertypes(shouldApproximate = false)

    /**
     * Returns all supertypes of the given [KaType]. The resulting sequence is ordered by a breadth-first traversal of the class hierarchy,
     * without duplicates.
     *
     * @param shouldApproximate Whether to approximate [non-denotable][KaTypeInformationProvider.isDenotable] types. See [directSupertypes]
     *  for more information.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.allSupertypes' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.allSupertypes(shouldApproximate)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.allSupertypes",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public fun KaType.allSupertypes(shouldApproximate: Boolean): Sequence<KaType>

    /**
     * All supertypes of the given [KaType]. The resulting sequence is ordered by a breadth-first traversal of the class hierarchy, without
     * duplicates.
     *
     * [Denotable][KaTypeInformationProvider.isDenotable] types are not approximated.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.allSupertypes' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "allSupertypes",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.allSupertypes",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.allSupertypes: Sequence<KaType>
        get() = allSupertypes(shouldApproximate = false)

    /**
     * A dispatch receiver type for this symbol if it has any.
     *
     * This property exists for a few use-cases where it's hard to go without it.
     *
     * **Please avoid using it**; it will probably be removed in the future.
     *
     * The property is instantly deprecated, so it's not shown in the completion.
     *
     * @receiver A target callable symbol.
     */
    @Suppress("DeprecatedCallableAddReplaceWith")
    @Deprecated("Avoid using this function")
    public val KaCallableSymbol.dispatchReceiverType: KaType?

    /**
     * The array type's element type if the given [KaType] is a primitive type array or [Array], and `null` otherwise.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.arrayElementType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "arrayElementType",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.arrayElementType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.arrayElementType: KaType?
}

/**
 * **The type has been moved to a new package. Use [org.jetbrains.kotlin.analysis.api.types.KaBuiltinTypes] instead.**
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.KaBuiltinTypes' instead.",
    replaceWith = ReplaceWith(
        expression = "KaBuiltinTypes",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.KaBuiltinTypes",
        ]
    ),
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaBuiltinTypes : org.jetbrains.kotlin.analysis.api.types.KaBuiltinTypes {
    /** The [Int] class type. */
    public abstract override val int: KaType

    /** The [Long] class type. */
    public abstract override val long: KaType

    /** The [Short] class type. */
    public abstract override val short: KaType

    /** The [Byte] class type. */
    public abstract override val byte: KaType

    /** The [Float] class type. */
    public abstract override val float: KaType

    /** The [Double] class type. */
    public abstract override val double: KaType

    /** The [Boolean] class type. */
    public abstract override val boolean: KaType

    /** The [Char] class type. */
    public abstract override val char: KaType

    /** The [String] class type. */
    public abstract override val string: KaType

    /** The [Unit] class type. */
    public abstract override val unit: KaType

    /** The [Nothing] class type. */
    public abstract override val nothing: KaType

    /** The [Any] class type. */
    public abstract override val any: KaType

    /** The [Throwable] class type. */
    public abstract override val throwable: KaType

    /** The `Any?` type. */
    public abstract override val nullableAny: KaType

    /** The `Nothing?` type. */
    public abstract override val nullableNothing: KaType

    /**
     * The [Annotation] type.
     *
     * @since Kotlin 2.1 and IntelliJ IDEA 2024.3
     */
    public abstract override val annotationType: KaType
}

/**
 * [KaType] instances for built-in types.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "builtinTypes",
        "org.jetbrains.kotlin.analysis.api.types.builtinTypes",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val builtinTypes: KaBuiltinTypes
    get() = with(session) { builtinTypes }

/**
 * The representation of [this] in terms of [KaType].
 *
 * Type parameters are substituted with matching type parameter types, e.g. `List<T>` for the `List` class.
 *
 * @see KaTypeCreator
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "defaultType",
        "org.jetbrains.kotlin.analysis.api.types.defaultType",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaClassifierSymbol.defaultType: KaType
    get() = with(session) { defaultType }

/**
 * The common supertype of the given [KaType]s.
 *
 * @throws IllegalArgumentException If the collection of types is empty.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "commonSupertype",
        "org.jetbrains.kotlin.analysis.api.types.commonSupertype",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val Iterable<KaType>.commonSupertype: KaType
    get() = with(session) { commonSupertype }

/**
 * The common supertype of the given [KaType]s.
 *
 * @throws IllegalArgumentException If the array of types is empty.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "commonSupertype",
        "org.jetbrains.kotlin.analysis.api.types.commonSupertype",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val Array<KaType>.commonSupertype: KaType
    get() = with(session) { commonSupertype }

/**
 * Resolves the given [KtTypeReference] to its corresponding [KaType].
 *
 * This may raise an exception if the resolution ends up with an unexpected result.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "type",
        "org.jetbrains.kotlin.analysis.api.types.type",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KtTypeReference.type: KaType
    get() = with(session) { type }

/**
 * Resolves the given [KtDoubleColonExpression] to the [KaType] of its receiver.
 *
 * The result may be `null` if the resolution fails or the resolved callable reference is not a reflection type.
 *
 * #### Example
 *
 * ```kotlin
 * class Foo {
 *     fun bar() { }
 * }
 *
 * val foo = Foo()
 * foo::bar
 * ```
 *
 * Here, `receiverType` for `foo::bar` is `Foo` (the type of `foo`).
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "receiverType",
        "org.jetbrains.kotlin.analysis.api.types.receiverType",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KtDoubleColonExpression.receiverType: KaType?
    get() = with(session) { receiverType }

/**
 * Creates a new [KaType] based on the given type with the updated nullability specified by [isMarkedNullable].
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.withNullability(isMarkedNullable)",
        "org.jetbrains.kotlin.analysis.api.types.withNullability",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public fun KaType.withNullability(isMarkedNullable: Boolean): KaType {
    return with(session) {
        withNullability(
            isMarkedNullable = isMarkedNullable,
        )
    }
}

/**
 * Returns the [KaFlexibleType]'s upper bound, or the type itself if it is not flexible.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.upperBoundIfFlexible()",
        "org.jetbrains.kotlin.analysis.api.types.upperBoundIfFlexible",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public fun KaType.upperBoundIfFlexible(): KaType {
    return with(session) {
        upperBoundIfFlexible()
    }
}

/**
 * Returns the [KaFlexibleType]'s lower bound, or the type itself if it is not flexible.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.lowerBoundIfFlexible()",
        "org.jetbrains.kotlin.analysis.api.types.lowerBoundIfFlexible",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public fun KaType.lowerBoundIfFlexible(): KaType {
    return with(session) {
        lowerBoundIfFlexible()
    }
}

/**
 * Checks whether this [KaType] is compatible with [that] other type. If they are compatible, the types can have a common subtype.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.hasCommonSubtypeWith(that)",
        "org.jetbrains.kotlin.analysis.api.types.hasCommonSubtypeWith",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public fun KaType.hasCommonSubtypeWith(that: KaType): Boolean {
    return with(session) {
        hasCommonSubtypeWith(
            that = that,
        )
    }
}

/**
 * Collects all the implicit receiver types available at the given [position]. The resulting list is ordered from the outermost to the
 * innermost receiver type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "The API is obsolete. Use `scopeContext` instead.",
    replaceWith = ReplaceWith(
        expression = "position.containingKtFile.scopeContext(position).implicitReceivers.map { it.type }",
        imports = ["org.jetbrains.kotlin.analysis.api.components.scopeContext"],
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public fun collectImplicitReceiverTypes(position: KtElement): List<KaType> {
    @Suppress("DEPRECATION_ERROR")
    return with(session) {
        collectImplicitReceiverTypes(
            position = position,
        )
    }
}

/**
 * Returns the direct supertypes of the given [KaType].
 *
 * For flexible types, direct supertypes of both the upper and lower bounds are returned. If that's not desirable, use
 * [directSupertypes] on [KaFlexibleType.upperBound] or [KaFlexibleType.lowerBound].
 *
 * #### Example
 *
 * Given `MutableList<String>`, [directSupertypes] returns `List<String>` and `MutableCollection<String>`
 *
 * @param shouldApproximate Whether to approximate [non-denotable][KaTypeInformationProvider.isDenotable] types. For example, the
 * supertype of `List<out String>` is `Collection<CAPTURED out String>`. With approximation set to `true`, `Collection<out String>` is
 * returned instead.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.directSupertypes(shouldApproximate)",
        "org.jetbrains.kotlin.analysis.api.types.directSupertypes",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public fun KaType.directSupertypes(shouldApproximate: Boolean): Sequence<KaType> {
    return with(session) {
        directSupertypes(
            shouldApproximate = shouldApproximate,
        )
    }
}

/**
 * The direct supertypes of the given [KaType].
 *
 * For flexible types, direct supertypes of both the upper and lower bounds are included. If that's not desirable, use
 * [directSupertypes] on [KaFlexibleType.upperBound] or [KaFlexibleType.lowerBound].
 *
 * [Denotable][KaTypeInformationProvider.isDenotable] types are not approximated.
 *
 * #### Example
 *
 * Given `MutableList<String>`, [directSupertypes] contains `List<String>` and `MutableCollection<String>`
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "directSupertypes",
        "org.jetbrains.kotlin.analysis.api.types.directSupertypes",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.directSupertypes: Sequence<KaType>
    get() = with(session) { directSupertypes }

/**
 * Returns all supertypes of the given [KaType]. The resulting sequence is ordered by a breadth-first traversal of the class hierarchy,
 * without duplicates.
 *
 * @param shouldApproximate Whether to approximate [non-denotable][KaTypeInformationProvider.isDenotable] types. See [directSupertypes]
 *  for more information.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.allSupertypes(shouldApproximate)",
        "org.jetbrains.kotlin.analysis.api.types.allSupertypes",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public fun KaType.allSupertypes(shouldApproximate: Boolean): Sequence<KaType> {
    return with(session) {
        allSupertypes(
            shouldApproximate = shouldApproximate,
        )
    }
}

/**
 * All supertypes of the given [KaType]. The resulting sequence is ordered by a breadth-first traversal of the class hierarchy, without
 * duplicates.
 *
 * [Denotable][KaTypeInformationProvider.isDenotable] types are not approximated.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "allSupertypes",
        "org.jetbrains.kotlin.analysis.api.types.allSupertypes",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.allSupertypes: Sequence<KaType>
    get() = with(session) { allSupertypes }

/**
 * A dispatch receiver type for this symbol if it has any.
 *
 * This property exists for a few use-cases where it's hard to go without it.
 *
 * **Please avoid using it**; it will probably be removed in the future.
 *
 * The property is instantly deprecated, so it's not shown in the completion.
 *
 * @receiver A target callable symbol.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Suppress("DeprecatedCallableAddReplaceWith")
@Deprecated("Avoid using this function")
context(session: KaSession)
public val KaCallableSymbol.dispatchReceiverType: KaType?
    @Suppress("DEPRECATION")
    get() = with(session) { dispatchReceiverType }

/**
 * The array type's element type if the given [KaType] is a primitive type array or [Array], and `null` otherwise.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith(
        "arrayElementType",
        "org.jetbrains.kotlin.analysis.api.types.arrayElementType",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.arrayElementType: KaType?
    get() = with(session) { arrayElementType }
