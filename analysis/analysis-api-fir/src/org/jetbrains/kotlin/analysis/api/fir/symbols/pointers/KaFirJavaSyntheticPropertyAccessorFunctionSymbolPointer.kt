/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.symbols.pointers

import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.utils.firSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSyntheticJavaPropertySymbol
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaDeclarationContainerSymbol
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.fir.declarations.synthetic.FirSyntheticProperty
import org.jetbrains.kotlin.fir.scopes.FirScope
import org.jetbrains.kotlin.fir.scopes.getProperties
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.name.Name

/**
 * A symbol pointer for Java accessor methods (getFoo/setFoo) that implement Kotlin properties.
 * These accessors are exposed through [KaSyntheticJavaPropertySymbol.javaGetterSymbol]
 * and [KaSyntheticJavaPropertySymbol.javaSetterSymbol].
 *
 * Unlike regular member functions, these accessor functions are not directly found in the class scope.
 * Instead, they're accessed through the synthetic property's getter/setter accessors.
 */
internal class KaFirJavaSyntheticPropertyAccessorFunctionSymbolPointer(
    ownerPointer: KaSymbolPointer<KaDeclarationContainerSymbol>,
    private val propertyName: Name,
    private val isGetter: Boolean,
    private val isFakeOverride: Boolean,
    originalSymbol: KaNamedFunctionSymbol?,
) : KaFirMemberSymbolPointer<KaNamedFunctionSymbol>(ownerPointer, originalSymbol = originalSymbol) {
    context(analysisSession: KaFirSession)
    override fun chooseCandidateAndCreateSymbol(candidates: FirScope, owner: FirClassSymbol<*>): KaNamedFunctionSymbol? {
        val syntheticProperty = candidates.getProperties(propertyName)
            .mapNotNull { it.fir as? FirSyntheticProperty }
            .singleOrNull()
            ?: return null

        val functionSymbol = if (isGetter) {
            syntheticProperty.getter.delegate.symbol
        } else {
            syntheticProperty.setter?.delegate?.symbol ?: return null
        }

        val symbol = analysisSession.firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(functionSymbol)

        // The property in the scope of the owner can take the accessor of a superclass, which has another owner, or its fake override
        return symbol.takeIf { it.isMemberOf(owner) && it.firSymbol.isDeclarationSiteFakeOverride == isFakeOverride }
    }

    override fun pointsToTheSameSymbolAs(other: KaSymbolPointer<KaSymbol>): Boolean {
        return this === other ||
                other is KaFirJavaSyntheticPropertyAccessorFunctionSymbolPointer &&
                other.propertyName == propertyName &&
                other.isGetter == isGetter &&
                other.isFakeOverride == isFakeOverride &&
                hasTheSameOwner(other)
    }
}
