/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.checkers.declaration

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.forEachExplicitModifier
import org.jetbrains.kotlin.fir.analysis.checkers.modifierName
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.isOperator
import org.jetbrains.kotlin.fir.declarations.utils.nameOrSpecialName
import org.jetbrains.kotlin.fir.isEnabled
import org.jetbrains.kotlin.fir.symbols.impl.FirLocalPropertySymbol
import org.jetbrains.kotlin.fir.syntax.withSyntax
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.resolve.KotlinModifierHelpers.allowedInContextParameters
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds
import org.jetbrains.kotlin.syntax.getChild
import org.jetbrains.kotlin.util.OperatorNameConventions

object FirContextParametersDeclarationChecker : FirBasicDeclarationChecker(MppCheckerKind.Platform) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirDeclaration) {
        if (declaration.source?.kind is KtFakeSourceElementKind) return
        // The parser reports a context parameter list on the package directive as a syntax error
        if (declaration is FirFile) return

        val contextListSources = withSyntax {
            declaration.source?.findContextParameterListSources()
        }.orEmpty().ifEmpty { return }

        val source = contextListSources.first()

        if (contextListSources.size > 1) {
            reporter.reportOn(source, FirErrors.MULTIPLE_CONTEXT_LISTS)
        }

        val contextReceiversEnabled = LanguageFeature.ContextReceivers.isEnabled()
        val contextParametersEnabled = LanguageFeature.ContextParameters.isEnabled()

        val errorMessage = when (declaration) {
            // The parser reports a context parameter list on declarations other than functions and properties as a syntax error.
            // Stuff that was never supported
            is FirProperty if declaration.symbol is FirLocalPropertySymbol -> "Context parameters on local properties are unsupported.".takeIf { contextParametersEnabled }
            // Stuff that is unsupported with context parameters
            is FirCallableDeclaration if declaration.isDelegationOperator() -> "Context parameters on delegation operators are unsupported.".takeIf { contextParametersEnabled }
            is FirProperty if declaration.delegate != null -> "Context parameters on delegated properties are unsupported.".takeIf { contextParametersEnabled }
            // Only valid positions
            is FirNamedFunction, is FirProperty, is FirAnonymousFunction -> null
            // Fallback if we forgot something.
            else -> "Context parameters are unsupported in this position."
        }

        if (errorMessage != null) {
            reporter.reportOn(
                source,
                FirErrors.UNSUPPORTED,
                errorMessage
            )
        }

        val contextParameters = (declaration as? FirCallableDeclaration)?.contextParameters.orEmpty()
        if (contextParameters.isEmpty()) return

        if (!contextReceiversEnabled && !contextParametersEnabled) {
            reporter.reportOn(
                source,
                FirErrors.UNSUPPORTED_FEATURE,
                LanguageFeature.ContextParameters to context.languageVersionSettings
            )
            return
        }

        // Functions and properties need names for their context parameters even with context parameters disabled, as non-local ones
        // write them to the metadata, unlike anonymous functions
        if (contextParametersEnabled || declaration is FirNamedFunction || declaration is FirProperty) {
            for (parameter in contextParameters) {
                // The parser reports a missing name before a colon, as in `context(: String)`
                if (parameter.name == SpecialNames.NO_NAME_PROVIDED &&
                    withSyntax { parameter.source?.getChild(KotlinSyntaxTokenIds.COLON, depth = 1) } == null
                ) {
                    reporter.reportOn(parameter.source, FirErrors.CONTEXT_PARAMETER_WITHOUT_NAME)
                }
            }
        }

        if (contextParametersEnabled) {
            for (parameter in contextParameters) {
                parameter.source?.forEachExplicitModifier { tokenId, modifierSource ->
                    if (tokenId !in allowedInContextParameters) {
                        reporter.reportOn(modifierSource, FirErrors.WRONG_MODIFIER_TARGET, tokenId.modifierName, "context parameter")
                    }
                    true
                }

                FirFunctionParameterChecker.checkValOrVar(parameter)
            }
        }
    }

    private fun FirCallableDeclaration.isDelegationOperator(): Boolean {
        return this.isOperator && this.nameOrSpecialName in OperatorNameConventions.DELEGATED_PROPERTY_OPERATORS
    }
}
