/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.javaInterop

import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiMember
import com.intellij.psi.PsiType
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.internals.internals
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedClassSymbol
import org.jetbrains.kotlin.analysis.api.types.KaType

/**
 * Converts the given [PsiType] to a [KaType] in the context of the [useSitePosition].
 *
 * [useSitePosition] clarifies how to resolve some parts of the [PsiType]. For instance, it can be used to collect type parameters and
 * apply them during the conversion.
 *
 * @receiver The [PsiType] to be converted.
 *
 * @return The converted [KaType], or `null` if conversion is not possible. For example, [PsiType] might not be resolvable.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@KaExperimentalApi
context(session: KaSession)
public fun PsiType.asKaType(useSitePosition: PsiElement): KaType? {
    @OptIn(KaImplementationDetail::class)
    return internals.javaInteroperabilityComponent.asKaType(this, useSitePosition)
}

/**
 * Convert the given [KaType] to a JVM type descriptor with the [KaTypeMappingMode.DEFAULT][org.jetbrains.kotlin.analysis.api.types.KaTypeMappingMode.DEFAULT].
 * To learn more about JVM descriptors, check out the
 * [JVM specification](https://docs.oracle.com/javase/specs/jvms/se24/html/jvms-4.html#jvms-4.3).
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@KaExperimentalApi
context(session: KaSession)
public fun KaType.mapToJvmTypeDescriptor(): String {
    @OptIn(KaImplementationDetail::class)
    return internals.javaInteroperabilityComponent.mapToJvmTypeDescriptor(this)
}

/**
 * Whether the given [KaType] is backed by a single JVM primitive type.
 *
 * This is `true` for non-nullable primitive types and for non-nullable inline value class types whose single underlying property is
 * primitive-backed, recursively. It is `false` for nullable types, regular reference types, and types without a single primitive-backed
 * representation.
 *
 * Only the inline representation counts. A full value class is compiled as a regular class on the JVM, so it is never primitive-backed,
 * even with exactly one primary property; see [org.jetbrains.kotlin.analysis.api.symbols.KaNamedClassSymbol.isInline].
 *
 * This property describes the type's underlying representation. It does not imply that every use of the type is emitted as a JVM primitive,
 * as boxing can still be required by the use-site context.
 *
 * For non-JVM modules, the result describes the equivalent JVM representation inferred from the Kotlin declaration.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@KaExperimentalApi
context(session: KaSession)
public val KaType.isPrimitiveBacked: Boolean
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.javaInteroperabilityComponent.isPrimitiveBacked(this)
    }

/**
 * Whether the given [KaType] is a [raw Java type](https://docs.oracle.com/javase/specs/jls/se21/html/jls-4.html#jls-4.8), such as the
 * return type of a Java method `List getItems()`.
 *
 * A raw type is usually a [KaFlexibleType][org.jetbrains.kotlin.analysis.api.types.KaFlexibleType]. As the Java code specifies no type
 * arguments, the lower bound gets the erased upper bounds of the type parameters, and the upper bound gets star projections, as in
 * `(Mutable)List<Any?>!`. A raw supertype of a Java class, such as `ArrayList` in `class Items extends ArrayList`, is a non-flexible
 * class type.
 *
 * Only the type itself is checked. `List<List>` is not raw, although its type argument is.
 *
 * @since Kotlin 2.5.20 and IntelliJ IDEA 2027.1
 */
@KaExperimentalApi
context(session: KaSession)
public val KaType.isRaw: Boolean
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.javaInteroperabilityComponent.isRaw(this)
    }

/**
 * A [KaNamedClassSymbol] for the given [PsiClass], or `null` for anonymous classes, local classes, type parameters (which are also
 * [PsiClass]es), and Kotlin light classes.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val PsiClass.namedClassSymbol: KaNamedClassSymbol?
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.javaInteroperabilityComponent.namedClassSymbol(this)
    }

/**
 * A [KaCallableSymbol] for the given [PsiMember] method or field, or `null` for local declarations and Kotlin light classes.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
context(session: KaSession)
public val PsiMember.callableSymbol: KaCallableSymbol?
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.javaInteroperabilityComponent.callableSymbol(this)
    }

/**
 * The containing JVM class name for the given [KaCallableSymbol].
 *
 * The property works for both source and library declarations.
 * The JVM class name is a fully qualified name separated by dots, such as `foo.bar.Baz.Companion`.
 *
 * Applicable only to JVM modules, and common modules with JVM targets.
 * [containingJvmClassName] is always `null` all other kinds of modules.
 *
 * @since Kotlin 2.4.20 and IntelliJ IDEA 2026.2
 */
@KaExperimentalApi
context(session: KaSession)
public val KaCallableSymbol.containingJvmClassName: String?
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.javaInteroperabilityComponent.containingJvmClassName(this)
    }

/**
 * The visible Java method name for the given [KaFunctionSymbol].
 * The behavior is unspecified for modules other than the JVM.
 *
 * The endpoint supports:
 * - Mangling due to [KaSymbolVisibility.INTERNAL][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolVisibility.INTERNAL] modifier
 * - [JvmName]
 *
 * The name is `null` when the symbol has no method that can be referenced from Java:
 * - [KaConstructorSymbol][org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol]: constructors are neither renamed by [JvmName]
 *   nor mangled, so there is no name to compute
 * - [KaSamConstructorSymbol][org.jetbrains.kotlin.analysis.api.symbols.KaSamConstructorSymbol] and
 *   [KaAnonymousFunctionSymbol][org.jetbrains.kotlin.analysis.api.symbols.KaAnonymousFunctionSymbol]: there is no addressable JVM method
 * - [KaSymbolLocation.LOCAL][org.jetbrains.kotlin.analysis.api.symbols.KaSymbolLocation.LOCAL] declarations: their JVM names are invented
 *   during lowering and cannot be reconstructed from a symbol
 * - Property accessors of a property without a name, of a `const` property, or of a property with a [JvmField] backing field, as no
 *   accessor method is generated in these cases
 * - The computed name is not a valid Java identifier, such as for an escaped Kotlin name like `a b c`, as such a method cannot be
 *   referenced from Java code
 * - The name is mangled because of value classes: the suffix is either a hash of the signature, as in `classFunInParameter-5lyY9Q4`,
 *   or `impl` for a member of a value class, as in `funWithoutParameters-impl`, and the endpoint computes neither
 *
 * @since Kotlin 2.5 and IntelliJ IDEA 2026.3
 */
@KaExperimentalApi
context(session: KaSession)
public val KaFunctionSymbol.javaMethodName: String?
    get() {
        @OptIn(KaImplementationDetail::class)
        return internals.javaInteroperabilityComponent.javaMethodName(this)
    }
