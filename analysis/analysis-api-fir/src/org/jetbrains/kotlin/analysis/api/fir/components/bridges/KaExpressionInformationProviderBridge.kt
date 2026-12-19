/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package org.jetbrains.kotlin.analysis.api.fir.components.bridges

import org.jetbrains.kotlin.analysis.api.components.KaExpressionInformationProvider
import org.jetbrains.kotlin.analysis.api.components.KaWhenMissingCase
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.components.KaFirSessionComponent
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.analysis.api.expressions.KaWhenMissingCase as KaEndpointWhenMissingCase
import org.jetbrains.kotlin.analysis.api.expressions.isStableForSmartCasting as isStableForSmartCastingEndpoint
import org.jetbrains.kotlin.analysis.api.expressions.isUsedAsExpression as isUsedAsExpressionEndpoint
import org.jetbrains.kotlin.analysis.api.expressions.isUsedAsResultOfLambda as isUsedAsResultOfLambdaEndpoint
import org.jetbrains.kotlin.analysis.api.expressions.missingCases as missingCasesEndpoint

/**
 * Routes the legacy [KaExpressionInformationProvider] surface
 * through the new public `context(session: KaSession)` expression-information endpoints,
 * which in turn reach the [org.jetbrains.kotlin.analysis.api.internals.KaInternalsExpressionInformationProvider] proxy.
 */
internal class KaExpressionInformationProviderBridge(
    override val analysisSessionProvider: () -> KaFirSession,
) : KaFirSessionComponent(), KaExpressionInformationProvider {
    override fun KtWhenExpression.computeMissingCases(): List<KaWhenMissingCase> =
        context(analysisSession) { missingCasesEndpoint }.map { it.toLegacyCase() }

    override val KtExpression.isUsedAsExpression: Boolean
        get() = context(analysisSession) { isUsedAsExpressionEndpoint }

    override val KtExpression.isUsedAsResultOfLambda: Boolean
        get() = context(analysisSession) { isUsedAsResultOfLambdaEndpoint }

    override val KtExpression.isStableForSmartCasting: Boolean
        get() = context(analysisSession) { isStableForSmartCastingEndpoint }
}

private fun KaEndpointWhenMissingCase.toLegacyCase(): KaWhenMissingCase = when (this) {
    KaEndpointWhenMissingCase.NullCase -> KaWhenMissingCase.NullCase
    is KaEndpointWhenMissingCase.BooleanCase -> KaWhenMissingCase.BooleanCase(value)
    is KaEndpointWhenMissingCase.TypeCase -> KaWhenMissingCase.TypeCase(classId, isObject, ownTypeParameterCount)
    is KaEndpointWhenMissingCase.EnumEntryCase -> KaWhenMissingCase.EnumEntryCase(callableId)
    KaEndpointWhenMissingCase.UnknownCase -> KaWhenMissingCase.UnknownCase
    else -> error("Unexpected missing case: $this")
}
