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
import org.jetbrains.kotlin.analysis.api.fir.hasAnnotation
import org.jetbrains.kotlin.analysis.api.fir.kaSymbolModalityByModifiers
import org.jetbrains.kotlin.analysis.api.fir.visibilityByModifiers
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.builtinTypes
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.fir.declarations.impl.FirDefaultPropertyAccessor
import org.jetbrains.kotlin.fir.declarations.utils.hasBody
import org.jetbrains.kotlin.fir.declarations.utils.isExpect
import org.jetbrains.kotlin.fir.declarations.utils.isInline
import org.jetbrains.kotlin.fir.declarations.utils.visibility
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertyAccessorSymbol
import org.jetbrains.kotlin.fir.utils.exceptions.withFirSymbolEntry
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtPropertyAccessor
import org.jetbrains.kotlin.psi.psiUtil.hasExternalModifier
import org.jetbrains.kotlin.psi.psiUtil.isExpectDeclaration
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment

/**
 * Provides base implementation for property accessors
 */
internal sealed interface KaFirBasePropertyAccessorSymbol : KaFirKtBasedSymbol<KtPropertyAccessor, FirPropertyAccessorSymbol> {
    val owningKaProperty: KaFirKotlinPropertySymbol<*>

    private val isGetter: Boolean get() = this is KaFirBasePropertyGetterSymbol

    override val lazyFirSymbol: Lazy<FirPropertyAccessorSymbol>
        get() = throw UnsupportedOperationException()

    override val backingPsi: KtPropertyAccessor?
        get() {
            val property = owningKaProperty.backingPsi as? KtProperty ?: return null
            return if (isGetter) {
                property.getter
            } else {
                property.setter
            }
        }

    override val firSymbol: FirPropertyAccessorSymbol
        get() {
            val propertySymbol = owningKaProperty.firSymbol
            return if (isGetter) {
                propertySymbol.getterSymbol
            } else {
                propertySymbol.setterSymbol
            } ?: errorWithAttachment("${if (isGetter) "Getter" else "Setter"} is not found") {
                withFirSymbolEntry("property", propertySymbol)
            }
        }

    override val analysisSession: KaFirSession
        get() = owningKaProperty.analysisSession

    override val origin: KaSymbolOrigin
        get() = owningKaProperty.origin

    val isExpectImpl: Boolean
        get() = entryPointImplementation {
            backingPsi?.hasModifier(KtTokens.EXPECT_KEYWORD) == true ||
                    owningKaProperty.backingPsi?.isExpectDeclaration() ?: firSymbol.isExpect
        }

    val isInlineImpl: Boolean
        get() = entryPointImplementation {
            backingPsi?.hasModifier(KtTokens.INLINE_KEYWORD) == true || owningKaProperty.backingPsi?.hasModifier(KtTokens.INLINE_KEYWORD) ?: firSymbol.isInline
        }

    val hasBodyImpl: Boolean
        get() = entryPointImplementation {
            owningKaProperty.ifSource {
                if (backingPsi?.hasBody() == true) {
                    return true
                }

                val property = owningKaProperty.backingPsi
                property is KtProperty && property.hasDelegate()
            } ?: firSymbol.fir.hasBody
        }

    val isDefaultImpl: Boolean
        get() = entryPointImplementation {
            owningKaProperty.ifSource {
                when (val property = owningKaProperty.backingPsi) {
                    // unsure -> compute by fir
                    null -> null

                    is KtProperty -> !property.hasDelegate() && backingPsi == null

                    // only properties may have non-default accessors
                    else -> true
                }
            } ?: (firSymbol.fir is FirDefaultPropertyAccessor)
        }

    val modalityImpl: KaSymbolModality
        get() = entryPointImplementation {
            backingPsi?.kaSymbolModalityByModifiers ?: owningKaProperty.modalityByPsi ?: firSymbol.kaSymbolModality
        }

    val compilerVisibilityImpl: Visibility
        get() = entryPointImplementation {
            backingPsi?.visibilityByModifiers ?: owningKaProperty.compilerVisibilityByPsi ?: firSymbol.visibility
        }

    val returnTypeImpl: KaType
        get() = entryPointImplementation { createReturnType() }

    val receiverParameterImpl: KaReceiverParameterSymbol?
        get() = entryPointImplementation { owningKaProperty.receiverParameter }

    val callableIdImpl: CallableId?
        get() = entryPointImplementation { null }

    val hasStableParameterNamesImpl: Boolean
        get() = entryPointImplementation { true }

    @OptIn(KtImplementationDetail::class)
    val isExternalImpl: Boolean
        get() = entryPointImplementation {
            backingPsi?.hasExternalModifier() == true || owningKaProperty.isExternal
        }

    private val annotationUseSiteTarget: AnnotationUseSiteTarget
        get() = if (isGetter) AnnotationUseSiteTarget.PROPERTY_GETTER else AnnotationUseSiteTarget.PROPERTY_SETTER

    val annotationsImpl: KaAnnotationList
        get() = entryPointImplementation {
            if (backingPsi?.annotationEntries.isNullOrEmpty() &&
                owningKaProperty.backingPsi?.hasAnnotation(annotationUseSiteTarget) == false
            ) {
                KaFirEmptyAnnotationList(this.token)
            } else {
                KaFirAnnotationListForDeclaration.create(firSymbol)
            }
        }

    val isOverrideImpl: Boolean
}

internal interface KaFirBasePropertyGetterSymbol : KaFirBasePropertyAccessorSymbol {
    override val returnTypeImpl: KaType
        get() = entryPointImplementation { owningKaProperty.returnTypeByPsi ?: createReturnType() }

    override val isOverrideImpl: Boolean
        get() = entryPointImplementation { owningKaProperty.isOverride }
}

internal interface KaFirBasePropertySetterSymbol : KaFirBasePropertyAccessorSymbol {
    override val returnTypeImpl: KaType
        get() = entryPointImplementation { builtinTypes.unit }

    override val isOverrideImpl: Boolean
        get() = entryPointImplementation {
            // The existence of the `override` keyword doesn't guarantee that the setter overrides something
            // as its base version may have `val`
            if (!owningKaProperty.isOverride) return@entryPointImplementation false

            val originalSymbol = owningKaProperty.fakeOverrideOriginal
                .takeIf { it.origin != owningKaProperty.origin } as? KaPropertySymbol

            originalSymbol?.isVal?.not() ?: owningKaProperty.directlyOverriddenSymbols.any {
                it is KaPropertySymbol && !it.isVal
            }
        }

    val parameterImpl: KaValueParameterSymbol
        get() = entryPointImplementation {
            backingPsi?.valueParameters?.firstOrNull()?.symbol as? KaValueParameterSymbol
                ?: firSymbol.createKtValueParameters().single()
        }
}
