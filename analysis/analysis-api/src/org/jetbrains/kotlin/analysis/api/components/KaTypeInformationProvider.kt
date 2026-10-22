/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.analysis.api.components

import org.jetbrains.kotlin.analysis.api.*
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.name.ClassId

/**
 * The session component which provides information about types,
 * such as whether a type [is denotable][isDenotable] or [is a function type][isFunctionType].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Session components are an implementation detail of the legacy 'KaSession' API. Use the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaSessionComponentImplementationDetail
@SubclassOptInRequired(KaSessionComponentImplementationDetail::class)
public interface KaTypeInformationProvider : KaLifetimeOwner {
    /**
     * Whether the [KaType] is denotable. A [denotable type](https://kotlinlang.org/spec/type-system.html#type-kinds) can be expressed in
     * Kotlin code, as opposed to being only constructible via compiler type operations (such as type inference).
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.isDenotable' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isDenotable",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.isDenotable",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isDenotable: Boolean

    /**
     * Whether the [KaType] is a [functional interface type](https://kotlinlang.org/docs/fun-interfaces.html), such as [Runnable]. Such
     * types are also known as SAM types.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.isFunctionalInterface' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isFunctionalInterface",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.isFunctionalInterface",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isFunctionalInterface: Boolean

    /**
     * The [function type family][KaFunctionTypeFamily] of the given [KaType], or `null` if the type is not a function type.
     *
     * For example, `(Int) -> String` belongs to the [Function][KaBuiltinFunctionTypeFamilies.function] family,
     * while `suspend () -> Unit` belongs to the [SuspendFunction][KaBuiltinFunctionTypeFamilies.suspendFunction] family.
     *
     * The family is determined on the fully expanded type, so a non-null family does not imply that the type itself is
     * a [org.jetbrains.kotlin.analysis.api.types.KaFunctionType] (e.g., for a type alias of a function type).
     *
     * @see KaBuiltinFunctionTypeFamilies
     *
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.functionTypeFamily' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    public val KaType.functionTypeFamily: KaFunctionTypeFamily?

    /**
     * Whether the [KaType] is a [kotlin.Function] type.
     */
    @Deprecated(
        message = "Use 'functionTypeFamily == builtinFunctionTypeFamilies.function' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.functionTypeFamily == builtinFunctionTypeFamilies.function",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
                "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isFunctionType: Boolean

    /**
     * Whether the [KaType] is a [kotlin.reflect.KFunction] type.
     */
    @Deprecated(
        message = "Use 'functionTypeFamily == builtinFunctionTypeFamilies.kFunction' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.functionTypeFamily == builtinFunctionTypeFamilies.kFunction",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
                "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isKFunctionType: Boolean

    /**
     * Whether the [KaType] is a [suspend function](https://kotlinlang.org/spec/asynchronous-programming-with-coroutines.html#suspending-functions)
     * type.
     */
    @Deprecated(
        message = "Use 'functionTypeFamily == builtinFunctionTypeFamilies.suspendFunction' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.functionTypeFamily == builtinFunctionTypeFamilies.suspendFunction",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
                "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isSuspendFunctionType: Boolean

    /**
     * Whether the [KaType] is a `KSuspendFunction` type.
     */
    @Deprecated(
        message = "Use 'functionTypeFamily == builtinFunctionTypeFamilies.kSuspendFunction' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.functionTypeFamily == builtinFunctionTypeFamilies.kSuspendFunction",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
                "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isKSuspendFunctionType: Boolean

    /**
     * Whether a public value of the [KaType] can potentially be `null`.
     *
     * If a type can be `null`, it means that this type is not a subtype of [Any]. However, it does not mean one can assign `null` to a
     * variable of this type. It may be unknown whether this type can accept `null`.
     *
     * #### Example
     *
     * A public value of type `T : Any?` can potentially be `null`. But one cannot assign `null` to such a variable because the instantiated
     * type may not be nullable.
     */
    @KaNoContextParameterBridgeRequired
    @Deprecated("Use `isNullable` instead", ReplaceWith("this.isNullable"), level = DeprecationLevel.HIDDEN)
    public val KaType.canBeNull: Boolean
        get() = isNullable

    /**
     * Whether a public value of the [KaType] can potentially be `null`.
     *
     * If a type can be `null`, it means that this type is not a subtype of [Any]. However, it does not mean one can assign `null` to a
     * variable of this type. It may be unknown whether this type can accept `null`.
     *
     * #### Example
     *
     * A public value of type `T : Any?` can potentially be `null`. But one cannot assign `null` to such a variable because the instantiated
     * type may not be nullable.
     *
     * @since Kotlin 2.2.20 and IntelliJ IDEA 2025.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.isNullable' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isNullable",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.isNullable",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isNullable: Boolean

    /**
     * Whether the [KaType] is explicitly marked as nullable, i.e., is represented as `T?`.
     *
     * Note that this property just reflects the presence of nullability in the type signature,
     * and sometimes [isMarkedNullable] being false doesn't imply that the given type cannot hold `null` or be assigned with it.
     *
     * For example, [isMarkedNullable] doesn't expand type aliases to check the nullability of their underlying type:
     * ```kotlin
     * typealias NonMarkedNullableAlias = String?
     *
     * fun main() {
     *     val x: NonMarkedNullableAlias = null
     * }
     * ```
     * The type of `x` is `NonMarkedNullableAlias`, which is not marked as nullable. However, it still represents a nullable type and can hold `null` and can be assigned with that.
     *
     * To explicitly check whether a type can potentially hold `null`, use [isNullable].
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.isMarkedNullable' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isMarkedNullable",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.isMarkedNullable",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isMarkedNullable: Boolean

    /**
     * Whether the [KaType] is a [org.jetbrains.kotlin.analysis.api.types.KaFlexibleType] / [org.jetbrains.kotlin.analysis.api.types.KaDynamicType] with flexible nullability or [org.jetbrains.kotlin.analysis.api.types.KaErrorType] with unknown nullability.
     * Both safe and ordinary calls are valid on such types.
     *
     * Note that a flexible / dynamic type has a flexible nullability when the lower bound is non-nullable and the upper bound is nullable.
     * E.g. `T!` has `T` as the lower bound and `T?` as the upper bound, hence it has a flexible nullability.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.hasFlexibleNullability' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.hasFlexibleNullability",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.hasFlexibleNullability",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.hasFlexibleNullability: Boolean

    /**
     * Whether the [KaType] is a [Unit] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.UNIT' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.UNIT",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isUnitType: Boolean

    /**
     * Whether the [KaType] is an [Int] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.INT' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.INT",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isIntType: Boolean

    /**
     * Whether the [KaType] is a [Long] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.LONG' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.LONG",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isLongType: Boolean

    /**
     * Whether the [KaType] is a [Short] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.SHORT' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.SHORT",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isShortType: Boolean

    /**
     * Whether the [KaType] is a [Byte] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.BYTE' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.BYTE",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isByteType: Boolean

    /**
     * Whether the [KaType] is a [Float] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.FLOAT' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.FLOAT",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isFloatType: Boolean

    /**
     * Whether the [KaType] is a [Double] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.DOUBLE' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.DOUBLE",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isDoubleType: Boolean

    /**
     * Whether the [KaType] is a [Char] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.CHAR' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.CHAR",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isCharType: Boolean

    /**
     * Whether the [KaType] is a [Boolean] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.BOOLEAN' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.BOOLEAN",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isBooleanType: Boolean

    /**
     * Whether the [KaType] is a [String] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.STRING' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.STRING",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isStringType: Boolean

    /**
     * Whether the [KaType] is a [CharSequence] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.CHAR_SEQUENCE' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.CHAR_SEQUENCE",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isCharSequenceType: Boolean

    /**
     * Whether the [KaType] is an [Any] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.ANY' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.ANY",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isAnyType: Boolean

    /**
     * Whether the [KaType] is a [Nothing] type.
     */
    @Deprecated(
        message = "Use 'classId == KaStandardTypeClassIds.NOTHING' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == KaStandardTypeClassIds.NOTHING",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isNothingType: Boolean

    /**
     * Whether the [KaType] is a [UInt] type.
     */
    @Deprecated(
        message = "Use 'classId == StandardClassIds.UInt' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == StandardClassIds.UInt",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.name.StandardClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isUIntType: Boolean

    /**
     * Whether the [KaType] is a [ULong] type.
     */
    @Deprecated(
        message = "Use 'classId == StandardClassIds.ULong' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == StandardClassIds.ULong",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.name.StandardClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isULongType: Boolean

    /**
     * Whether the [KaType] is a [UShort] type.
     */
    @Deprecated(
        message = "Use 'classId == StandardClassIds.UShort' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == StandardClassIds.UShort",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.name.StandardClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isUShortType: Boolean

    /**
     * Whether the [KaType] is a [UByte] type.
     */
    @Deprecated(
        message = "Use 'classId == StandardClassIds.UByte' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == StandardClassIds.UByte",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.name.StandardClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isUByteType: Boolean

    /**
     * The class symbol backing the given [KaType], if available.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.expandedSymbol' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.expandedSymbol",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.expandedSymbol",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.expandedSymbol: KaClassSymbol?

    /**
     * The type that corresponds to the given [KaType] with fully expanded type aliases.
     *
     * Type aliases are usually expanded immediately by the compiler, so most [KaType]s should already present in their expanded forms.
     * Nonetheless, it is possible to obtain unexpanded types from the Analysis API, and [fullyExpandedType] may be used to expand type
     * aliases in such types.
     *
     * #### Example
     *
     * ```kotlin
     * interface Base
     *
     * typealias FirstAlias = @Anno1 Base
     * typealias SecondAlias = @Anno2 FirstAlias
     *
     * fun foo(): @Anno3 SecondAlias = TODO()
     * ```
     *
     * The return type of `foo()` will be `@Anno3 @Anno2 @Anno1 Base` instead of `@Anno3 SecondAlias`
     *
     * @see KaType.abbreviation
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.fullyExpandedType' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.fullyExpandedType",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.fullyExpandedType",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.fullyExpandedType: KaType

    /**
     * Whether the [KaType] is an array or a primitive array type.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.isArrayOrPrimitiveArray' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isArrayOrPrimitiveArray",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.isArrayOrPrimitiveArray",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isArrayOrPrimitiveArray: Boolean

    /**
     * Whether the [KaType] is an array or a primitive array type, and its element is also an array type.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.isNestedArray' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isNestedArray",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.isNestedArray",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isNestedArray: Boolean

    /**
     * Checks whether the given [KaType] is a class type with the given [ClassId].
     */
    @Deprecated(
        message = "Use the 'classId' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId == classId",
            imports = ["org.jetbrains.kotlin.analysis.api.types.classId"],
        ),
        level = DeprecationLevel.ERROR,
    )
    public fun KaType.isClassType(classId: ClassId): Boolean

    /**
     * Whether the [KaType] is a primitive type.
     */
    @Deprecated(
        message = "Use 'classId in KaStandardTypeClassIds.PRIMITIVES' instead.",
        replaceWith = ReplaceWith(
            expression = "this.classId in KaStandardTypeClassIds.PRIMITIVES",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.classId",
                "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaType.isPrimitive: Boolean

    /**
     * The default initializer for the given [KaType], or `null` if the type is neither nullable, a primitive, nor a string.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.defaultInitializer' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.defaultInitializer",
            imports = [
                "org.jetbrains.kotlin.analysis.api.types.defaultInitializer",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public val KaType.defaultInitializer: String?

    /**
     * Provides access to the built-in [function type families][KaFunctionTypeFamily].
     *
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    public val builtinFunctionTypeFamilies: KaBuiltinFunctionTypeFamilies
}

/**
 * **The type has been moved to a new package. Use [org.jetbrains.kotlin.analysis.api.types.KaFunctionTypeFamily] instead.**
 *
 * Describes a family of numbered function types such as `Function0`, `Function1`, ..., `FunctionN`.
 *
 * Kotlin has the following built-in function type families:
 * - `Function` — regular function types, e.g., `(Int) -> String`
 * - `SuspendFunction` — suspend function types, e.g., `suspend () -> Unit`
 * - `KFunction` — reflection types for regular functions
 * - `KSuspendFunction` — reflection types for suspend functions
 *
 * Compiler plugins may introduce additional custom function type families.
 *
 * Families are compared by value: two instances are equal if they represent the same family, so a type's family can be
 * checked with `==` against the [built-in families][KaBuiltinFunctionTypeFamilies].
 *
 * @see KaTypeInformationProvider.functionTypeFamily
 * @see KaBuiltinFunctionTypeFamilies
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.KaFunctionTypeFamily' instead.",
    replaceWith = ReplaceWith(
        expression = "KaFunctionTypeFamily",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.KaFunctionTypeFamily",
        ]
    ),
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaFunctionTypeFamily : org.jetbrains.kotlin.analysis.api.types.KaFunctionTypeFamily {
    /**
     * Whether this family represents reflection function types (`KFunction`, `KSuspendFunction`).
     */
    override val isReflect: Boolean

    /**
     * Whether this family represents suspend function types (`SuspendFunction`, `KSuspendFunction`).
     */
    override val isSuspend: Boolean

    /**
     * Whether function types in this family can be inlined by the compiler.
     *
     * For built-in families, `Function` and `SuspendFunction` are inlinable, while `KFunction` and `KSuspendFunction` are not.
     */
    override val isInlinable: Boolean

    /**
     * The maximum number of parameters supported by function types in this family.
     */
    override val maxArity: Int

    /**
     * Whether function references with a simple function type (e.g., `Function0`, `KFunction0`) can be converted to this family.
     */
    override val supportsConversionFromSimpleFunctionType: Boolean

    /**
     * The class name prefix shared by all types in this family.
     *
     * For example, `"Function"` for the `Function` family, `"SuspendFunction"` for the `SuspendFunction` family.
     */
    override val nameBase: String

    /**
     * Returns the [ClassId] of the function type interface for the given [arity].
     *
     * For example, `classId(2)` on the `Function` family returns the [ClassId] for `kotlin.Function2`.
     */
    override fun classId(arity: Int): ClassId
}

/**
 * **The type has been moved to a new package. Use [org.jetbrains.kotlin.analysis.api.types.KaBuiltinFunctionTypeFamilies] instead.**
 *
 * Provides access to the four built-in [function type families][KaFunctionTypeFamily].
 *
 * @see KaTypeInformationProvider.builtinFunctionTypeFamilies
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.KaBuiltinFunctionTypeFamilies' instead.",
    replaceWith = ReplaceWith(
        expression = "KaBuiltinFunctionTypeFamilies",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.KaBuiltinFunctionTypeFamilies",
        ]
    ),
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaBuiltinFunctionTypeFamilies : org.jetbrains.kotlin.analysis.api.types.KaBuiltinFunctionTypeFamilies {
    /**
     * The `Function` family representing regular function types
     * (e.g., `Function0`, `Function1`, ..., `FunctionN`).
     */
    override val function: KaFunctionTypeFamily

    /**
     * The `SuspendFunction` family representing suspend function types
     * (e.g., `SuspendFunction0`, `SuspendFunction1`, ..., `SuspendFunctionN`).
     */
    override val suspendFunction: KaFunctionTypeFamily

    /**
     * The `KFunction` family representing reflection types for regular functions
     * (e.g., `KFunction0`, `KFunction1`, ..., `KFunctionN`).
     */
    override val kFunction: KaFunctionTypeFamily

    /**
     * The `KSuspendFunction` family representing reflection types for suspend functions
     * (e.g., `KSuspendFunction0`, `KSuspendFunction1`, ..., `KSuspendFunctionN`).
     */
    override val kSuspendFunction: KaFunctionTypeFamily
}

/**
 * The object contains [ClassId]s of well known Kotlin types.
 *
 * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds' instead.",
    replaceWith = ReplaceWith("KaStandardTypeClassIds", "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds"),
    level = DeprecationLevel.HIDDEN,
)
public object KaStandardTypeClassIds {
    /** The [Unit] class ID. */
    public val UNIT: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.UNIT

    /** The [Int] class ID. */
    public val INT: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.INT

    /** The [Long] class ID. */
    public val LONG: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.LONG

    /** The [Short] class ID. */
    public val SHORT: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.SHORT

    /** The [Byte] class ID. */
    public val BYTE: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.BYTE

    /** The [Float] class ID. */
    public val FLOAT: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.FLOAT

    /** The [Double] class ID. */
    public val DOUBLE: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.DOUBLE

    /** The [Char] class ID. */
    public val CHAR: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.CHAR

    /** The [Boolean] class ID. */
    public val BOOLEAN: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.BOOLEAN

    /** The [String] class ID. */
    public val STRING: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.STRING

    /** The [CharSequence] class ID. */
    public val CHAR_SEQUENCE: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.CHAR_SEQUENCE

    /** The [Any] class ID. */
    public val ANY: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.ANY

    /** The [Nothing] class ID. */
    public val NOTHING: ClassId get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.NOTHING

    /** A set of primitive class IDs. */
    public val PRIMITIVES: Set<ClassId> get() = org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds.PRIMITIVES
}

/**
 * The [ClassId]s of the standard library types.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated("Use `KaStandardTypeClassIds` instead", ReplaceWith("KaStandardTypeClassIds"), level = DeprecationLevel.HIDDEN)
@Suppress("DEPRECATION_ERROR")
public object DefaultTypeClassIds {
    /** The [Unit] class ID. */
    public val UNIT: ClassId get() = KaStandardTypeClassIds.UNIT

    /** The [Int] class ID. */
    public val INT: ClassId get() = KaStandardTypeClassIds.INT

    /** The [Long] class ID. */
    public val LONG: ClassId get() = KaStandardTypeClassIds.LONG

    /** The [Short] class ID. */
    public val SHORT: ClassId get() = KaStandardTypeClassIds.SHORT

    /** The [Byte] class ID. */
    public val BYTE: ClassId get() = KaStandardTypeClassIds.BYTE

    /** The [Float] class ID. */
    public val FLOAT: ClassId get() = KaStandardTypeClassIds.FLOAT

    /** The [Double] class ID. */
    public val DOUBLE: ClassId get() = KaStandardTypeClassIds.DOUBLE

    /** The [Char] class ID. */
    public val CHAR: ClassId get() = KaStandardTypeClassIds.CHAR

    /** The [Boolean] class ID. */
    public val BOOLEAN: ClassId get() = KaStandardTypeClassIds.BOOLEAN

    /** The [String] class ID. */
    public val STRING: ClassId get() = KaStandardTypeClassIds.STRING

    /** The [CharSequence] class ID. */
    public val CHAR_SEQUENCE: ClassId get() = KaStandardTypeClassIds.CHAR_SEQUENCE

    /** The [Any] class ID. */
    public val ANY: ClassId get() = KaStandardTypeClassIds.ANY

    /** The [Nothing] class ID. */
    public val NOTHING: ClassId get() = KaStandardTypeClassIds.NOTHING

    /** A set of primitive class IDs. */
    public val PRIMITIVES: Set<ClassId> get() = KaStandardTypeClassIds.PRIMITIVES
}

/**
 * Whether the [KaType] is denotable. A [denotable type](https://kotlinlang.org/spec/type-system.html#type-kinds) can be expressed in
 * Kotlin code, as opposed to being only constructible via compiler type operations (such as type inference).
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith("this.isDenotable", "org.jetbrains.kotlin.analysis.api.types.isDenotable"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isDenotable: Boolean
    get() = with(session) { isDenotable }

/**
 * Whether the [KaType] is a [functional interface type](https://kotlinlang.org/docs/fun-interfaces.html), such as [Runnable]. Such
 * types are also known as SAM types.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith("this.isFunctionalInterface", "org.jetbrains.kotlin.analysis.api.types.isFunctionalInterface"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isFunctionalInterface: Boolean
    get() = with(session) { isFunctionalInterface }

/**
 * Whether the [KaType] is a [kotlin.Function] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'functionTypeFamily' instead.",
    replaceWith = ReplaceWith(
        expression = "this.functionTypeFamily == builtinFunctionTypeFamilies.function",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
            "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isFunctionType: Boolean
    get() = with(session) { isFunctionType }

/**
 * Whether the [KaType] is a [kotlin.reflect.KFunction] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'functionTypeFamily' instead.",
    replaceWith = ReplaceWith(
        expression = "this.functionTypeFamily == builtinFunctionTypeFamilies.kFunction",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
            "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isKFunctionType: Boolean
    get() = with(session) { isKFunctionType }

/**
 * Whether the [KaType] is a [suspend function](https://kotlinlang.org/spec/asynchronous-programming-with-coroutines.html#suspending-functions)
 * type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'functionTypeFamily' instead.",
    replaceWith = ReplaceWith(
        expression = "this.functionTypeFamily == builtinFunctionTypeFamilies.suspendFunction",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
            "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isSuspendFunctionType: Boolean
    get() = with(session) { isSuspendFunctionType }

/**
 * Whether the [KaType] is a `KSuspendFunction` type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use 'functionTypeFamily' instead.",
    replaceWith = ReplaceWith(
        expression = "this.functionTypeFamily == builtinFunctionTypeFamilies.kSuspendFunction",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
            "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isKSuspendFunctionType: Boolean
    get() = with(session) { isKSuspendFunctionType }

/**
 * Whether a public value of the [KaType] can potentially be `null`.
 *
 * If a type can be `null`, it means that this type is not a subtype of [Any]. However, it does not mean one can assign `null` to a
 * variable of this type. It may be unknown whether this type can accept `null`.
 *
 * #### Example
 *
 * A public value of type `T : Any?` can potentially be `null`. But one cannot assign `null` to such a variable because the instantiated
 * type may not be nullable.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith("this.isNullable", "org.jetbrains.kotlin.analysis.api.types.isNullable"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isNullable: Boolean
    get() = with(session) { isNullable }

/**
 * Whether the [KaType] is explicitly marked as nullable, i.e., is represented as `T?`.
 *
 * Note that this property just reflects the presence of nullability in the type signature,
 * and sometimes [isMarkedNullable] being false doesn't imply that the given type cannot hold `null` or be assigned with it.
 *
 * For example, [isMarkedNullable] doesn't expand type aliases to check the nullability of their underlying type:
 * ```kotlin
 * typealias NonMarkedNullableAlias = String?
 *
 * fun main() {
 *     val x: NonMarkedNullableAlias = null
 * }
 * ```
 * The type of `x` is `NonMarkedNullableAlias`, which is not marked as nullable. However, it still represents a nullable type and can hold `null` and can be assigned with that.
 *
 * To explicitly check whether a type can potentially hold `null`, use [isNullable].
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith("this.isMarkedNullable", "org.jetbrains.kotlin.analysis.api.types.isMarkedNullable"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isMarkedNullable: Boolean
    get() = with(session) { isMarkedNullable }

/**
 * Whether the [KaType] is a [org.jetbrains.kotlin.analysis.api.types.KaFlexibleType] / [org.jetbrains.kotlin.analysis.api.types.KaDynamicType] with flexible nullability or [org.jetbrains.kotlin.analysis.api.types.KaErrorType] with unknown nullability.
 * Both safe and ordinary calls are valid on such types.
 *
 * Note that a flexible / dynamic type has a flexible nullability when the lower bound is non-nullable and the upper bound is nullable.
 * E.g. `T!` has `T` as the lower bound and `T?` as the upper bound, hence it has a flexible nullability.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith("this.hasFlexibleNullability", "org.jetbrains.kotlin.analysis.api.types.hasFlexibleNullability"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.hasFlexibleNullability: Boolean
    get() = with(session) { hasFlexibleNullability }

/**
 * Whether the [KaType] is a [Unit] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.UNIT",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isUnitType: Boolean
    get() = with(session) { isUnitType }

/**
 * Whether the [KaType] is an [Int] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.INT",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isIntType: Boolean
    get() = with(session) { isIntType }

/**
 * Whether the [KaType] is a [Long] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.LONG",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isLongType: Boolean
    get() = with(session) { isLongType }

/**
 * Whether the [KaType] is a [Short] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.SHORT",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isShortType: Boolean
    get() = with(session) { isShortType }

/**
 * Whether the [KaType] is a [Byte] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.BYTE",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isByteType: Boolean
    get() = with(session) { isByteType }

/**
 * Whether the [KaType] is a [Float] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.FLOAT",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isFloatType: Boolean
    get() = with(session) { isFloatType }

/**
 * Whether the [KaType] is a [Double] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.DOUBLE",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isDoubleType: Boolean
    get() = with(session) { isDoubleType }

/**
 * Whether the [KaType] is a [Char] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.CHAR",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isCharType: Boolean
    get() = with(session) { isCharType }

/**
 * Whether the [KaType] is a [Boolean] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.BOOLEAN",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isBooleanType: Boolean
    get() = with(session) { isBooleanType }

/**
 * Whether the [KaType] is a [String] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.STRING",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isStringType: Boolean
    get() = with(session) { isStringType }

/**
 * Whether the [KaType] is a [CharSequence] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.CHAR_SEQUENCE",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isCharSequenceType: Boolean
    get() = with(session) { isCharSequenceType }

/**
 * Whether the [KaType] is an [Any] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.ANY",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isAnyType: Boolean
    get() = with(session) { isAnyType }

/**
 * Whether the [KaType] is a [Nothing] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == KaStandardTypeClassIds.NOTHING",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isNothingType: Boolean
    get() = with(session) { isNothingType }

/**
 * Whether the [KaType] is a [UInt] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == StandardClassIds.UInt",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.name.StandardClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isUIntType: Boolean
    get() = with(session) { isUIntType }

/**
 * Whether the [KaType] is a [ULong] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == StandardClassIds.ULong",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.name.StandardClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isULongType: Boolean
    get() = with(session) { isULongType }

/**
 * Whether the [KaType] is a [UShort] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == StandardClassIds.UShort",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.name.StandardClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isUShortType: Boolean
    get() = with(session) { isUShortType }

/**
 * Whether the [KaType] is a [UByte] type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == StandardClassIds.UByte",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.name.StandardClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isUByteType: Boolean
    get() = with(session) { isUByteType }

/**
 * The class symbol backing the given [KaType], if available.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith("this.expandedSymbol", "org.jetbrains.kotlin.analysis.api.types.expandedSymbol"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.expandedSymbol: KaClassSymbol?
    get() = with(session) { expandedSymbol }

/**
 * The type that corresponds to the given [KaType] with fully expanded type aliases.
 *
 * Type aliases are usually expanded immediately by the compiler, so most [KaType]s should already present in their expanded forms.
 * Nonetheless, it is possible to obtain unexpanded types from the Analysis API, and [fullyExpandedType] may be used to expand type
 * aliases in such types.
 *
 * #### Example
 *
 * ```kotlin
 * interface Base
 *
 * typealias FirstAlias = @Anno1 Base
 * typealias SecondAlias = @Anno2 FirstAlias
 *
 * fun foo(): @Anno3 SecondAlias = TODO()
 * ```
 *
 * The return type of `foo()` will be `@Anno3 @Anno2 @Anno1 Base` instead of `@Anno3 SecondAlias`
 *
 * @see KaType.abbreviation
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith("this.fullyExpandedType", "org.jetbrains.kotlin.analysis.api.types.fullyExpandedType"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.fullyExpandedType: KaType
    get() = with(session) { fullyExpandedType }

/**
 * Whether the [KaType] is an array or a primitive array type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith("this.isArrayOrPrimitiveArray", "org.jetbrains.kotlin.analysis.api.types.isArrayOrPrimitiveArray"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isArrayOrPrimitiveArray: Boolean
    get() = with(session) { isArrayOrPrimitiveArray }

/**
 * Whether the [KaType] is an array or a primitive array type, and its element is also an array type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.types' endpoint instead.",
    replaceWith = ReplaceWith("this.isNestedArray", "org.jetbrains.kotlin.analysis.api.types.isNestedArray"),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isNestedArray: Boolean
    get() = with(session) { isNestedArray }

/**
 * Checks whether the given [KaType] is a class type with the given [ClassId].
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId == classId",
        imports = ["org.jetbrains.kotlin.analysis.api.types.classId"],
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public fun KaType.isClassType(classId: ClassId): Boolean {
    @Suppress("DEPRECATION_ERROR")
    return with(session) {
        isClassType(
            classId = classId,
        )
    }
}

/**
 * Whether the [KaType] is a primitive type.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'classId' instead.",
    replaceWith = ReplaceWith(
        expression = "this.classId in KaStandardTypeClassIds.PRIMITIVES",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaType.isPrimitive: Boolean
    get() = with(session) { isPrimitive }
