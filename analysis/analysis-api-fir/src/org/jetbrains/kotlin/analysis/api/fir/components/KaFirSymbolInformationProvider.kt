/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.components

import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationList
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationTarget
import org.jetbrains.kotlin.analysis.api.compile.KaJvmForeignValueDescriptor
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.annotations.KaFirEmptyAnnotationList
import org.jetbrains.kotlin.analysis.api.fir.annotations.KaKlibDecompiledFileAnnotationList
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.symbols.*
import org.jetbrains.kotlin.analysis.api.fir.utils.asKaType
import org.jetbrains.kotlin.analysis.api.fir.utils.firSymbol
import org.jetbrains.kotlin.analysis.api.fir.utils.withSymbolAttachment
import org.jetbrains.kotlin.analysis.api.internals.KaInternalsSymbolInformationProvider
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLFirInternals
import org.jetbrains.kotlin.analysis.low.level.api.fir.compile.foreignValueDescriptor
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.fir.FirAnnotationContainer
import org.jetbrains.kotlin.fir.analysis.checkers.getActualTargetList
import org.jetbrains.kotlin.fir.analysis.checkers.getAllowedAnnotationTargets
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.equalityBoundTypeOfParameter
import org.jetbrains.kotlin.fir.declarations.utils.klibFileAnnotations
import org.jetbrains.kotlin.fir.resolve.calls.FirSimpleSyntheticPropertySymbol
import org.jetbrains.kotlin.fir.resolve.calls.noJavaOrigin
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirBackingFieldSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertyAccessorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.ReturnValueStatus
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment

internal class KaFirSymbolInformationProvider(
    override val analysisSessionProvider: () -> KaFirSession,
) : KaFirSessionComponent(), KaInternalsSymbolInformationProvider {
    private companion object {
        private val OBSOLETE_SYMBOL_DEPRECATION = KaFirDeprecation(KaDeprecationLevel.HIDDEN, isPropagatedToOverrides = true)
    }

    override fun isDeprecated(symbol: KaSymbol): Boolean = entryPointImplementation { deprecation(symbol) != null }

    override fun isInline(symbol: KaKotlinPropertySymbol): Boolean = entryPointImplementation {
        symbol.getter?.isInline == true && (symbol.isVal || symbol.setter?.isInline == true)
    }

    @OptIn(LLFirInternals::class)
    override fun foreignValueDescriptor(symbol: KaVariableSymbol): KaJvmForeignValueDescriptor? = entryPointImplementation {
        if (symbol !is KaFirLocalOrErrorVariableSymbol || symbol.backingPsi != null) return null

        val firSymbol = symbol.firSymbol as? FirPropertySymbol ?: return null
        return firSymbol.fir.foreignValueDescriptor
    }

    override fun applicableAnnotationTargets(symbol: KaClassSymbol): Set<KaAnnotationTarget>? = entryPointImplementation {
        computeAnnotationApplicableTargets(symbol)?.mapNotNullTo(mutableSetOf()) { it.toKaAnnotationTarget() }
    }

    override fun deprecation(symbol: KaSymbol): KaDeprecation? = entryPointImplementation {
        if (symbol is KaFirPackageSymbol || symbol is KaReceiverParameterSymbol) return null
        require(symbol is KaFirSymbol<*>) { "${symbol::class}" }

        // Optimization: Avoid building `firSymbol` of `KtFirPsiJavaClassSymbol` if it definitely isn't deprecated.
        if (symbol is KaFirPsiJavaClassSymbol && !symbol.mayHaveDeprecation()) {
            return null
        }

        val firSymbol = symbol.firSymbol

        // A symbol exists for compatibility reasons and should never be referenced in user code
        val isObsoleteSymbol = (firSymbol.fir as? FirCallableDeclaration)?.hiddenEverywhereBesideSuperCallsStatus != null
                || (firSymbol is FirSimpleSyntheticPropertySymbol && firSymbol.noJavaOrigin)

        if (isObsoleteSymbol) {
            return OBSOLETE_SYMBOL_DEPRECATION
        }

        return firSymbol.computeDeprecationInfo()?.toKaDeprecation()
    }

    private fun FirBasedSymbol<*>.computeDeprecationInfo(): FirDeprecationInfo? {
        return when (this) {
            is FirPropertySymbol -> getDeprecationForCallSite(
                analysisSession.firSession,
                AnnotationUseSiteTarget.PROPERTY,
                AnnotationUseSiteTarget.ALL,
            )

            is FirBackingFieldSymbol -> getDeprecationForCallSite(
                analysisSession.firSession,
                AnnotationUseSiteTarget.FIELD,
                AnnotationUseSiteTarget.ALL,
            )

            is FirPropertyAccessorSymbol -> propertySymbol.getDeprecationForCallSite(
                analysisSession.firSession,
                if (isGetter) AnnotationUseSiteTarget.PROPERTY_GETTER else AnnotationUseSiteTarget.PROPERTY_SETTER,
                AnnotationUseSiteTarget.PROPERTY,
                AnnotationUseSiteTarget.ALL,
            )

            else -> getDeprecationForCallSite(analysisSession.firSession, AnnotationUseSiteTarget.ALL)
        }
    }

    override fun canBeOperator(symbol: KaNamedFunctionSymbol): Boolean = entryPointImplementation {
        val functionFir = symbol.firSymbol.fir as? FirNamedFunction ?: return false
        return OperatorFunctionChecks.isOperator(
            functionFir,
            analysisSession.firSession,
            analysisSession.getScopeSessionFor(analysisSession.firSession)
        ).isSuccess
    }

    override fun equalityBound(symbol: KaNamedFunctionSymbol): KaType? = entryPointImplementation {
        val firSymbol = symbol.firSymbol as? FirNamedFunctionSymbol ?: return null
        if (!firSymbol.isEquals(analysisSession.firSession)) return null
        return firSymbol.equalityBoundTypeOfParameter?.asKaType()
    }

    private fun KaFirPsiJavaClassSymbol.mayHaveDeprecation(): Boolean {
        if (!hasAnnotations) return false

        // Check the simple names of the Java annotations. While presence of such an annotation name does not prove deprecation, it is a
        // necessary condition for it. Type aliases are not a problem here: Java code cannot access Kotlin type aliases. (Currently,
        // deprecation annotation type aliases do not work in Kotlin, either, but this might change in the future.)
        val deprecationAnnotationSimpleNames = analysisSession.firSession.annotationPlatformSupport.deprecationAnnotationsSimpleNames
        return annotationSimpleNames.any { it != null && it in deprecationAnnotationSimpleNames }
    }

    private fun computeAnnotationApplicableTargets(symbol: KaClassSymbol): Set<KotlinTarget>? {
        if (symbol !is KaFirNamedClassSymbolBase<*>) return null
        if (symbol.firSymbol.classKind != ClassKind.ANNOTATION_CLASS) return null
        return symbol.firSymbol.getAllowedAnnotationTargets(analysisSession.firSession)
    }

    override fun importableFqName(symbol: KaSymbol): FqName? = entryPointImplementation {
        when (symbol) {
            is KaClassLikeSymbol -> symbol.classId?.asSingleFqName()
            is KaConstructorSymbol -> symbol.containingClassId?.takeIf {
                when (val containingDeclaration = symbol.containingDeclaration) {
                    is KaNamedClassSymbol -> !containingDeclaration.isInner
                    is KaTypeAliasSymbol -> true
                    else -> false
                }
            }?.asSingleFqName()

            is KaCallableSymbol -> {
                val callableId = symbol.callableId ?: return null
                if (callableId.classId == null) {
                    // no containing class -> top level callable
                    return callableId.asSingleFqName()
                }

                val containingClass = symbol.containingDeclaration as? KaNamedClassSymbol ?: return null
                val canBeImported = when (containingClass.classKind) {
                    KaClassKind.CLASS, KaClassKind.ENUM_CLASS, KaClassKind.INTERFACE, KaClassKind.ANNOTATION_CLASS -> symbol.isCompanion
                    KaClassKind.OBJECT, KaClassKind.COMPANION_OBJECT -> true
                    KaClassKind.ANONYMOUS_OBJECT -> errorWithAttachment("Anonymous object is not expected here since it cannot have ClassId") {
                        withSymbolAttachment("symbol", symbol)
                        withSymbolAttachment("containingClass", containingClass)
                    }
                }

                if (canBeImported) callableId.asSingleFqName() else null
            }

            else -> null
        }
    }

    override fun defaultAnnotationTargets(symbol: KaSymbol): Set<KaAnnotationTarget>? = entryPointImplementation {
        val firSymbol = symbol.firSymbol.fir as? FirAnnotationContainer ?: return null
        return getActualTargetList(firSymbol, rootModuleSession)
            .defaultTargets
            .mapNotNullTo(mutableSetOf()) { it.toKaAnnotationTarget() }
    }

    override fun returnValueStatus(symbol: KaNamedFunctionSymbol): KaReturnValueStatus = entryPointImplementation {
        symbol.firSymbol.resolvedStatus.returnValueStatus.toKaReturnValueStatus()
    }

    override fun containingFileAnnotations(symbol: KaDeclarationSymbol): KaAnnotationList = entryPointImplementation {
        if (!symbol.isTopLevel) {
            return KaFirEmptyAnnotationList(analysisSession.token)
        }

        val containingFile = symbol.containingFile
        if (containingFile != null) {
            return containingFile.annotations
        }

        /**
         * TODO Once KT-85997 is implemented, [org.jetbrains.kotlin.analysis.api.KaSession.containingFile] will be available also
         * for libraries, making this branch (as well as the entire [containingFileAnnotations] endpoint) obsolete.
         */
        return KaKlibDecompiledFileAnnotationList.create(symbol.firSymbol.klibFileAnnotations)
    }
}

internal fun ReturnValueStatus.toKaReturnValueStatus(): KaReturnValueStatus = when (this) {
    ReturnValueStatus.MustUse -> KaReturnValueStatus.MustUse
    ReturnValueStatus.ExplicitlyIgnorable -> KaReturnValueStatus.ExplicitlyIgnorable
    ReturnValueStatus.Unspecified -> KaReturnValueStatus.Unspecified
}

private fun KotlinTarget.toKaAnnotationTarget(): KaAnnotationTarget? = when (this) {
    KotlinTarget.CLASS -> KaAnnotationTarget.CLASS
    KotlinTarget.ANNOTATION_CLASS -> KaAnnotationTarget.ANNOTATION_CLASS
    KotlinTarget.TYPE_PARAMETER -> KaAnnotationTarget.TYPE_PARAMETER
    KotlinTarget.PROPERTY -> KaAnnotationTarget.PROPERTY
    KotlinTarget.FIELD -> KaAnnotationTarget.FIELD
    KotlinTarget.LOCAL_VARIABLE -> KaAnnotationTarget.LOCAL_VARIABLE
    KotlinTarget.VALUE_PARAMETER -> KaAnnotationTarget.VALUE_PARAMETER
    KotlinTarget.CONSTRUCTOR -> KaAnnotationTarget.CONSTRUCTOR
    KotlinTarget.FUNCTION -> KaAnnotationTarget.FUNCTION
    KotlinTarget.PROPERTY_GETTER -> KaAnnotationTarget.PROPERTY_GETTER
    KotlinTarget.PROPERTY_SETTER -> KaAnnotationTarget.PROPERTY_SETTER
    KotlinTarget.TYPE -> KaAnnotationTarget.TYPE
    KotlinTarget.EXPRESSION -> KaAnnotationTarget.EXPRESSION
    KotlinTarget.FILE -> KaAnnotationTarget.FILE
    KotlinTarget.TYPEALIAS -> KaAnnotationTarget.TYPEALIAS
    else -> null
}
