/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.checkers

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirBasicDeclarationChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirFunctionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirPropertyChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirRegularClassChecker
import org.jetbrains.kotlin.fir.analysis.checkers.expression.ExpressionCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirAnnotationChecker
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirBasicExpressionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirFunctionCallChecker
import org.jetbrains.kotlin.fir.analysis.extensions.FirAdditionalCheckersExtension
import org.jetbrains.kotlin.fir.extensions.FirDeclarationPredicateRegistrar
import org.jetbrains.kotlin.lombok.generators.LombokCompanionObjectGenerator

class FirLombokCheckersExtension(session: FirSession) : FirAdditionalCheckersExtension(session) {
    override val declarationCheckers: DeclarationCheckers = object : DeclarationCheckers() {
        override val basicDeclarationCheckers: Set<FirBasicDeclarationChecker> = setOf(
            FirLombokDeclarationAnnotationChecker
        )

        override val regularClassCheckers: Set<FirRegularClassChecker> = setOf(
            FirLombokUsageChecker,
            FirLombokLogChecker,
            FirLombokToStringChecker,
            FirLombokConstructorsChecker,
            FirLombokEqualsAndHashCodeChecker,
            FirLombokBuilderClassChecker,
            FirLombokCompanionObjectChecker,
            FirLombokSerializableCompanionObjectChecker,
            FirLombokConflictingDeclarationsChecker,
            FirLombokUtilityClassChecker,
        )

        override val propertyCheckers: Set<FirPropertyChecker> = setOf(
            FirLombokBuilderPropertyChecker
        )

        override val functionCheckers: Set<FirFunctionChecker> = setOf(
            FirLombokBuilderFunctionChecker
        )
    }

    override val expressionCheckers: ExpressionCheckers = object : ExpressionCheckers() {
        override val basicExpressionCheckers: Set<FirBasicExpressionChecker> = setOf(
            FirLombokExpressionAnnotationChecker
        )

        override val functionCallCheckers: Set<FirFunctionCallChecker> = setOf(
            FirLombokBuilderSetterCallChecker
        )

        override val annotationCheckers: Set<FirAnnotationChecker> = setOf(
            FirLombokAnnotationStringArgumentChecker
        )
    }

    override fun FirDeclarationPredicateRegistrar.registerPredicates() {
        register(LombokCompanionObjectGenerator.hasMetaSerializableAnnotation)
    }
}
