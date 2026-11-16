/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.symbols

import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationList
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.parameterName
import org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.KaFirContextParameterSymbolPointer
import org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.KaFirUnrestorableSymbolPointer
import org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.createOwnerPointer
import org.jetbrains.kotlin.analysis.api.fir.utils.firSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaContextParameterSymbol
import org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.fir.declarations.FirCallableDeclaration
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtParameter

internal class KaFirContextParameterSymbol private constructor(
    override val backingPsi: KtParameter?,
    override val analysisSession: KaFirSession,
    override val lazyFirSymbol: Lazy<FirValueParameterSymbol>,
) : KaContextParameterSymbol(), KaFirKtBasedSymbol<KtParameter, FirValueParameterSymbol> {
    constructor(declaration: KtParameter, session: KaFirSession) : this(
        backingPsi = declaration,
        lazyFirSymbol = lazyFirSymbol(declaration, analysisSession = session),
        analysisSession = session,
    )

    constructor(symbol: FirValueParameterSymbol, session: KaFirSession) : this(
        backingPsi = symbol.backingPsiIfApplicable as? KtParameter,
        lazyFirSymbol = lazyOf(symbol),
        analysisSession = session,
    )

    override val name: Name
        get() = entryPointImplementation {
            // A compiled context parameter without a name is a legacy context receiver, which the deserializers name `<unused var>`
            backingPsi?.takeIf { it.name != null }?.parameterName ?: firSymbol.name
        }

    override val returnType: KaType
        get() = entryPointImplementation { firSymbol.returnType() }

    override val annotations: KaAnnotationList
        get() = entryPointImplementation { psiOrSymbolAnnotationList() }

    override fun createPointer(): KaSymbolPointer<KaContextParameterSymbol> = entryPointImplementation {
        psiBasedSymbolPointerOfTypeIfSource<KaContextParameterSymbol>()?.let { return it }

        val ownerSymbol = containingDeclaration
            ?: error("Containing declaration is expected for a context parameter symbol")

        // Some non-relevant declarations still might have context parameters due to transition from
        // context receivers, so they shouldn't be restored in this case by a non-psi pointer
        val index = (ownerSymbol.firSymbol.fir as? FirCallableDeclaration)?.contextParameters?.indexOf(firSymbol.fir)
        if (index == null || index == -1) {
            return KaFirUnrestorableSymbolPointer()
        }

        return KaFirContextParameterSymbolPointer(
            ownerPointer = createOwnerPointer(),
            name = name,
            index = index,
            originalSymbol = this,
        )
    }

    override fun equals(other: Any?): Boolean = psiOrSymbolEquals(other)
    override fun hashCode(): Int = psiOrSymbolHashCode()
}
