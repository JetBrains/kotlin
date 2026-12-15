/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.checkers.declaration

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.getModifier
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.declarations.FirCallableDeclaration
import org.jetbrains.kotlin.fir.declarations.FirReceiverParameter
import org.jetbrains.kotlin.fir.declarations.utils.isCompanionExtension
import org.jetbrains.kotlin.fir.declarations.utils.isOperator
import org.jetbrains.kotlin.fir.isDisabled
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.resolve.typeParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirAnonymousObjectSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirTypeAliasSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds
import org.jetbrains.kotlin.util.OperatorNameConventions

object FirCompanionExtensionChecker : FirCallableDeclarationChecker(MppCheckerKind.Platform) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirCallableDeclaration) {
        if (!declaration.isCompanionExtension) return

        if (LanguageFeature.CompanionExtensions.isDisabled()) {
            reporter.reportOn(
                declaration.getModifier(KotlinSyntaxTokenIds.COMPANION_MODIFIER)?.source,
                FirErrors.UNSUPPORTED_FEATURE,
                LanguageFeature.CompanionExtensions to context.languageVersionSettings
            )
        }

        if (declaration.isOperator && declaration.symbol.name != OperatorNameConventions.INVOKE) {
            reporter.reportOn(declaration.source, FirErrors.INAPPLICABLE_OPERATOR_MODIFIER, "companion extension")
        }

        declaration.receiverParameter?.let { checkReceiver(it) }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkReceiver(receiverParameter: FirReceiverParameter) {
        receiverParameter.annotations.forEach { reporter.reportOn(it.source, FirErrors.COMPANION_EXTENSION_RECEIVER_ANNOTATED) }

        val typeRef = receiverParameter.typeRef

        typeRef.annotations.forEach { reporter.reportOn(it.source, FirErrors.COMPANION_EXTENSION_RECEIVER_ANNOTATED) }

        when (val expandedType = typeRef.coneType.fullyExpandedType()) {
            // Reported by other checkers.
            is ConeErrorType, is ConeDynamicType -> {}

            is ConeUnionType ->
                reporter.reportOn(typeRef.source, FirErrors.COMPANION_EXTENSION_UNION_RECEIVER)

            is ConeClassLikeType -> {
                checkWrittenType(typeRef)
                val aliasedFunctionType = typeRef.getAliasedFunctionType()
                if (aliasedFunctionType != null) {
                    reportIllegalReceiver(typeRef, aliasedFunctionType)
                } else {
                    checkClassifier(typeRef, expandedType)
                }
            }

            is ConeTypeParameterType -> {
                reporter.reportOn(
                    typeRef.source,
                    FirErrors.COMPANION_EXTENSION_RECEIVER_IS_TYPE_PARAMETER,
                    expandedType.lookupTag.typeParameterSymbol
                )
            }

            is ConeDefinitelyNotNullType -> {
                val original = expandedType.original
                if (original is ConeTypeParameterType) {
                    reporter.reportOn(
                        typeRef.source,
                        FirErrors.COMPANION_EXTENSION_RECEIVER_IS_TYPE_PARAMETER,
                        original.lookupTag.typeParameterSymbol
                    )
                } else {
                    reportIllegalReceiver(typeRef, expandedType)
                }
            }

            is ConeFlexibleType,
            is ConeCapturedType,
            is ConeIntersectionType,
            is ConeStubType,
            is ConeTypeVariableType,
            is ConeIntegerLiteralType,
                -> reportIllegalReceiver(typeRef, expandedType)
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkWrittenType(typeRef: FirTypeRef) {
        val writtenType = typeRef.coneType.abbreviatedTypeOrSelf

        if (writtenType.typeArguments.isNotEmpty()) {
            reporter.reportOn(typeRef.source, FirErrors.COMPANION_EXTENSION_RECEIVER_WITH_TYPE_ARGUMENTS, writtenType)
        }

        if (writtenType.isMarkedNullable) {
            reporter.reportOn(typeRef.source, FirErrors.COMPANION_EXTENSION_NULLABLE_RECEIVER)
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkClassifier(typeRef: FirTypeRef, expandedType: ConeClassLikeType) {
        val symbol = expandedType.lookupTag.toSymbol() ?: return

        when (symbol) {
            is FirRegularClassSymbol -> when (symbol.classKind) {
                CLASS, INTERFACE, ENUM_CLASS, ANNOTATION_CLASS -> {}
                OBJECT -> reporter.reportOn(typeRef.source, FirErrors.COMPANION_EXTENSION_RECEIVER_IS_OBJECT, symbol)
                ENUM_ENTRY -> reportIllegalReceiver(typeRef, expandedType)
            }
            is FirAnonymousObjectSymbol, is FirTypeAliasSymbol -> reportIllegalReceiver(typeRef, expandedType)
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun reportIllegalReceiver(typeRef: FirTypeRef, type: ConeKotlinType) {
        reporter.reportOn(typeRef.source, FirErrors.COMPANION_EXTENSION_ILLEGAL_RECEIVER, type)
    }

    /**
     * Returns the function type that the type alias used as the receiver type expands to, or `null` for any other receiver type.
     *
     * Function types written directly aren't returned because they always have type arguments, which are reported by [checkWrittenType].
     * The bare function interface, e.g., `Function0`, is an ordinary interface and a legal receiver.
     *
     * The type is taken from the type alias because the expansion of a bare generic type alias has no type arguments to render.
     */
    context(context: CheckerContext)
    private fun FirTypeRef.getAliasedFunctionType(): ConeKotlinType? {
        val writtenType = coneType.abbreviatedTypeOrSelf as? ConeClassLikeType ?: return null
        val typeAlias = writtenType.lookupTag.toSymbol() as? FirTypeAliasSymbol ?: return null
        return typeAlias.resolvedExpandedTypeRef.coneType.fullyExpandedType().takeIf { it.isNonReflectFunctionType(context.session) }
    }
}
