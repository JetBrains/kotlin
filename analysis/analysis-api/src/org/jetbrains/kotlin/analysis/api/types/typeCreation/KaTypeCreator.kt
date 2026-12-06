/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.types.typeCreation

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.components.KaTypeInformationProvider
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaTypeParameterSymbol
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.types.Variance

/**
 * An entry point for type building facilities.
 *
 * Must only be accessed via [org.jetbrains.kotlin.analysis.api.components.KaTypeCreatorProvider].
 */
@KaExperimentalApi
@KaTypeCreatorDslMarker
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaTypeCreator : KaLifetimeOwner {
    /**
     * Builds a class type with the given [classId].
     *
     * If there are no classes available by [classId], returns [KaClassErrorType].
     *
     * A generic class type can be built by providing type arguments using the [init] block.
     * The caller is supposed to provide the correct number of type arguments for the class.
     * If the number of provided type arguments is lower, missing type arguments are
     * filled with [star projections][KaStarTypeProjection].
     * If there are more type arguments than required, extra arguments are ignored.
     *
     * Type arguments of outer classes (e.g., `String` in `Outer<String>.Inner<Int>`)
     * are provided separately via [KaClassTypeBuilder.outerClasses].
     *
     *  #### Example
     *
     * ```kotlin
     * classType(StandardClassIds.List) {
     *     invariantTypeArgument(builtinTypes.string)
     * }
     * ```
     *
     * @see KaClassTypeBuilder
     */
    @KaExperimentalApi
    public fun classType(classId: ClassId, init: KaClassTypeBuilder.() -> Unit = {}): KaType

    /**
     * Builds a class type from the given class [symbol].
     *
     * If it's impossible to construct a type from [symbol], returns [KaClassErrorType].
     *
     * A generic class type can be built by providing type arguments using the [init] block.
     * The caller is supposed to provide the correct number of type arguments for the class.
     * If the number of provided type arguments is lower, missing type arguments are
     * filled with [star projections][KaStarTypeProjection].
     * If there are more type arguments than required, extra arguments are ignored.
     *
     * Type arguments of outer classes (e.g., `String` in `Outer<String>.Inner<Int>`)
     * are provided separately via [KaClassTypeBuilder.outerClasses].
     *
     * For Kotlin built-in types, consider using the overload that accepts a [ClassId] instead:
     * `classType(StandardClassIds.String)`.
     *
     * #### Example
     *
     * ```kotlin
     * classType(ktClass.classSymbol as KaClassSymbol) {
     *     invariantTypeArgument(builtinTypes.string)
     * }
     * ```
     *
     * @see KaClassTypeBuilder
     */
    @KaExperimentalApi
    public fun classType(symbol: KaClassLikeSymbol, init: KaClassTypeBuilder.() -> Unit = {}): KaType

    /**
     * Builds a [KaTypeParameterType] with the given type parameter symbol.
     */
    @KaExperimentalApi
    public fun typeParameterType(symbol: KaTypeParameterSymbol, init: KaTypeParameterTypeBuilder.() -> Unit = {}): KaTypeParameterType

    /**
     * Builds an array type from the given [elementType].
     * For primitive element types, the [KaArrayTypeBuilder.shouldPreferPrimitiveTypes] option determines
     * whether the array type will be a [primitive array type](https://kotlinlang.org/docs/arrays.html#primitive-type-arrays).
     *
     * Array types are essentially class types and could be built manually via [classType].
     * This builder just provides a more convenient way to construct them.
     *
     * If the type was constructed successfully, returns [KaClassType].
     * Otherwise, returns [KaClassErrorType].
     */
    @KaExperimentalApi
    public fun arrayType(elementType: KaType, init: KaArrayTypeBuilder.() -> Unit = {}): KaType

    /**
     * Builds the underlying array type of a [vararg](https://kotlinlang.org/docs/functions.html#variable-number-of-arguments-varargs)
     * function parameter with the given [elementType].
     *
     * If the type was constructed successfully, returns [KaClassType].
     * Otherwise, returns [KaClassErrorType].
     */
    @KaExperimentalApi
    public fun varargArrayType(elementType: KaType): KaType

    /**
     * Builds a [KaCapturedType] based on the given [type].
     */
    @KaExperimentalApi
    public fun capturedType(type: KaCapturedType, init: KaCapturedTypeBuilder.() -> Unit = {}): KaCapturedType

    /**
     * Builds a [KaCapturedType] with the given [projection].
     *
     * Captured types are only intended to capture non-invariant projections.
     * If [projection] is [KaTypeArgumentWithVariance] with [Variance.INVARIANT] variance, `null` is returned.
     */
    @KaExperimentalApi
    public fun capturedType(projection: KaTypeProjection, init: KaCapturedTypeBuilder.() -> Unit = {}): KaCapturedType?

    /**
     * Builds a [KaDefinitelyNotNullType] wrapping the given [type].
     *
     * If [type] is not nullable, the original type is returned,
     * as wrapping it in [KaDefinitelyNotNullType] is unnecessary.
     */
    @KaExperimentalApi
    public fun definitelyNotNullType(
        type: KaCapturedType,
        init: KaDefinitelyNotNullTypeBuilder.() -> Unit = {}
    ): KaType

    /**
     * Builds a [KaDefinitelyNotNullType] wrapping the given [type].
     *
     * If [type] is not nullable, the original type is returned,
     * as wrapping it in [KaDefinitelyNotNullType] is unnecessary.
     */
    @KaExperimentalApi
    public fun definitelyNotNullType(
        type: KaTypeParameterType,
        init: KaDefinitelyNotNullTypeBuilder.() -> Unit = {}
    ): KaType

    /**
     * Builds a [KaFlexibleType] with initial bounds taken from the given [type].
     *
     * If either of the bounds is [KaFlexibleType] itself, then the corresponding bound of this type is considered instead.
     * I.e., if the upper bound is a [KaFlexibleType], then it's upper bound is taken as the resulting upper bound.
     *
     * If the lower bound is not a subtype of the upper bound, `null` is returned.
     *
     * If both bounds are equal, the bound type is returned,
     * as it's unnecessary to create a flexible type in this case.
     */
    @KaExperimentalApi
    public fun flexibleType(type: KaFlexibleType, init: KaFlexibleTypeBuilder.() -> Unit = {}): KaType?

    /**
     * Builds a [KaFlexibleType].
     *
     * If either of the bounds is [KaFlexibleType] itself, then the corresponding bound of this type is considered instead.
     * I.e., if the upper bound is a [KaFlexibleType], then it's upper bound is taken as the resulting upper bound.
     *
     * If the lower bound is not a subtype of the upper bound, `null` is returned.
     *
     * If both bounds are equal, the bound type is returned,
     * as it's unnecessary to create a flexible type in this case.
     */
    @KaExperimentalApi
    public fun flexibleType(init: KaFlexibleTypeBuilder.() -> Unit = {}): KaType?

    /**
     * Builds a [KaFlexibleType] with [lowerBound] and [upperBound] as bounds.
     *
     * If either of the bounds is [KaFlexibleType] itself, then the corresponding bound of this type is considered instead.
     * I.e., if the upper bound is a [KaFlexibleType], then it's upper bound is taken as the resulting upper bound.
     *
     * If the lower bound is not a subtype of the upper bound, `null` is returned.
     *
     * If both bounds are equal, the bound type is returned,
     * as it's unnecessary to create a flexible type in this case.
     */
    @KaExperimentalApi
    public fun flexibleType(lowerBound: KaType, upperBound: KaType): KaType?

    /**
     * Builds an [KaIntersectionType].
     *
     * The builder returns a normalized version of the intersection,
     * i.e., all duplicated types are removed, nested intersection types are unwrapped, etc.
     *
     * This normalized version isn't always [KaIntersectionType].
     * For example, if there is a [KaFlexibleType] among conjuncts,
     * the intersector might return another [KaFlexibleType] with [KaIntersectionType]s as bounds.
     * That's due to the distributive property of intersection as a mathematical operation: `(A..B) & C = (A & C)..(B & C)`.
     *
     * If there are no conjuncts, returns [Any?][org.jetbrains.kotlin.analysis.api.components.KaBuiltinTypes.nullableAny]
     * as a neutral element of intersection operation.
     * If a single conjunct is passed, returns that conjunct.
     *
     * Note that currently it's impossible to provide annotations in [KaIntersectionTypeBuilder] due to KT-80749.
     */
    @KaExperimentalApi
    public fun intersectionType(init: KaIntersectionTypeBuilder.() -> Unit = {}): KaType

    /**
     * Builds a union type of the [primary type][KaUnionTypeBuilder.primaryType] and the [error types][KaUnionTypeBuilder.errorTypes]
     * in their order, as the compiler builds a union type written in code.
     *
     * Type aliases are expanded, and nested union types are flattened. A primary type [Nothing][KaBuiltinTypes.nothing] or `Nothing?`
     * without annotations is omitted, as in `E1 | E2` and `(E1 | E2)?` written in code, and `Nothing?` makes the result nullable. The
     * result is not always a [KaUnionType]:
     * - Without error types, the primary type is returned as is.
     * - If a single type remains, it is returned, nullable for a `Nothing?` primary type.
     * - If a component other than the first one is an unresolved type, a [KaErrorType] is returned.
     *
     * The restrictions of union types written in code, e.g., that an error component cannot be nullable, aren't checked, and duplicate
     * error types aren't removed.
     *
     * The [annotations][KaUnionTypeBuilder.annotations] are those of the union type itself, so they are not applied to a result that
     * is one of the given types.
     */
    @KaExperimentalApi
    public fun unionType(init: KaUnionTypeBuilder.() -> Unit = {}): KaType

    /**
     * Builds a [KaDynamicType].
     */
    @KaExperimentalApi
    public fun dynamicType(init: KaDynamicTypeBuilder.() -> Unit = {}): KaDynamicType

    /**
     * Builds a [KaFunctionType] based on the given [init] block.
     *
     * Returns a [KaErrorType][org.jetbrains.kotlin.analysis.api.types.KaErrorType] if the arity of the function type, i.e., the
     * total number of its context parameters, receiver, and value parameters, exceeds the maximum arity of its function type
     * kind (see [KaFunctionTypeFamily.maxArity][org.jetbrains.kotlin.analysis.api.types.KaFunctionTypeFamily.maxArity]).
     */
    @KaExperimentalApi
    public fun functionType(init: KaFunctionTypeBuilder.() -> Unit = {}): KaType

    /**
     * Builds a [KaTypeArgumentWithVariance].
     */
    @KaExperimentalApi
    public fun typeProjection(variance: Variance, type: KaType): KaTypeArgumentWithVariance

    /**
     * Builds a [KaTypeArgumentWithVariance].
     */
    @KaExperimentalApi
    public fun typeProjection(variance: Variance, type: KaTypeCreator.() -> KaType): KaTypeArgumentWithVariance

    /**
     * Builds a [KaStarTypeProjection] (`*`).
     */
    @KaExperimentalApi
    public fun starTypeProjection(): KaStarTypeProjection
}

/**
 * A DSL marker used to annotate entities related to the type building infrastructure in [KaTypeCreator].
 */
@DslMarker
@KaExperimentalApi
public annotation class KaTypeCreatorDslMarker

/**
 * A base interface for all concrete type builders.
 *
 * [KaTypeBuilder] is derived from [KaTypeCreator] to extend its type building API
 * while keeping all base endpoints accessible.
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaTypeBuilder : KaTypeCreator

/**
 * A builder interface derived from [KaTypeBuilder] allowing creating annotated types.
 *
 * At the moment, the builder only supports annotations that accept no value arguments.
 *
 * Should only be used for types, for which constructing annotations makes sense.
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaTypeBuilderWithAnnotations : KaTypeBuilder {
    /**
     * A list of annotation [ClassId]s, which are used to construct annotations of the resulting type.
     *
     * @see KaType.annotations
     */
    public val annotations: List<ClassId>

    /**
     * Adds [annotationClassId] to [annotations].
     *
     * Note that the builder only supports annotations that accept no value arguments.
     * All annotation classes requiring value arguments are discarded.
     *
     * @see KaType.annotations
     */
    public fun annotation(annotationClassId: ClassId)

    /**
     * Adds the annotation produced by [annotationClassId] to [annotations].
     *
     * Note that the builder only supports annotations that accept no value arguments.
     * All annotation classes requiring value arguments are discarded.
     *
     * @see KaType.annotations
     */
    public fun annotation(annotationClassId: () -> ClassId)

    /**
     * Adds [annotationClassIds] to [annotations].
     *
     * Note that the builder only supports annotations that accept no value arguments.
     * All annotation classes requiring value arguments are discarded.
     *
     * @see KaType.annotations
     */
    public fun annotations(annotationClassIds: Iterable<ClassId>)

    /**
     * Adds [annotationClassIds] to [annotations].
     *
     * Note that the builder only supports annotations that accept no value arguments.
     * All annotation classes requiring value arguments are discarded.
     *
     * @see KaType.annotations
     */
    public fun annotations(annotationClassIds: () -> Iterable<ClassId>)
}

/**
 * A builder of type arguments for a single class type qualifier, shared by [KaClassTypeBuilder] and [KaTypeQualifierBuilder].
 *
 * @see KaClassTypeBuilder
 * @see KaTypeQualifierBuilder
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaTypeArgumentsBuilder : KaTypeCreator {
    /**
     * List of type arguments that are currently registered in the builder.
     * A type argument can be added using [typeArgument], [typeArguments] or [invariantTypeArgument].
     */
    public val typeArguments: List<KaTypeProjection>

    /**
     * Adds [type] as an [invariant][Variance.INVARIANT] type argument.
     */
    public fun invariantTypeArgument(type: KaType)

    /**
     * Adds [type] as a type argument with the given [variance].
     */
    public fun typeArgument(variance: Variance, type: KaType)

    /**
     * Adds [type] as an [invariant][Variance.INVARIANT] type argument.
     */
    public fun invariantTypeArgument(type: () -> KaType)

    /**
     * Adds [type] as a type argument with the given [variance].
     */
    public fun typeArgument(variance: Variance, type: () -> KaType)

    /**
     * Adds [argument] as a type argument.
     */
    public fun typeArgument(argument: KaTypeProjection)

    /**
     * Adds [argument] as a type argument.
     */
    public fun typeArgument(argument: () -> KaTypeProjection)

    /**
     * Adds [arguments] as type arguments.
     */
    public fun typeArguments(arguments: () -> Iterable<KaTypeProjection>)
}

/**
 * A builder for an outer [qualifier][KaClassType.qualifiers] of a class type. Only the type arguments of the qualifier can be registered.
 *
 * @see KaClassTypeBuilder.outerClasses
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaTypeQualifierBuilder : KaTypeArgumentsBuilder

/**
 * A builder for [KaClassType].
 *
 * Type arguments registered directly in the builder belong to the class itself, i.e., to the last
 * [qualifier][KaClassType.qualifiers] of the resulting type.
 * Type arguments of outer classes are registered via [outerClasses].
 *
 * The caller is supposed to provide the correct number of type arguments for each qualifier.
 * If the number of provided type arguments for some qualifier is lower, missing type arguments are
 * filled with [star projections][KaStarTypeProjection].
 * If there are more type arguments than required for some qualifier, extra arguments are ignored.
 *
 * @see KaTypeCreator.classType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaClassTypeBuilder : KaTypeBuilderWithAnnotations, KaTypeArgumentsBuilder {
    /**
     * Whether the type is marked as nullable, i.e., the type is represented as `T?`.
     *
     * Default value: `false`.
     *
     * @see KaTypeInformationProvider.isMarkedNullable
     */
    public var isMarkedNullable: Boolean

    /**
     * Registers type arguments for the outer classes of the class type.
     *
     * [init] is invoked once for every outer qualifier of the class, i.e., for all [qualifiers][KaClassType.qualifiers]
     * except for the last one, even if some qualifier cannot have type arguments.
     * The qualifiers are visited from the outermost to the innermost ones.
     * [init] receives the index of the qualifier in the [qualifier list][KaClassType.qualifiers] and the symbol of the qualifier.
     *
     * Type arguments are only taken into account for the outer classes whose type parameters are accessible from the class,
     * i.e., the chain of containing classes the class is `inner` to (as in `Outer<String>.Inner<Int>`).
     * For the other outer classes, e.g., containers of a nested class (as `Outer` in `Outer.Nested<Int>`), the type arguments are ignored.
     * Missing type arguments for each qualifier are filled with [star projections][KaStarTypeProjection], and extra type arguments are ignored.
     *
     * #### Example
     *
     * For `class Outer { class Middle<T> { inner class Inner<S> } }`, the type `Outer.Middle<String>.Inner<Int>` can be built as follows:
     *
     * ```kotlin
     * classType(innerClassSymbol) {
     *     invariantTypeArgument(builtinTypes.int)
     *     outerClasses { index, symbol ->
     *         if (symbol.name?.asString() == "Middle") {
     *             invariantTypeArgument(builtinTypes.string)
     *         }
     *     }
     * }
     * ```
     */
    public fun outerClasses(init: KaTypeQualifierBuilder.(index: Int, symbol: KaClassLikeSymbol) -> Unit)
}

/**
 * A builder for [KaTypeParameterType].
 *
 * @see KaTypeCreator.typeParameterType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaTypeParameterTypeBuilder : KaTypeBuilderWithAnnotations {
    /**
     * Whether the type is marked as nullable, i.e., the type is represented as `T?`.
     *
     * Default value: `false`.
     *
     * @see KaTypeInformationProvider.isMarkedNullable
     */
    public var isMarkedNullable: Boolean
}

/**
 * A builder for array types.
 *
 * @see KaTypeCreator.arrayType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaArrayTypeBuilder : KaTypeBuilderWithAnnotations {
    /**
     * Whether the resulting array type is marked as nullable, i.e., the type is represented as `Array<T>?`.
     *
     * Default value: `false`.
     *
     * @see KaTypeInformationProvider.isMarkedNullable
     */
    public var isMarkedNullable: Boolean

    /**
     * Variance that should be used for the resulting boxed array (`Array<T>`).
     * This doesn't affect anything if [shouldPreferPrimitiveTypes] is set to `true` and the given element type is primitive.
     *
     * Default value: [Variance.INVARIANT].
     */
    public var variance: Variance

    /**
     * Whether the builder should try to construct [primitive arrays](https://kotlinlang.org/docs/arrays.html#primitive-type-arrays)
     * (e.g. `IntArray`) for primitive types (e.g. `Int`).
     *
     * Note that nullable primitive types (e.g. `Int?`) are not considered primitive, as they are represented as objects.
     * Thus, for these types, the builder will always produce boxed arrays (e.g. `Array<Int?>`).
     *
     * Default value: `true`.
     */
    public var shouldPreferPrimitiveTypes: Boolean
}

/**
 * A builder for [KaCapturedType].
 *
 * @see KaTypeCreator.capturedType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaCapturedTypeBuilder : KaTypeBuilderWithAnnotations {
    /**
     * Whether the type is marked as nullable, i.e., the type is represented as `T?`.
     *
     * Default value: `false`.
     *
     * @see KaTypeInformationProvider.isMarkedNullable
     */
    public var isMarkedNullable: Boolean
}

/**
 * A builder for [KaDefinitelyNotNullType].
 *
 * @see KaTypeCreator.definitelyNotNullType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaDefinitelyNotNullTypeBuilder : KaTypeBuilderWithAnnotations

/**
 * A builder for [KaFlexibleType].
 *
 * @see KaTypeCreator.flexibleType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaFlexibleTypeBuilder : KaTypeBuilderWithAnnotations {
    /**
     * The lower bound, such as `String` in `String!`.
     *
     * Default value: [Nothing][org.jetbrains.kotlin.analysis.api.components.KaBuiltinTypes.nothing].
     *
     * @see KaFlexibleType.lowerBound
     */
    public var lowerBound: KaType

    /**
     * The upper bound, such as `String?` in `String!`.
     *
     * Default value: [Any?][org.jetbrains.kotlin.analysis.api.components.KaBuiltinTypes.nullableAny].
     *
     * @see KaFlexibleType.upperBound
     */
    public var upperBound: KaType
}

/**
 * A builder for [KaIntersectionType].
 *
 * @see KaTypeCreator.intersectionType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaIntersectionTypeBuilder : KaTypeBuilder {
    /**
     * A set of individual types participating in the intersection.
     */
    public val conjuncts: Set<KaType>

    /**
     * Adds a [conjunct] to the [conjuncts] set.
     */
    public fun conjunct(conjunct: KaType)

    /**
     * Adds a conjunct produced by [conjunct] to the [conjuncts] set.
     */
    public fun conjunct(conjunct: () -> KaType)

    /**
     * Adds a list of conjuncts to the [conjuncts] set.
     */
    public fun conjuncts(conjuncts: () -> Iterable<KaType>)

    /**
     * Adds a list of conjuncts to the [conjuncts] set.
     */
    public fun conjuncts(conjuncts: Iterable<KaType>)
}

/**
 * A builder for [KaUnionType].
 *
 * @see KaTypeCreator.unionType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaUnionTypeBuilder : KaTypeBuilderWithAnnotations {
    /**
     * The first component of the union type, normally its non-error component. An error type given here becomes the first error
     * component.
     *
     * Default value: [Nothing][KaBuiltinTypes.nothing], for a union of error types only.
     */
    public var primaryType: KaType

    /**
     * The error components of the union type.
     */
    public val errorTypes: List<KaType>

    /**
     * Adds an [errorType] to the [errorTypes] list.
     */
    public fun errorType(errorType: KaType)

    /**
     * Adds an error type produced by [errorType] to the [errorTypes] list.
     */
    public fun errorType(errorType: () -> KaType)

    /**
     * Adds the given error types to the [errorTypes] list.
     */
    public fun errorTypes(errorTypes: Iterable<KaType>)

    /**
     * Adds the error types produced by [errorTypes] to the [errorTypes] list.
     */
    public fun errorTypes(errorTypes: () -> Iterable<KaType>)
}

/**
 * A builder for [KaDynamicType].
 *
 * @see KaTypeCreator.dynamicType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaDynamicTypeBuilder : KaTypeBuilderWithAnnotations

/**
 * A builder for [KaFunctionType].
 *
 * @see KaTypeCreator.functionType
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaFunctionTypeBuilder : KaTypeBuilderWithAnnotations {
    /**
     * Whether the type is marked as nullable, i.e., the type is represented as `(R.(T) -> S)?`.
     *
     * Default value: `false`.
     *
     * @see KaTypeInformationProvider.isMarkedNullable
     */
    public var isMarkedNullable: Boolean

    /**
     * Whether the function type is a [suspend type]
     * (https://kotlinlang.org/spec/asynchronous-programming-with-coroutines.html#suspending-functions).
     *
     * Default value: `false`.
     *
     * @see KaFunctionType.isSuspend
     */
    public var isSuspend: Boolean

    /**
     * Whether the function type is a [reflection type]
     * (https://kotlinlang.org/docs/reflection.html#function-references)
     *
     * Default value: `false`.
     *
     * Note that Kotlin prohibits context parameters in reflection types.
     * So all context parameters passed to the builder are discarded when [isReflectType] is `true`.
     *
     * @see KaFunctionType.isReflectType
     */
    public var isReflectType: Boolean

    /**
     * List of context parameters for the function type.
     *
     * Note that Kotlin prohibits context parameters in reflection types.
     * So all context parameters passed to the builder are discarded when [isReflectType] is `true`.
     *
     * @see KaFunctionType.contextParameterTypes
     */
    public val contextParameters: List<KaType>

    /**
     * Adds the given [contextParameter] to the [contextParameters] list.
     *
     * Note that Kotlin prohibits context parameters in reflection types.
     * So all context parameters passed to the builder are discarded when [isReflectType] is `true`.
     */
    public fun contextParameter(contextParameter: KaType)

    /**
     * Adds the type produced by [contextParameter] to the [contextParameters] list.
     *
     * Note that Kotlin prohibits context parameters in reflection types.
     * So all context parameters passed to the builder are discarded when [isReflectType] is `true`.
     */
    public fun contextParameter(contextParameter: () -> KaType)

    /**
     * Function receiver type.
     *
     * Default value: `null`.
     *
     * @see KaFunctionType.receiverType
     */
    public var receiverType: KaType?

    /**
     * Function value parameters.
     *
     * @see KaFunctionType.parameters
     */
    public val valueParameters: List<KaFunctionValueParameter>

    /**
     * Adds a value parameter with the given [name] and [type] to the [valueParameters] list.
     */
    public fun valueParameter(name: Name?, type: KaType)

    /**
     * Adds a value parameter with the given [name] and type produced by [type] to the [valueParameters] list.
     */
    public fun valueParameter(name: Name?, type: () -> KaType)

    /**
     * Function return type.
     *
     * Default value: [Unit][org.jetbrains.kotlin.analysis.api.components.KaBuiltinTypes.unit].
     *
     * @see KaFunctionType.returnType
     */
    public var returnType: KaType
}
