/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.contracts

import org.jetbrains.kotlin.analysis.api.contracts.description.*
import org.jetbrains.kotlin.analysis.api.contracts.description.KaContractConstantValue.KaContractConstantType
import org.jetbrains.kotlin.analysis.api.contracts.description.booleans.*
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.KaFirSessionBoundOwner
import org.jetbrains.kotlin.analysis.api.fir.contracts.description.*
import org.jetbrains.kotlin.analysis.api.fir.contracts.description.KaFirContractReturnsContractEffectDeclarations.KaFirContractReturnsNotNullEffectDeclaration
import org.jetbrains.kotlin.analysis.api.fir.contracts.description.KaFirContractReturnsContractEffectDeclarations.KaFirContractReturnsSpecificValueEffectDeclaration
import org.jetbrains.kotlin.analysis.api.fir.contracts.description.KaFirContractReturnsContractEffectDeclarations.KaFirContractReturnsSuccessfullyEffectDeclaration
import org.jetbrains.kotlin.analysis.api.fir.contracts.description.booleans.*
import org.jetbrains.kotlin.analysis.api.fir.symbols.KaFirNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.fir.utils.withSymbolAttachment
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration
import org.jetbrains.kotlin.contracts.description.*
import org.jetbrains.kotlin.fir.contracts.description.*
import org.jetbrains.kotlin.fir.diagnostics.ConeDiagnostic
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.utils.exceptions.withFirEntry
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment

context(analysisSession: KaFirSession)
internal fun KtEffectDeclaration<ConeKotlinType, ConeDiagnostic>.coneEffectDeclarationToAnalysisApi(
    firFunctionSymbol: KaFirNamedFunctionSymbol
): KaContractEffectDeclaration =
    accept(ConeContractDescriptionElementToAnalysisApi(analysisSession, firFunctionSymbol), Unit) as KaContractEffectDeclaration

private class ConeContractDescriptionElementToAnalysisApi(
    override val analysisSession: KaFirSession,
    private val firFunctionSymbol: KaFirNamedFunctionSymbol
) : KtContractDescriptionVisitor<Any, Unit, ConeKotlinType, ConeDiagnostic>(), KaFirSessionBoundOwner {

    override fun visitConditionalEffectDeclaration(
        conditionalEffect: ConeConditionalEffectDeclaration,
        data: Unit
    ): KaContractConditionalContractEffectDeclaration = KaFirContractConditionalContractEffectDeclaration(
        conditionalEffect.effect.toEffect(),
        conditionalEffect.condition.toCondition()
    )

    override fun visitReturnsEffectDeclaration(
        returnsEffect: ConeReturnsEffectDeclaration,
        data: Unit
    ): KaContractReturnsContractEffectDeclaration =
        when (val value = returnsEffect.value) {
            ConeContractConstantValues.NULL ->
                KaFirContractReturnsSpecificValueEffectDeclaration(KaFirContractConstantValue(KaContractConstantType.NULL, token))
            ConeContractConstantValues.NOT_NULL -> KaFirContractReturnsNotNullEffectDeclaration(token)
            ConeContractConstantValues.WILDCARD -> KaFirContractReturnsSuccessfullyEffectDeclaration(token)
            is KtBooleanConstantReference -> KaFirContractReturnsSpecificValueEffectDeclaration(
                KaFirContractConstantValue(
                    when (value) {
                        ConeContractConstantValues.TRUE -> KaContractConstantType.TRUE
                        ConeContractConstantValues.FALSE -> KaContractConstantType.FALSE
                        else -> errorWithAttachment("Can't convert ${value::class} to the Analysis API") {
                            withEntry("value", value) { value.toString() }
                        }
                    },
                    token
                )
            )
            else -> errorWithAttachment("Can't convert ${returnsEffect::class} to the Analysis API")  {
                withEntry("value", value) { value.toString() }
            }
        }

    override fun visitCallsEffectDeclaration(callsEffect: KtCallsEffectDeclaration<ConeKotlinType, ConeDiagnostic>, data: Unit): KaContractCallsInPlaceContractEffectDeclaration =
        KaFirContractCallsInPlaceContractEffectDeclaration(
            backingValueParameterReference = callsEffect.valueParameterReference.toParameterValue(),
            backingOccurrencesRange = callsEffect.kind,
        )

    override fun visitReturnsResultOfEffectDeclaration(
        returnsResultOfEffect: KtReturnsResultOfDeclaration<ConeKotlinType, ConeDiagnostic>,
        data: Unit,
    ): KaContractReturnsResultOfEffectDeclaration =
        KaFirContractReturnsResultOfEffectDeclaration(
            returnsResultOfEffect.valueParameterReference.toParameterValue(),
        )

    override fun visitReturnsParameterEffectDeclaration(
        returnsParameterEffect: KtReturnsParameterDeclaration<ConeKotlinType, ConeDiagnostic>,
        data: Unit,
    ): KaContractReturnsParameterEffectDeclaration =
        KaFirContractReturnsParameterEffectDeclaration(
            returnsParameterEffect.valueParameterReference.toParameterValue(),
        )

    override fun visitLogicalBinaryOperationContractExpression(
        binaryLogicExpression: ConeBinaryLogicExpression,
        data: Unit
    ): KaContractBinaryLogicExpression = KaFirContractBinaryLogicExpression(
        binaryLogicExpression.left.toCondition(),
        binaryLogicExpression.right.toCondition(),
        when (binaryLogicExpression.kind) {
            LogicOperationKind.AND -> KaContractBinaryLogicExpression.KaLogicOperation.AND
            LogicOperationKind.OR -> KaContractBinaryLogicExpression.KaLogicOperation.OR
        }
    )

    override fun visitLogicalNot(logicalNot: ConeLogicalNot, data: Unit): KaContractLogicalNotExpression =
        KaFirContractLogicalNotExpression(logicalNot.arg.toCondition())

    override fun visitIsInstancePredicate(isInstancePredicate: ConeIsInstancePredicate, data: Unit): KaContractIsInstancePredicateExpression =
        KaFirContractIsInstancePredicateExpression(
            isInstancePredicate.arg.toParameterValue(),
            analysisSession.firSymbolBuilder.typeBuilder.buildKtType(isInstancePredicate.type),
            isInstancePredicate.isNegated
        )

    override fun visitIsNullPredicate(isNullPredicate: ConeIsNullPredicate, data: Unit): KaContractIsNullPredicateExpression =
        KaFirContractIsNullPredicateExpression(isNullPredicate.arg.toParameterValue(), isNullPredicate.isNegated)

    override fun visitBooleanConstantDescriptor(
        booleanConstantDescriptor: ConeBooleanConstantReference,
        data: Unit
    ): KaContractBooleanConstantExpression =
        when (booleanConstantDescriptor) {
            ConeContractConstantValues.TRUE -> KaFirContractBooleanConstantExpression(true, token)
            ConeContractConstantValues.FALSE -> KaFirContractBooleanConstantExpression(false, token)
            else -> error("Can't convert $booleanConstantDescriptor to Analysis API")
        }

    override fun visitHoldsInEffectDeclaration(
        holdsInEffect: KtHoldsInEffectDeclaration<ConeKotlinType, ConeDiagnostic>,
        data: Unit,
    ): KaContractHoldsInEffectDeclaration = KaFirContractHoldsInEffectDeclaration(
        backingCondition = holdsInEffect.argumentsCondition.toCondition(),
        backingValueParameterReference = holdsInEffect.valueParameterReference.toParameterValue(),
    )

    override fun visitConditionalReturnsDeclaration(
        conditionalEffect: KtConditionalReturnsDeclaration<ConeKotlinType, ConeDiagnostic>,
        data: Unit
    ): KaContractConditionalContractEffectDeclaration = KaFirContractConditionalContractEffectDeclaration(
        backingEffect = conditionalEffect.returnsEffect.toEffect(),
        backingCondition = conditionalEffect.argumentsCondition.toCondition(),
    )

    override fun visitBooleanValueParameterReference(
        booleanValueParameterReference: ConeBooleanValueParameterReference,
        data: Unit
    ): KaContractBooleanValueParameterExpression =
        KaFirContractBooleanValueParameterExpression(booleanValueParameterReference.toParameterValue())

    /**
     * Returns the value this reference points to: a value or context parameter, the extension receiver, or the containing
     * class for the dispatch receiver.
     *
     * Use it instead of [toCondition] wherever a [KaContractParameterValue] is expected: a reference to a `Boolean`
     * parameter is a [ConeBooleanValueParameterReference] there too, which [toCondition] turns into a
     * [KaContractBooleanValueParameterExpression].
     */
    private fun ConeValueParameterReference.toParameterValue(): KaContractParameterValue {
        val parameterSymbol = when (val index = parameterIndex) {
            -1 -> firFunctionSymbol.receiverParameter
                ?: context(analysisSession) {
                    val containingClass = firFunctionSymbol.containingDeclaration
                    requireWithAttachment(containingClass is KaClassSymbol, { "Unexpected containing class" }) {
                        if (containingClass != null) {
                            withSymbolAttachment("containingDeclaration", containingClass)
                        }

                        withSymbolAttachment("functionSymbol", firFunctionSymbol)
                    }

                    return KaFirContractOwnerParameterValue(containingClass)
                }

            in firFunctionSymbol.valueParameters.indices -> firFunctionSymbol.valueParameters[index]

            // TODO: KT-82177 Property accessors are not supported in the Analysis API Surface
            else -> firFunctionSymbol.contextParameters.elementAtOrNull(index - firFunctionSymbol.valueParameters.size)
                ?: errorWithAttachment("${firFunctionSymbol::class.simpleName} doesn't contain parameter or context parameter with index $index") {
                    withFirEntry("fir", firFunctionSymbol.firSymbol.fir)
                }
        }

        return KaFirContractExplicitParameterValue(parameterSymbol)
    }

    private fun ConeEffectDeclaration.toEffect(): KaContractEffectDeclaration =
        accept(this@ConeContractDescriptionElementToAnalysisApi, Unit) as KaContractEffectDeclaration

    private fun ConeBooleanExpression.toCondition(): KaContractBooleanExpression =
        accept(this@ConeContractDescriptionElementToAnalysisApi, Unit) as KaContractBooleanExpression
}
