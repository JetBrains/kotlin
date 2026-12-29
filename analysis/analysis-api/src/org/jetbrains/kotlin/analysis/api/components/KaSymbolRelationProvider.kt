/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.analysis.api.components

import org.jetbrains.kotlin.analysis.api.*
import org.jetbrains.kotlin.analysis.api.lifetime.KaLifetimeOwner
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.platform.TargetPlatform

/**
 * The session component which provides the relations between symbols,
 * such as the [containing declaration][containingDeclaration] of a symbol, the overridden members, and the inheritors.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Deprecated(
    message = "Session components are an implementation detail of the legacy 'KaSession' API. Use the context-parameter API instead.",
    level = DeprecationLevel.WARNING,
)
@KaSessionComponentImplementationDetail
@SubclassOptInRequired(KaSessionComponentImplementationDetail::class)
public interface KaSymbolRelationProvider : KaLifetimeOwner {
    /**
     * The [KaSymbol] which contains this symbol, or `null` if there is no containing declaration:
     *
     *  - For top-level declarations, a [KaFileSymbol], or a [KaScriptSymbol] if the file is a script file.
     *  - For [KaScriptSymbol]s, a [KaFileSymbol].
     *  - For class members, the containing class symbol.
     *  - For local declarations, the symbol of the containing declaration.
     *
     * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.containingSymbol' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.containingSymbol",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.containingSymbol",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaSymbol.containingSymbol: KaSymbol?

    /**
     * The [KaDeclarationSymbol] which contains this symbol, or `null` if there is no containing declaration:
     *
     *  - For top-level declarations, a containing [KaScriptSymbol], or `null` for non-script declarations.
     *  - For class members, the containing class symbol.
     *  - For property members, the corresponding property.
     *  - For local declarations, the symbol of the containing declaration.
     *
     * @since Kotlin 2.1 and IntelliJ IDEA 2024.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.containingDeclaration",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaSymbol.containingDeclaration: KaDeclarationSymbol?

    /**
     * The [KaFileSymbol] which contains this symbol, or `null` if this symbol is already a [KaFileSymbol], since it has no containing file.
     * Also `null` for Java and library declarations.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.containingFile' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.containingFile",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.containingFile",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaSymbol.containingFile: KaFileSymbol?

    /**
     * The [KaModule] which contains this symbol.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.containingModule' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.containingModule",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.containingModule",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaSymbol.containingModule: KaModule

    /**
     * The associated [KaSamConstructorSymbol] if this [KaClassLikeSymbol] is a
     * [functional interface type (SAM)](https://kotlinlang.org/docs/fun-interfaces.html).
     *
     * #### Example
     *
     * ```kotlin
     * fun interface MyPredicate {
     *     fun test(value: Int): Boolean
     * }
     *
     * val p = MyPredicate { it > 0 }  // MyPredicate is a SAM constructor call
     * ```
     *
     * For `MyPredicate`, [samConstructor] is the symbol for the synthetic SAM constructor
     * that enables the `MyPredicate { ... }` lambda syntax.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.samConstructor' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.samConstructor",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.samConstructor",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaClassLikeSymbol.samConstructor: KaSamConstructorSymbol?

    /**
     * The single abstract function of a [functional interface](https://kotlinlang.org/docs/fun-interfaces.html), or `null` if this class
     * is not a functional interface.
     *
     * A functional interface has exactly one abstract function. In Kotlin, it must be declared with the `fun` modifier.
     * The function may be inherited from a parent interface.
     *
     * #### Example
     *
     * ```kotlin
     * fun interface MyPredicate {
     *     fun test(value: Int): Boolean
     * }
     * ```
     *
     * For `MyPredicate`, [functionalInterfaceFunction] is the symbol for the `test` function.
     *
     * @see KaNamedClassSymbol.isFun
     * @see samConstructor
     *
     * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.functionalInterfaceFunction' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.functionalInterfaceFunction",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.functionalInterfaceFunction",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public val KaClassLikeSymbol.functionalInterfaceFunction: KaNamedFunctionSymbol?

    /**
     * The [KaClassLikeSymbol] of the corresponding [functional (SAM) interface](https://kotlinlang.org/docs/fun-interfaces.html).
     *
     * #### Example
     *
     * ```kotlin
     * fun interface MyPredicate {
     *     fun test(value: Int): Boolean
     * }
     *
     * val p = MyPredicate { it > 0 }  // MyPredicate is a SAM constructor call
     * ```
     *
     * For the `MyPredicate` SAM constructor symbol, [functionalInterface] is the symbol for the `MyPredicate` interface.
     *
     * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.functionalInterface' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.functionalInterface",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.functionalInterface",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaSamConstructorSymbol.functionalInterface: KaClassLikeSymbol

    /**
     * The [KaClassLikeSymbol] of the corresponding [functional (SAM) interface](https://kotlinlang.org/docs/fun-interfaces.html).
     *
     * @since Kotlin 2.1.20 and IntelliJ IDEA 2025.1
     */
    @Deprecated("Use 'functionalInterface' instead", ReplaceWith("functionalInterface"), level = DeprecationLevel.HIDDEN)
    public val KaSamConstructorSymbol.constructedClass: KaClassLikeSymbol
        get() = functionalInterface

    /**
     * The single abstract function of the [functional interface][functionalInterface] that this SAM constructor creates.
     *
     * #### Example
     *
     * ```kotlin
     * fun interface MyPredicate {
     *     fun test(value: Int): Boolean
     * }
     *
     * val p = MyPredicate { it > 0 }  // MyPredicate is a SAM constructor call
     * ```
     *
     * For the `MyPredicate` SAM constructor symbol, [functionalInterfaceFunction] is the symbol for the `test` function.
     *
     * @see KaClassLikeSymbol.functionalInterfaceFunction
     * @see functionalInterface
     *
     * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.functionalInterfaceFunction' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.functionalInterfaceFunction",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.functionalInterfaceFunction",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public val KaSamConstructorSymbol.functionalInterfaceFunction: KaNamedFunctionSymbol

    /**
     * The original [KaConstructorSymbol] for a [type-aliased constructor][KaSymbolOrigin.TYPEALIASED_CONSTRUCTOR], or `null` otherwise.
     *
     * Currently, this property is marked as experimental because it might be joined with [fakeOverrideOriginal] in the future.
     *
     * @since Kotlin 2.1.20 and IntelliJ IDEA 2025.1
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.originalConstructorIfTypeAliased'" +
                " from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.originalConstructorIfTypeAliased",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.originalConstructorIfTypeAliased",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public val KaConstructorSymbol.originalConstructorIfTypeAliased: KaConstructorSymbol?

    /**
     * All explicitly declared (non-fake) callable symbols overridden by this callable symbol.
     *
     * The sequence implicitly unwraps substituted and intersection override symbols
     * (see [INTERSECTION_OVERRIDE][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin.INTERSECTION_OVERRIDE]
     * and [SUBSTITUTION_OVERRIDE][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin.SUBSTITUTION_OVERRIDE]).
     *
     * The sequence doesn't include the original overridden declaration of a delegated symbol (for that, use [fakeOverrideOriginal]).
     *
     * Depending on this callable symbol, the sequence contains:
     *
     * - Regular [KaNamedFunctionSymbol] that is not a Java accessor method of a synthetic Java property: overridden function symbols.
     * - Java [KaNamedFunctionSymbol] that corresponds to the getter or setter of a [KaSyntheticJavaPropertySymbol]: the same property
     *   symbols as the corresponding synthetic property accessor, not Java accessor methods.
     * - [KaPropertySymbol], including [KaSyntheticJavaPropertySymbol]: overridden property symbols.
     * - [KaPropertyGetterSymbol]: overridden properties of the containing property, not getter symbols.
     * - [KaPropertySetterSymbol]: overridden mutable properties whose setters are overridden by this setter.
     * - [KaValueParameterSymbol] with [KaValueParameterSymbol.primaryConstructorProperty]: overridden symbols of that generated
     *   property.
     * - Other callable kinds: an empty sequence.
     *
     * The sequence may include [KaSyntheticJavaPropertySymbol]s in Java/Kotlin hierarchies.
     *
     * #### Example
     *
     * ```kotlin
     * abstract class C {
     *     open fun foo() { ... }
     * }
     *
     * abstract class B : C() {
     *     override fun foo() { ... }
     * }
     *
     * class A : B() {
     *     override fun foo() { ... }
     * }
     * ```
     *
     * For `A.foo`, [allOverriddenSymbols] contains both overridden super-declarations, `B.foo` and `C.foo`.
     *
     * @see directlyOverriddenSymbols
     * @see fakeOverrideOriginal
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.allOverriddenSymbols' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.allOverriddenSymbols",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.allOverriddenSymbols",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaCallableSymbol.allOverriddenSymbols: Sequence<KaCallableSymbol>

    /**
     * Explicitly declared (non-fake) callable symbols that are directly overridden by this callable symbol.
     *
     * The sequence implicitly unwraps substituted and intersection override symbols
     * (see [INTERSECTION_OVERRIDE][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin.INTERSECTION_OVERRIDE]
     * and [SUBSTITUTION_OVERRIDE][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin.SUBSTITUTION_OVERRIDE]).
     *
     * The sequence doesn't include the original overridden declaration of a delegated symbol (for that, use [fakeOverrideOriginal]).
     *
     * Symbol kinds follow the same mapping as [allOverriddenSymbols]. In particular, property accessor symbols and Java accessor methods of
     * synthetic Java properties are represented by property symbols rather than accessor or Java method symbols.
     * Setters include only mutable properties whose setters are directly overridden.
     *
     * #### Example
     *
     * ```kotlin
     * abstract class C {
     *     open fun foo() { ... }
     * }
     *
     * abstract class B : C() {
     *     override fun foo() { ... }
     * }
     *
     * class A : B() {
     *     override fun foo() { ... }
     * }
     * ```
     *
     * For `A.foo`, [directlyOverriddenSymbols] contains only the directly overridden super-declaration, `B.foo`.
     *
     * @see allOverriddenSymbols
     * @see fakeOverrideOriginal
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.directlyOverriddenSymbols' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.directlyOverriddenSymbols",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.directlyOverriddenSymbols",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaCallableSymbol.directlyOverriddenSymbols: Sequence<KaCallableSymbol>

    /**
     * Checks if [this] class has [superClass] as its superclass somewhere in the inheritance hierarchy.
     *
     * The class is not considered to be a subclass of itself, so `myClass.isSubClassOf(myClass)` is always `false`.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.isSubClassOf' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isSubClassOf(superClass)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.isSubClassOf",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public fun KaClassSymbol.isSubClassOf(superClass: KaClassSymbol): Boolean

    /**
     * Checks if [this] class has [superClass] listed as its direct superclass.
     *
     * The class is not considered to be a direct subclass of itself, so `myClass.isDirectSubClassOf(myClass)` is always `false`.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.isDirectSubClassOf' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.isDirectSubClassOf(superClass)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.isDirectSubClassOf",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public fun KaClassSymbol.isDirectSubClassOf(superClass: KaClassSymbol): Boolean

    /**
     * All callable symbols overridden by this callable symbol if it is an intersection override, or an empty list otherwise.
     *
     * Symbol kinds follow the same mapping as [allOverriddenSymbols]. In particular, property accessor symbols and Java accessor methods of
     * synthetic Java properties are represented by property symbols rather than accessor or Java method symbols.
     * Setters include only mutable properties whose setters are overridden by the intersection override.
     *
     * #### Example
     *
     * ```kotlin
     * interface Foo<T> {
     *     fun foo(value: T)
     * }
     *
     * interface Bar {
     *     fun foo(value: String)
     * }
     *
     * interface Both : Foo<String>, Bar
     * ```
     *
     * The `Both` interface contains an automatically generated intersection override for `foo()`. For it, [intersectionOverriddenSymbols]
     * is a list of two *unsubstituted* symbols: `Foo.foo(T)` and `Bar.foo(String)`.
     *
     * @see KaSymbolOrigin.INTERSECTION_OVERRIDE
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.intersectionOverriddenSymbols' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.intersectionOverriddenSymbols",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.intersectionOverriddenSymbols",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaCallableSymbol.intersectionOverriddenSymbols: List<KaCallableSymbol>

    /**
     * Returns the [KaCallableImplementationState] of the given [KaCallableSymbol] in the context of [implementerClassSymbol].
     *
     * Returns `null` if:
     * - The symbol is a top-level callable;
     * - The symbol is declared in a class or interface that is not a supertype of [implementerClassSymbol];
     * - If the symbol is non-implementable (for example, it is a [KaConstructorSymbol], or a [KaValueParameterSymbol]).
     *
     * The implementation state describes whether a callable is already implemented, has an inherited
     * implementation, can be overridden, or must be explicitly overridden in the given class.
     *
     * @see KaCallableImplementationState
     *
     * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.implementationState' from the context-parameter API instead.",
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaCallableSymbol.implementationState(implementerClassSymbol: KaClassSymbol): KaCallableImplementationState?

    /**
     * The original declared symbol for this callable symbol, after unwrapping fake override [KaCallableSymbol]s if needed.
     *
     * In a class scope, a symbol may be derived from symbols declared in super classes. For example, consider the following:
     *
     * ```
     * public interface A<T> {
     *   public fun foo(t: T)
     * }
     *
     * public interface B : A<String> {
     * }
     * ```
     *
     * In the class scope of `B`, there is a callable symbol `foo` that takes a `String`. This symbol is derived from the original symbol
     * in `A` that takes the type parameter `T` (fake override). Given such a fake override symbol, [fakeOverrideOriginal] is the original
     * declared symbol.
     *
     * Such a situation can also happen for intersection symbols (in case of multiple supertypes containing symbols with an identical
     * signature after specialization) and delegation.
     *
     * @see KaSymbolOrigin.INTERSECTION_OVERRIDE
     * @see KaSymbolOrigin.SUBSTITUTION_OVERRIDE
     * @see KaSymbolOrigin.DELEGATED
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.fakeOverrideOriginal' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.fakeOverrideOriginal",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.fakeOverrideOriginal",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaCallableSymbol.fakeOverrideOriginal: KaCallableSymbol

    /**
     * Returns an `expect` symbol for the given `actual` symbol, if it is available. The function may return multiple `expect` symbols in
     * case of ambiguity errors.
     **/
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.getExpectsForActual' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.getExpectsForActual()",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.getExpectsForActual",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaExperimentalApi
    public fun KaDeclarationSymbol.getExpectsForActual(): List<KaDeclarationSymbol>

    /**
     * The inheritors of the given sealed class.
     *
     * The list is limited to class symbols which are [analyzable][KaAnalysisScopeProvider.analysisScope] in the use-site [KaModule].
     * While sealed class inheritors can usually only be defined in the same module, there are more complex [rules](https://kotlinlang.org/docs/sealed-classes.html#inheritance-in-multiplatform-projects)
     * around multiplatform projects. If the use-site module is a common source set and additional sealed inheritors are declared in a
     * platform source set, [sealedClassInheritors] will not include those additional platform sealed inheritors.
     *
     * @throws IllegalArgumentException if the given class is not a sealed class.
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.sealedClassInheritors' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.sealedClassInheritors",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.sealedClassInheritors",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    public val KaNamedClassSymbol.sealedClassInheritors: List<KaNamedClassSymbol>

    /**
     * Returns whether [this] declaration has a conflicting signature with [other] based on platform-specific checks from [targetPlatform].
     *
     * Note that it doesn't consider function names or their visibility, only their signatures.
     * In other words, it calculates whether two functions would conflict with each other when named equally and positioned in the same scope.
     *
     * Example for JVM platform:
     * ```kotlin
     * fun foo(vararg x: Int) {}
     *
     * fun bar(x: IntArray) {}
     * ```
     *
     * Two functions `foo` and `bar` have the same JVM signature (as vararg parameter is transformed into a regular `IntArray` parameter).
     * However, these two functions can coexist on non-JVM platforms.
     *
     * ``kotlin
     * fun foo() {}
     *
     * fun main() {
     *     fun bar() {}
     * }
     * ```
     *
     * These two functions `foo` and `bar` have signatures, which are conflicting on every platform.
     *
     * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
     */
    @Deprecated(
        message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.hasConflictingSignatureWith' from the context-parameter API instead.",
        replaceWith = ReplaceWith(
            expression = "this.hasConflictingSignatureWith(other, targetPlatform)",
            imports = [
                "org.jetbrains.kotlin.analysis.api.symbols.hasConflictingSignatureWith",
            ]
        ),
        level = DeprecationLevel.WARNING,
    )
    @KaIdeApi
    public fun KaFunctionSymbol.hasConflictingSignatureWith(other: KaFunctionSymbol, targetPlatform: TargetPlatform): Boolean
}

/**
 * **The type has been moved to a new package. Use [org.jetbrains.kotlin.analysis.api.symbols.KaCallableImplementationState] instead.**
 *
 * Describes the implementation state of a [KaCallableSymbol] in the context of a specific [KaClassSymbol].
 *
 * An implementation state captures whether a callable is explicitly implemented in the class, has an inherited
 * implementation, can be overridden, or must be explicitly overridden.
 *
 * @see KaSymbolRelationProvider.implementationState
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "Use 'org.jetbrains.kotlin.analysis.api.symbols.KaCallableImplementationState' instead.",
    replaceWith = ReplaceWith(
        expression = "KaCallableImplementationState",
        imports = [
            "org.jetbrains.kotlin.analysis.api.symbols.KaCallableImplementationState",
        ]
    ),
    level = DeprecationLevel.WARNING,
)
@KaObsoleteComponentApi
@KaExperimentalApi
public sealed interface KaCallableImplementationState {
    /**
     * The declaration is directly implemented or explicitly overridden in the target class.
     */
    @KaExperimentalApi
    @SubclassOptInRequired(KaImplementationDetail::class)
    public interface Explicit : KaCallableImplementationState {
        /**
         * Whether the implementation is complete. E.g., for a `var` property implemented by `val`, [isComplete] will be `false`.
         */
        public val isComplete: Boolean
    }

    /**
     * The declaration has the implementation provided by a supertype or multiple supertypes, and **does not** have explicit implementation
     * in the target class.
     */
    @KaExperimentalApi
    @SubclassOptInRequired(KaImplementationDetail::class)
    public interface Inherited : KaCallableImplementationState {
        /**
         * Whether multiple supertypes provide implementations.
         * As the compiler cannot decide which implementation to choose, the declaration must be overridden explicitly. E.g.:
         *
         * ```kotlin
         * interface ColoredEntity {
         *     val color: String
         * }
         *
         * interface GreenEntity : ColoredEntity {
         *     override val color get() = "green"
         * }
         *
         * interface BlueEntity : ColoredEntity {
         *     override val color get() = "blue"
         * }
         *
         * // Interface 'SeaColorEntity' must override 'color' because it inherits multiple interface methods for it
         * interface SeaColorEntity : GreenEntity, BlueEntity
         * ```
         */
        public val isAmbiguous: Boolean

        /**
         * Whether the declaration can be overridden in the target class (e.g., it is not marked as `final` in a supertype).
         */
        public val isOverridable: Boolean
    }

    /**
     * The declaration is neither implemented in the target class, nor it has inherited implementations.
     *
     * Note that it does not necessarily mean it is a compilation error – if the target class is `abstract`, the implementation
     * can legitimately be absent.
     */
    @KaExperimentalApi
    @SubclassOptInRequired(KaImplementationDetail::class)
    public interface Missing : KaCallableImplementationState

    @Suppress("unused")
    @KaExperimentalApi
    private object Unknown : KaCallableImplementationState {
        override fun toString(): String = "Unknown"
    }
}

/**
 * The [KaSymbol] which contains this symbol, or `null` if there is no containing declaration:
 *
 *  - For top-level declarations, a [KaFileSymbol], or a [KaScriptSymbol] if the file is a script file.
 *  - For [KaScriptSymbol]s, a [KaFileSymbol].
 *  - For class members, the containing class symbol.
 *  - For local declarations, the symbol of the containing declaration.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.containingSymbol",
        "org.jetbrains.kotlin.analysis.api.symbols.containingSymbol",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaSymbol.containingSymbol: KaSymbol?
    get() = with(session) { containingSymbol }

/**
 * The [KaDeclarationSymbol] which contains this symbol, or `null` if there is no containing declaration:
 *
 *  - For top-level declarations, a containing [KaScriptSymbol], or `null` for non-script declarations.
 *  - For class members, the containing class symbol.
 *  - For local declarations, the symbol of the containing declaration.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.containingDeclaration",
        "org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaSymbol.containingDeclaration: KaDeclarationSymbol?
    get() = with(session) { containingDeclaration }

/**
 * The [KaFileSymbol] which contains this symbol, or `null` if this symbol is already a [KaFileSymbol], since it has no containing file.
 * Also `null` for Java and library declarations.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.containingFile",
        "org.jetbrains.kotlin.analysis.api.symbols.containingFile",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaSymbol.containingFile: KaFileSymbol?
    get() = with(session) { containingFile }

/**
 * The [KaModule] which contains this symbol.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.containingModule",
        "org.jetbrains.kotlin.analysis.api.symbols.containingModule",
    ),
    level = DeprecationLevel.ERROR,
)
context(session: KaSession)
public val KaSymbol.containingModule: KaModule
    get() = with(session) { containingModule }

/**
 * The associated [KaSamConstructorSymbol] if this [KaClassLikeSymbol] is a
 * [functional interface type (SAM)](https://kotlinlang.org/docs/fun-interfaces.html).
 *
 * #### Example
 *
 * ```kotlin
 * fun interface MyPredicate {
 *     fun test(value: Int): Boolean
 * }
 *
 * val p = MyPredicate { it > 0 }  // MyPredicate is a SAM constructor call
 * ```
 *
 * For `MyPredicate`, [samConstructor] is the symbol for the synthetic SAM constructor
 * that enables the `MyPredicate { ... }` lambda syntax.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.samConstructor",
        "org.jetbrains.kotlin.analysis.api.symbols.samConstructor",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaClassLikeSymbol.samConstructor: KaSamConstructorSymbol?
    get() = with(session) { samConstructor }

/**
 * The [KaClassLikeSymbol] of the corresponding [functional (SAM) interface](https://kotlinlang.org/docs/fun-interfaces.html).
 *
 * #### Example
 *
 * ```kotlin
 * fun interface MyPredicate {
 *     fun test(value: Int): Boolean
 * }
 *
 * val p = MyPredicate { it > 0 }  // MyPredicate is a SAM constructor call
 * ```
 *
 * For the `MyPredicate` SAM constructor symbol, [functionalInterface] is the symbol for the `MyPredicate` interface.
 *
 * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.functionalInterface",
        "org.jetbrains.kotlin.analysis.api.symbols.functionalInterface",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaSamConstructorSymbol.functionalInterface: KaClassLikeSymbol
    get() = with(session) { functionalInterface }

/**
 * The [KaClassLikeSymbol] of the corresponding [functional (SAM) interface](https://kotlinlang.org/docs/fun-interfaces.html).
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated("Use 'functionalInterface' instead", ReplaceWith("functionalInterface"), level = DeprecationLevel.HIDDEN)
@KaContextParameterApi
context(session: KaSession)
public val KaSamConstructorSymbol.constructedClass: KaClassLikeSymbol
    get() = with(session) { functionalInterface }

/**
 * All explicitly declared (non-fake) callable symbols overridden by this callable symbol.
 *
 * The sequence implicitly unwraps substituted and intersection override symbols
 * (see [INTERSECTION_OVERRIDE][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin.INTERSECTION_OVERRIDE]
 * and [SUBSTITUTION_OVERRIDE][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin.SUBSTITUTION_OVERRIDE]).
 *
 * The sequence doesn't include the original overridden declaration of a delegated symbol (for that, use [fakeOverrideOriginal]).
 *
 * Depending on this callable symbol, the sequence contains:
 *
 * - Regular [KaNamedFunctionSymbol] that is not a Java accessor method of a synthetic Java property: overridden function symbols.
 * - Java [KaNamedFunctionSymbol] that corresponds to the getter or setter of a [KaSyntheticJavaPropertySymbol]: the same property
 *   symbols as the corresponding synthetic property accessor, not Java accessor methods.
 * - [KaPropertySymbol], including [KaSyntheticJavaPropertySymbol]: overridden property symbols.
 * - [KaPropertyGetterSymbol]: overridden properties of the containing property, not getter symbols.
 * - [KaPropertySetterSymbol]: overridden mutable properties whose setters are overridden by this setter.
 * - [KaValueParameterSymbol] with [KaValueParameterSymbol.primaryConstructorProperty]: overridden symbols of that generated
 *   property.
 * - Other callable kinds: an empty sequence.
 *
 * The sequence may include [KaSyntheticJavaPropertySymbol]s in Java/Kotlin hierarchies.
 *
 * #### Example
 *
 * ```kotlin
 * abstract class C {
 *     open fun foo() { ... }
 * }
 *
 * abstract class B : C() {
 *     override fun foo() { ... }
 * }
 *
 * class A : B() {
 *     override fun foo() { ... }
 * }
 * ```
 *
 * For `A.foo`, [allOverriddenSymbols] contains both overridden super-declarations, `B.foo` and `C.foo`.
 *
 * @see directlyOverriddenSymbols
 * @see fakeOverrideOriginal
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.allOverriddenSymbols",
        "org.jetbrains.kotlin.analysis.api.symbols.allOverriddenSymbols",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaCallableSymbol.allOverriddenSymbols: Sequence<KaCallableSymbol>
    get() = with(session) { allOverriddenSymbols }

/**
 * Explicitly declared (non-fake) callable symbols that are directly overridden by this callable symbol.
 *
 * The sequence implicitly unwraps substituted and intersection override symbols
 * (see [INTERSECTION_OVERRIDE][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin.INTERSECTION_OVERRIDE]
 * and [SUBSTITUTION_OVERRIDE][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin.SUBSTITUTION_OVERRIDE]).
 *
 * The sequence doesn't include the original overridden declaration of a delegated symbol (for that, use [fakeOverrideOriginal]).
 *
 * Symbol kinds follow the same mapping as [allOverriddenSymbols]. In particular, property accessor symbols and Java accessor methods of
 * synthetic Java properties are represented by property symbols rather than accessor or Java method symbols.
 * Setters include only mutable properties whose setters are directly overridden.
 *
 * #### Example
 *
 * ```kotlin
 * abstract class C {
 *     open fun foo() { ... }
 * }
 *
 * abstract class B : C() {
 *     override fun foo() { ... }
 * }
 *
 * class A : B() {
 *     override fun foo() { ... }
 * }
 * ```
 *
 * For `A.foo`, [directlyOverriddenSymbols] contains only the directly overridden super-declaration, `B.foo`.
 *
 * @see allOverriddenSymbols
 * @see fakeOverrideOriginal
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.directlyOverriddenSymbols",
        "org.jetbrains.kotlin.analysis.api.symbols.directlyOverriddenSymbols",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaCallableSymbol.directlyOverriddenSymbols: Sequence<KaCallableSymbol>
    get() = with(session) { directlyOverriddenSymbols }

/**
 * Checks if [this] class has [superClass] as its superclass somewhere in the inheritance hierarchy.
 *
 * The class is not considered to be a subclass of itself, so `myClass.isSubClassOf(myClass)` is always `false`.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.isSubClassOf(superClass)",
        "org.jetbrains.kotlin.analysis.api.symbols.isSubClassOf",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public fun KaClassSymbol.isSubClassOf(superClass: KaClassSymbol): Boolean {
    return with(session) {
        isSubClassOf(
            superClass = superClass,
        )
    }
}

/**
 * Checks if [this] class has [superClass] listed as its direct superclass.
 *
 * The class is not considered to be a direct subclass of itself, so `myClass.isDirectSubClassOf(myClass)` is always `false`.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.isDirectSubClassOf(superClass)",
        "org.jetbrains.kotlin.analysis.api.symbols.isDirectSubClassOf",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public fun KaClassSymbol.isDirectSubClassOf(superClass: KaClassSymbol): Boolean {
    return with(session) {
        isDirectSubClassOf(
            superClass = superClass,
        )
    }
}

/**
 * All callable symbols overridden by this callable symbol if it is an intersection override, or an empty list otherwise.
 *
 * Symbol kinds follow the same mapping as [allOverriddenSymbols]. In particular, property accessor symbols and Java accessor methods of
 * synthetic Java properties are represented by property symbols rather than accessor or Java method symbols.
 * Setters include only mutable properties whose setters are overridden by the intersection override.
 *
 * #### Example
 *
 * ```kotlin
 * interface Foo<T> {
 *     fun foo(value: T)
 * }
 *
 * interface Bar {
 *     fun foo(value: String)
 * }
 *
 * interface Both : Foo<String>, Bar
 * ```
 *
 * The `Both` interface contains an automatically generated intersection override for `foo()`. For it, [intersectionOverriddenSymbols]
 * is a list of two *unsubstituted* symbols: `Foo.foo(T)` and `Bar.foo(String)`.
 *
 * @see KaSymbolOrigin.INTERSECTION_OVERRIDE
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.intersectionOverriddenSymbols",
        "org.jetbrains.kotlin.analysis.api.symbols.intersectionOverriddenSymbols",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaCallableSymbol.intersectionOverriddenSymbols: List<KaCallableSymbol>
    get() = with(session) { intersectionOverriddenSymbols }

/**
 * The original declared symbol for this callable symbol, after unwrapping fake override [KaCallableSymbol]s if needed.
 *
 * In a class scope, a symbol may be derived from symbols declared in super classes. For example, consider the following:
 *
 * ```
 * public interface A<T> {
 *   public fun foo(t: T)
 * }
 *
 * public interface B : A<String> {
 * }
 * ```
 *
 * In the class scope of `B`, there is a callable symbol `foo` that takes a `String`. This symbol is derived from the original symbol
 * in `A` that takes the type parameter `T` (fake override). Given such a fake override symbol, [fakeOverrideOriginal] is the original
 * declared symbol.
 *
 * Such a situation can also happen for intersection symbols (in case of multiple supertypes containing symbols with an identical
 * signature after specialization) and delegation.
 *
 * @see KaSymbolOrigin.INTERSECTION_OVERRIDE
 * @see KaSymbolOrigin.SUBSTITUTION_OVERRIDE
 * @see KaSymbolOrigin.DELEGATED
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.fakeOverrideOriginal",
        "org.jetbrains.kotlin.analysis.api.symbols.fakeOverrideOriginal",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaCallableSymbol.fakeOverrideOriginal: KaCallableSymbol
    get() = with(session) { fakeOverrideOriginal }

/**
 * The inheritors of the given sealed class.
 *
 * The list is limited to class symbols which are [analyzable][KaAnalysisScopeProvider.analysisScope] in the use-site [KaModule].
 * While sealed class inheritors can usually only be defined in the same module, there are more complex [rules](https://kotlinlang.org/docs/sealed-classes.html#inheritance-in-multiplatform-projects)
 * around multiplatform projects. If the use-site module is a common source set and additional sealed inheritors are declared in a
 * platform source set, [sealedClassInheritors] will not include those additional platform sealed inheritors.
 *
 * @throws IllegalArgumentException if the given class is not a sealed class.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated(
    message = "Use the 'org.jetbrains.kotlin.analysis.api.symbols' endpoint instead.",
    replaceWith = ReplaceWith(
        "this.sealedClassInheritors",
        "org.jetbrains.kotlin.analysis.api.symbols.sealedClassInheritors",
    ),
    level = DeprecationLevel.HIDDEN,
)
@KaContextParameterApi
context(session: KaSession)
public val KaNamedClassSymbol.sealedClassInheritors: List<KaNamedClassSymbol>
    get() = with(session) { sealedClassInheritors }
