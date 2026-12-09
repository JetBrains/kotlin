/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir

import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getOrBuildFir
import org.jetbrains.kotlin.analysis.low.level.api.fir.symbolProviders.LLSubstitutionScopeKeyFactory
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.configurators.LLSourceLikeTestConfigurator
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.renderer.FirRenderer
import org.jetbrains.kotlin.fir.scopes.substitutionScopeKeyFactory
import org.jetbrains.kotlin.fir.types.ConeClassLikeType
import org.jetbrains.kotlin.fir.types.ConeFlexibleType
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.lowerBoundIfFlexible
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.fir.types.type
import org.jetbrains.kotlin.fir.types.typeContext
import org.jetbrains.kotlin.fir.types.upperBoundIfFlexible
import org.jetbrains.kotlin.fir.types.withArguments
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import kotlin.test.fail

/**
 * Tests the annotation collection logic used by [LLSubstitutionScopeKeyFactory] to prevent scope cache corruption when the same nominal
 * type appears with different type argument annotations.
 */
abstract class AbstractTypeArgumentAnnotationCollectionTest : AbstractAnalysisApiBasedTest() {
    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        withResolutionFacade(mainModule.ktModule) { resolutionFacade ->
            val selectedType = getSelectedType(mainFile, qualifier = "", resolutionFacade, testServices)

            // `<expr_upper>` selects the upper bounds of flexible type arguments, which are built from both bounds as in
            // `KaTypeCreator.flexibleType`, but without its replacement of the root annotations with the builder's ones
            val hasUpperBounds = testServices.expressionMarkerProvider.getSelectionOrNull(mainFile, UPPER_BOUND_QUALIFIER) != null
            val coneType = if (hasUpperBounds) {
                val upperBoundType = getSelectedType(mainFile, UPPER_BOUND_QUALIFIER, resolutionFacade, testServices)
                val typeContext = resolutionFacade.useSiteFirSession.typeContext
                val flexibleTypeArguments = selectedType.typeArguments.zip(upperBoundType.typeArguments) { lowerBound, upperBound ->
                    typeContext.createFlexibleType(
                        lowerBound = lowerBound.type!!.lowerBoundIfFlexible(),
                        upperBound = upperBound.type!!.upperBoundIfFlexible(),
                    )
                }

                selectedType.withArguments(flexibleTypeArguments.toTypedArray())
            } else {
                selectedType
            }

            val coneArgumentTypes = coneType.typeArguments.map { it.type }

            val substitutionScopeFactory = resolutionFacade.useSiteFirSession.substitutionScopeKeyFactory
            require(substitutionScopeFactory is LLSubstitutionScopeKeyFactory)

            val annotations = substitutionScopeFactory.collectPlacedAnnotations(coneArgumentTypes)

            val actualText = buildString {
                FirRenderer(this).typeRenderer.render(coneType)
                appendLine()

                // The type renderer hides annotations of an upper bound that differs from the lower one only in nullability
                if (hasUpperBounds) {
                    for ([index, argumentType] in coneArgumentTypes.withIndex()) {
                        if (argumentType !is ConeFlexibleType) continue

                        append("Bounds of type argument #$index: ")
                        FirRenderer(this).typeRenderer.render(argumentType.lowerBound)
                        append(" .. ")
                        FirRenderer(this).typeRenderer.render(argumentType.upperBound)
                        appendLine()
                    }
                }

                appendLine()

                if (annotations.isNotEmpty()) {
                    annotations.joinTo(this, separator = "\n") { it.toString() }
                } else {
                    append("No annotations")
                }
            }

            testServices.assertions.assertEqualsToTestOutputFile(actualText)
        }
    }

    private fun getSelectedType(
        file: KtFile,
        qualifier: String,
        resolutionFacade: LLResolutionFacade,
        testServices: TestServices,
    ): ConeClassLikeType {
        // A type reference, or an expression for types that can't be written, like flexible ones
        val element = testServices.expressionMarkerProvider.getTopmostSelectedElementOfType<KtElement>(file, qualifier)

        val coneType = when (val firElement = element.getOrBuildFir(resolutionFacade)) {
            is FirResolvedTypeRef -> firElement.coneType
            is FirExpression -> firElement.resolvedType
            else -> fail("Unresolved type reference or expression: ${element.text}")
        }

        require(coneType is ConeClassLikeType)
        return coneType
    }

    private companion object {
        const val UPPER_BOUND_QUALIFIER = "upper"
    }
}

abstract class AbstractSourceTypeArgumentAnnotationCollectionTest : AbstractTypeArgumentAnnotationCollectionTest() {
    override val configurator = LLSourceLikeTestConfigurator()
}
