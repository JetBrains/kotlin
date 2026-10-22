/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.analysis.api.components

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaObsoleteComponentApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaTypeParameterSymbol
import org.jetbrains.kotlin.analysis.api.types.KaStarTypeProjection
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.KaTypeParameterType
import org.jetbrains.kotlin.analysis.api.types.KaTypeProjection
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.types.Variance

/**
 * The session component which [builds][buildClassType] types from class IDs, symbols, and other types.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Session components are an implementation detail of the legacy 'KaSession' API. Use the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaSessionComponentImplementationDetail
@SubclassOptInRequired(KaSessionComponentImplementationDetail::class)
public interface KaTypeCreator : KaLifetimeOwner {
    /**
     * Builds a class type with the given class ID.
     *
     * A generic class type can be built by providing type arguments using the [init] block.
     * The caller is supposed to provide the correct number of type arguments for the class.
     *
     * For Kotlin built-in types, consider using the overload that accepts a [KaClassLikeSymbol] instead:
     * `buildClassType(builtinTypes.string)`.
     *
     *  #### Example
     *
     * ```kotlin
     * buildClassType(ClassId.fromString("kotlin/collections/List")) {
     *     argument(buildClassType(ClassId.fromString("kotlin/String")))
     * }
     * ```
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    public fun buildClassType(classId: ClassId, init: KaClassTypeBuilder.() -> Unit = {}): KaType

    /**
     * Builds a class type with the given class symbol.
     *
     * A generic class type can be built by providing type arguments using the [init] block.
     * The caller is supposed to provide the correct number of type arguments for the class.
     *
     * #### Example
     *
     * ```kotlin
     * buildClassType(builtinTypes.string)
     * ```
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    public fun buildClassType(symbol: KaClassLikeSymbol, init: KaClassTypeBuilder.() -> Unit = {}): KaType

    /**
     * Builds a boxed / primitive (depending on the [init] block) array type from the given [elementType].
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun buildArrayType(elementType: KaType, init: KaArrayTypeBuilder.() -> Unit = {}): KaType

    /**
     * Builds the underlying array type of [vararg](https://kotlinlang.org/docs/functions.html#variable-number-of-arguments-varargs)
     * function parameter with the given [elementType].
     *
     * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun buildVarargArrayType(elementType: KaType): KaType

    /**
     * Builds a [KaTypeParameterType] with the given type parameter symbol.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    public fun buildTypeParameterType(symbol: KaTypeParameterSymbol, init: KaTypeParameterTypeBuilder.() -> Unit = {}): KaTypeParameterType

    /**
     * Builds a [KaStarTypeProjection] (`*`).
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun buildStarTypeProjection(): KaStarTypeProjection
}

/**
 * The base interface of the builders which configure the types created by [KaTypeCreator].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaTypeBuilder : KaLifetimeOwner

/**
 * A builder for class types.
 *
 * @see KaTypeCreator.buildClassType
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaClassTypeBuilder : KaTypeBuilder {
    /**
     * Whether the type is marked as nullable, i.e. the type is represented as `T?`.
     *
     * Default value: `false`.
     *
     * @see KaTypeInformationProvider.isMarkedNullable
     *
     * @since Kotlin 2.2.20 and IntelliJ IDEA 2025.2
     */
    public var isMarkedNullable: Boolean

    public val arguments: List<KaTypeProjection>

    /**
     * Adds a type projection as an [argument] to the class type.
     */
    public fun argument(argument: KaTypeProjection)

    /**
     * Adds a [type] argument to the class type, with the given [variance].
     */
    public fun argument(type: KaType, variance: Variance = Variance.INVARIANT)
}

/**
 * A builder for type parameter types.
 *
 * @see KaTypeCreator.buildTypeParameterType
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaTypeParameterTypeBuilder : KaTypeBuilder {
    /**
     * Whether the type is marked as nullable, i.e. the type is represented as `T?`.
     *
     * Default value: `false`.
     *
     * @see KaTypeInformationProvider.isMarkedNullable
     *
     * @since Kotlin 2.2.20 and IntelliJ IDEA 2025.2
     */
    public var isMarkedNullable: Boolean
}

/**
 * A builder for array types.
 *
 * @see KaTypeCreator.buildTypeParameterType
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaArrayTypeBuilder : KaTypeBuilder {
    /**
     * Whether the resulting array type is marked as nullable, i.e., the type is represented as `T?`.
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
 * Builds a class type with the given class ID.
 *
 * A generic class type can be built by providing type arguments using the [init] block.
 * The caller is supposed to provide the correct number of type arguments for the class.
 *
 * For Kotlin built-in types, consider using the overload that accepts a [KaClassLikeSymbol] instead:
 * `buildClassType(builtinTypes.string)`.
 *
 *  #### Example
 *
 * ```kotlin
 * buildClassType(ClassId.fromString("kotlin/collections/List")) {
 *     argument(buildClassType(ClassId.fromString("kotlin/String")))
 * }
 * ```
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
context(session: KaSession)
public fun buildClassType(classId: ClassId, init: KaClassTypeBuilder.() -> Unit = {}): KaType {
    return with(session) {
        buildClassType(
            classId = classId,
            init = init,
        )
    }
}

/**
 * Builds a class type with the given class symbol.
 *
 * A generic class type can be built by providing type arguments using the [init] block.
 * The caller is supposed to provide the correct number of type arguments for the class.
 *
 * #### Example
 *
 * ```kotlin
 * buildClassType(builtinTypes.string)
 * ```
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
context(session: KaSession)
public fun buildClassType(symbol: KaClassLikeSymbol, init: KaClassTypeBuilder.() -> Unit = {}): KaType {
    return with(session) {
        buildClassType(
            symbol = symbol,
            init = init,
        )
    }
}

/**
 * Builds a boxed / primitive (depending on the [init] block) array type from the given [elementType].
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@KaExperimentalApi
context(session: KaSession)
public fun buildArrayType(elementType: KaType, init: KaArrayTypeBuilder.() -> Unit = {}): KaType {
    return with(session) {
        buildArrayType(
            elementType = elementType,
            init = init,
        )
    }
}

/**
 * Builds the underlying array type of [vararg](https://kotlinlang.org/docs/functions.html#variable-number-of-arguments-varargs)
 * function parameter with the given [elementType].
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@KaExperimentalApi
context(session: KaSession)
public fun buildVarargArrayType(elementType: KaType): KaType {
    return with(session) {
        buildVarargArrayType(
            elementType = elementType,
        )
    }
}

/**
 * Builds a [KaTypeParameterType] with the given type parameter symbol.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
context(session: KaSession)
public fun buildTypeParameterType(symbol: KaTypeParameterSymbol, init: KaTypeParameterTypeBuilder.() -> Unit = {}): KaTypeParameterType {
    return with(session) {
        buildTypeParameterType(
            symbol = symbol,
            init = init,
        )
    }
}

/**
 * Builds a [KaStarTypeProjection] (`*`).
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator' from the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@KaExperimentalApi
context(session: KaSession)
public fun buildStarTypeProjection(): KaStarTypeProjection {
    return with(session) {
        buildStarTypeProjection()
    }
}
