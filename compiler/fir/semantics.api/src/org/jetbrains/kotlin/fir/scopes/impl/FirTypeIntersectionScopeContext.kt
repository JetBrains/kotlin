/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.scopes.impl

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.caches.*
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.equalityBoundTypeOfParameter
import org.jetbrains.kotlin.fir.declarations.utils.hasExplicitBackingField
import org.jetbrains.kotlin.fir.declarations.utils.isExpect
import org.jetbrains.kotlin.fir.declarations.utils.isLateInit
import org.jetbrains.kotlin.fir.declarations.utils.modality
import org.jetbrains.kotlin.fir.declarations.utils.visibility
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.resolve.transformers.ReturnTypeCalculator
import org.jetbrains.kotlin.fir.resolve.transformers.ReturnTypeCalculatorForFullBodyResolve
import org.jetbrains.kotlin.fir.scopes.*
import org.jetbrains.kotlin.fir.scopes.impl.FirTypeIntersectionScopeContext.ResultOfIntersection
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.types.AbstractTypeChecker
import org.jetbrains.kotlin.types.TypeCheckerState
import org.jetbrains.kotlin.util.OperatorNameConventions
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

typealias MembersByScope<D> = List<Pair<FirTypeScope, List<D>>>

@OptIn(ScopeFunctionRequiresPrewarm::class)
class FirTypeIntersectionScopeContext(
    val session: FirSession,
    private val overrideChecker: FirOverrideChecker,
    val scopes: List<FirTypeScope>,
    private val dispatchReceiverType: ConeSimpleKotlinType,
    private val forClassUseSiteScope: Boolean,
) {
    private val dispatchClassSymbol: FirRegularClassSymbol? = dispatchReceiverType.toRegularClassSymbol(session)
    private val isReceiverClassExpect = dispatchClassSymbol?.isExpect == true

    private val intersectionOverrideStorage = session.intersectionOverrideStorage

    sealed class ResultOfIntersection<D : FirCallableSymbol<*>>(
        val overriddenMembers: List<MemberWithBaseScope<D>>,
    ) {
        abstract val chosenSymbol: D

        class SingleMember<D : FirCallableSymbol<*>>(
            override val chosenSymbol: D,
            overriddenMembers: List<MemberWithBaseScope<D>>,
            val scopeOfChosenSymbol: FirTypeScope,
        ) : ResultOfIntersection<D>(overriddenMembers) {
            constructor(
                chosenSymbol: D,
                overriddenMember: MemberWithBaseScope<D>
            ) : this(chosenSymbol, listOf(overriddenMember), overriddenMember.baseScope)
        }

        class NonTrivial<D : FirCallableSymbol<*>>(
            val context: FirTypeIntersectionScopeContext,
            val mostSpecific: List<MemberWithBaseScope<D>>,
            overriddenMembers: List<MemberWithBaseScope<D>>,
            val containsMultipleNonSubsumed: Boolean,
        ) : ResultOfIntersection<D>(overriddenMembers) {
            override val chosenSymbol: D by lazy {
                @Suppress("UNCHECKED_CAST")
                context.intersectionOverrideStorage.getOrCompute(
                    context.dispatchReceiverType,
                    keySymbol,
                    this,
                ).member as D
            }

            val keySymbol: D
                get() = mostSpecific.first().member
        }
    }

    fun processClassifiersByNameWithSubstitution(
        name: Name,
        processor: (FirClassifierSymbol<*>, ConeSubstitutor) -> Unit
    ) {
        for ([symbol, substitution] in collectClassifiers(name)) {
            processor(symbol, substitution)
        }
    }

    private fun collectClassifiers(name: Name): List<Pair<FirClassifierSymbol<*>, ConeSubstitutor>> {
        val accepted = HashSet<FirClassifierSymbol<*>>()
        val pending = mutableListOf<FirClassifierSymbol<*>>()
        val result = mutableListOf<Pair<FirClassifierSymbol<*>, ConeSubstitutor>>()
        for (scope in scopes) {
            scope.processClassifiersByNameWithSubstitution(name) { symbol, substitution ->
                if (symbol !in accepted) {
                    pending += symbol
                    result += symbol to substitution
                }
            }
            accepted += pending
            pending.clear()
        }
        return result
    }

    fun collectFunctions(name: Name): List<ResultOfIntersection<FirNamedFunctionSymbol>> {
        return collectIntersectionResultsForCallables(name, FirScope::processFunctionsByName)
    }

    inline fun <D : FirCallableSymbol<*>> collectMembersGroupedByScope(
        name: Name,
        processCallables: FirScope.(Name, (D) -> Unit) -> Unit
    ): MembersByScope<D> {
        return scopes.mapNotNull { scope ->
            val resultForScope = mutableListOf<D>()
            scope.processCallables(name) {
                if (it !is FirConstructorSymbol) {
                    resultForScope.add(it)
                }
            }

            resultForScope.takeIf { it.isNotEmpty() }?.let {
                scope to it
            }
        }
    }

    inline fun <D : FirCallableSymbol<*>> collectIntersectionResultsForCallables(
        name: Name,
        processCallables: FirScope.(Name, (D) -> Unit) -> Unit
    ): List<ResultOfIntersection<D>> {
        return convertGroupedCallablesToIntersectionResults(collectMembersGroupedByScope(name, processCallables))
    }

    fun <D : FirCallableSymbol<*>> convertGroupedCallablesToIntersectionResults(
        membersByScope: List<Pair<FirTypeScope, List<D>>>
    ): List<ResultOfIntersection<D>> {
        if (membersByScope.isEmpty()) {
            return emptyList()
        }

        membersByScope.singleOrNull()?.let { [scope, members] ->
            return members.map { ResultOfIntersection.SingleMember(it, MemberWithBaseScope(it, scope)) }
        }

        val allMembersWithScope = membersByScope
            .flatMap { [scope, members] -> members.map { MemberWithBaseScope(it, scope) } }
            .distinctBy { it.member }
            .toMutableList()

        val result = mutableListOf<ResultOfIntersection<D>>()

        while (allMembersWithScope.size > 1) {
            val groupWithInvisible =
                extractBothWaysOverridable(allMembersWithScope.maxByVisibility(), allMembersWithScope, overrideChecker)
            val group = groupWithInvisible.filter { it.isVisible() }.ifEmpty { groupWithInvisible }
            // Since this can be called during STATUS phase, we can't use ReturnTypeCalculatorForFullBodyResolve.Default.
            val mostSpecific = selectMostSpecificMembers(group, ReturnTypeCalculatorForFullBodyResolve.Status)
            val nonTrivial = if (forClassUseSiteScope) {
                // Create a non-trivial intersection override when the base methods come from different scopes,
                // even if one of them is more specific than the others, i.e. when there is more than one method that is not subsumed.
                // This is necessary for proper reporting of MANY_{IMPL,INTERFACES}_MEMBER_NOT_IMPLEMENTED diagnostics.
                //
                // It is also possible to have the opposite case (> 1 most specific member, but all members are from
                // the same base scope), but this means there are different instantiations of the same base class,
                // which should generally result in INCONSISTENT_TYPE_PARAMETER_VALUES errors.
                group.size > 1 &&
                        group.mapTo(mutableSetOf()) { it.member.fir.unwrapSubstitutionOverrides().symbol }.size > 1
            } else {
                // Create a non-trivial intersection override when return types should be intersected.
                mostSpecific.size > 1
            }
            if (nonTrivial) {
                // Only add non-subsumed members to list of overridden in intersection override.
                result += ResultOfIntersection.NonTrivial(
                    this, mostSpecific,
                    overriddenMembers = group,
                    containsMultipleNonSubsumed = when {
                        forClassUseSiteScope -> group.getNonSubsumedNonPhantomOverriddenSymbols().size > 1
                        else -> mostSpecific.getNonSubsumedNonPhantomOverriddenSymbols().size > 1
                    },
                )
            } else {
                (val member, val containingScope = baseScope) = mostSpecific.first()
                result += ResultOfIntersection.SingleMember(member, group, containingScope)
            }
        }

        if (allMembersWithScope.isNotEmpty()) {
            (val single = member, val containingScope = baseScope) = allMembersWithScope.single()
            result += ResultOfIntersection.SingleMember(single, allMembersWithScope.toList(), containingScope)
        }

        return result
    }

    private fun <D : FirCallableSymbol<*>> extractBothWaysOverridable(
        overrider: MemberWithBaseScope<D>,
        members: MutableCollection<MemberWithBaseScope<D>>,
        overrideChecker: FirOverrideChecker,
    ): MutableList<MemberWithBaseScope<D>> {
        val result = mutableListOf<MemberWithBaseScope<D>>().apply { add(overrider) }

        val iterator = members.iterator()

        val overrideCandidate = overrider.member.fir
        while (iterator.hasNext()) {
            val next = iterator.next()
            if (next == overrider) {
                iterator.remove()
                continue
            }

            if (overrideChecker.similarFunctionsOrBothProperties(overrideCandidate, next.member.fir)) {
                result.add(next)
                iterator.remove()
            }
        }

        return result
    }

    private fun <D : FirCallableSymbol<*>> selectMostSpecificMembers(
        overridables: List<MemberWithBaseScope<D>>,
        returnTypeCalculator: ReturnTypeCalculator
    ): List<MemberWithBaseScope<D>> {
        require(overridables.isNotEmpty()) { "Should have at least one overridable symbol" }
        if (overridables.size == 1) {
            return overridables
        }

        val maximums: MutableList<MemberWithBaseScopeAndReturnType<D>> = ArrayList(2)
        skipCandidate@ for (candidate in overridables) {
            val withReturnType = MemberWithBaseScopeAndReturnType(candidate, returnTypeCalculator)
            // 1. Remove those members that are less specific than the current one;
            // 2. Add this member if none of the existing ones are more or equally specific.
            // The former, at least in theory, implies the latter, otherwise `compare` does not
            // define a correct partial order (there are a and b such that a < candidate < b, but
            // not a < b), so `skip = true` is equivalent to `continue`.
            var skip = false
            val toRemove = BooleanArray(maximums.size) { i ->
                val c = maximums[i].compareTo(withReturnType) ?: return@BooleanArray false
                if (c >= 0) {
                    skip = true
                }
                c < 0
            }
            maximums.removeFlagged(toRemove)
            if (!skip) {
                maximums.add(withReturnType)
            }
        }
        return maximums.map { it.memberWithBaseScope }
    }

    private fun <E> MutableList<E>.removeFlagged(flags: BooleanArray) {
        var dest = 0
        for (i in flags.indices) {
            if (!flags[i]) {
                this[dest++] = this[i]
            }
        }
        while (size > dest) {
            removeLast()
        }
    }

    private class MemberWithBaseScopeAndReturnType<out D : FirCallableSymbol<*>>(
        val memberWithBaseScope: MemberWithBaseScope<D>,
        returnTypeCalculator: ReturnTypeCalculator
    ) {
        val returnType: ConeKotlinType? = returnTypeCalculator.tryCalculateReturnTypeOrNull(memberWithBaseScope.member.fir)?.coneType
    }

    private fun MemberWithBaseScopeAndReturnType<*>.compareTo(other: MemberWithBaseScopeAndReturnType<*>): Int? {
        fun merge(preferA: Boolean, preferB: Boolean, previous: Int): Int? = when {
            preferA == preferB -> previous
            preferA && previous >= 0 -> 1
            preferB && previous <= 0 -> -1
            else -> null
        }

        val aFir = memberWithBaseScope.member.fir
        val bFir = other.memberWithBaseScope.member.fir
        val byVisibility = Visibilities.compare(aFir.visibility, bFir.visibility) ?: 0

        val substitutor = buildSubstitutorForOverridesCheck(aFir, bFir, session) ?: return null
        // NB: these lines throw CCE in modularized tests when changed to just .coneType (FirImplicitTypeRef)
        //  See also KT-41917 and the corresponding test (compiler/fir/analysis-tests/testData/resolveWithStdlib/delegates/kt41917.kt)
        val aReturnType = returnType?.let(substitutor::substituteOrSelf) ?: return null
        val bReturnType = other.returnType ?: return null

        val typeCheckerState = session.typeContext.newTypeCheckerState(
            errorTypesEqualToAnything = false,
            stubTypesEqualToAnything = false,
            /**
             * Type checking here influence only selecting of most specific members
             * Having foo(param: T & Any) and Java foo(param: T!) and dnnTypesEqualToFlexible = true,
             *  we can achieve 0 result here, instead of 1/-1 with dnnTypesEqualToFlexible = false.
             * The list in [selectMostSpecificMembers] can change size because of this,
             * and we can build [ResultOfIntersection.NonTrivial] instead of [ResultOfIntersection.SingleMember].
             * But in fact, it does not influence resolve significantly, so it's better to keep behavior
             * with dnnTypesEqualToFlexible = false
             */
            dnnTypesEqualToFlexible = false
        )
        val aSubtypesB = AbstractTypeChecker.isSubtypeOf(typeCheckerState, aReturnType, bReturnType)
        val bSubtypesA = AbstractTypeChecker.isSubtypeOf(typeCheckerState, bReturnType, aReturnType)
        var result = when {
            // Could be that one of them is flexible, in which case the types are not equal but still subtypes of one another;
            // make the inflexible one more specific.
            aSubtypesB && bSubtypesA -> merge(aReturnType !is ConeFlexibleType, bReturnType !is ConeFlexibleType, byVisibility)
                ?: return null

            aSubtypesB && byVisibility >= 0 -> 1
            bSubtypesA && byVisibility <= 0 -> -1
            else -> return null // unorderable by types, or visibility disagrees
        }

        result = when (aFir) {
            is FirNamedFunction -> {
                require(bFir is FirNamedFunction) { "b is " + bFir.javaClass }

                when (aFir.name) {
                    OperatorNameConventions.EQUALS if session.languageVersionSettings.supportsFeature(LanguageFeature.StrictEquals) -> {
                        when (val byEqualityBound = typeCheckerState.compareByEqualityBoundType(aFir, bFir)) {
                            null -> null
                            else -> merge(byEqualityBound >= 0, byEqualityBound <= 0, result)
                        }
                    }
                    else -> result
                }
            }

            is FirVariable -> {
                require(bFir is FirVariable) { "b is " + bFir.javaClass }
                // At least one of `subtypes` is true here, so `!xSubtypesY` implies `ySubtypesX`, meaning y's type
                // is a *strict* subtype of x's. Vars are more specific than vals, so if one is a var and another
                // has a strict subtype, then they are unorderable - one is a val with a more specific type than
                // the other var, or both are vars of different types.
                if (aFir.isVar && !aSubtypesB) return null
                if (bFir.isVar && !bSubtypesA) return null

                val byExplicitBackingField = merge(
                    preferA = aFir is FirProperty && aFir.hasExplicitBackingField,
                    preferB = bFir is FirProperty && bFir.hasExplicitBackingField,
                    previous = result,
                ) ?: return null

                val byVar = merge(aFir.isVar, bFir.isVar, byExplicitBackingField) ?: return null
                if (aFir.isVar || bFir.isVar) byVar else merge(aFir.isLateInit, bFir.isLateInit, byVar)
            }

            else -> throw IllegalArgumentException("Unexpected callable: " + aFir.javaClass)
        } ?: return null

        if (result != 0) return result

        if (aFir.unwrapSubstitutionOverrides<FirCallableDeclaration>() == bFir.unwrapSubstitutionOverrides<FirCallableDeclaration>()) {
            val aLookupTag = aFir.containingClassLookupTagOfBase()
            val bLookupTag = bFir.containingClassLookupTagOfBase()

            if (aLookupTag == bLookupTag) return 0

            if (aLookupTag != null && bLookupTag != null) {
                return if (AbstractTypeChecker.isSubtypeOfClass(typeCheckerState, aLookupTag, bLookupTag)) {
                    1
                } else {
                    -1
                }
            }
        }

        return 0
    }

    /**
     * When we compare two fake overrides of the same original function, we want to check if the containing class of the one
     * is from a superclass of the other.
     *
     * If the containing class is generic, we'll get a substitution override from the supertypes scope with the dispatch receiver type
     * being equal to [FirTypeIntersectionScopeContext.dispatchReceiverType].
     * If this is true, we unwrap the substitution override **once** and return the containing class lookup tag of the result.
     * Otherwise, we just return the containing class lookup tag of [this].
     */
    private fun FirCallableDeclaration.containingClassLookupTagOfBase(): ConeClassLikeLookupTag? {
        val containingClassLookupTag = containingClassLookupTag()
        return if (isSubstitutionOverride && containingClassLookupTag == this@FirTypeIntersectionScopeContext.dispatchReceiverType.lookupTagIfAny) {
            originalForSubstitutionOverride!!.containingClassLookupTag()
        } else {
            containingClassLookupTag
        }
    }

    private fun TypeCheckerState.compareByEqualityBoundType(firA: FirNamedFunction, firB: FirNamedFunction): Int? {
        val aBound = firA.equalityBoundTypeOfParameter
        val bBound = firB.equalityBoundTypeOfParameter
        return when {
            aBound == null && bBound == null -> 0
            aBound == null -> -1
            bBound == null -> 1
            else -> {
                val aIsSubtype = AbstractTypeChecker.isSubtypeOf(this, aBound, bBound)
                val bIsSubtype = AbstractTypeChecker.isSubtypeOf(this, bBound, aBound)
                when {
                    aIsSubtype && bIsSubtype -> 0
                    aIsSubtype -> 1
                    bIsSubtype -> -1
                    else -> null
                }
            }
        }
    }

    /**
     * @see FirIntersectionOverrideStorage.getIfComputed
     */
    fun getIntersectionOverrideIfComputed(symbol: FirCallableSymbol<*>): MemberWithBaseScope<FirCallableSymbol<*>>? =
        intersectionOverrideStorage.getIfComputed(dispatchReceiverType, symbol)

    private fun MemberWithBaseScope<*>.isVisible(): Boolean {
        // Checking for private is not enough because package-private declarations can be hidden, too, if they're in a different package.
        val dispatchClassSymbol = dispatchClassSymbol ?: return true

        return session.visibilityChecker.isVisibleForOverriding(
            dispatchClassSymbol.moduleData,
            dispatchClassSymbol,
            member.fir
        )
    }

    fun <D : FirCallableSymbol<*>> createIntersectionOverride(
        mostSpecific: List<MemberWithBaseScope<D>>,
        extractedOverrides: List<MemberWithBaseScope<D>>,
        containsMultipleNonSubsumed: Boolean,
    ): MemberWithBaseScope<FirCallableSymbol<*>> {
        val newModality = chooseIntersectionOverrideModality(extractedOverrides.flatMap { it.flattenIntersectionsRecursively() }.nonSubsumed())
        val nonSubsumedNonPhantomOverrides = extractedOverrides.getNonSubsumedNonPhantomOverriddenSymbols().map { it.member }
        val newVisibility = overrideChecker.chooseIntersectionVisibility(nonSubsumedNonPhantomOverrides, dispatchClassSymbol)
        val mostSpecificSymbols = mostSpecific.map { it.member }
        val extractedOverridesSymbols = extractedOverrides.map { it.member }
        val key = mostSpecific.first()
        return when (key.member) {
            is FirNamedFunctionSymbol ->
                createIntersectionOverrideFunction(
                    mostSpecificSymbols, extractedOverridesSymbols, newModality, newVisibility, containsMultipleNonSubsumed
                )

            is FirPropertySymbol ->
                createIntersectionOverrideProperty(
                    mostSpecificSymbols, extractedOverridesSymbols, nonSubsumedNonPhantomOverrides, newModality,
                    newVisibility, containsMultipleNonSubsumed,
                )

            is FirFieldSymbol -> {
                if (forClassUseSiteScope) error("Can not create intersection override in class scope for field ${key.member}")
                createIntersectionOverrideField(
                    mostSpecificSymbols, extractedOverridesSymbols, newModality, newVisibility, containsMultipleNonSubsumed
                )
            }

            else -> error("Unsupported symbol type for creating intersection overrides: ${key.member}")
        }.withScope(key.baseScope)
    }

    private fun <S : FirCallableSymbol<*>> Collection<MemberWithBaseScope<S>>.maxByVisibility(): MemberWithBaseScope<S> {
        var member: MemberWithBaseScope<S>? = null
        for (candidate in this) {
            if (member == null) {
                member = candidate
                continue
            }

            val result = Visibilities.compare(
                member.member.fir.status.visibility,
                candidate.member.fir.status.visibility
            )
            if (result != null && result < 0) {
                member = candidate
            }
        }
        return member!!
    }

    private fun <D : FirCallableSymbol<*>> chooseIntersectionOverrideModality(
        extractedOverridden: Collection<MemberWithBaseScope<D>>
    ): Modality? {
        var hasOpen = false
        var hasAbstract = false

        for ((member) in extractedOverridden) {
            when ((member.fir as FirMemberDeclaration).modality) {
                Modality.FINAL -> return Modality.FINAL
                Modality.SEALED -> {
                    // Members should not be sealed. But, that will be reported as WRONG_MODIFIER_TARGET, and here we shouldn't raise an
                    // internal error. Instead, let the intersection override have the default modality: null.
                    return null
                }
                Modality.OPEN -> {
                    hasOpen = true
                }
                Modality.ABSTRACT -> {
                    hasAbstract = true
                }
                null -> {
                }
            }
        }

        if (hasAbstract && !hasOpen) return Modality.ABSTRACT
        if (!hasAbstract && hasOpen) return Modality.OPEN

        @Suppress("UNCHECKED_CAST")
        val processDirectOverridden: ProcessOverriddenWithBaseScope<D> = when (extractedOverridden.first().member) {
            is FirNamedFunctionSymbol -> FirTypeScope::processDirectOverriddenFunctionsWithBaseScope as ProcessOverriddenWithBaseScope<D>
            is FirPropertySymbol -> FirTypeScope::processDirectOverriddenPropertiesWithBaseScope as ProcessOverriddenWithBaseScope<D>
            else -> error("Unexpected callable kind: ${extractedOverridden.first().member}")
        }

        val realOverridden = extractedOverridden.flatMap { realOverridden(it.member, it.baseScope, processDirectOverridden) }

        val filteredOverridden = filterOutOverridden(realOverridden, processDirectOverridden)

        return filteredOverridden.minOf { (it.member.fir as FirMemberDeclaration).modality ?: Modality.ABSTRACT }
    }

    private fun <D : FirCallableSymbol<*>> realOverridden(
        symbol: D,
        scope: FirTypeScope,
        processDirectOverridden: ProcessOverriddenWithBaseScope<D>,
    ): Collection<MemberWithBaseScope<D>> {
        val result = mutableSetOf<MemberWithBaseScope<D>>()

        collectRealOverridden(symbol, scope, result, mutableSetOf(), processDirectOverridden)

        return result
    }

    private fun <D : FirCallableSymbol<*>> collectRealOverridden(
        symbol: D,
        scope: FirTypeScope,
        result: MutableCollection<MemberWithBaseScope<D>>,
        // There's no guarantee that directOverridden(symbol) is strictly different
        // It might be the same instance that when being requested with a different/new scope would return next level of overridden
        visited: MutableSet<Pair<FirTypeScope, D>>,
        processDirectOverridden: FirTypeScope.(D, (D, FirTypeScope) -> ProcessorAction) -> ProcessorAction,
    ) {
        if (!visited.add(scope to symbol)) return
        if (!symbol.fir.origin.fromSupertypes) {
            result.add(MemberWithBaseScope(symbol, scope))
            return
        }

        val _ = scope.processDirectOverridden(symbol) { overridden, baseScope ->
            collectRealOverridden(overridden, baseScope, result, visited, processDirectOverridden)
            ProcessorAction.NEXT
        }
    }

    private fun createIntersectionOverrideFunction(
        mostSpecific: Collection<FirCallableSymbol<*>>,
        overrides: Collection<FirCallableSymbol<*>>,
        newModality: Modality?,
        newVisibility: Visibility,
        containsMultipleNonSubsumed: Boolean,
    ): FirNamedFunctionSymbol {
        val key = mostSpecific.first() as FirNamedFunctionSymbol
        val keyFir = key.fir
        val callableId = CallableId(
            dispatchReceiverType.classId ?: keyFir.dispatchReceiverClassLookupTagOrNull()?.classId!!,
            keyFir.name
        )
        val newSymbol = FirIntersectionOverrideFunctionSymbol(callableId, overrides, containsMultipleNonSubsumed)
        val deferredReturnTypeCalculation = deferredReturnTypeCalculationOrNull(mostSpecific)
        FirFakeOverrideGenerator.createCopyForFirFunction(
            newSymbol, keyFir, derivedClassLookupTag = null, session,
            FirDeclarationOrigin.IntersectionOverride,
            isExpect = isReceiverClassExpect || keyFir.isExpect,
            newModality = newModality,
            newVisibility = newVisibility,
            newDispatchReceiverType = dispatchReceiverType,
            deferredReturnTypeCalculation = deferredReturnTypeCalculation,
            newReturnType = if (!forClassUseSiteScope && deferredReturnTypeCalculation == null) intersectReturnTypes(mostSpecific) else null,
            newSource = dispatchReceiverType.toSymbol(session)?.source,
            markAsOverride = true
        ).apply {
            originalForIntersectionOverrideAttr = keyFir
            if (session.languageVersionSettings.supportsFeature(LanguageFeature.StrictEquals)) {
                setEqualityBoundTypeFromOverridden(mostSpecific, session)
            }
        }
        return newSymbol
    }

    private fun createIntersectionOverrideProperty(
        mostSpecific: Collection<FirCallableSymbol<*>>,
        overrides: Collection<FirCallableSymbol<*>>,
        nonSubsumedNonPhantomOverrides: List<FirCallableSymbol<*>>,
        newModality: Modality?,
        newVisibility: Visibility,
        containsMultipleNonSubsumed: Boolean,
    ): FirPropertySymbol {
        return createIntersectionOverrideVariable<FirPropertySymbol, _>(
            mostSpecific,
            overrides,
            containsMultipleNonSubsumed,
            ::FirIntersectionOverridePropertySymbol,
        ) { symbol, fir, deferredReturnTypeCalculation, returnType, backingField ->
            // Only setters's visibilities are calculated properly, because
            // getters' visibilities must be the same as the ones of their
            // properties and those we've already calculated.
            val setters = nonSubsumedNonPhantomOverrides.mapNotNull {
                (it as? FirPropertySymbol)?.unwrapSubstitutionOverrides()?.setterSymbol
            }
            val setterVisibility = overrideChecker.chooseIntersectionVisibility(setters, dispatchClassSymbol)

            FirFakeOverrideGenerator.createCopyForFirProperty(
                symbol, fir, derivedClassLookupTag = null, session,
                FirDeclarationOrigin.IntersectionOverride,
                isExpect = isReceiverClassExpect || fir.isExpect,
                newModality = newModality,
                newVisibility = newVisibility,
                newDispatchReceiverType = dispatchReceiverType,
                deferredReturnTypeCalculation = deferredReturnTypeCalculation,
                // If any of the properties are vars and the types are not equal, these declarations are conflicting
                // anyway and their uses should result in an overload resolution error.
                newReturnType = returnType,
                newSource = dispatchReceiverType.toSymbol(session)?.source,
                newSetterVisibility = setterVisibility,
                baseBackingField = backingField,
                explicitBackingFieldNewReturnType = backingField?.returnTypeRef?.coneTypeSafe(),
            ).apply {
                this.backingField?.originalForIntersectionOverrideAttr = backingField
            }
        }
    }

    private fun createIntersectionOverrideField(
        mostSpecific: Collection<FirCallableSymbol<*>>,
        overrides: Collection<FirCallableSymbol<*>>,
        newModality: Modality?,
        newVisibility: Visibility,
        containsMultipleNonSubsumed: Boolean,
    ): FirFieldSymbol {
        return createIntersectionOverrideVariable<FirFieldSymbol, _>(
            mostSpecific,
            overrides,
            containsMultipleNonSubsumed,
            ::FirIntersectionOverrideFieldSymbol
        ) { symbol, fir, deferredReturnTypeCalculation, returnType, _ ->
            FirFakeOverrideGenerator.createCopyForFirField(
                symbol, fir, derivedClassLookupTag = null, session,
                FirDeclarationOrigin.IntersectionOverride,
                isExpect = isReceiverClassExpect || fir.isExpect,
                newModality = newModality,
                newVisibility = newVisibility,
                newDispatchReceiverType = dispatchReceiverType,
                deferredReturnTypeCalculation = deferredReturnTypeCalculation,
                // If any of the properties are vars and the types are not equal, these declarations are conflicting
                // anyway and their uses should result in an overload resolution error.
                newReturnType = returnType
            )
        }
    }

    private inline fun <reified S : FirVariableSymbol<F>, F : FirVariable> createIntersectionOverrideVariable(
        mostSpecific: Collection<FirCallableSymbol<*>>,
        overrides: Collection<FirCallableSymbol<*>>,
        containsMultipleNonSubsumed: Boolean,
        createIntersectionOverrideSymbol: (CallableId, Collection<FirCallableSymbol<*>>, Boolean) -> S,
        createCopy: (S, F, deferredReturnTypeCalculation: DeferredCallableCopyReturnType?, returnType: ConeKotlinType?, backingField: FirBackingField?) -> F
    ): S {
        // Picking a `var` avoids `VAR_OVERRIDDEN_BY_VAL` reported for intersection overrides.
        // It's fine because in cases where the code becomes green due to not reporting this diagnostic,
        // the user is required to provide an explicit override of such a property in a non-abstract subclass.
        // See: compiler/testData/diagnostics/tests/varOverriddenByValThroughIntersection.kt.
        // Picking a property with an explicit backing field preserves the field-related smartcasts,
        // which is also fine for pretty much the same reason.
        // See: compiler/fir/analysis-tests/testData/resolveWithStdlib/properties/backingField/explicitBackingFieldAndMultipleIntersectionWithVar.kt
        val key = mostSpecific.find { it is FirPropertySymbol && it.isVar } as? S
            ?: mostSpecific.find { it is FirPropertySymbol && it.isLateInit } as? S
            ?: mostSpecific.first() as S
        val keyFir = key.fir
        val callableId = CallableId(dispatchReceiverType.classId ?: keyFir.dispatchReceiverClassLookupTagOrNull()?.classId!!, keyFir.name)
        val newSymbol = createIntersectionOverrideSymbol(callableId, overrides, containsMultipleNonSubsumed)
        val deferredReturnTypeCalculation = deferredReturnTypeCalculationOrNull(mostSpecific)
        val newReturnType =
            runIf(!forClassUseSiteScope && mostSpecific.none { (it as FirVariableSymbol<*>).fir.isVar } && deferredReturnTypeCalculation == null) {
                intersectReturnTypes(mostSpecific)
            }
        val backingField = (mostSpecific.find { it is FirPropertySymbol && it.hasExplicitBackingField } as? FirPropertySymbol)
            ?.fir?.backingField
        createCopy(
            newSymbol, keyFir,
            deferredReturnTypeCalculation,
            newReturnType,
            backingField,
        ).apply {
            originalForIntersectionOverrideAttr = keyFir
            getter?.originalForIntersectionOverrideAttr = keyFir.getter
            setter?.originalForIntersectionOverrideAttr = keyFir.setter
            backingField?.originalForIntersectionOverrideAttr = backingField
        }
        return newSymbol
    }

    private fun deferredReturnTypeCalculationOrNull(mostSpecific: Collection<FirCallableSymbol<*>>): DeferredReturnTypeOfIntersection? {
        return runIf(mostSpecific.any { it.fir.returnTypeRef is FirImplicitTypeRef }) {
            DeferredReturnTypeOfIntersection(mostSpecific, session)
        }
    }

    private fun intersectReturnTypes(overrides: Collection<FirCallableSymbol<*>>): ConeKotlinType? {
        return intersectReturnTypes(overrides, session) { returnTypeRef.coneType }
    }
}

private class DeferredReturnTypeOfIntersection(
    private val mostSpecific: Collection<FirCallableSymbol<*>>,
    private val session: FirSession,
) : DeferredCallableCopyReturnType() {
    override fun computeReturnType(calc: CallableCopyTypeCalculator): ConeKotlinType? {
        return intersectReturnTypes(mostSpecific, session) {
            calc.computeReturnTypeOrNull(this)
        }
    }

    override fun toString(): String {
        return "CallableCopyIntersection(mostSpecific=$mostSpecific)"
    }
}

private fun intersectReturnTypes(overrides: Collection<FirCallableSymbol<*>>, session: FirSession, getReturnType: FirCallableDeclaration.() -> ConeKotlinType?): ConeKotlinType? {
    val key = overrides.first()
    // Remap type parameters to the first declaration's:
    //   (fun <A, B> foo(): B) & (fun <C, D> foo(): D?) -> (fun <A, B> foo(): B & B?)
    val substituted = overrides.mapNotNull {
        val returnType = it.fir.getReturnType() ?: return@mapNotNull null
        if (it == key) return@mapNotNull returnType
        val substitutor = buildSubstitutorForOverridesCheck(it.fir, key.fir, session) ?: return@mapNotNull null
        returnType.let(substitutor::substituteOrSelf)
    }
    return if (substituted.isNotEmpty()) session.typeContext.intersectTypes(substituted) else null
}


private fun <D : FirCallableSymbol<*>> D.withScope(baseScope: FirTypeScope): MemberWithBaseScope<D> = MemberWithBaseScope(this, baseScope)

typealias FirIntersectionOverrideCache =
        FirCache<FirCallableSymbol<*>, MemberWithBaseScope<FirCallableSymbol<*>>, ResultOfIntersection.NonTrivial<*>>

/**
 * A storage for computed intersection overrides based on [non-trivial intersection results][ResultOfIntersection.NonTrivial].
 *
 * The storage has two cache layers:
 *
 * 1. An outer cache that maps dispatch receiver types in the form of [ConeKotlinType] to individual [FirIntersectionOverrideCache]s.
 * 2. An inner [FirIntersectionOverrideCache] that maps original callable symbols to generated intersection overrides.
 *
 * In most cases, the inner cache would be *empty*. The storage avoids the creation of the inner cache until there is a legitimate write to
 * the cache from a non-trivial intersection with [getOrCompute].
 */
class FirIntersectionOverrideStorage(val session: FirSession) : FirSessionComponent {
    private val cachesFactory = session.firCachesFactory

    private val cacheByScope: FirCache<ConeKotlinType, FirIntersectionOverrideCache, Nothing?> =
        cachesFactory.createCache { _ ->
            cachesFactory.createCache { _, result ->
                result.context.createIntersectionOverride(result.mostSpecific, result.overriddenMembers, result.containsMultipleNonSubsumed)
            }
        }

    /**
     * Returns the intersection override for [symbol] in the scope of [dispatchReceiverType], computing and caching it on first request.
     *
     * The inner cache is created lazily here, on the first actually materialized override for that scope.
     */
    fun getOrCompute(
        dispatchReceiverType: ConeKotlinType,
        symbol: FirCallableSymbol<*>,
        result: ResultOfIntersection.NonTrivial<*>,
    ): MemberWithBaseScope<FirCallableSymbol<*>> =
        cacheByScope.getValue(dispatchReceiverType).getValue(symbol, result)

    /**
     * Returns the already-computed intersection override for [symbol] in the scope of [dispatchReceiverType], or `null` if none has been
     * computed yet.
     *
     * The function consciously avoids creating the inner cache. Dispatch receiver types that never materialize an intersection override
     * with [getOrCompute] therefore don't retain an empty inner cache. That is crucial for keeping the storage small, since the vast
     * majority of scopes are only ever probed and never materialize an override.
     */
    fun getIfComputed(
        dispatchReceiverType: ConeKotlinType,
        symbol: FirCallableSymbol<*>,
    ): MemberWithBaseScope<FirCallableSymbol<*>>? =
        cacheByScope.getValueIfComputed(dispatchReceiverType)?.getValueIfComputed(symbol)
}

private val FirSession.intersectionOverrideStorage: FirIntersectionOverrideStorage by FirSession.sessionComponentAccessor()

@OptIn(ExperimentalContracts::class)
fun <D : FirCallableSymbol<*>> ResultOfIntersection<D>.isIntersectionOverride(): Boolean {
    contract {
        returns(true) implies (this@isIntersectionOverride is ResultOfIntersection.NonTrivial<D>)
    }
    return this is ResultOfIntersection.NonTrivial
}
