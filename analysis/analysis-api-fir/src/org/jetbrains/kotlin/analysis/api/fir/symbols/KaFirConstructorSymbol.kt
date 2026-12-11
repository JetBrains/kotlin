/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.symbols

import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationList
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.isExternalDeclaration
import org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.KaFirPrimaryConstructorSymbolPointer
import org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.KaFirSecondaryConstructorSymbolPointer
import org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.KaFirTypeAliasedConstructorMemberPointer
import org.jetbrains.kotlin.analysis.api.fir.symbols.pointers.createOwnerPointer
import org.jetbrains.kotlin.analysis.api.fir.visibilityByModifiers
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.low.level.api.fir.providers.FirCallableSignature
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.scopes.impl.DelicateConstructorApi
import org.jetbrains.kotlin.fir.scopes.impl.typeAliasConstructorInfo
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.lexer.KtTokens.ENUM_KEYWORD
import org.jetbrains.kotlin.lexer.KtTokens.SEALED_KEYWORD
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.psi.KtConstructor
import org.jetbrains.kotlin.psi.KtEnumEntry
import org.jetbrains.kotlin.psi.KtObjectDeclaration
import org.jetbrains.kotlin.psi.KtPrimaryConstructor
import org.jetbrains.kotlin.psi.psiUtil.containingClassOrObject
import org.jetbrains.kotlin.psi.psiUtil.isActualDeclaration
import org.jetbrains.kotlin.psi.psiUtil.isExpectDeclaration

internal class KaFirConstructorSymbol private constructor(
    override val backingPsi: KtConstructor<*>?,
    override val analysisSession: KaFirSession,
    override val lazyFirSymbol: Lazy<FirConstructorSymbol>,
) : KaConstructorSymbol(), KaFirKtBasedSymbol<KtConstructor<*>, FirConstructorSymbol> {
    constructor(declaration: KtConstructor<*>, session: KaFirSession) : this(
        backingPsi = declaration,
        lazyFirSymbol = lazyFirSymbol(declaration, analysisSession = session),
        analysisSession = session,
    )

    constructor(symbol: FirConstructorSymbol, session: KaFirSession) : this(
        backingPsi = symbol.backingPsiIfApplicable as? KtConstructor<*>,
        lazyFirSymbol = lazyOf(symbol),
        analysisSession = session,
    )

    override val returnType: KaType get() = entryPointImplementation { firSymbol.returnType() }

    override val valueParameters: List<KaValueParameterSymbol>
        get() = entryPointImplementation {
            createKaValueParameters() ?: firSymbol.createKtValueParameters()
        }

    override val hasStableParameterNames: Boolean
        get() = entryPointImplementation {
            if (backingPsi != null) {
                true
            } else {
                firSymbol.fir.hasStableParameterNames
            }
        }

    override val visibility: KaSymbolVisibility
        get() = entryPointImplementation { computeCompilerVisibility().asKaSymbolVisibility }

    private fun computeCompilerVisibility(): Visibility {
        val backingPsi = backingPsi
        if (backingPsi != null) {
            val visibility = backingPsi.visibilityByModifiers ?: backingPsi.ifNoStatusCompilerPluginPresent {
                val owner = backingPsi.getContainingClassOrObject()
                when {
                    owner is KtObjectDeclaration || owner is KtEnumEntry || owner.hasModifier(ENUM_KEYWORD) -> Visibilities.Private
                    owner.hasModifier(SEALED_KEYWORD) -> Visibilities.Protected
                    else -> Visibilities.Public
                }
            }

            visibility?.let { return it }
        }

        return firSymbol.visibility
    }

    override val annotations: KaAnnotationList
        get() = entryPointImplementation {
            psiOrSymbolAnnotationList()
        }

    override val containingClassId: ClassId?
        @OptIn(DelicateConstructorApi::class)
        get() = entryPointImplementation {
            backingPsi?.getContainingClassOrObject()?.getClassId()
                ?: firSymbol.typeAliasConstructorInfo?.typeAliasSymbol?.takeUnless { it.isLocal }?.classId
                ?: firSymbol.getContainingClassSymbol()?.takeUnless { it.isLocal }?.classId
        }

    override val isPrimary: Boolean
        get() = entryPointImplementation {
            if (backingPsi != null) {
                backingPsi is KtPrimaryConstructor
            } else {
                firSymbol.isPrimary
            }
        }

    override val isActual: Boolean
        get() = entryPointImplementation { backingPsi?.isActualDeclaration() ?: firSymbol.isActual }

    override val isExpect: Boolean
        get() = entryPointImplementation { backingPsi?.isExpectDeclaration() ?: firSymbol.isExpect }

    override val isExternal: Boolean
        get() = entryPointImplementation {
            // a constructor is external if its containing class is external (it can't be external by itself)
            backingPsi?.containingClassOrObject?.isExternalDeclaration ?: firSymbol.isEffectivelyExternal(analysisSession.firSession)
        }

    override val typeParameters: List<KaTypeParameterSymbol>
        get() = entryPointImplementation {
            backingPsi?.getContainingClassOrObject()?.symbol?.typeParameters ?: firSymbol.createKtTypeParameters()
        }

    override fun createPointer(): KaSymbolPointer<KaConstructorSymbol> = entryPointImplementation {
        psiBasedSymbolPointerOfTypeIfSource<KaConstructorSymbol>()?.let { return it }

        when {
            firSymbol.isTypeAliasedConstructor -> KaFirTypeAliasedConstructorMemberPointer(
                ownerPointer = createOwnerPointer(),
                signature = FirCallableSignature.createSignature(firSymbol),
                originalSymbol = this,
            )

            firSymbol.isPrimary -> KaFirPrimaryConstructorSymbolPointer(
                ownerPointer = createOwnerPointer(),
                originalSymbol = this,
            )

            else -> KaFirSecondaryConstructorSymbolPointer(
                ownerPointer = createOwnerPointer(),
                signature = FirCallableSignature.createSignature(firSymbol),
                originalSymbol = this,
            )
        }
    }

    override fun equals(other: Any?): Boolean {
        return psiOrSymbolEquals(other)
    }

    override fun hashCode(): Int {
        return psiOrSymbolHashCode()
    }
}
