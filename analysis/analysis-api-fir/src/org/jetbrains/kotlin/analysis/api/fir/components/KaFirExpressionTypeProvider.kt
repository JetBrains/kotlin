/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.components

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.entryPointImplementation
import org.jetbrains.kotlin.analysis.api.fir.symbols.KaFirDestructuringDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.fir.symbols.KaFirValueParameterSymbol
import org.jetbrains.kotlin.analysis.api.fir.utils.asKaType
import org.jetbrains.kotlin.analysis.api.fir.utils.inferExpressionTypeByPsi
import org.jetbrains.kotlin.analysis.api.fir.utils.isContextParameterOfType
import org.jetbrains.kotlin.analysis.api.fir.utils.unwrap
import org.jetbrains.kotlin.analysis.api.internals.KaInternalsExpressionTypeProvider
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.builtinTypes
import org.jetbrains.kotlin.analysis.api.types.type
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getOrBuildFir
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getOrBuildFirOfType
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.resolveToFirSymbol
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.psi
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.references.FirNamedReference
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.resolve.constructFunctionType
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.utils.exceptions.withFirEntry
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.getAssignmentByLHS
import org.jetbrains.kotlin.psi.psiUtil.getOutermostParenthesizerOrThis
import org.jetbrains.kotlin.util.OperatorNameConventions
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.rethrowExceptionWithDetails
import org.jetbrains.kotlin.utils.exceptions.unexpectedElementError
import org.jetbrains.kotlin.utils.exceptions.withPsiEntry

@KaImplementationDetail
internal class KaFirExpressionTypeProvider(
    override val analysisSessionProvider: () -> KaFirSession,
) : KaFirSessionComponent(), KaInternalsExpressionTypeProvider {

    override fun expressionType(expression: KtExpression): KaType? = entryPointImplementation(expression) {
        expression.inferExpressionTypeByPsi(mayHaveExpectedType = true, analysisSession = analysisSession)?.let { return it }

        val unwrappedElement = expression.unwrap()

        /** Assignment target handling requires the [FirElement] for the entire assignment call. */
        val assignmentExpression = unwrappedElement.getAssignmentByLHS()
        if (assignmentExpression != null) {
            val fir = assignmentExpression.getOrBuildFir(resolutionFacade)
            if (fir != null) {
                return getAssignmentLhsType(
                    lhsExpression = expression,
                    fir = fir,
                    isAugmented = assignmentExpression.operationToken != KtTokens.EQ
                )
            }
        }

        // For invalid code without FIR, such as the default value of a function type parameter, `getOrBuildFir` might return
        // the FIR of an enclosing element, here `FirFunctionTypeParameter`.
        val fir = unwrappedElement.getOrBuildFir(resolutionFacade) ?: return null
        return try {
            getKtExpressionType(expression, fir)
        } catch (e: Exception) {
            rethrowExceptionWithDetails("Exception during resolving ${expression::class.simpleName}", e) {
                withPsiEntry("expression", expression)
                withFirEntry("fir", fir)
            }
        }
    }

    context(analysisSession: KaFirSession)
    private fun getKtExpressionType(expression: KtExpression, fir: FirElement): KaType? = when (fir) {
        is FirFunctionCall -> getArrayElementIncrementDecrementExpressionType(expression, fir) ?: fir.resolvedType.asKaType()
        is FirSuperReceiverExpression -> {
            // For unresolved `super`, we manually create an intersection type so that IDE features like completion can work correctly.
            val containingClass = (fir.dispatchReceiver as? FirThisReceiverExpression)?.calleeReference?.boundSymbol as? FirClassSymbol<*>
            val superTypes = containingClass?.resolvedSuperTypes
            when (superTypes?.size) {
                null -> fir.resolvedType.asKaType()
                0 -> builtinTypes.any
                1 -> superTypes.single().asKaType()
                else -> @OptIn(DelicateIntersectionConstructor::class) ConeIntersectionType(superTypes, null).asKaType()
            }
        }
        is FirPropertyAccessExpression -> fir.resolvedType.asKaType()
        is FirVariableAssignment -> {
            if (fir.lValue.source?.psi == expression) {
                fir.lValue.resolvedType.asKaType()
            } else if (expression is KtUnaryExpression && expression.operationToken in KtTokens.INCREMENT_AND_DECREMENT) {
                fir.rValue.resolvedType.asKaType()
            } else {
                builtinTypes.unit
            }
        }
        is FirExpression -> fir.resolvedType.asKaType()
        is FirNamedReference -> fir.getCorrespondingTypeIfPossible()?.asKaType()
        is FirStatement -> builtinTypes.unit
        is FirTypeRef, is FirImport, is FirPackageDirective, is FirLabel, is FirTypeParameterRef -> null

        // `listOf<_>(1)` where `expression` is `_`
        is FirPlaceholderProjection -> null
        else -> null
    }

    /**
     * It only makes sense to provide type for the references which reference some actual properties/variables.
     *
     * In cases when the name reference references a function (a REAL function, not a functional type variable), it does not
     * make sense to provide any type for it.
     *
     * ---
     *
     * Why not just always provide null for name references?
     * In such a case, the following case would be a problem:
     *
     * ```kt
     * fun usage(action: String.(Int) -> String) {
     *   "hello".<expr>action</expr>(10)
     * }
     * ```
     *
     * The user might want to know the type of the `action` callback.
     * If we always return null for the named references,
     * we won't be able to handle this request and just return null.
     * So the user will only be able to see the type
     * of the whole expression instead, and that is not what he wants.
     */
    context(analysisSession: KaFirSession)
    private fun FirNamedReference.getCorrespondingTypeIfPossible(): ConeKotlinType? =
        findOuterPropertyAccessExpression()?.resolvedType

    /**
     * Finds an outer expression for [this] named reference in cases when it is a part of property access.
     *
     * Otherwise, return null.
     */
    context(analysisSession: KaFirSession)
    private fun FirNamedReference.findOuterPropertyAccessExpression(): FirExpression? {
        val referenceExpression = psi as? KtExpression ?: return null
        val outerExpression = referenceExpression.getOutermostParenthesizerOrThis().parent as? KtElement ?: return null

        return when (val outerFirElement = outerExpression.getOrBuildFir(resolutionFacade)) {
            is FirVariableAssignment -> outerFirElement.lValue
            is FirPropertyAccessExpression -> outerFirElement
            is FirImplicitInvokeCall -> outerFirElement.explicitReceiver
            is FirSafeCallExpression -> {
                if (outerFirElement.selector is FirPropertyAccessExpression) outerFirElement else null
            }
            else -> null
        }
    }

    /**
     * Compute type for the increment-decrement expression if its operand is the array access operation, e.g.:
     *
     * ```kotlin
     * val a = arrayOf(1)
     * val x = <expr>a[0]++</expr>
     * ```
     */
    context(analysisSession: KaFirSession)
    private fun getArrayElementIncrementDecrementExpressionType(expression: KtExpression, fir: FirFunctionCall): KaType? {
        // ++foo[i], bar[j]-- or similar
        if (expression !is KtUnaryExpression) return null
        if (expression.baseExpression !is KtArrayAccessExpression) return null
        if (expression.operationToken !in KtTokens.INCREMENT_AND_DECREMENT) return null

        // When we're in a call like `a[x] = y`, we want to get the `set` call's last argument's type.
        if (fir.calleeReference !is FirResolvedNamedReference || fir.calleeReference.name != OperatorNameConventions.SET) return null

        return getLastArgumentType(fir)
    }

    /**
     * Compute the expression type of [lhsExpression], an assignment target, e.g.: `lhsExpression = ...`.
     */
    context(analysisSession: KaFirSession)
    private fun getAssignmentLhsType(lhsExpression: KtExpression, fir: FirElement, isAugmented: Boolean): KaType? {
        return when (fir) {
            is FirFunctionCall -> {
                getReturnTypeForPluginModifiedAssignment(fir)
                    ?: getReturnTypeForArrayElementAssignmentTarget(lhsExpression, fir)
                    ?: runIf(isAugmented) {
                        // For non-augmented assignments, there is no 'get' call so the LHS expression type is undefined
                        fir.explicitReceiver?.resolvedType?.asKaType()
                    }
            }
            is FirVariableAssignment -> {
                fir.lValue.resolvedType.asKaType()
            }
            else -> null
        }
    }

    /**
     * Compute return type for the 'assignment' plugin-altered assignment (see 'plugins/assign-plugin').
     *
     * Unlike the regular assignment, the assignment target points to the value wrapper (container), while 'expressionType' returns
     * the unwrapped value type (`String` in the code snippet below):
     *
     * ```kotlin
     * @ValueContainer
     * class Container(private var storage: String) {
     *     fun assign(value: String) { storage = value }
     * }
     *
     * val property = Container("foo")
     *
     * fun test() {
     *     <expr>property</expr> = "bar"
     * }
     * ```
     */
    context(analysisSession: KaFirSession)
    private fun getReturnTypeForPluginModifiedAssignment(firCall: FirFunctionCall): KaType? {
        if (firCall.calleeReference.source?.kind != KtFakeSourceElementKind.AssignmentPluginAltered) return null
        val firArgument = firCall.resolvedArgumentMapping?.keys?.lastOrNull() ?: return null

        val firEffectiveCall = when (firArgument) {
            is FirFunctionCall if firArgument.source?.kind is KtFakeSourceElementKind.DesugaredAugmentedAssign -> firArgument
            else -> firCall
        }

        return getLastArgumentType(firEffectiveCall)
    }

    /**
     * Compute return type for the array element assignment target, e.g.:
     *
     * ```kotlin
     * val foo = arrayOf(1, 2, 3)
     * foo[0] = -1
     * ```
     */
    context(analysisSession: KaFirSession)
    private fun getReturnTypeForArrayElementAssignmentTarget(lhsExpression: KtExpression, firCall: FirFunctionCall): KaType? {
        if (lhsExpression !is KtArrayAccessExpression) return null
        return getLastArgumentType(firCall)
    }

    context(analysisSession: KaFirSession)
    private fun getLastArgumentType(firCall: FirFunctionCall): KaType? {
        return firCall.argumentsToSubstitutedValueParameters()?.values?.lastOrNull()?.substitutedType?.asKaType()
    }

    override fun returnType(declaration: KtDeclarationWithReturnType): KaType = entryPointImplementation(declaration) {
        // FIR has no element for this parameter, only for its type (KT-92284)
        if (declaration.isContextParameterOfType) {
            val typeReference = declaration.typeReference ?: errorWithAttachment("Context parameter without a type reference") {
                withPsiEntry("parameter", declaration)
            }

            return typeReference.type
        }

        // Function type parameters have no symbol
        if (declaration is KtParameter && declaration.isFunctionTypeParameter) {
            val firParameter = declaration.getOrBuildFirOfType<FirFunctionTypeParameter>(resolutionFacade)
            return firParameter.returnTypeRef.coneType.asKaType()
        }

        return when (val symbol = declaration.symbol) {
            // The symbol has the element type, while the declaration is consumed as an array at the use site
            is KaFirValueParameterSymbol if symbol.isVararg -> symbol.firSymbol.resolvedReturnType.asKaType()
            is KaCallableSymbol -> symbol.returnType

            // The destructuring declaration symbol is not callable, but its underlying container variable has a type
            is KaFirDestructuringDeclarationSymbol -> symbol.firSymbol.resolvedReturnType.asKaType()
            else -> unexpectedElementError<KaSymbol>(symbol)
        }
    }

    override fun functionType(function: KtFunction): KaType = entryPointImplementation(function) {
        val firFunction = function.resolveToFirSymbol(resolutionFacade, FirResolvePhase.TYPES).fir as FirFunction
        firFunction.symbol.calculateReturnType()
        return firFunction.constructFunctionType(firFunction.specialFunctionTypeKind(resolutionFacade.useSiteFirSession)).asKaType()
    }

    override fun expectedType(element: PsiElement): KaType? = entryPointImplementation(element) {
        computeExpectedType(element)
    }

    override fun isDefinitelyNull(expression: KtExpression): Boolean =
        entryPointImplementation(expression) { getDefiniteNullability(expression) == DefiniteNullability.DEFINITELY_NULL }

    override fun isDefinitelyNotNull(expression: KtExpression): Boolean =
        entryPointImplementation(expression) { getDefiniteNullability(expression) == DefiniteNullability.DEFINITELY_NOT_NULL }

    private fun getDefiniteNullability(expression: KtExpression): DefiniteNullability {
        fun FirExpression.isNotNullable() = with(analysisSession.firSession.typeContext) {
            !resolvedType.isNullableType()
        }

        when (val fir = expression.getOrBuildFir(analysisSession.resolutionFacade)) {
            is FirSmartCastExpression -> if (fir.isStable) {
                if (fir.smartcastTypeWithoutNullableNothing != null) {
                    return DefiniteNullability.DEFINITELY_NULL
                } else if (fir.isNotNullable()) {
                    return DefiniteNullability.DEFINITELY_NOT_NULL
                }
            }
            is FirExpression -> if (fir.isNotNullable()) {
                return DefiniteNullability.DEFINITELY_NOT_NULL
            }
        }

        return DefiniteNullability.UNKNOWN
    }
}

internal data class SubstitutedValueParameter(val parameter: FirValueParameter, val substitutedType: ConeKotlinType)

context(analysisSession: KaFirSession)
internal fun FirCall.argumentsToSubstitutedValueParameters(
    substituteWithErrorTypes: Boolean = true,
): LinkedHashMap<FirExpression, SubstitutedValueParameter>? {
    val substitutor = (this as? FirQualifiedAccessExpression)
        ?.createConeSubstitutorFromTypeArguments(rootModuleSession, discardErrorTypes = !substituteWithErrorTypes)
        ?: ConeSubstitutor.Empty

    return resolvedArgumentMapping?.mapValuesTo(LinkedHashMap()) { [_, parameter] ->
        SubstitutedValueParameter(parameter, substitutor.substituteOrSelf(parameter.returnTypeRef.coneType))
    }
}

private enum class DefiniteNullability { DEFINITELY_NULL, DEFINITELY_NOT_NULL, UNKNOWN }
