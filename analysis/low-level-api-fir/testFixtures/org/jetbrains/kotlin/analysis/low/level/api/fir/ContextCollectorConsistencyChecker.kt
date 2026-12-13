/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir

import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getOrBuildFirFile
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.ContextCollector
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.contracts.description.ConeConditionalReturnsDeclaration
import org.jetbrains.kotlin.fir.contracts.description.ConeContractConstantValues
import org.jetbrains.kotlin.fir.contracts.description.ConeReturnsEffectDeclaration
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.psi
import org.jetbrains.kotlin.fir.realPsi
import org.jetbrains.kotlin.fir.references.symbol
import org.jetbrains.kotlin.fir.references.toResolvedNamedFunctionSymbol
import org.jetbrains.kotlin.fir.references.toResolvedPropertySymbol
import org.jetbrains.kotlin.fir.references.toResolvedVariableSymbol
import org.jetbrains.kotlin.fir.resolve.SessionHolderImpl
import org.jetbrains.kotlin.fir.resolve.calls.ImplicitReceiverValue
import org.jetbrains.kotlin.fir.resolve.dfa.DataFlowVariable
import org.jetbrains.kotlin.fir.resolve.dfa.RealVariable
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.scopes.getFunctions
import org.jetbrains.kotlin.fir.scopes.getProperties
import org.jetbrains.kotlin.fir.scopes.impl.contractOwner
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirLocalPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirVariableSymbol
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhaseRecursively
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.psiUtil.parentsWithSelf
import org.jetbrains.kotlin.test.directives.model.RegisteredDirectives
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.AssertionsService
import org.jetbrains.kotlin.types.SmartcastStability

/**
 * Checks that [ContextCollector] agrees with the compiler.
 *
 * Body resolution keeps some of its decisions in the FIR tree: the smart casts of variable accesses with their stability and types,
 * the implicit receivers and context arguments of calls, and the local declarations that names resolve to. For each element with such
 * a decision, the checker compares it with the context that [ContextCollector] returns for the element.
 */
object ContextCollectorConsistencyChecker {
    object Directives : SimpleDirectivesContainer() {
        val IGNORE_CONTEXT_COLLECTOR_CONSISTENCY by stringDirective(
            "Disables the check that ContextCollector agrees with the compiler for a known difference. YT ticket must be provided"
        )
    }

    /**
     * Returns a description of each element of [ktFile] whose context, as [ContextCollector] returns it, disagrees with the compiler.
     */
    fun findInconsistencies(ktFile: KtFile, resolutionFacade: LLResolutionFacade): List<String> {
        val firFile = ktFile.getOrBuildFirFile(resolutionFacade)
        firFile.lazyResolveToPhaseRecursively(FirResolvePhase.BODY_RESOLVE)

        val collector = CheckCollector(firFile.moduleData.session)
        firFile.accept(collector)

        val checksByElement = collector.checks.groupBy(Check::element)
        val elementsWithParents = checksByElement.keys.flatMapTo(HashSet()) { element -> element.parentsWithSelf }

        // With the file as the target element, `ContextCollector` collects the contexts in all declarations in one pass
        val contextProvider = ContextCollector.process(
            file = firFile,
            targetElement = ktFile,
            preferBodyContext = false,
            shouldTriggerBodyAnalysis = true,
        ) { element ->
            if (element in elementsWithParents) ContextCollector.FilterResponse.CONTINUE else ContextCollector.FilterResponse.SKIP
        }

        return checksByElement.flatMap { [element, checks] ->
            // Like `ContextCollector.process` for a single element, take the context of the closest parent if the element has none
            val context = element.parentsWithSelf.firstNotNullOfOrNull { contextProvider[it, ContextCollector.ContextKind.SELF] }
            checks.mapNotNull { check ->
                val inconsistency = if (context != null) check.findInconsistency(context) else "no context"
                inconsistency?.let { "${element.location}: $it" }
            }
        }.distinct()
    }

    /**
     * Fails if there are [inconsistencies], unless the test suppresses them with [Directives.IGNORE_CONTEXT_COLLECTOR_CONSISTENCY]. Fails
     * if the test suppresses them, but there are none.
     */
    fun assertConsistency(inconsistencies: List<String>, directives: RegisteredDirectives, assertions: AssertionsService) {
        val directive = Directives.IGNORE_CONTEXT_COLLECTOR_CONSISTENCY
        if (directive in directives) {
            assertions.assertTrue(inconsistencies.isNotEmpty()) {
                "ContextCollector agrees with the compiler, remove the `${directive.name}` directive"
            }
        } else {
            assertions.assertTrue(inconsistencies.isEmpty()) {
                "ContextCollector disagrees with the compiler:\n" + inconsistencies.joinToString(separator = "\n")
            }
        }
    }
}

/**
 * A comparison of the context that [ContextCollector] returns for [element] with what body resolution kept in FIR about it.
 */
private sealed class Check(val element: PsiElement) {
    /**
     * Returns a description of how [context] disagrees with the compiler, or `null` if it agrees.
     */
    abstract fun findInconsistency(context: ContextCollector.Context): String?
}

/**
 * The compiler applies [smartCast] to a variable access with its stability.
 */
private class SmartCastStabilityCheck(element: PsiElement, private val smartCast: FirSmartCastExpression) : Check(element) {
    override fun findInconsistency(context: ContextCollector.Context): String? {
        val stability = smartCast.smartcastStability
        if (context.expressionStability != stability) {
            return "the compiler smart casts with $stability, ContextCollector reports ${context.expressionStability}"
        }

        return null
    }
}

/**
 * The compiler applies [smartCast] to an access of the variable [variableSymbol] with the types from the flow.
 */
private class SmartCastTypesCheck(
    element: PsiElement,
    private val smartCast: FirSmartCastExpression,
    private val variableSymbol: FirBasedSymbol<*>,
) : Check(element) {
    override fun findInconsistency(context: ContextCollector.Context): String? {
        when (smartCast.smartcastStability) {
            SmartcastStability.STABLE_VALUE, SmartcastStability.CAPTURED_VARIABLE -> {}
            // `ContextCollector` lists only the smart casts with the stabilities above
            else -> return null
        }

        // The flow keeps a member of an aliased receiver under the original receiver, so compare the symbols, not the variables
        val smartCasts = context.smartCasts.filter { it.realVariable.symbol == variableSymbol }
        val types = smartCast.upperTypesFromSmartCast.toSet()
        if (smartCasts.none { it.upperTypes == types }) {
            return "the compiler smart casts to ${types.render()}, ContextCollector to ${smartCasts.map { it.upperTypes.render() }}"
        }

        return null
    }
}

/**
 * The compiler doesn't apply a smart cast to a read of a local variable or a value parameter.
 */
private class NoSmartCastCheck(
    element: PsiElement,
    private val access: FirPropertyAccessExpression,
    private val symbol: FirVariableSymbol<*>,
    private val session: FirSession,
) : Check(element) {
    override fun findInconsistency(context: ContextCollector.Context): String? {
        val type = access.resolvedType.fullyExpandedType(session)

        // The compiler doesn't apply a smart cast that keeps the type
        val smartCast = context.smartCasts.firstOrNull { smartCast ->
            smartCast.realVariable.symbol == symbol &&
                    ConeTypeIntersector.intersectTypes(session.typeContext, smartCast.upperTypes + type) != type
        } ?: return null

        return "the compiler doesn't smart cast, " +
                "ContextCollector smart casts with ${smartCast.stability} to ${smartCast.upperTypes.render()}"
    }
}

/**
 * The compiler resolves a call with [receiver], an implicit receiver, which may be smart cast.
 */
private class ImplicitReceiverCheck(
    element: PsiElement,
    private val receiver: FirExpression,
    private val thisReceiver: FirThisReceiverExpression,
    private val boundSymbol: FirBasedSymbol<*>,
) : Check(element) {
    override fun findInconsistency(context: ContextCollector.Context): String? {
        val implicitReceivers = context.towerDataContext.implicitValueStorage.implicitReceivers
        val implicitReceiver = implicitReceivers.lastOrNull { it.boundSymbol == boundSymbol }
            ?: findInjectedReceiver(implicitReceivers)
            ?: return "ContextCollector has no implicit receiver $boundSymbol"

        return when {
            // The compiler drops the smart cast of a receiver that the call doesn't need, so compare the types only for a smart cast
            receiver !is FirSmartCastExpression -> null
            // The compiler substitutes the type variables when it completes a builder inference call
            implicitReceiver.type.containsTypeVariable() -> null
            implicitReceiver.type == receiver.resolvedType -> null
            else -> "the compiler smart casts the implicit receiver to ${receiver.resolvedType.renderReadableWithFqNames()}, " +
                    "ContextCollector to ${implicitReceiver.type.renderReadableWithFqNames()}"
        }
    }

    /**
     * A compiler plugin creates a new symbol for the receiver it injects each time, so the injected receiver is found by its type.
     */
    private fun findInjectedReceiver(implicitReceivers: List<ImplicitReceiverValue<*>>): ImplicitReceiverValue<*>? {
        if (boundSymbol.source != null) {
            return null
        }

        return implicitReceivers.lastOrNull { it.boundSymbol.source == null && it.originalType == thisReceiver.resolvedType }
    }
}

/**
 * The compiler resolves a call with an implicit context argument bound to [boundSymbol].
 */
private class ContextArgumentCheck(element: PsiElement, private val boundSymbol: FirBasedSymbol<*>) : Check(element) {
    override fun findInconsistency(context: ContextCollector.Context): String? {
        val implicitValues = context.towerDataContext.implicitValueStorage.implicitValues
        if (implicitValues.none { it.boundSymbol == boundSymbol }) {
            return "ContextCollector has no context argument $boundSymbol"
        }

        return null
    }
}

/**
 * The compiler resolves a name to [symbol], a local variable, a value parameter or a local function.
 */
private class LocalDeclarationCheck(element: PsiElement, private val symbol: FirCallableSymbol<*>) : Check(element) {
    override fun findInconsistency(context: ContextCollector.Context): String? {
        val scopes = context.towerDataContext.localScopes.asReversed()
        val name = symbol.name
        val candidates = when (symbol) {
            is FirVariableSymbol<*> -> scopes.firstNotNullOfOrNull { scope -> scope.getProperties(name).ifEmpty { null } }.orEmpty()
            // Local functions can be overloaded, so the compiler may choose one from an outer scope
            else -> scopes.flatMap { scope -> scope.getFunctions(name) }
        }

        if (symbol !in candidates) {
            return "the compiler resolves `$name` to $symbol, ContextCollector finds $candidates"
        }

        return null
    }
}

private class CheckCollector(private val session: FirSession) : FirVisitorVoid() {
    val checks = mutableListOf<Check>()

    private val parents = ArrayList<FirElement>()

    override fun visitElement(element: FirElement) {
        // `ContextCollector` doesn't collect contexts inside annotations
        if (element is FirAnnotation) {
            return
        }

        when (element) {
            is FirSmartCastExpression -> collectSmartCast(element)
            is FirPropertyAccessExpression -> collectVariableAccess(element)
            else -> {}
        }

        if (element is FirQualifiedAccessExpression) {
            collectCall(element)
        }

        parents.add(element)
        element.acceptChildren(this)
        parents.removeLast()
    }

    private fun collectSmartCast(smartCast: FirSmartCastExpression) {
        // Smart casts of implicit receivers have no real source, `ImplicitReceiverCheck` checks them
        val original = smartCast.originalExpression
        val psi = original.realPsi ?: return

        // `ContextCollector` doesn't report smart casts with only lower types, such as the remaining entries of an enum
        if (smartCast.upperTypesFromSmartCast.isEmpty()) {
            return
        }

        // The compiler smart casts this access through a getter contract, while `ContextCollector` reports the stability and the smart
        // casts of the property as a variable (KT-92239)
        if (smartCast.isFromGetterContract()) {
            return
        }

        // `ContextCollector` reports the stability only of an expression that is a real variable, unlike `A().a`
        val variable = context(SessionHolderImpl.createWithEmptyScopeSession(session)) {
            DataFlowVariable.of(fir = original, unwrapInReceivers = { it })
        } as? RealVariable ?: return

        checks += SmartCastStabilityCheck(psi, smartCast)

        if (!smartCast.isReceiverForMemberVisibility()) {
            checks += SmartCastTypesCheck(psi, smartCast, variable.symbol)
        }
    }

    /**
     * Returns `true` if the compiler may have replaced the smart cast of this receiver with one to the not-nullable original type, the
     * type in which a member of the call is visible. Such a smart cast keeps the stability, but not the types from the flow.
     */
    private fun FirSmartCastExpression.isReceiverForMemberVisibility(): Boolean {
        val parent = parents.lastOrNull()
        if (parent !is FirQualifiedAccessExpression || !parent.hasReceiver(this)) {
            return false
        }

        val notNullableOriginalType = originalExpression.resolvedType.makeConeTypeDefinitelyNotNullOrNotNull(session.typeContext)
        return upperTypesFromSmartCast.singleOrNull() == notNullableOriginalType
    }

    private fun collectVariableAccess(access: FirPropertyAccessExpression) {
        val psi = access.realPsi ?: return
        val symbol = access.calleeReference.toResolvedVariableSymbol() ?: return
        when {
            symbol.name.isSpecial -> return
            symbol is FirLocalPropertySymbol || symbol is FirValueParameterSymbol -> {}
            else -> return
        }

        checks += LocalDeclarationCheck(psi, symbol)

        if (access.keepsSmartCast()) {
            checks += NoSmartCastCheck(psi, access, symbol, session)
        }
    }

    /**
     * Returns `true` if the compiler would keep a smart cast of this access. It applies none to an assigned variable, and it drops the
     * smart cast of a receiver that the call doesn't need.
     */
    private fun FirPropertyAccessExpression.keepsSmartCast(): Boolean = when (val parent = parents.lastOrNull()) {
        is FirSmartCastExpression -> false
        is FirVariableAssignment -> this !== parent.lValue
        is FirQualifiedAccessExpression -> !parent.hasReceiver(this)
        is FirSafeCallExpression -> this !== parent.receiver
        // The compiler moves the receiver of a compound assignment or an increment to a variable
        is FirProperty -> parent.name != SpecialNames.RECEIVER && parent.name != SpecialNames.ARRAY
        else -> true
    }

    private fun collectCall(call: FirQualifiedAccessExpression) {
        val psi = call.realPsi ?: return

        // The compiler resolves the callee after the receivers and the arguments, so its context should include their smart casts
        val calleePsi = call.calleeReference.psi ?: psi

        for (receiver in listOfNotNull(call.dispatchReceiver, call.extensionReceiver)) {
            val thisReceiver = receiver.unwrapSmartcastExpression() as? FirThisReceiverExpression ?: continue
            val boundSymbol = thisReceiver.calleeReference.boundSymbol ?: continue
            if (thisReceiver.isImplicit) {
                checks += ImplicitReceiverCheck(calleePsi, receiver, thisReceiver, boundSymbol)
            }
        }

        for (argument in call.contextArguments) {
            val boundSymbol = argument.implicitContextArgumentSymbol ?: continue
            checks += ContextArgumentCheck(calleePsi, boundSymbol)
        }

        val function = call.calleeReference.toResolvedNamedFunctionSymbol()
        if (function != null && function.rawStatus.visibility == Visibilities.Local) {
            checks += LocalDeclarationCheck(calleePsi, function)
        }
    }
}

/**
 * The symbol that this context argument is bound to, if the compiler passes it implicitly.
 */
private val FirExpression.implicitContextArgumentSymbol: FirBasedSymbol<*>?
    get() = when (val argument = unwrapSmartcastExpression()) {
        is FirThisReceiverExpression if argument.isImplicit -> argument.calleeReference.boundSymbol
        is FirPropertyAccessExpression if argument.source?.kind == KtFakeSourceElementKind.ImplicitContextParameterArgument ->
            argument.calleeReference.symbol
        else -> null
    }

private val PsiElement.location: String
    get() {
        val file = containingFile
        val line = StringUtil.offsetToLineNumber(file.text, textRange.startOffset) + 1
        return "${file.name}:$line: `${text.lineSequence().first()}`"
    }

private fun FirQualifiedAccessExpression.hasReceiver(expression: FirExpression): Boolean =
    expression === explicitReceiver || expression === dispatchReceiver || expression === extensionReceiver

/**
 * Returns `true` if the compiler smart casts this property access through a contract of the getter, such as
 * `(this != null) implies (returnsNotNull())`. Such a smart cast applies to the access itself and is always stable.
 */
private fun FirSmartCastExpression.isFromGetterContract(): Boolean {
    if (smartcastStability != SmartcastStability.STABLE_VALUE) {
        return false
    }

    val property = (originalExpression as? FirQualifiedAccessExpression)?.calleeReference?.toResolvedPropertySymbol() ?: return false
    val getter = property.getterSymbol?.fir?.contractOwner() ?: return false
    return getter.symbol.resolvedContractDescription?.effects.orEmpty().any { declaration ->
        val returnsEffect = (declaration.effect as? ConeConditionalReturnsDeclaration)?.returnsEffect as? ConeReturnsEffectDeclaration
        returnsEffect?.value == ConeContractConstantValues.NOT_NULL
    }
}

private fun ConeKotlinType.containsTypeVariable(): Boolean =
    contains { it is ConeTypeVariableType || it is ConeStubType }

private fun Collection<ConeKotlinType>.render(): String =
    joinToString(prefix = "[", postfix = "]") { it.renderReadableWithFqNames() }
