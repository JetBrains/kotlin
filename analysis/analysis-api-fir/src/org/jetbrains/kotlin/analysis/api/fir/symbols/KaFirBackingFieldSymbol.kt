/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.symbols

import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationList
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.annotations.KaFirAnnotationListForDeclaration
import org.jetbrains.kotlin.analysis.api.fir.annotations.KaFirEmptyAnnotationList
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.KaFirBackingFieldSymbolPointer
import org.jetbrains.kotlin.analysis.api.symbols.KaBackingFieldSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaKotlinPropertySymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.fir.symbols.impl.FirBackingFieldSymbol
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtBackingField

internal class KaFirBackingFieldSymbol private constructor(
    override val backingPsi: KtBackingField?,
    override val analysisSession: KaFirSession,
    override val lazyFirSymbol: Lazy<FirBackingFieldSymbol>,
    private val backingOwningProperty: KaFirKotlinPropertySymbol<*>,
) : KaBackingFieldSymbol(), KaFirKtBasedSymbol<KtBackingField, FirBackingFieldSymbol> {
    constructor(declaration: KtBackingField, session: KaFirSession, owningProperty: KaFirKotlinPropertySymbol<*>) : this(
        backingPsi = declaration,
        lazyFirSymbol = lazyFirSymbol(declaration, analysisSession = session),
        analysisSession = session,
        backingOwningProperty = owningProperty,
    )

    constructor(symbol: FirBackingFieldSymbol, session: KaFirSession, owningProperty: KaFirKotlinPropertySymbol<*>) : this(
        backingPsi = symbol.backingPsiIfApplicable as? KtBackingField,
        lazyFirSymbol = lazyOf(symbol),
        analysisSession = session,
        backingOwningProperty = owningProperty
    )

    override val name: Name
        get() = entryPointImplementation { StandardNames.BACKING_FIELD }

    override val owningProperty: KaKotlinPropertySymbol
        get() = entryPointImplementation { backingOwningProperty }

    override val isNotDefault: Boolean
        get() = entryPointImplementation { true }

    override val origin: KaSymbolOrigin
        get() = entryPointImplementation { KaSymbolOrigin.PROPERTY_BACKING_FIELD }

    override val isVal: Boolean
        get() = entryPointImplementation { backingOwningProperty.isVal }

    override val returnType: KaType
        get() = entryPointImplementation { firSymbol.returnType() }

    override val annotations: KaAnnotationList
        get() = entryPointImplementation {
            if (!backingPsi?.annotationEntries.isNullOrEmpty() || backingOwningProperty.mayHaveBackingFieldAnnotation()) {
                KaFirAnnotationListForDeclaration.create(firSymbol)
            } else {
                KaFirEmptyAnnotationList(this.token)
            }
        }

    override fun createPointer(): KaSymbolPointer<KaBackingFieldSymbol> = entryPointImplementation {
        psiBasedSymbolPointerOfTypeIfSource<KaBackingFieldSymbol>()
            ?: KaFirBackingFieldSymbolPointer(backingOwningProperty.createPointer(), this)
    }

    override fun equals(other: Any?): Boolean {
        return this === other
                || (other is KaFirBackingFieldSymbol && backingOwningProperty == other.backingOwningProperty)
    }

    override fun hashCode(): Int {
        return 31 * backingOwningProperty.hashCode() + KaFirKotlinPropertySymbol.HASH_CODE_ADDITION_FOR_BACKING_FIELD
    }
}

/**
 * Checks whether the property may have annotations on its backing field without performing any resolution.
 *
 * The function is tailored for source properties with a backing PSI.
 * The compiler preserves annotations on backing fields for properties coming from libraries, so for them the FIR tree needs to be
 * checked directly. However, the FIR tree for compiled declarations is already resolved, so a direct check is virtually free.
 */
internal fun KaFirKotlinPropertySymbol<*>.mayHaveBackingFieldAnnotation(): Boolean {
    val annotationEntries = backingPsi?.annotationEntries ?: return true
    return annotationEntries.any {
        when (it.useSiteTarget?.getAnnotationUseSiteTarget()) {
            null, AnnotationUseSiteTarget.FIELD, AnnotationUseSiteTarget.PROPERTY_DELEGATE_FIELD, AnnotationUseSiteTarget.ALL -> true
            else -> false
        }
    }
}
