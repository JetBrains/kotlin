/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.symbols.pointers

import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.utils.firSymbol
import org.jetbrains.kotlin.analysis.api.fir.utils.withSymbolAttachment
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaNamedSymbol
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.analysis.low.level.api.fir.providers.FirCallableSignature
import org.jetbrains.kotlin.analysis.utils.printer.prettyPrint
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.FirCallableDeclaration
import org.jetbrains.kotlin.fir.isIntersectionOverride
import org.jetbrains.kotlin.fir.isSubstitutionOverride
import org.jetbrains.kotlin.fir.scopes.FirScope
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.SyntheticSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirSyntheticPropertySymbol
import org.jetbrains.kotlin.fir.types.ConeIntersectionType
import org.jetbrains.kotlin.fir.unwrapUseSiteSubstitutionOverrides
import org.jetbrains.kotlin.utils.addToStdlib.requireIsInstance
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import java.lang.reflect.Modifier
import kotlin.reflect.KClass

internal inline fun <reified D : FirCallableDeclaration> FirScope.findDeclarationWithSignature(
    signature: FirCallableSignature,
    processor: FirScope.((FirBasedSymbol<*>) -> Unit) -> Unit,
): D? {
    var foundSymbol: D? = null
    processor { symbol ->
        val declaration = symbol.fir
        if (declaration is D && signature.hasTheSameSignature(declaration)) {
            foundSymbol = declaration
        }
    }

    return foundSymbol
}

/**
 * Returns the symbol of the member of [owner] with [signature] among the declarations from [processor].
 *
 * A symbol whose containing class isn't [owner] is skipped, as its pointer has another owner. For example, the scope of `Derived`
 * has substitution overrides of both `foo` functions, and their signatures are equal, but the symbol of the second one is
 * `Base.foo(x: String)`:
 *
 * ```kotlin
 * open class Base<X> {
 *     fun foo(x: X) {}
 *     fun foo(x: String) {}
 * }
 *
 * class Derived : Base<String>()
 * ```
 */
context(analysisSession: KaFirSession)
internal inline fun <reified D : FirCallableDeclaration> FirScope.findMemberWithSignature(
    owner: FirClassSymbol<*>,
    signature: FirCallableSignature,
    processor: FirScope.((FirBasedSymbol<*>) -> Unit) -> Unit,
): KaCallableSymbol? {
    var foundSymbol: KaCallableSymbol? = null
    processor { candidate ->
        val declaration = candidate.fir
        if (declaration is D && signature.hasTheSameSignature(declaration)) {
            // The builder unwraps substitution overrides with unchanged signatures, so the containing class is checked on its result
            val symbol = analysisSession.firSymbolBuilder.callableBuilder.buildCallableSymbol(declaration.symbol)
            if (symbol.isMemberOf(owner)) {
                foundSymbol = symbol
            }
        }
    }

    return foundSymbol
}

/**
 * Returns whether [owner] is the containing class of this symbol.
 */
internal fun KaCallableSymbol.isMemberOf(owner: FirClassSymbol<*>): Boolean =
    firSymbol.containingClassLookupTag() == owner.toLookupTag()

/**
 * Whether this callable is a fake override in the scope of the class that contains it, e.g., a substitution override in a subclass of a
 * generic class.
 *
 * Fake overrides of a use site, in the scope of a parameterized type or of an intersection type, don't count: the scope of the class has
 * their original declarations instead.
 */
internal val FirCallableSymbol<*>.isDeclarationSiteFakeOverride: Boolean
    get() {
        val symbol = unwrapUseSiteSubstitutionOverrides()
        return when {
            symbol.isSubstitutionOverride -> true
            symbol.isIntersectionOverride -> symbol.dispatchReceiverType !is ConeIntersectionType
            else -> false
        }
    }

/**
 * Whether this property comes from the synthetic properties scope of a class and all its accessors are
 * [declaration-site fake overrides][isDeclarationSiteFakeOverride] in that class.
 *
 * Such a property is contained in that class, but it's the property of a superclass, e.g., `foo` in the scope of `Derived`:
 *
 * ```java
 * public class Base<T> {
 *     public T getFoo() { return null; }
 *     public void setFoo(T value) {}
 * }
 *
 * public class Derived extends Base<String> {}
 * ```
 *
 * A property from the member scope of a Java class is the property of that class, whichever accessors it has.
 */
internal val FirSyntheticPropertySymbol.isFakeOverride: Boolean
    get() = this is SyntheticSymbol &&
            getterSymbol?.delegateFunctionSymbol?.isDeclarationSiteFakeOverride == true &&
            setterSymbol?.delegateFunctionSymbol?.isDeclarationSiteFakeOverride != false

internal inline fun <reified D : FirCallableDeclaration> Collection<FirCallableSymbol<*>>.findDeclarationWithSignatureBySymbols(
    signature: FirCallableSignature,
): D? {
    for (symbol in this) {
        val declaration = symbol.fir
        if (declaration is D && signature.hasTheSameSignature(declaration)) {
            return declaration
        }
    }

    return null
}

context(analysisSession: KaFirSession)
internal inline fun <reified T : KaSymbol> KaSymbol.createOwnerPointer(): KaSymbolPointer<T> {
    val containingSymbol = this.containingDeclaration
        ?: errorWithAttachment("Non-null containingDeclaration is expected for a member declaration for `${this@createOwnerPointer::class}`, expecting `${T::class}` type of owner") {
            withSymbolAttachment("child", this@createOwnerPointer)
        }

    requireIsInstance<T>(containingSymbol)

    @Suppress("UNCHECKED_CAST")
    return containingSymbol.createPointer() as KaSymbolPointer<T>
}

/**
 * Creates a pointer for a class-like symbol with the [KaSymbolLocation.CLASS] location.
 *
 * @see KaFirClassLikeSymbolPointer
 * @see KaFirNestedInLocalClassSymbolPointer
 */
context(analysisSession: KaFirSession)
internal fun <T> T.createNestedClassLikeSymbolPointer(expectedClass: KClass<T>): KaSymbolPointer<T>
        where T : KaClassLikeSymbol, T : KaNamedSymbol {
    val classId = classId ?: return KaFirNestedInLocalClassSymbolPointer(
        containingClassPointer = this.createOwnerPointer<KaNamedClassSymbol>(),
        name = name,
        firOrigin = firSymbol.origin,
        expectedClass = expectedClass,
        originalSymbol = this,
    )

    return KaFirClassLikeSymbolPointer(classId, expectedClass, this)
}

internal fun KaSymbolPointer<*>.renderSymbolPointerToString(): String = prettyPrint {
    append(this@renderSymbolPointerToString::class.qualifiedName)
    append("(")
    val fields = javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
    printCollection(fields) { field ->
        append(field.name)
        append(": ")
        try {
            field.isAccessible = true
            append(field.get(this@renderSymbolPointerToString).toString())
        } catch (_: Exception) {
            append("ERROR_RENDERING_FIELD")
        }
    }
    append(")")
}
