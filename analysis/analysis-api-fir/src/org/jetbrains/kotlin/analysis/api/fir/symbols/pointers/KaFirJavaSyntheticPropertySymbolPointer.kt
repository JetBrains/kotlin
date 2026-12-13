/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.symbols.pointers

import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSyntheticJavaPropertySymbol
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaDeclarationContainerSymbol
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.synthetic.FirSyntheticProperty
import org.jetbrains.kotlin.fir.resolve.calls.FirSyntheticPropertiesScope
import org.jetbrains.kotlin.fir.resolve.defaultType
import org.jetbrains.kotlin.fir.scopes.FirScope
import org.jetbrains.kotlin.fir.scopes.FirTypeScope
import org.jetbrains.kotlin.fir.scopes.getProperties
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.name.Name

internal class KaFirJavaSyntheticPropertySymbolPointer(
    ownerPointer: KaSymbolPointer<KaDeclarationContainerSymbol>,
    private val propertyName: Name,
    private val isSynthetic: Boolean,
    private val isFakeOverride: Boolean,
    originalSymbol: KaSyntheticJavaPropertySymbol?,
) : KaFirMemberSymbolPointer<KaSyntheticJavaPropertySymbol>(ownerPointer, originalSymbol = originalSymbol) {
    context(analysisSession: KaFirSession)
    override fun chooseCandidateAndCreateSymbol(
        candidates: FirScope,
        owner: FirClassSymbol<*>,
    ): KaSyntheticJavaPropertySymbol? {
        val syntheticProperty = candidates.getProperties(propertyName)
            .mapNotNull { it.fir as? FirSyntheticProperty }
            .singleOrNull()
            ?: return null

        val symbol = analysisSession.firSymbolBuilder.variableBuilder.buildSyntheticJavaPropertySymbol(syntheticProperty.symbol)

        // The setter of the scope, not `javaSetterSymbol`: the builder unwraps a substitution override that keeps the signature
        val setterClass = syntheticProperty.symbol.setterSymbol?.delegateFunctionSymbol?.containingClassLookupTag()

        // The scope of the owner also has the properties of its superclasses, which have other owners or are fake overrides.
        // The owner is the class of the property or, if the setter comes from a subclass of it, the class of the setter.
        return symbol.takeIf {
            (it.isMemberOf(owner) || setterClass == owner.toLookupTag()) &&
                    syntheticProperty.symbol.isFakeOverrideIn(owner) == isFakeOverride
        }
    }

    context(analysisSession: KaFirSession)
    override fun getSearchScope(owner: FirClassSymbol<*>): FirScope? {
        val baseScope = super.getSearchScope(owner) as? FirTypeScope ?: return null
        return if (isSynthetic) {
            FirSyntheticPropertiesScope.createIfSyntheticNamesProviderIsDefined(
                session = analysisSession.firSession,
                dispatchReceiverType = owner.defaultType(),
                baseScope = baseScope,
            )
        } else {
            baseScope
        }
    }

    override fun pointsToTheSameSymbolAs(other: KaSymbolPointer<KaSymbol>): Boolean = this === other ||
            other is KaFirJavaSyntheticPropertySymbolPointer &&
            other.propertyName == propertyName &&
            other.isSynthetic == isSynthetic &&
            other.isFakeOverride == isFakeOverride &&
            hasTheSameOwner(other)
}
