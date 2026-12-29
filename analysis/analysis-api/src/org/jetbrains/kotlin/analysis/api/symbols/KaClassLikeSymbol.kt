/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.symbols

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.lifetime.withValidityAssertion
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaDeclarationContainerSymbol
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaNamedSymbol
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.types.Variance

/**
 * [KaClassifierSymbol] represents a type declaration, including classes, objects, interfaces, type aliases, and type parameters.
 *
 * Typically, [KaClassifierSymbol] is not used directly. Instead, its inheritors should be used to access more specific information about a
 * declaration.
 *
 * @see KaClassLikeSymbol
 * @see KaTypeParameterSymbol
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
public sealed class KaClassifierSymbol : KaDeclarationSymbol {
    public abstract val name: Name?

    abstract override fun createPointer(): KaSymbolPointer<KaClassifierSymbol>
}

/**
 * The name of the [KaClassifierSymbol], or [SpecialNames.ANONYMOUS] if it's an anonymous object.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
public val KaClassifierSymbol.nameOrAnonymous: Name
    get() = name ?: SpecialNames.ANONYMOUS

/**
 * [KaTypeParameterSymbol] represents a type parameter of a class, function, property, or type alias.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaTypeParameterSymbol : KaClassifierSymbol(), KaNamedSymbol {
    /**
     * A list of [upper bounds](https://kotlinlang.org/docs/generics.html#upper-bounds) declared for the type parameter.
     *
     * #### Example
     *
     * ```
     * interface Bar
     *
     * class Foo<T : Bar>
     * ```
     *
     * The type parameter symbol for `T` has the upper bound `Bar`.
     */
    public abstract val upperBounds: List<KaType>

    /**
     * The type parameter's [declaration-site variance](https://kotlinlang.org/docs/generics.html#declaration-site-variance) (invariant,
     * covariant `out`, contravariant `in`).
     */
    public abstract val variance: Variance

    /**
     * Whether the type parameter has the `reified` modifier. `reified` is only applicable to type parameters of callables.
     */
    public abstract val isReified: Boolean

    abstract override fun createPointer(): KaSymbolPointer<KaTypeParameterSymbol>

    //region Implementation details
    final override val modality: KaSymbolModality get() = withValidityAssertion { KaSymbolModality.FINAL }
    final override val visibility: KaSymbolVisibility get() = withValidityAssertion { KaSymbolVisibility.LOCAL }
    final override val isActual: Boolean get() = withValidityAssertion { false }
    final override val isExpect: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    final override val isExternal: Boolean get() = withValidityAssertion { false }

    //endregion
}

/**
 * [KaClassLikeSymbol] represents a class, object, interface, or type alias declaration.
 *
 * @see KaClassifierSymbol
 * @see KaTypeAliasSymbol
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
public sealed class KaClassLikeSymbol : KaClassifierSymbol() {
    /**
     * The fully-qualified [ClassId] of this class, or `null` if the class is local.
     */
    public abstract val classId: ClassId?

    /**
     * The declaration's type parameters.
     *
     * See [Generics](https://kotlinlang.org/docs/generics.html)
     *
     * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
     */
    public abstract val typeParameters: List<KaTypeParameterSymbol>

    abstract override fun createPointer(): KaSymbolPointer<KaClassLikeSymbol>
}

/**
 * [KaTypeAliasSymbol] represents a type alias declaration.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@OptIn(KaImplementationDetail::class)
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaTypeAliasSymbol : KaClassLikeSymbol(), KaNamedSymbol {
    /**
     * The type this type alias expands to, which is the right-hand side of the `typealias` declaration. The type alias's [typeParameters]
     * will be contained in the resulting [KaType] unless they're unused.
     */
    public abstract val expandedType: KaType

    abstract override fun createPointer(): KaSymbolPointer<KaTypeAliasSymbol>

    //region Implementation details
    final override val modality: KaSymbolModality
        get() = withValidityAssertion { KaSymbolModality.FINAL }

    /**
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    final override val isExternal: Boolean get() = withValidityAssertion { false }
    //endregion
}

/**
 * [KaClassSymbol] represents a class, object, or interface declaration.
 *
 * Consider the following example use cases for [KaClassSymbol]:
 *
 *  - **Analyzing class hierarchies:** Use [superTypes] to navigate the inheritance hierarchy of a class and analyze its relationships with
 *  other classes and interfaces, or use the [isSubClassOf][org.jetbrains.kotlin.analysis.api.components.KaSymbolRelationProvider.isSubClassOf]
 *  function instead.
 *  - **Exploring class members:** Use scopes such as [declaredMemberScope][org.jetbrains.kotlin.analysis.api.components.KaScopeProvider.declaredMemberScope]
 *  and [staticDeclaredMemberScope][org.jetbrains.kotlin.analysis.api.components.KaScopeProvider.staticDeclaredMemberScope] to access the
 *  members of a class, including functions, properties, and nested classes. See [KaScopeProvider][org.jetbrains.kotlin.analysis.api.components.KaScopeProvider]
 *  for a comprehensive list of available scopes.
 *
 * @see org.jetbrains.kotlin.analysis.api.components.KaSymbolRelationProvider.isSubClassOf
 * @see org.jetbrains.kotlin.analysis.api.components.KaScopeProvider
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@OptIn(KaImplementationDetail::class)
public sealed class KaClassSymbol : KaClassLikeSymbol(), KaDeclarationContainerSymbol {
    /**
     * The kind of the class (e.g. ordinary class, interface, enum class, etc.).
     */
    public abstract val classKind: KaClassKind

    /**
     * A list of the direct supertypes. If the class has no explicit supertypes, the supertype will be [Any], or a special supertype such as
     * [Enum] for enum classes.
     *
     * Type parameters are included in supertype type arguments in an unsubstituted form. For example, if we have `class A<T> : B<T>`,
     * [superTypes] for `A` contains `B<T>` as a type, with an unsubstituted [KaTypeParameterType][org.jetbrains.kotlin.analysis.api.types.KaTypeParameterType]
     * `T`.
     *
     * For a list of all supertypes, consider using [KaType.allSupertypes][org.jetbrains.kotlin.analysis.api.components.KaTypeProvider.allSupertypes]
     * on [KaNamedClassSymbol.defaultType][org.jetbrains.kotlin.analysis.api.components.KaTypeProvider.defaultType]. To check whether
     * this symbol is a subtype of another symbol, consider using [KaClassSymbol.isSubClassOf][org.jetbrains.kotlin.analysis.api.components.KaSymbolRelationProvider.isSubClassOf],
     * or [KaType.isSubtypeOf][org.jetbrains.kotlin.analysis.api.components.KaTypeRelationChecker.isSubtypeOf].
     */
    public abstract val superTypes: List<KaType>

    abstract override fun createPointer(): KaSymbolPointer<KaClassSymbol>
}

/**
 * [KaAnonymousObjectSymbol] represents anonymous object declarations.
 *
 * #### Example
 *
 * ```
 * val runnable = object : Runnable {
 *     override fun run() {}
 * }
 * ```
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaAnonymousObjectSymbol : KaClassSymbol() {
    abstract override fun createPointer(): KaSymbolPointer<KaAnonymousObjectSymbol>

    //region Implementation details
    final override val classKind: KaClassKind get() = withValidityAssertion { KaClassKind.ANONYMOUS_OBJECT }
    final override val classId: ClassId? get() = withValidityAssertion { null }

    /**
     * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
     */
    final override val typeParameters: List<KaTypeParameterSymbol> get() = withValidityAssertion { emptyList() }
    final override val location: KaSymbolLocation get() = withValidityAssertion { KaSymbolLocation.LOCAL }
    final override val modality: KaSymbolModality get() = withValidityAssertion { KaSymbolModality.FINAL }
    final override val visibility: KaSymbolVisibility get() = withValidityAssertion { KaSymbolVisibility.LOCAL }

    final override val isExpect: Boolean get() = withValidityAssertion { false }
    final override val isActual: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    final override val isExternal: Boolean get() = withValidityAssertion { false }

    final override val name: Name? get() = withValidityAssertion { null }
    //endregion
}

/**
 * [KaNamedClassSymbol] represents a named class, object, or interface declaration. The symbol covers most class declarations except for
 * anonymous objects, which are represented by [KaAnonymousObjectSymbol].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@OptIn(KaImplementationDetail::class)
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaNamedClassSymbol : KaClassSymbol(), KaNamedSymbol {
    /**
     * Whether the class is an [inner class](https://kotlinlang.org/docs/nested-classes.html#inner-classes).
     */
    public abstract val isInner: Boolean

    /**
     * Whether the class is a [data class](https://kotlinlang.org/docs/data-classes.html).
     */
    public abstract val isData: Boolean

    /**
     * Whether the class uses Kotlin's single-field [inline value class](https://kotlinlang.org/docs/inline-classes.html) representation.
     *
     * This is a declaration-level property. A `true` value does not mean that values of the class are unboxed at every use site: an
     * inline value class may still be boxed, for example where a type parameter or a supertype such as `Any` is expected, or in some
     * nullable positions.
     *
     * For valid declarations, this property is `true` for all of the following:
     *
     * - A single-property `inline value class` on every target, with the experimental `FullValueClasses` language feature either enabled
     *   or disabled. This syntax requires language version 2.5 or later.
     * - A single-property `@JvmInline value class` on every target, with the experimental `FullValueClasses` language feature either
     *   enabled or disabled. This covers JVM modules as well as common modules, including ones that do not target JVM.
     * - An unannotated single-property `value class` on Common or a non-JVM target with `FullValueClasses` disabled.
     * - The deprecated `inline class` form on every target, with `FullValueClasses` either enabled or disabled.
     *
     * This property is `false` for
     * [full value classes](https://github.com/Kotlin/KEEP/blob/main/proposals/KEEP-0454-better-immutability-value-classes-MFVC.md)
     * and value objects. With `FullValueClasses` enabled, a `value class` with neither the `inline` modifier nor `@JvmInline` uses the
     * full representation on every target, even if it has exactly one primary property. Use [isValue] to recognize both inline and
     * full value classes.
     *
     * @see isValue
     */
    public abstract val isInline: Boolean

    /**
     * Whether the class is any Kotlin value declaration: an inline value class, a
     * [full value class](https://github.com/Kotlin/KEEP/blob/main/proposals/KEEP-0454-better-immutability-value-classes-MFVC.md),
     * or a value object.
     *
     * This property describes language-level value semantics independently of runtime representation. It does not imply that values are
     * unboxed: boxing depends on the target and use site.
     *
     * For valid declarations, this property is `true` for all of the following:
     *
     * - A single-property inline value class. This includes an `inline value class` on every target, a `@JvmInline value class` on every
     *   target, an unannotated `value class` on Common or a non-JVM target with the experimental `FullValueClasses` language feature
     *   disabled, and the deprecated `inline class` form on every target.
     * - A `value class` with neither the `inline` modifier nor `@JvmInline` compiled with `FullValueClasses` enabled, regardless of its
     *   number of primary properties or target platform.
     * - A `value object` compiled with `FullValueClasses` enabled.
     *
     * This property is `false` for ordinary Kotlin classes and Java classes. To distinguish inline from full value declarations, use
     * [isInline].
     *
     * @see isInline
     *
     * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
     */
    @KaExperimentalApi
    public abstract val isValue: Boolean

    /**
     * Indicates whether the class is a [functional interface](https://kotlinlang.org/docs/fun-interfaces.html)
     * (i.e., supports SAM conversions).
     *
     * A Kotlin or Java interface is considered a functional interface if it has exactly one abstract method.
     * In Kotlin, a functional interface must also be marked with the `fun` modifier.
     *
     * @see org.jetbrains.kotlin.analysis.api.components.KaSymbolRelationProvider.samConstructor
     */
    public abstract val isFun: Boolean

    /**
     * Whether the class or object is a rich error type, whose values represent recoverable failures. Such a type can be an error
     * component of an [error union type](https://github.com/Kotlin/KEEP/blob/main/proposals/KEEP-0462-rich-errors.md#error-unions),
     * as `NotFound` in `User | NotFound`.
     *
     * Rich error types implicitly extend `kotlin.RichError` and are declared with the
     * [`error` modifier](https://github.com/Kotlin/KEEP/blob/main/proposals/KEEP-0462-rich-errors.md#error-types), as in
     * `error object NotFound`.
     *
     * @since Kotlin 2.5.20 and IntelliJ IDEA 2027.1
     */
    @KaExperimentalApi
    public abstract val isRichError: Boolean

    /**
     * The nested companion object, or `null` if there is no companion object.
     */
    public abstract val companionObject: KaNamedClassSymbol?

    abstract override fun createPointer(): KaSymbolPointer<KaNamedClassSymbol>
}

/**
 * The kind of class represented by a [KaClassSymbol].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
public enum class KaClassKind {
    /**
     * A [regular class](https://kotlinlang.org/docs/classes.html) declaration:
     *
     * ```kotlin
     * class Person { }
     * ```
     *
     * @see KaNamedClassSymbol
     */
    CLASS,

    /**
     * An [enum class](https://kotlinlang.org/docs/enum-classes.html) declaration:
     *
     * ```kotlin
     * enum class Direction {
     *     NORTH, SOUTH, WEST, EAST
     * }
     * ```
     *
     * @see KaNamedClassSymbol
     */
    ENUM_CLASS,

    /**
     * An [annotation class](https://kotlinlang.org/docs/annotations.html) declaration:
     *
     * ```kotlin
     * annotation class Fancy
     * ```
     *
     * @see KaNamedClassSymbol
     */
    ANNOTATION_CLASS,

    /**
     * An [object](https://kotlinlang.org/docs/object-declarations.html#object-declarations-overview) declaration:
     *
     * ```kotlin
     * object Application { }
     * ```
     *
     * @see KaNamedClassSymbol
     */
    OBJECT,

    /**
     * A [companion object](https://kotlinlang.org/docs/object-declarations.html#companion-objects) declaration:
     *
     * ```
     * class MyClass {
     *     companion object Factory {
     *         fun create(): MyClass = MyClass()
     *     }
     * }
     * ```
     *
     * @see KaNamedClassSymbol
     */
    COMPANION_OBJECT,

    /**
     * An [interface](https://kotlinlang.org/docs/interfaces.html) declaration:
     *
     * ```kotlin
     * interface Named {
     *     val name: String
     * }
     * ```
     *
     * @see KaNamedClassSymbol
     */
    INTERFACE,

    /**
     * An [anonymous object](https://kotlinlang.org/docs/object-declarations.html#object-expressions):
     *
     * ```kotlin
     * val runnable = object : Runnable {
     *     override fun run() {}
     * }
     * ```
     *
     * @see KaAnonymousObjectSymbol
     */
    ANONYMOUS_OBJECT;

    public val isObject: Boolean get() = this == OBJECT || this == COMPANION_OBJECT || this == ANONYMOUS_OBJECT
    public val isClass: Boolean get() = this == CLASS || this == ANNOTATION_CLASS || this == ENUM_CLASS
}
