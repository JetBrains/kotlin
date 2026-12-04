/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.symbols.pointers

import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.utils.firSymbol
import org.jetbrains.kotlin.analysis.api.fir.utils.isJavaFieldOrFakeOverrideOfJavaField
import org.jetbrains.kotlin.analysis.api.symbols.KaJavaFieldSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaDeclarationContainerSymbol
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.fir.declarations.FirField
import org.jetbrains.kotlin.fir.scopes.FirScope
import org.jetbrains.kotlin.fir.scopes.getProperties
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.name.Name

internal class KaFirJavaFieldSymbolPointer(
    ownerPointer: KaSymbolPointer<KaDeclarationContainerSymbol>,
    private val fieldName: Name,
    isStatic: Boolean,
    private val isFakeOverride: Boolean,
    originalSymbol: KaJavaFieldSymbol?,
) : KaFirMemberSymbolPointer<KaJavaFieldSymbol>(ownerPointer, isStatic, originalSymbol) {
    context(analysisSession: KaFirSession)
    override fun chooseCandidateAndCreateSymbol(
        candidates: FirScope,
        owner: FirClassSymbol<*>,
    ): KaJavaFieldSymbol? {
        val javaField = candidates.getProperties(fieldName)
            .mapNotNull { it.fir as? FirField }
            .singleOrNull { it.isJavaFieldOrFakeOverrideOfJavaField() }
            ?: return null

        val symbol = analysisSession.firSymbolBuilder.variableBuilder.buildFieldSymbol(javaField.symbol)

        // The scope of the owner also has the fields of its superclasses, which have other owners or are fake overrides
        return symbol.takeIf { it.isMemberOf(owner) && it.firSymbol.isDeclarationSiteFakeOverride == isFakeOverride }
    }

    override fun pointsToTheSameSymbolAs(other: KaSymbolPointer<KaSymbol>): Boolean = this === other ||
            other is KaFirJavaFieldSymbolPointer &&
            other.fieldName == fieldName &&
            other.isFakeOverride == isFakeOverride &&
            hasTheSameOwner(other)
}
