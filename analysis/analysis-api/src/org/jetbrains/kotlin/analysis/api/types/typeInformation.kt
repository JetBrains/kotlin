/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.types

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.internals.internals
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.StandardClassIds

/**
 * Whether the [KaType] is denotable. A [denotable type](https://kotlinlang.org/spec/type-system.html#type-kinds) can be expressed in
 * Kotlin code, as opposed to being only constructible via compiler type operations (such as type inference).
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.isDenotable: Boolean
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.isDenotable(this)
    }

/**
 * Whether the [KaType] is a [functional interface type](https://kotlinlang.org/docs/fun-interfaces.html), such as [Runnable]. Such
 * types are also known as SAM types.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.isFunctionalInterface: Boolean
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.isFunctionalInterface(this)
    }

/**
 * The [function type family][KaFunctionTypeFamily] of the given [KaType], or `null` if the type is not a function type.
 *
 * For example, `(Int) -> String` belongs to the [Function][KaBuiltinFunctionTypeFamilies.function] family,
 * while `suspend () -> Unit` belongs to the [SuspendFunction][KaBuiltinFunctionTypeFamilies.suspendFunction] family.
 *
 * The family is determined on the fully expanded type, so a non-null family does not imply that the type itself is
 * a [KaFunctionType] (e.g., for a type alias of a function type).
 *
 * @see KaBuiltinFunctionTypeFamilies
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.functionTypeFamily: KaFunctionTypeFamily?
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.functionTypeFamily(this)
    }

/**
 * Whether the [KaType] is a [kotlin.Function] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'functionTypeFamily' instead.",
    replaceWith = ReplaceWith(
        expression = "functionTypeFamily == builtinFunctionTypeFamilies.function",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
            "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
        ]
    ),
)
context(session: KaSession)
public val KaType.isFunctionType: Boolean
    get() = functionTypeFamily == builtinFunctionTypeFamilies.function

/**
 * Whether the [KaType] is a [kotlin.reflect.KFunction] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'functionTypeFamily' instead.",
    replaceWith = ReplaceWith(
        expression = "functionTypeFamily == builtinFunctionTypeFamilies.kFunction",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
            "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
        ]
    ),
)
context(session: KaSession)
public val KaType.isKFunctionType: Boolean
    get() = functionTypeFamily == builtinFunctionTypeFamilies.kFunction

/**
 * Whether the [KaType] is a [suspend function](https://kotlinlang.org/spec/asynchronous-programming-with-coroutines.html#suspending-functions)
 * type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'functionTypeFamily' instead.",
    replaceWith = ReplaceWith(
        expression = "functionTypeFamily == builtinFunctionTypeFamilies.suspendFunction",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
            "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
        ]
    ),
)
context(session: KaSession)
public val KaType.isSuspendFunctionType: Boolean
    get() = functionTypeFamily == builtinFunctionTypeFamilies.suspendFunction

/**
 * Whether the [KaType] is a `KSuspendFunction` type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'functionTypeFamily' instead.",
    replaceWith = ReplaceWith(
        expression = "functionTypeFamily == builtinFunctionTypeFamilies.kSuspendFunction",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.functionTypeFamily",
            "org.jetbrains.kotlin.analysis.api.types.builtinFunctionTypeFamilies",
        ]
    ),
)
context(session: KaSession)
public val KaType.isKSuspendFunctionType: Boolean
    get() = functionTypeFamily == builtinFunctionTypeFamilies.kSuspendFunction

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
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.isNullable: Boolean
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.isNullable(this)
    }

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
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.isMarkedNullable: Boolean
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.isMarkedNullable(this)
    }

/**
 * Whether the [KaType] is a [org.jetbrains.kotlin.analysis.api.types.KaFlexibleType] / [org.jetbrains.kotlin.analysis.api.types.KaDynamicType] with flexible nullability or [org.jetbrains.kotlin.analysis.api.types.KaErrorType] with unknown nullability.
 * Both safe and ordinary calls are valid on such types.
 *
 * Note that a flexible / dynamic type has a flexible nullability when the lower bound is non-nullable and the upper bound is nullable.
 * E.g. `T!` has `T` as the lower bound and `T?` as the upper bound, hence it has a flexible nullability.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.hasFlexibleNullability: Boolean
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.hasFlexibleNullability(this)
    }

/**
 * Whether the [KaType] is a [Unit] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.UNIT",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isUnitType: Boolean
    get() = classId == KaStandardTypeClassIds.UNIT

/**
 * Whether the [KaType] is an [Int] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.INT",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isIntType: Boolean
    get() = classId == KaStandardTypeClassIds.INT

/**
 * Whether the [KaType] is a [Long] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.LONG",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isLongType: Boolean
    get() = classId == KaStandardTypeClassIds.LONG

/**
 * Whether the [KaType] is a [Short] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.SHORT",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isShortType: Boolean
    get() = classId == KaStandardTypeClassIds.SHORT

/**
 * Whether the [KaType] is a [Byte] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.BYTE",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isByteType: Boolean
    get() = classId == KaStandardTypeClassIds.BYTE

/**
 * Whether the [KaType] is a [Float] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.FLOAT",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isFloatType: Boolean
    get() = classId == KaStandardTypeClassIds.FLOAT

/**
 * Whether the [KaType] is a [Double] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.DOUBLE",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isDoubleType: Boolean
    get() = classId == KaStandardTypeClassIds.DOUBLE

/**
 * Whether the [KaType] is a [Char] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.CHAR",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isCharType: Boolean
    get() = classId == KaStandardTypeClassIds.CHAR

/**
 * Whether the [KaType] is a [Boolean] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.BOOLEAN",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isBooleanType: Boolean
    get() = classId == KaStandardTypeClassIds.BOOLEAN

/**
 * Whether the [KaType] is a [String] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.STRING",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isStringType: Boolean
    get() = classId == KaStandardTypeClassIds.STRING

/**
 * Whether the [KaType] is a [CharSequence] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.CHAR_SEQUENCE",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isCharSequenceType: Boolean
    get() = classId == KaStandardTypeClassIds.CHAR_SEQUENCE

/**
 * Whether the [KaType] is an [Any] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.ANY",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isAnyType: Boolean
    get() = classId == KaStandardTypeClassIds.ANY

/**
 * Whether the [KaType] is a [Nothing] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == KaStandardTypeClassIds.NOTHING",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isNothingType: Boolean
    get() = classId == KaStandardTypeClassIds.NOTHING

/**
 * Whether the [KaType] is a [UInt] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == StandardClassIds.UInt",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.name.StandardClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isUIntType: Boolean
    get() = classId == StandardClassIds.UInt

/**
 * Whether the [KaType] is a [ULong] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == StandardClassIds.ULong",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.name.StandardClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isULongType: Boolean
    get() = classId == StandardClassIds.ULong

/**
 * Whether the [KaType] is a [UShort] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == StandardClassIds.UShort",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.name.StandardClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isUShortType: Boolean
    get() = classId == StandardClassIds.UShort

/**
 * Whether the [KaType] is a [UByte] type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId == StandardClassIds.UByte",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.name.StandardClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isUByteType: Boolean
    get() = classId == StandardClassIds.UByte

/**
 * The class symbol backing the given [KaType], if available.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.expandedSymbol: KaClassSymbol?
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.expandedSymbol(this)
    }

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
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.fullyExpandedType: KaType
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.fullyExpandedType(this)
    }

/**
 * Whether the [KaType] is an array or a primitive array type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.isArrayOrPrimitiveArray: Boolean
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.isArrayOrPrimitiveArray(this)
    }

/**
 * Whether the [KaType] is an array or a primitive array type, and its element is also an array type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val KaType.isNestedArray: Boolean
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.isNestedArray(this)
    }

/**
 * Whether the [KaType] is a primitive type.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "This property is obsolete. Use 'classId` instead.",
    replaceWith = ReplaceWith(
        expression = "classId in KaStandardTypeClassIds.PRIMITIVES",
        imports = [
            "org.jetbrains.kotlin.analysis.api.types.classId",
            "org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds",
        ]
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaType.isPrimitive: Boolean
    get() = classId in KaStandardTypeClassIds.PRIMITIVES

/**
 * The default initializer for the given [KaType], or `null` if the type is neither nullable, a primitive, nor a string.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@KaExperimentalApi
context(session: KaSession)
public val KaType.defaultInitializer: String?
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.defaultInitializer(this)
    }

/**
 * Provides access to the built-in [function type families][KaFunctionTypeFamily].
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val builtinFunctionTypeFamilies: KaBuiltinFunctionTypeFamilies
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.builtinFunctionTypeFamilies()
    }

/**
 * The [ClassId] provided the type exposes any (it is the case for [KaClassType]).
 *
 * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
 */
context(session: KaSession)
public val KaType.classId: ClassId?
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.typeInformationProvider.classId(this)
    }
