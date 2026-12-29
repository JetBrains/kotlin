/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.symbols

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaInitializerValue
import org.jetbrains.kotlin.analysis.api.lifetime.withValidityAssertion
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaDeclarationContainerSymbol
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaNamedSymbol
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

/**
 * [KaVariableSymbol] represents a variable-like declaration, including properties, local variables, and value parameters.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@OptIn(KaImplementationDetail::class)
public sealed class KaVariableSymbol : KaCallableSymbol(), KaNamedSymbol {
    /**
     * Whether the declaration is read-only.
     */
    public abstract val isVal: Boolean

    /**
     * Whether the variable is a [delegated variable](https://kotlinlang.org/docs/delegated-properties.html).
     *
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    public abstract val isDelegated: Boolean

    abstract override fun createPointer(): KaSymbolPointer<KaVariableSymbol>
}

/**
 * [KaBackingFieldSymbol] represents the [backing field](https://kotlinlang.org/docs/properties.html#backing-fields) of a property.
 *
 * #### Example
 *
 * ```kotlin
 * val x: Int = 10
 *     get() = field
 * ```
 *
 * The symbol for `field` is a [KaBackingFieldSymbol].
 *
 * @see KaPropertySymbol.backingFieldSymbol
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaBackingFieldSymbol : KaVariableSymbol() {
    /**
     * The property which is backed by the backing field.
     */
    public abstract val owningProperty: KaKotlinPropertySymbol

    /**
     * Whether the backing field [is not default](https://github.com/Kotlin/KEEP/blob/main/proposals/KEEP-0430-explicit-backing-fields.md#declaration-site).
     *
     * #### Example
     *
     * The following property has an implicitly defined, default backing field:
     *
     * ```kotlin
     * var names: Int = 10
     * ```
     *
     * This property has an explicit, non-default backing field:
     *
     * ```kotlin
     * val names: List<String>
     *     field: MutableList<String> = mutableListOf()
     * ```
     *
     * @since Kotlin 2.4 and IntelliJ IDEA 2026.1
     */
    public abstract val isNotDefault: Boolean

    abstract override fun createPointer(): KaSymbolPointer<KaBackingFieldSymbol>

    //region Implementation details
    final override val location: KaSymbolLocation get() = withValidityAssertion { KaSymbolLocation.PROPERTY }
    final override val callableId: CallableId? get() = withValidityAssertion { null }
    final override val isExtension: Boolean get() = withValidityAssertion { false }
    final override val receiverParameter: KaReceiverParameterSymbol? get() = withValidityAssertion { null }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    final override val isDelegated: Boolean get() = withValidityAssertion { false }
    final override val modality: KaSymbolModality get() = withValidityAssertion { KaSymbolModality.FINAL }
    final override val visibility: KaSymbolVisibility get() = withValidityAssertion { KaSymbolVisibility.PRIVATE }

    /**
     * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
     */
    final override val typeParameters: List<KaTypeParameterSymbol> get() = withValidityAssertion { emptyList() }

    // KT-70767: for the backing field expect/action is meaningless as it doesn't have such a semantic

    final override val isActual: Boolean get() = withValidityAssertion { false }
    final override val isExpect: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    final override val isExternal: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    @KaExperimentalApi
    final override val isCompanion: Boolean get() = withValidityAssertion { false }

    final override val contextParameters: List<KaContextParameterSymbol> get() = withValidityAssertion { emptyList() }
    //endregion
}

/**
 * [KaEnumEntrySymbol] represents an [enum entry declaration](https://kotlinlang.org/docs/enum-classes.html).
 *
 * Note that even though the PSI representation [KtEnumEntry][org.jetbrains.kotlin.psi.KtEnumEntry] is a [KtClass][org.jetbrains.kotlin.psi.KtClass],
 * in Analysis API and the compiler an enum entry is seen as [KaVariableSymbol].
 *
 * ### Enum entry type & members
 *
 * The type of the enum entry is the enum class itself. The members declared in an enum entry's body are local to the body and cannot be
 * accessed from the outside. Hence, while it might look like enum entries can declare their own members (see the example below), they do
 * not have a (declared) member scope.
 *
 * Members declared by the enum class and overridden in the enum entry's body will be accessible, of course, but only the base version
 * declared in the enum class. For example, the narrowed return type of an overridden member in an enum entry's body will not be visible
 * outside the body.
 *
 * #### Example
 *
 * ```kotlin
 * enum class E {
 *     A {
 *         val x: Int = 5
 *     }
 * }
 * ```
 *
 * `A` is an enum entry of enum class `E`. `x` is a property of `A`'s initializer and thus not accessible outside the initializer.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaEnumEntrySymbol : KaVariableSymbol() {
    /**
     * The enum entry's [initializer](https://kotlinlang.org/docs/enum-classes.html#anonymous-classes),
     * or `null` if the enum entry doesn't have a body.
     *
     * ### Example:
     * ```kotlin
     * enum class MyEnum {
     *     A
     *     {                       //
     *         val x: String = ""  // Anonymous initializer for MyEnum.A
     *     },                      //
     *     B // Enum entry without initializer
     * }
     * ```
     *
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    public abstract val initializer: KaAnonymousObjectSymbol?

    /**
     * The enum entry's initializer, or `null` if the enum entry doesn't have a body.
     */
    @Deprecated("Use 'initializer' instead. See KT-87199", ReplaceWith("initializer"), level = DeprecationLevel.HIDDEN)
    @Suppress("DEPRECATION_ERROR")
    public abstract val enumEntryInitializer: KaEnumEntryInitializerSymbol?

    abstract override fun createPointer(): KaSymbolPointer<KaEnumEntrySymbol>

    //region Implementation details
    final override val location: KaSymbolLocation get() = withValidityAssertion { KaSymbolLocation.CLASS }
    final override val isExtension: Boolean get() = withValidityAssertion { false }
    final override val receiverParameter: KaReceiverParameterSymbol? get() = withValidityAssertion { null }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.3
     */
    final override val contextParameters: List<KaContextParameterSymbol> get() = withValidityAssertion { emptyList() }

    /**
     * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
     */
    final override val typeParameters: List<KaTypeParameterSymbol> get() = withValidityAssertion { emptyList() }

    final override val isVal: Boolean get() = withValidityAssertion { true }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    final override val isDelegated: Boolean get() = withValidityAssertion { false }
    final override val modality: KaSymbolModality get() = withValidityAssertion { KaSymbolModality.FINAL }
    final override val visibility: KaSymbolVisibility get() = withValidityAssertion { KaSymbolVisibility.PUBLIC }

    final override val isActual: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    @KaExperimentalApi
    final override val isCompanion: Boolean get() = withValidityAssertion { true }
    //endregion
}

/**
 * An initializer for enum entries with a body. The initializer may contain its own declarations (especially overrides of members declared
 * by the enum class), and is [similar to an object declaration](https://kotlinlang.org/spec/declarations.html#enum-class-declaration).
 *
 * #### Example
 *
 * ```kotlin
 * enum class E {
 *     // `A` is declared with an initializer.
 *     A {
 *         val x: Int = 5
 *     },
 *
 *     // `B` has no initializer.
 *     B
 * }
 * ```
 *
 * The initializer of `A` declares a member `x: Int`, which is inaccessible outside the initializer. Still, the corresponding
 * [KaEnumEntryInitializerSymbol] can be used to get a declared member scope that contains `x`.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated("Use 'KaAnonymousObjectSymbol' instead. See KT-87199", ReplaceWith("KaAnonymousObjectSymbol"), level = DeprecationLevel.HIDDEN)
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaEnumEntryInitializerSymbol : KaDeclarationContainerSymbol {
    @Suppress("DEPRECATION_ERROR")
    override fun createPointer(): KaSymbolPointer<KaEnumEntryInitializerSymbol>
}

/**
 * [KaJavaFieldSymbol] represents a [Java field declaration](https://docs.oracle.com/javase/specs/jls/se23/html/jls-8.html#jls-8.3).
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaJavaFieldSymbol : KaVariableSymbol() {
    /**
     * Whether the Java field is [static](https://docs.oracle.com/javase/specs/jls/se23/html/jls-8.html#jls-8.3.1.1).
     *
     * @see isCompanion
     */
    public abstract val isStatic: Boolean

    abstract override fun createPointer(): KaSymbolPointer<KaJavaFieldSymbol>

    //region Implementation details
    final override val location: KaSymbolLocation get() = withValidityAssertion { KaSymbolLocation.CLASS }
    final override val isExtension: Boolean get() = withValidityAssertion { false }
    final override val receiverParameter: KaReceiverParameterSymbol? get() = withValidityAssertion { null }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    final override val isDelegated: Boolean get() = withValidityAssertion { false }
    final override val modality: KaSymbolModality get() = withValidityAssertion { KaSymbolModality.FINAL }
    final override val isExpect: Boolean get() = withValidityAssertion { false }
    final override val isActual: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    final override val isExternal: Boolean get() = withValidityAssertion { false }

    final override val contextParameters: List<KaContextParameterSymbol> get() = withValidityAssertion { emptyList() }

    /**
     * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
     */
    final override val typeParameters: List<KaTypeParameterSymbol> get() = withValidityAssertion { emptyList() }
    //endregion
}

/**
 * [KaPropertySymbol] represents a [property declaration](https://kotlinlang.org/docs/properties.html).
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
public sealed class KaPropertySymbol : KaVariableSymbol() {
    /**
     * Whether the property has a non-null [getter].
     *
     * To check if the property's getter is a **custom** getter, see [KaPropertyGetterSymbol.isNotDefault].
     */
    public abstract val hasGetter: Boolean

    /**
     * Whether the property has a non-null [setter].
     *
     * To check if the property's setter is a **custom** setter, see [KaPropertySetterSymbol.isNotDefault].
     */
    public abstract val hasSetter: Boolean

    /**
     * The property's custom or default [getter](https://kotlinlang.org/docs/properties.html#getters-and-setters).
     */
    public abstract val getter: KaPropertyGetterSymbol?

    /**
     * The property's custom or default [setter](https://kotlinlang.org/docs/properties.html#getters-and-setters).
     */
    public abstract val setter: KaPropertySetterSymbol?

    /**
     * Whether a [backing field](https://kotlinlang.org/docs/properties.html#backing-fields) is generated or
     * [declared](https://github.com/Kotlin/KEEP/issues/278) for the property.
     *
     * A [delegated][isDelegated] property has no backing field: the field that stores its delegate is an implementation detail,
     * so it does not count here.
     *
     * **Important**: this flag is properly supported for source declarations on all platforms,
     * but for libraries it properly works only on supported platforms.
     * Only Kotlin/JVM has this information in the metadata yet. Support for other platforms will
     * be available as soon as a library is compiled with a compiler version that
     * supports [KT-77281](https://youtrack.jetbrains.com/issue/KT-77281).
     *
     * ### Good to know
     * On Kotlin/JVM compiled properties from annotations classes are compiled without a backing field,
     * but for sources it is still **true**.
     *
     * @see backingFieldSymbol
     * @see isDelegated
     */
    public abstract val hasBackingField: Boolean

    /**
     * The property's [backing field](https://kotlinlang.org/docs/properties.html#backing-fields).
     *
     * It may represent a default, generated, or declared backing field.
     *
     * [hasBackingField] can be used to check whether the backing field is not default one.
     *
     * #### Example
     *
     * ```kotlin
     * var variable = 0 // generated
     *
     * var variableWithCustomSetterVisibility = 1 // generated
     *   private set
     *
     * val customAccessor get() = 2 // default
     *
     * val delegated by lazy { 3 } // default
     *
     * abstract class Foo {
     *     val memberProperty: Int = 4 // generated
     *       get() = field
     *
     *     init {
     *       memberProperty = 5
     *     }
     *
     *     val abstractProperty: Int // default
     * }
     * ```
     *
     * @see hasBackingField
     * @see isDelegated
     */
    public abstract val backingFieldSymbol: KaBackingFieldSymbol?

    /**
     * Whether the property is a [delegated property](https://kotlinlang.org/docs/delegated-properties.html).
     *
     * @see backingFieldSymbol
     */
    @Deprecated("Use `isDelegated` instead", replaceWith = ReplaceWith("isDelegated"), level = DeprecationLevel.HIDDEN)
    public val isDelegatedProperty: Boolean
        get() = isDelegated

    /**
     * Whether the property is declared in a class's primary constructor.
     *
     * Properties may be declared directly in the primary constructor of a class. The compiler generates a property from such a declaration,
     * which is initialized with the argument passed to the corresponding primary constructor parameter.
     *
     * #### Example
     *
     * ```kotlin
     * class Foo(val name: String) {
     *     val count: Int = 5
     * }
     * ```
     *
     * `Foo.name` is declared in `Foo`'s primary constructor. The compiler generates a corresponding property which is accessible via the
     * class's [member scope][org.jetbrains.kotlin.analysis.api.components.KaScopeProvider.memberScope], as well as the primary
     * constructor's value parameters via [KaValueParameterSymbol.primaryConstructorProperty].
     *
     * In contrast, `Foo.count` is not declared in the primary constructor.
     */
    @Deprecated(
        "Use `KaKotlinProperty.primaryConstructorParameter` instead.",
        ReplaceWith("primaryConstructorParameter != null"),
        level = DeprecationLevel.ERROR,
    )
    public abstract val isFromPrimaryConstructor: Boolean

    /**
     * Whether the property is an [override property](https://kotlinlang.org/docs/inheritance.html#overriding-properties).
     */
    public abstract val isOverride: Boolean

    /**
     * Whether the property is [static](https://docs.oracle.com/javase/specs/jls/se23/html/jls-8.html#jls-8.3.1.1).
     *
     * While Kotlin properties cannot be marked as static, the property symbol may represent, e.g., a static Java field.
     *
     * **Note**: **true** doesn't guarantee the property is a Java one as Kotlin properties internally might be treated as static,
     * but their behavior is not specified. Consider using [isCompanion].
     *
     * @see isCompanion
     */
    public abstract val isStatic: Boolean

    /**
     * The value which is used as the property's initializer.
     *
     * Possible cases are:
     *
     * - `null` - the property doesn't have an initializer.
     * - [KaConstantInitializerValue][org.jetbrains.kotlin.analysis.api.KaConstantInitializerValue] - the property has an initializer with a
     *   compile-time constant value.
     * - [KaNonConstantInitializerValue][org.jetbrains.kotlin.analysis.api.KaNonConstantInitializerValue] - the property has an initializer
     *   with a non-constant value. If the initializer is declared in sources, the value includes the corresponding
     *   [KtExpression][org.jetbrains.kotlin.psi.KtExpression].
     * - [KaConstantValueForAnnotation][org.jetbrains.kotlin.analysis.api.KaConstantValueForAnnotation] - the property is contained in an
     *   annotation class and has an initializer which can be evaluated to a
     *   [KaAnnotationValue][org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationValue].
     */
    @KaExperimentalApi
    public abstract val initializer: KaInitializerValue?

    abstract override fun createPointer(): KaSymbolPointer<KaPropertySymbol>
}

/**
 * [KaKotlinPropertySymbol] represents a *Kotlin* property symbol, in contrast to [KaSyntheticJavaPropertySymbol].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaKotlinPropertySymbol : KaPropertySymbol() {
    /**
     * Whether the property is a [late-initialized property](https://kotlinlang.org/docs/properties.html#late-initialized-properties-and-variables).
     */
    public abstract val isLateInit: Boolean

    /**
     * Whether the property is a [compile-time constant](https://kotlinlang.org/docs/properties.html#compile-time-constants).
     */
    public abstract val isConst: Boolean

    /**
     * The associated [KaValueParameterSymbol] if this property is generated from a primary constructor parameter.
     *
     * Properties may be declared directly in the primary constructor of a class. The compiler generates a property from such a declaration,
     * which is initialized with the argument passed to the corresponding primary constructor parameter.
     *
     * #### Example
     *
     * ```kotlin
     * class Foo(val name: String) {
     *     val count: Int = 5
     * }
     * ```
     *
     * `Foo.name` is declared in `Foo`'s primary constructor. The compiler generates a corresponding property which is accessible via the
     * class's [member scope][org.jetbrains.kotlin.analysis.api.components.KaScopeProvider.memberScope], as well as the primary
     * constructor's value parameters via [KaValueParameterSymbol.generatedPrimaryConstructorProperty].
     *
     * In contrast, `Foo.count` is not declared in the primary constructor.
     *
     * @see isFromPrimaryConstructor
     * @see KaValueParameterSymbol.generatedPrimaryConstructorProperty
     *
     * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
     */
    public abstract val primaryConstructorParameter: KaValueParameterSymbol?

    abstract override fun createPointer(): KaSymbolPointer<KaKotlinPropertySymbol>
}

/**
 * [KaSyntheticJavaPropertySymbol] represents a synthetic property generated by the compiler for a Java field associated with a getter or
 * setter. This allows Java fields to be accessed like Kotlin properties.
 *
 * #### Example
 *
 * ```java
 * public class JavaClass {
 *     private int field;
 *
 *     public int getField() {
 *         return field;
 *     }
 *
 *     public void setField(int field) {
 *         this.field = field;
 *     }
 * }
 * ```
 *
 * The compiler generates a synthetic property `field` with a getter and setter based on the Java methods `getField()` and `setField()`.
 *
 * @see KaSymbolOrigin.JAVA_SYNTHETIC_PROPERTY
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaSyntheticJavaPropertySymbol : KaPropertySymbol() {
    /**
     * The function symbol for the original Java getter method.
     *
     * #### Example
     *
     * ```java
     * public class JavaClass {
     *     private int field;
     *
     *     public int getField() {
     *         return field;
     *     }
     * }
     * ```
     *
     * In the synthetic property for `field`, [javaGetterSymbol] is the function symbol for `getField`.
     */
    public abstract val javaGetterSymbol: KaNamedFunctionSymbol

    /**
     * The function symbol for the original Java setter method, if it exists.
     *
     * #### Example
     *
     * ```java
     * public class JavaClass {
     *     private int field;
     *
     *     public int getField() {
     *         return field;
     *     }
     *
     *     public void setField(int field) {
     *         this.field = field;
     *     }
     * }
     * ```
     *
     * In the synthetic property for `field`, [javaSetterSymbol] is the function symbol for `setField`.
     */
    public abstract val javaSetterSymbol: KaNamedFunctionSymbol?

    abstract override val getter: KaPropertyGetterSymbol

    abstract override fun createPointer(): KaSymbolPointer<KaSyntheticJavaPropertySymbol>

    //region Implementation details
    final override val hasBackingField: Boolean get() = withValidityAssertion { true }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    final override val isDelegated: Boolean get() = withValidityAssertion { false }
    final override val hasGetter: Boolean get() = withValidityAssertion { true }
    final override val location: KaSymbolLocation get() = withValidityAssertion { KaSymbolLocation.CLASS }

    final override val backingFieldSymbol: KaBackingFieldSymbol? get() = withValidityAssertion { null }

    @Deprecated(
        "Use `KaKotlinProperty.primaryConstructorParameter` instead.",
        ReplaceWith("primaryConstructorParameter != null"),
        level = DeprecationLevel.ERROR,
    )
    final override val isFromPrimaryConstructor: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.3
     */
    final override val contextParameters: List<KaContextParameterSymbol> get() = withValidityAssertion { emptyList() }
    //endregion
}

/**
 * [KaLocalVariableSymbol] represents a local variable.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaLocalVariableSymbol : KaVariableSymbol() {
    /**
     * Whether the variable is a [late-initialized variable](https://kotlinlang.org/docs/properties.html#late-initialized-properties-and-variables).
     *
     * @since Kotlin 2.2.20 and IntelliJ IDEA 2025.2
     */
    public abstract val isLateInit: Boolean

    abstract override fun createPointer(): KaSymbolPointer<KaLocalVariableSymbol>

    //region Implementation details
    final override val callableId: CallableId? get() = withValidityAssertion { null }
    final override val isExtension: Boolean get() = withValidityAssertion { false }
    final override val receiverParameter: KaReceiverParameterSymbol? get() = withValidityAssertion { null }

    final override val contextParameters: List<KaContextParameterSymbol> get() = withValidityAssertion { emptyList() }

    final override val location: KaSymbolLocation get() = withValidityAssertion { KaSymbolLocation.LOCAL }
    final override val modality: KaSymbolModality get() = withValidityAssertion { KaSymbolModality.FINAL }
    final override val visibility: KaSymbolVisibility get() = withValidityAssertion { KaSymbolVisibility.LOCAL }
    final override val isActual: Boolean get() = withValidityAssertion { false }
    final override val isExpect: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    final override val isExternal: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    @KaExperimentalApi
    final override val isCompanion: Boolean get() = withValidityAssertion { false }

    //endregion
}

/**
 * [KaParameterSymbol] represents a value parameter, context parameter, or receiver parameter.
 *
 * @see KaValueParameterSymbol
 * @see KaReceiverParameterSymbol
 * @see KaContextParameterSymbol
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.3
 */
public sealed class KaParameterSymbol : KaVariableSymbol() {
    abstract override fun createPointer(): KaSymbolPointer<KaParameterSymbol>

    //region Implementation details
    final override val visibility: KaSymbolVisibility get() = withValidityAssertion { KaSymbolVisibility.PUBLIC }

    final override val location: KaSymbolLocation get() = withValidityAssertion { KaSymbolLocation.LOCAL }

    final override val callableId: CallableId? get() = withValidityAssertion { null }
    final override val isExtension: Boolean get() = withValidityAssertion { false }
    final override val receiverParameter: KaReceiverParameterSymbol? get() = withValidityAssertion { null }

    final override val contextParameters: List<KaContextParameterSymbol> get() = withValidityAssertion { emptyList() }

    /**
     * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
     */
    final override val typeParameters: List<KaTypeParameterSymbol> get() = withValidityAssertion { emptyList() }

    final override val isVal: Boolean get() = withValidityAssertion { true }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    final override val isDelegated: Boolean get() = withValidityAssertion { false }
    final override val isExpect: Boolean get() = withValidityAssertion { false }
    final override val isActual: Boolean get() = withValidityAssertion { false }

    /**
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    final override val isExternal: Boolean get() = withValidityAssertion { false }
    final override val modality: KaSymbolModality get() = withValidityAssertion { KaSymbolModality.FINAL }

    /**
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    @KaExperimentalApi
    final override val isCompanion: Boolean get() = withValidityAssertion { false }
    //endregion
}

/**
 * [KaContextParameterSymbol] represents a context parameter of a [KaNamedFunctionSymbol], [KaAnonymousFunctionSymbol], or [KaKotlinPropertySymbol].
 *
 * See [KEEP-367](https://github.com/Kotlin/KEEP/issues/367) for more details.
 *
 * #### Example
 *
 * ```kotlin
 * context(stringContext: String)
 * fun foo() { ... }
 * ```
 *
 * The `stringContext` context parameter of `foo` would be represented by [KaContextParameterSymbol].
 *
 * @see KaCallableSymbol.contextParameters
 *
 * @since Kotlin 2.2 and IntelliJ IDEA 2025.1
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaContextParameterSymbol : KaParameterSymbol() {
    abstract override fun createPointer(): KaSymbolPointer<KaContextParameterSymbol>
}

/**
 * [KaValueParameterSymbol] represents a value parameter of a function, constructor, or property setter.
 *
 * In Kotlin, we generally use the phrase "value parameter," as functions have different kinds of parameters, such as value, receiver,
 * context, and type parameters.
 *
 * @see KaFunctionSymbol.valueParameters
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaValueParameterSymbol : KaParameterSymbol() {
    /**
     * The name of the value parameter.
     *
     * For a parameter of `FunctionN.invoke()` functions, the name is taken from the function type notation, if a name is present. For
     * example:
     *
     * ```kotlin
     * fun foo(x: (item: Int, String) -> Unit) =
     *     x(1, "") // or `x.invoke(1, "")`
     * ```
     *
     * The names of the value parameters for `invoke()` are "item" and "p2" (its default parameter name).
     */
    abstract override val name: Name

    /**
     * Whether the value parameter is marked as [`noinline`](https://kotlinlang.org/docs/inline-functions.html#noinline).
     */
    public abstract val isNoinline: Boolean

    /**
     * Whether the value parameter is marked as [`crossinline`](https://kotlinlang.org/docs/inline-functions.html#non-local-returns).
     */
    public abstract val isCrossinline: Boolean

    /**
     * Indicates whether the parameter has a [default value](https://kotlinlang.org/docs/functions.html#parameters-with-default-values),
     * meaning the argument can be omitted when calling the corresponding function.
     *
     * The parameter has a default value if:
     * - For a regular function, a default value is explicitly declared for the parameter.
     * - For an overriding function, the corresponding parameter in the overridden function has a default value.
     * - For an `actual` function or constructor, the corresponding parameter in the matched `expect` declaration has a default value.
     *
     * @see hasDeclaredDefaultValue
     */
    public abstract val hasDefaultValue: Boolean

    /**
     * Indicates whether the parameter has an explicitly declared [default value](https://kotlinlang.org/docs/functions.html#parameters-with-default-values).
     * Unlike [hasDefaultValue], this property does not consider overridden functions or `expect`/`actual` declarations.
     *
     * @see hasDefaultValue
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    @KaExperimentalApi
    public abstract val hasDeclaredDefaultValue: Boolean

    /**
     * Whether the value parameter represents a [variable number of arguments (`vararg`)](https://kotlinlang.org/docs/functions.html#variable-number-of-arguments-varargs).
     */
    public abstract val isVararg: Boolean

    /**
     * Whether the value parameter is an implicitly generated lambda parameter (`it`).
     */
    public abstract val isImplicitLambdaParameter: Boolean

    /**
     * The associated generated [KaPropertySymbol] if this value parameter corresponds to a `val` or `var` property declaration in a primary
     * constructor.
     *
     * @see KaKotlinPropertySymbol.primaryConstructorParameter
     */
    @Deprecated("Property was renamed. Use 'primaryConstructorProperty' instead.", ReplaceWith("primaryConstructorProperty"), level = DeprecationLevel.ERROR)
    public open val generatedPrimaryConstructorProperty: KaKotlinPropertySymbol? get() = primaryConstructorProperty

    /**
     * The associated generated [KaPropertySymbol] if this value parameter corresponds to a `val` or `var` property declaration in a primary
     * constructor.
     *
     * @see KaKotlinPropertySymbol.primaryConstructorParameter
     *
     * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
     */
    public open val primaryConstructorProperty: KaKotlinPropertySymbol? get() = null

    abstract override fun createPointer(): KaSymbolPointer<KaValueParameterSymbol>
}

/**
 * A symbol for a receiver parameter of an [extension function or property](https://kotlinlang.org/docs/extensions.html).
 *
 * #### Example
 *
 * ```kotlin
 * fun String.foo() { ... }
 * ```
 *
 * The `String` receiver parameter of `foo` would be represented by [KaReceiverParameterSymbol].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@SubclassOptInRequired(KaImplementationDetail::class)
public abstract class KaReceiverParameterSymbol : KaParameterSymbol() {
    /**
     * The corresponding function or property in which the receiver parameter is declared.
     *
     * #### Example
     *
     * ```kotlin
     * fun String.foo() { ... }
     * ```
     *
     * For the `String` receiver parameter, [owningCallableSymbol] is `foo`.
     */
    public abstract val owningCallableSymbol: KaCallableSymbol

    abstract override fun createPointer(): KaSymbolPointer<KaReceiverParameterSymbol>

    //region Implementation details
    /**
     * @since Kotlin 2.1 and IntelliJ IDEA 2024.3
     */
    final override val name: Name
        get() = withValidityAssertion { SpecialNames.RECEIVER }
    //endregion
}
