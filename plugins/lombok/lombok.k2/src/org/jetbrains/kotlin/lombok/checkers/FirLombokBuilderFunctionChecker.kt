/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.checkers

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirFunctionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.hasModifier
import org.jetbrains.kotlin.fir.analysis.checkers.isPrimaryConstructor
import org.jetbrains.kotlin.fir.correspondingProperty
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.declarations.getCompilerRequiredAnnotationByClassId
import org.jetbrains.kotlin.fir.declarations.toAnnotationClassId
import org.jetbrains.kotlin.fir.declarations.utils.isCompanion
import org.jetbrains.kotlin.fir.declarations.utils.isSuspend
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.scopes.impl.declaredMemberScope
import org.jetbrains.kotlin.fir.scopes.processAllProperties
import org.jetbrains.kotlin.fir.scopes.unsubstitutedScope
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.syntax.withSyntax
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics
import org.jetbrains.kotlin.lombok.LombokNames
import org.jetbrains.kotlin.lombok.config.ConeLombokAnnotations
import org.jetbrains.kotlin.lombok.config.lombokService
import org.jetbrains.kotlin.lombok.generators.hasReceiverOrContextParameters
import org.jetbrains.kotlin.lombok.generators.kotlin.findAnnotationOnPropertyOrField
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds

object FirLombokBuilderFunctionChecker : FirFunctionChecker(MppCheckerKind.Platform) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirFunction) {
        val lombokService = context.session.lombokService
        val functionSymbol = declaration.symbol
        val containingClassSymbol = declaration.getContainingClassSymbol() as? FirRegularClassSymbol ?: return
        val classBuilder = lombokService.getBuilder(containingClassSymbol) ?: lombokService.getSuperBuilder(containingClassSymbol)
        // `@SuperBuilder` only allows `TYPE` as a target, so only plain `@Builder` can land on a constructor or on a function
        val functionBuilder = lombokService.getBuilder(functionSymbol)
        if (functionBuilder == null && classBuilder == null) return

        if (functionBuilder != null) {
            // Nothing is generated for such a declaration, so the checks below have nothing to say about it.
            if (functionSymbol.hasReceiverOrContextParameters) {
                reporter.reportOn(
                    functionBuilder.annotation.source,
                    LombokFirDiagnostics.BUILDER_WITH_RECEIVER_OR_CONTEXT_PARAMETERS,
                )
                return
            }
            if (functionSymbol.isSuspend) {
                reporter.reportOn(
                    functionBuilder.annotation.source,
                    LombokFirDiagnostics.SUSPEND_BUILDER_METHOD,
                )
                return
            }
        }

        // A constructor builder instantiates the very class the constructor belongs to, so a class that
        // `build()` cannot instantiate refuses one exactly as it refuses the class-level annotation - and,
        // again, nothing is generated for it, leaving the checks below nothing to say. A function builder
        // is untouched by this: it builds whatever the function returns, which need not be this class.
        if (functionBuilder != null && functionSymbol is FirConstructorSymbol) {
            UNINSTANTIABLE_CLASS_MODIFIERS.firstOrNull { containingClassSymbol.hasModifier(it) }?.let { modifier ->
                val annotationName = functionBuilder.annotation.toAnnotationClassId(context.session)?.shortClassName
                if (annotationName != null) {
                    withSyntax {
                        reporter.reportOn(
                            functionBuilder.annotation.source,
                            LombokFirDiagnostics.ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS,
                            annotationName,
                            modifier.name,
                        )
                    }
                }
                return
            }
        }

        checkFunctionParameters(containingClassSymbol, functionSymbol, classBuilder, functionBuilder)
        if (functionBuilder != null && functionSymbol is FirNamedFunctionSymbol) {
            checkBuilderFunctionHasExplicitTypeRef(functionSymbol, functionBuilder)
        }
    }

    private val UNINSTANTIABLE_CLASS_MODIFIERS = setOf(
        KotlinSyntaxTokenIds.INNER_MODIFIER,
        KotlinSyntaxTokenIds.ABSTRACT_MODIFIER,
        KotlinSyntaxTokenIds.SEALED_MODIFIER,
        KotlinSyntaxTokenIds.ENUM_MODIFIER,
    )

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkBuilderFunctionHasExplicitTypeRef(function: FirNamedFunctionSymbol, builder: ConeLombokAnnotations.Builder) {
        if (function.resolvedReturnTypeRef.source?.kind != KtFakeSourceElementKind.ImplicitTypeRef) return

        reporter.reportOn(builder.annotation.source, LombokFirDiagnostics.BUILDER_REQUIRES_EXPLICIT_RETURN_TYPE)
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkFunctionParameters(
        classSymbol: FirRegularClassSymbol,
        function: FirFunctionSymbol<*>,
        // At least one of builders must be non-null
        classBuilder: ConeLombokAnnotations.AbstractBuilder?,
        functionBuilder: ConeLombokAnnotations.Builder?,
    ) {
        val isPrimaryConstructor = function.isPrimaryConstructor()
        // The checks here are necessary only for parameters of a Builder-annotated function
        // or for a primary constructor of an annotated class.
        if (functionBuilder == null && !isPrimaryConstructor) return
        val accessiblePropertyNames = classSymbol.accessiblePropertyNames(classBuilder)
        val isPrimaryConstructorInBuilderCapableClass = isPrimaryConstructor && classSymbol.isBuilderCapableClass
        for (parameterSymbol in function.valueParameterSymbols) {
            // See the same guard in `checkClassProperties`: a parameter without a name is left alone.
            if (parameterSymbol.name.isSpecial) continue

            // '@Builder.Default' on a function parameter can only appear in the primary constructor on a property-backed parameter.
            // However, the property can never have a field initializer and can only have a default argument.
            // Default arguments are automatically recognized and used by Kotlin/Lombok on any kind of function,
            // so the annotation is always redundant in this position.
            val property = parameterSymbol.correspondingProperty
            val defaultAnnotation = property?.findAnnotationOnPropertyOrField(LombokNames.BUILDER_DEFAULT_ID)
            if (defaultAnnotation != null) {
                reporter.reportOn(defaultAnnotation.source, LombokFirDiagnostics.BUILDER_DEFAULT_HAS_NO_EFFECT, parameterSymbol.name)
            }

            val singularAnnotation = parameterSymbol.getCompilerRequiredAnnotationByClassId(LombokNames.SINGULAR_ID)
                ?: property?.findAnnotationOnPropertyOrField(LombokNames.SINGULAR_ID)
            if (singularAnnotation != null) {
                val supportedSingularType = checkSingular(parameterSymbol, singularAnnotation)

                // '@Singular' annotated builder properties will ignore their default argument value.
                // An empty collection is always used as the default value by the builder.
                val defaultValueSource = parameterSymbol.resolvedDefaultValueSource
                if (supportedSingularType && defaultValueSource != null) {
                    reporter.reportOn(defaultValueSource, LombokFirDiagnostics.BUILDER_WILL_IGNORE_DEFAULT_ARGUMENT)
                }
            }

            if (parameterSymbol.name !in accessiblePropertyNames) {
                // If we don't have a property matching a parameter name, `@Builder(toBuilder = true)` cannot obtain it.
                // TODO: implement `@Builder.ObtainVia` as another way to obtain a value (KT-89186)
                if (functionBuilder?.requiresToBuilder == true && !classSymbol.isCompanion ||
                    classBuilder?.requiresToBuilder == true && isPrimaryConstructorInBuilderCapableClass
                ) {
                    reporter.reportOn(parameterSymbol.source, LombokFirDiagnostics.TO_BUILDER_CANNOT_OBTAIN, parameterSymbol.name)
                }
            }
        }
    }

    /**
     * The names of the properties [this] class itself declares, promoted from the primary constructor or not:
     * what `BuilderBodyBuilder.buildToBuilder` looks a builder field up among, and so what decides whether it
     * has a value to copy.
     */
    context(context: CheckerContext)
    private fun FirRegularClassSymbol.accessiblePropertyNames(classBuilder: ConeLombokAnnotations.AbstractBuilder?): Set<Name> {
        return buildSet {
            if (classBuilder is ConeLombokAnnotations.Builder) {
                context.session.declaredMemberScope(this@accessiblePropertyNames, memberRequiredPhase = null)
                    .processAllProperties { variableSymbol ->
                        if (variableSymbol is FirPropertySymbol) add(variableSymbol.name)
                    }
            } else {
                unsubstitutedScope(withForcedTypeCalculator = false, memberRequiredPhase = null)
                    .processAllProperties { variableSymbol ->
                        if (variableSymbol is FirPropertySymbol) add(variableSymbol.name)
                    }
            }
        }
    }
}
