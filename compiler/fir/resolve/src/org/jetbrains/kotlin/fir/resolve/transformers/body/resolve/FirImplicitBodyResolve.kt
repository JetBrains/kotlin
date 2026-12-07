/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.transformers.body.resolve

import org.jetbrains.kotlin.config.parallelFrontendThreadsFor
import org.jetbrains.kotlin.config.ParallelFrontendStage
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.synthetic.FirSyntheticProperty
import org.jetbrains.kotlin.fir.declarations.utils.isConst
import org.jetbrains.kotlin.fir.declarations.utils.replExpressionReference
import org.jetbrains.kotlin.fir.declarations.utils.visibility
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.diagnostics.DiagnosticKind
import org.jetbrains.kotlin.fir.expressions.FirAnnotationCall
import org.jetbrains.kotlin.fir.expressions.FirLazyExpression
import org.jetbrains.kotlin.fir.resolve.FirRegularTowerDataContexts
import org.jetbrains.kotlin.fir.resolve.ResolutionMode
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.resolve.transformers.AdapterForResolveProcessor
import org.jetbrains.kotlin.fir.resolve.transformers.FirTransformerBasedResolveProcessor
import org.jetbrains.kotlin.fir.resolve.transformers.ReturnTypeCalculator
import org.jetbrains.kotlin.fir.resolve.transformers.ReturnTypeCalculatorForFullBodyResolve
import org.jetbrains.kotlin.fir.resolve.transformers.contracts.runContractResolveForLocalClass
import org.jetbrains.kotlin.fir.scopes.CallableCopyTypeCalculator
import org.jetbrains.kotlin.fir.scopes.impl.originalForWrappedIntegerOperator
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirSyntheticPropertySymbol
import org.jetbrains.kotlin.fir.types.FirErrorTypeRef
import org.jetbrains.kotlin.fir.types.FirImplicitTypeRef
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.builder.buildErrorTypeRef
import org.jetbrains.kotlin.fir.types.hasResolvedType
import org.jetbrains.kotlin.fir.utils.exceptions.withFirEntry
import org.jetbrains.kotlin.fir.visitors.FirTransformer
import org.jetbrains.kotlin.util.PrivateForInline
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstanceOrNull
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch

@OptIn(AdapterForResolveProcessor::class)
class FirImplicitTypeBodyResolveProcessor private constructor(
    session: FirSession,
    scopeSession: ScopeSession,
    private val implicitBodyResolveComputationSession: ImplicitBodyResolveComputationSession,
) : FirTransformerBasedResolveProcessor(session, scopeSession, FirResolvePhase.IMPLICIT_TYPES_BODY_RESOLVE) {
    constructor(session: FirSession, scopeSession: ScopeSession) : this(
        session,
        scopeSession,
        ImplicitBodyResolveComputationSession(
            isConcurrent = session.languageVersionSettings.parallelFrontendThreadsFor(ParallelFrontendStage.IMPLICIT_TYPES) > 1
        ),
    )

    override val transformer: FirImplicitTypeBodyResolveTransformerAdapter =
        FirImplicitTypeBodyResolveTransformerAdapter(session, scopeSession, implicitBodyResolveComputationSession)

    /**
     * The workers of the parallel frontend share the computation session: a declaration with an implicit type is resolved once,
     * by the worker which has come to it first, whether it is a declaration of the file of the worker or a target of a jump.
     */
    override fun createProcessorForWorker(scopeSession: ScopeSession): FirTransformerBasedResolveProcessor =
        FirImplicitTypeBodyResolveProcessor(session, scopeSession, implicitBodyResolveComputationSession)
}

@AdapterForResolveProcessor
class FirImplicitTypeBodyResolveTransformerAdapter(
    session: FirSession,
    scopeSession: ScopeSession,
    private val implicitBodyResolveComputationSession: ImplicitBodyResolveComputationSession = ImplicitBodyResolveComputationSession(),
) : FirTransformer<Any?>() {
    private val returnTypeCalculator = ReturnTypeCalculatorWithJump(scopeSession, implicitBodyResolveComputationSession)

    private val transformer = FirImplicitAwareBodyResolveTransformer(
        session,
        scopeSession,
        implicitBodyResolveComputationSession,
        FirResolvePhase.IMPLICIT_TYPES_BODY_RESOLVE, implicitTypeOnly = true,
        returnTypeCalculator
    )

    override fun <E : FirElement> transformElement(element: E, data: Any?): E {
        return element
    }

    override fun transformFile(file: FirFile, data: Any?): FirFile {
        return withFileAnalysisExceptionWrapping(file) {
            file.transform(transformer, ResolutionMode.ContextIndependent)
        }
    }
}

fun <F : FirClassLikeDeclaration> F.runContractAndBodiesResolutionForLocalClass(
    components: FirAbstractBodyResolveTransformer.BodyResolveTransformerComponents,
    resolutionMode: ResolutionMode,
    localClassesNavigationInfo: LocalClassesNavigationInfo
): F {
    val currentReturnTypeCalculator = components.context.returnTypeCalculator as? ReturnTypeCalculatorWithJump
    val prevDesignation = currentReturnTypeCalculator?.designationMapForLocalClasses ?: emptyMap()

    val [designationMap, targetedClasses] = localClassesNavigationInfo.run {
        (prevDesignation + designationMap) to
                (parentForClass.keys + this@runContractAndBodiesResolutionForLocalClass) + components.context.targetedLocalClasses
    }

    val implicitBodyResolveComputationSession =
        currentReturnTypeCalculator?.implicitBodyResolveComputationSession ?: ImplicitBodyResolveComputationSession()

    val returnTypeCalculator = ReturnTypeCalculatorWithJump(
        components.scopeSession,
        implicitBodyResolveComputationSession,
        designationMap,
        outerTransformer = components.transformer,
        outerBodyResolveContext = components.context,
    )

    return components.context.forLocalClasses(returnTypeCalculator, targetedClasses) {
        runContractResolveForLocalClass(components.session, components.scopeSession, components.context)

        val transformer = FirImplicitAwareBodyResolveTransformer(
            components.session, components.scopeSession,
            implicitBodyResolveComputationSession,
            FirResolvePhase.BODY_RESOLVE,
            implicitTypeOnly = false,
            returnTypeCalculator,
            outerBodyResolveContext = components.context,
        )
        this.transform(transformer, resolutionMode)
    }
}

open class FirImplicitAwareBodyResolveTransformer(
    session: FirSession,
    scopeSession: ScopeSession,
    private val implicitBodyResolveComputationSession: ImplicitBodyResolveComputationSession,
    phase: FirResolvePhase,
    implicitTypeOnly: Boolean,
    returnTypeCalculator: ReturnTypeCalculatorWithJump,
    outerBodyResolveContext: BodyResolveContext? = null,
) : FirBodyResolveTransformer(
    session,
    phase,
    implicitTypeOnly,
    scopeSession,
    returnTypeCalculator,
    outerBodyResolveContext,
) {
    override fun transformForeignAnnotationCall(symbol: FirBasedSymbol<*>, annotationCall: FirAnnotationCall): FirAnnotationCall {
        val outerTransformer = (returnTypeCalculator as ReturnTypeCalculatorWithJump).outerTransformer
        return outerTransformer?.transformForeignAnnotationCall(symbol, annotationCall) ?: annotationCall
    }

    /**
     * This is required to avoid transformations of class annotations
     */
    override fun transformDeclarationContent(
        declaration: FirDeclaration,
        data: ResolutionMode,
    ): FirDeclaration = if (implicitTypeOnly && declaration is FirRegularClass && !declaration.isLocal) {
        declaration.transformDeclarations(this, data)
    } else {
        super.transformDeclarationContent(declaration, data)
    }

    override fun transformNamedFunction(
        namedFunction: FirNamedFunction,
        data: ResolutionMode
    ): FirNamedFunction {
        return computeCachedTransformationResult(namedFunction) {
            super.transformNamedFunction(namedFunction, data)
        }
    }

    override fun transformProperty(property: FirProperty, data: ResolutionMode): FirProperty {
        return computeCachedTransformationResult(property) {
            super.transformProperty(property, data)
        }
    }

    private fun <D : FirCallableDeclaration> computeCachedTransformationResult(
        member: D,
        transform: () -> D
    ): D {
        if (!implicitTypeOnly && member.returnTypeRef is FirResolvedTypeRef) {
            return transform()
        }

        val canHaveDeepImplicitTypeRefs = member is FirProperty && member.backingField?.returnTypeRef is FirResolvedTypeRef == false
        val isConstProperty = member is FirProperty && member.isConst
        if (member.returnTypeRef is FirResolvedTypeRef && !canHaveDeepImplicitTypeRefs && !isConstProperty) return member
        val symbol = member.symbol
        val status = implicitBodyResolveComputationSession.getStatus(symbol)
        if (status is ImplicitBodyResolveComputationStatus.Computed) {
            @Suppress("UNCHECKED_CAST")
            return status.transformedDeclaration as D
        }

        // If somebody has started resolution recursively (from ReturnTypeCalculator), one has to track it's not being computed already.
        // In the concurrent session, the member might be claimed for a jump by this thread or be computed by another thread:
        // `compute` handles both cases.
        require(status is ImplicitBodyResolveComputationStatus.NotComputed || implicitBodyResolveComputationSession.isConcurrent) {
            "Unexpected status in transformCallableMember ($status) for ${member.render()}"
        }

        return implicitBodyResolveComputationSession.compute(symbol, transform)
    }
}

open class ReturnTypeCalculatorWithJump(
    protected val scopeSession: ScopeSession,
    val implicitBodyResolveComputationSession: ImplicitBodyResolveComputationSession,
    val designationMapForLocalClasses: Map<FirCallableDeclaration, List<FirClassLikeDeclaration>> = mapOf(),
    val outerTransformer: FirAbstractBodyResolveTransformerDispatcher? = null,
    val outerBodyResolveContext: BodyResolveContext? = null
) : ReturnTypeCalculator() {
    override val callableCopyTypeCalculator: CallableCopyTypeCalculator = CallableCopyTypeCalculatorWithJump()

    @OptIn(PrivateForInline::class)
    val outerTowerDataContexts: FirRegularTowerDataContexts? = outerBodyResolveContext?.regularTowerDataContexts

    override fun tryCalculateReturnTypeOrNull(declaration: FirCallableDeclaration): FirResolvedTypeRef {
        // Local declarations must be handled by `ReturnTypeCalculatorForFullBodyResolve` to avoid resolution cycles in LL FIR.
        if (declaration.visibility == Visibilities.Local) {
            return ReturnTypeCalculatorForFullBodyResolve.Default.tryCalculateReturnType(declaration)
        }

        if (declaration is FirValueParameter && declaration.returnTypeRef is FirImplicitTypeRef) {
            declaration.replaceReturnTypeRef(
                buildErrorTypeRef {
                    diagnostic = ConeSimpleDiagnostic("Unsupported: implicit VP type")
                }
            )
        }

        if (declaration is FirNamedFunction) {
            // Effectively this logic is redundant now, because all methods of Int have an explicit return type,
            // so explicit call here just to be sure (probably some method from Int will have an implicit type)
            declaration.originalForWrappedIntegerOperator?.let {
                tryCalculateReturnTypeOrNull(it.fir)
            }
        }

        resolvedToContractsIfNecessary(declaration)

        val returnTypeRef = declaration.returnTypeRef
        if (returnTypeRef is FirResolvedTypeRef) return returnTypeRef

        if (declaration is FirSyntheticProperty) {
            return tryCalculateReturnType(declaration.getter.delegate)
        }

        if (declaration.canHaveDeferredReturnTypeCalculation) {
            val resolvedTypeRef = callableCopyTypeCalculator.computeReturnType(declaration)
            requireWithAttachment(
                resolvedTypeRef is FirResolvedTypeRef,
                { "Unexpected return type: ${resolvedTypeRef?.let { it::class.simpleName }}" },
            ) {
                withFirEntry("declaration", declaration)
            }

            return resolvedTypeRef
        }

        return computeReturnTypeRef(declaration)
    }

    private fun resolvedToContractsIfNecessary(declaration: FirCallableDeclaration) {
        when (declaration) {
            is FirProperty if declaration.symbol is FirRegularPropertySymbol -> {
                declaration.getter?.symbol?.calculateContractDescription()
                declaration.setter?.symbol?.calculateContractDescription()
            }

            is FirNamedFunction if declaration.status.visibility != Visibilities.Local -> {
                declaration.symbol.calculateContractDescription()
            }

            else -> {}
        }
    }


    protected fun recursionInImplicitTypeRef(declaration: FirCallableDeclaration): FirErrorTypeRef = buildErrorTypeRef {
        diagnostic = ConeSimpleDiagnostic("Recursive implicit type", DiagnosticKind.RecursionInImplicitTypes)
    }.also {
        // It also might be useful to use an extended cone diagnostic that will store info about loops
        // that are encountered during implicit body resolving.
        implicitBodyResolveComputationSession.calculateAndStoreNonTrivialLoop(declaration.symbol)
    }

    private val FirCallableSymbol<*>.isUnresolvedReplProperty: Boolean
        get() {
            if (this !is FirPropertySymbol) return false

            // Some properties like constants are not moved to the eval (don't have an expression reference),
            // so they should be treated as regular ones
            val expressionReference = fir.replExpressionReference ?: return false

            return expressionReference.expressionRef.value.takeUnless { it is FirLazyExpression }?.hasResolvedType != true
        }

    private fun computeReturnTypeRef(declaration: FirCallableDeclaration): FirResolvedTypeRef {
        val symbolForStatus = when {
            declaration is FirBackingField -> declaration.propertySymbol
            else -> declaration.symbol
        }

        val computedReturnType = when (val status = implicitBodyResolveComputationSession.getStatusToJump(symbolForStatus)) {
            is ImplicitBodyResolveComputationStatus.Computed -> status.resolvedTypeRef
            is ImplicitBodyResolveComputationStatus.Computing -> recursionInImplicitTypeRef(declaration)
            // REPL properties cannot be resolved directly, the eval function must be resolved first.
            // TODO(KT-84153): reconsider what error is reported here.
            else if symbolForStatus.isUnresolvedReplProperty -> recursionInImplicitTypeRef(declaration)
            else -> null
        }

        (computedReturnType ?: declaration.returnTypeRef as? FirResolvedTypeRef)?.let { return it }
        val symbol = declaration.symbol
        require(!symbol.isCopyCreatedInScope) {
            "callableCopySubstitution was not calculated for callable copy: " +
                    "$symbol with origin ${declaration.origin} and return type ${declaration.returnTypeRef}"
        }

        val resolvedTypeRef = implicitBodyResolveComputationSession.withClaimForJump(symbolForStatus) { isClaimed ->
            // The symbol might be claimed by another thread after its status was requested: then the type is requested once more.
            if (!isClaimed) return computeReturnTypeRef(declaration)
            resolveDeclaration(symbolForStatus.fir)
        }

        // The resolved type is not always written into the declaration, e.g., in the case of a resolution cycle in LL FIR
        return declaration.returnTypeRef as? FirResolvedTypeRef ?: resolvedTypeRef
    }

    @OptIn(PrivateForInline::class)
    protected open fun resolveDeclaration(declaration: FirCallableDeclaration): FirResolvedTypeRef {
        // To properly transform and resolve declaration's type, we need to use its module's session
        val session = declaration.moduleData.session
        val symbol = declaration.symbol

        val [designation, outerBodyResolveContext] = if (declaration in designationMapForLocalClasses) {
            designationMapForLocalClasses.getValue(declaration) to outerBodyResolveContext
        } else {
            (outerTransformer?.returnTypeCalculator as? ReturnTypeCalculatorWithJump)?.resolveDeclaration(declaration)?.let {
                return it
            }

            val provider = session.firProvider
            val file = provider.getFirCallableContainerFile(symbol)
            val script = file?.declarations?.firstIsInstanceOrNull<FirScript>()
            val replSnippet = file?.declarations?.firstIsInstanceOrNull<FirReplSnippet>()

            val containingClassLookupTag = symbol.containingClassLookupTag()
            val outerClasses = generateSequence(containingClassLookupTag) { lookupTag ->
                lookupTag.toSymbol(session)?.getContainingClassLookupTag()
            }.mapTo(mutableListOf()) { it.toSymbol(session)?.fir }

            if (file == null || outerClasses.any { it == null }) {
                return buildErrorTypeRef {
                    diagnostic = ConeSimpleDiagnostic(
                        "Cannot calculate return type (local class/object?)",
                        DiagnosticKind.InferenceError
                    )
                }
            }
            // The snippet class is transformed by `transformReplSnippet` itself, within the snippet's tower data context.
            val designationClasses = outerClasses.filterNotNull().asReversed().filter { it != replSnippet?.snippetClass }
            (listOfNotNull(file, script, replSnippet) + designationClasses) to null
        }

        val previousTowerDataContexts = outerBodyResolveContext?.regularTowerDataContexts
        outerBodyResolveContext?.regularTowerDataContexts = outerTowerDataContexts!!

        val transformer = FirDesignatedBodyResolveTransformerForReturnTypeCalculator(
            (designation.drop(1) + declaration).iterator(),
            session,
            scopeSession,
            implicitBodyResolveComputationSession,
            this,
            outerBodyResolveContext
        )

        designation.first().transform<FirElement, ResolutionMode>(transformer, ResolutionMode.ContextDependent)

        val transformedDeclaration = transformer.lastResult as? FirCallableDeclaration
            ?: error("Unexpected lastResult: ${transformer.lastResult?.render()}")

        val newReturnTypeRef = transformedDeclaration.returnTypeRef
        require(newReturnTypeRef is FirResolvedTypeRef) { transformedDeclaration.render() }
        if (previousTowerDataContexts != null) {
            outerBodyResolveContext.regularTowerDataContexts = previousTowerDataContexts
        }
        return newReturnTypeRef
    }

    private inner class CallableCopyTypeCalculatorWithJump : CallableCopyTypeCalculator.DeferredCallableCopyTypeCalculator() {
        // The computation might wait for another thread, which is not allowed while a monitor is held:
        // the other thread might need the type of the same callable copy.
        override val computesUnderLock: Boolean
            get() = !implicitBodyResolveComputationSession.isConcurrent

        override fun FirCallableDeclaration.getResolvedTypeRef(): FirResolvedTypeRef {
            return this@ReturnTypeCalculatorWithJump.computeReturnTypeRef(this)
        }
    }
}

open class FirDesignatedBodyResolveTransformerForReturnTypeCalculator(
    private val designation: Iterator<FirElement>,
    session: FirSession,
    scopeSession: ScopeSession,
    implicitBodyResolveComputationSession: ImplicitBodyResolveComputationSession,
    returnTypeCalculator: ReturnTypeCalculatorWithJump,
    outerBodyResolveContext: BodyResolveContext? = null
) : FirImplicitAwareBodyResolveTransformer(
    session,
    scopeSession,
    implicitBodyResolveComputationSession,
    FirResolvePhase.IMPLICIT_TYPES_BODY_RESOLVE,
    implicitTypeOnly = true,
    returnTypeCalculator,
    outerBodyResolveContext
) {
    var lastResult: FirElement? = null

    override fun transformDeclarationContent(declaration: FirDeclaration, data: ResolutionMode): FirDeclaration {
        if (designation.hasNext()) {
            val result = designation.next().transform<FirDeclaration, ResolutionMode>(this, data)
            if (!designation.hasNext() && lastResult == null) {
                lastResult = result
            }
            return declaration
        }

        return super.transformDeclarationContent(declaration, data)
    }
}

/**
 * @param isConcurrent whether the session is shared by the workers of the parallel frontend. In such a session, a declaration
 * is still computed once: a thread claims the declaration, and the other threads, which need its type, wait for the owner.
 * If the owner waits for the waiting thread itself, directly or through the other threads, it is a recursion, as in one thread.
 */
open class ImplicitBodyResolveComputationSession(val isConcurrent: Boolean = false) {
    private val implicitBodyResolveStatusMap: MutableMap<FirCallableSymbol<*>, ImplicitBodyResolveComputationStatus> =
        if (isConcurrent) ConcurrentHashMap() else hashMapOf()

    private val sequentialComputingSymbolsStack: MutableList<FirCallableSymbol<*>> = mutableListOf()
    private val computingSymbolsStacksOfThreads = ConcurrentHashMap<Thread, MutableList<FirCallableSymbol<*>>>()

    /** The symbols, which are being computed by the current thread. */
    private val computingSymbolsStack: MutableList<FirCallableSymbol<*>>
        get() = when {
            isConcurrent -> computingSymbolsStacksOfThreads.computeIfAbsent(Thread.currentThread()) { mutableListOf() }
            else -> sequentialComputingSymbolsStack
        }

    /**
     * A thread is mapped to the computation it waits for. The computation, and not its owner, is stored on purpose:
     * a waiting thread removes its entry some time after the computation is finished, and the owner is already busy
     * with another declaration by that moment. Such an entry must not be taken for a wait for the owner.
     */
    private val computationsAwaitedByThreads = ConcurrentHashMap<Thread, ImplicitBodyResolveComputationStatus.Computing>()

    /**
     * Stores all symbols that belong to a loop of length > 1
     */
    private val nonTrivialLoops: MutableSet<FirCallableSymbol<*>> = if (isConcurrent) ConcurrentHashMap.newKeySet() else mutableSetOf()

    internal fun getStatus(symbol: FirCallableSymbol<*>): ImplicitBodyResolveComputationStatus {
        if (symbol is FirSyntheticPropertySymbol) {
            val fir = symbol.fir
            if (fir is FirSyntheticProperty) {
                return getStatus(fir.getter.delegate.symbol)
            }
        }
        return implicitBodyResolveStatusMap[symbol] ?: ImplicitBodyResolveComputationStatus.NotComputed
    }

    /**
     * The status for a thread, which is going to jump to the declaration of [symbol] if it is not computed.
     *
     * If the declaration is being computed by another thread, waits for the result. [ImplicitBodyResolveComputationStatus.Computing]
     * is returned only for a recursion: the declaration is being computed by the current thread, or by a thread which waits for it.
     */
    internal fun getStatusToJump(symbol: FirCallableSymbol<*>): ImplicitBodyResolveComputationStatus {
        while (true) {
            val status = getStatus(symbol)
            if (status !is ImplicitBodyResolveComputationStatus.Computing || status.isOwnedByCurrentThread) return status
            if (!awaitUnlessOwnerWaitsForCurrentThread(status)) return status
        }
    }

    /**
     * Claims the declaration of [symbol] for the current thread before the jump to it, so that no other thread starts to compute it.
     * The claim is turned into the computation by [compute], which is called at the end of the jump.
     *
     * [jump] gets `false` if the declaration is claimed or computed by another thread already.
     */
    internal inline fun <R> withClaimForJump(symbol: FirCallableSymbol<*>, jump: (isClaimed: Boolean) -> R): R {
        if (!isConcurrent) return jump(true)
        val claim = ImplicitBodyResolveComputationStatus.Computing(Thread.currentThread(), isClaimForJump = true)
        if (implicitBodyResolveStatusMap.putIfAbsent(symbol, claim) != null) return jump(false)
        try {
            return jump(true)
        } finally {
            // The jump might end before the declaration is reached or fail with an exception.
            implicitBodyResolveStatusMap.remove(symbol, claim)
            claim.finish()
        }
    }

    /**
     * @return `false` if the wait would be a deadlock: the owner of [status] waits for the current thread
     */
    private fun awaitUnlessOwnerWaitsForCurrentThread(status: ImplicitBodyResolveComputationStatus.Computing): Boolean {
        val currentThread = Thread.currentThread()
        // The entry is published before the check, so the thread, which closes a cycle, always sees the whole cycle.
        computationsAwaitedByThreads[currentThread] = status
        try {
            var awaited: ImplicitBodyResolveComputationStatus.Computing? = status
            while (awaited != null && !awaited.isFinished) {
                val owner = awaited.owner!!
                if (owner === currentThread) return false
                awaited = computationsAwaitedByThreads[owner]
            }
            status.await()
            return true
        } finally {
            computationsAwaitedByThreads.remove(currentThread)
        }
    }

    protected open fun <D : FirCallableDeclaration> executeTransformation(symbol: FirCallableSymbol<*>, transformation: () -> D): D {
        return transformation()
    }

    internal fun <D : FirCallableDeclaration> compute(symbol: FirCallableSymbol<*>, transformation: () -> D): D {
        if (!isConcurrent) {
            startComputing(symbol)
            val result = executeTransformation(symbol, transformation)
            storeResult(symbol, result)
            return result
        }

        val ownStatus = ImplicitBodyResolveComputationStatus.Computing(Thread.currentThread(), isClaimForJump = false)
        var status: ImplicitBodyResolveComputationStatus.Computing
        while (true) {
            when (val existingStatus = implicitBodyResolveStatusMap.putIfAbsent(symbol, ownStatus)) {
                null -> {
                    status = ownStatus
                    break
                }
                is ImplicitBodyResolveComputationStatus.Computed -> {
                    @Suppress("UNCHECKED_CAST")
                    return existingStatus.transformedDeclaration as D
                }
                is ImplicitBodyResolveComputationStatus.Computing -> {
                    if (existingStatus.isOwnedByCurrentThread) {
                        check(existingStatus.isClaimForJump) { "Unexpected status in compute for $symbol: $existingStatus" }
                        existingStatus.isClaimForJump = false
                        status = existingStatus
                        break
                    }
                    // A thread comes here either from the traversal of its file, when it computes nothing, or from a jump
                    // to a declaration it has claimed. So no thread is able to wait for it.
                    check(awaitUnlessOwnerWaitsForCurrentThread(existingStatus)) { "Unexpected cycle between the threads for $symbol" }
                }
                ImplicitBodyResolveComputationStatus.NotComputed -> error("Unexpected status in compute for $symbol")
            }
        }

        computingSymbolsStack.add(symbol)
        try {
            val result = executeTransformation(symbol, transformation)
            val returnTypeRef = result.returnTypeRef
            require(returnTypeRef is FirResolvedTypeRef) {
                "Not FirResolvedTypeRef (${result.returnTypeRef.render()}) in storeResult for: ${symbol.fir.render()}"
            }
            implicitBodyResolveStatusMap[symbol] = ImplicitBodyResolveComputationStatus.Computed(returnTypeRef, result)
            return result
        } catch (e: Throwable) {
            implicitBodyResolveStatusMap.remove(symbol, status)
            throw e
        } finally {
            computingSymbolsStack.removeLast()
            status.finish()
        }
    }

    private fun startComputing(symbol: FirCallableSymbol<*>) {
        require(implicitBodyResolveStatusMap[symbol] == null) {
            "Unexpected static in startComputing for $symbol: ${implicitBodyResolveStatusMap[symbol]}"
        }

        implicitBodyResolveStatusMap[symbol] = ImplicitBodyResolveComputationStatus.Computing.Sequential
        computingSymbolsStack.add(symbol)
    }

    private fun storeResult(
        symbol: FirCallableSymbol<*>,
        transformedDeclaration: FirCallableDeclaration
    ) {
        require(implicitBodyResolveStatusMap[symbol] is ImplicitBodyResolveComputationStatus.Computing) {
            "Unexpected static in storeResult for $symbol: ${implicitBodyResolveStatusMap[symbol]}"
        }

        val returnTypeRef = transformedDeclaration.returnTypeRef
        require(returnTypeRef is FirResolvedTypeRef) {
            "Not FirResolvedTypeRef (${transformedDeclaration.returnTypeRef.render()}) in storeResult for: ${symbol.fir.render()}"
        }

        computingSymbolsStack.removeLast()
        implicitBodyResolveStatusMap[symbol] = ImplicitBodyResolveComputationStatus.Computed(returnTypeRef, transformedDeclaration)
    }

    /**
     * Calculates a loop that the declaration of [symbol] forms with other ones and stores it if only it's not trivial (of length > 1)
     */
    fun calculateAndStoreNonTrivialLoop(symbol: FirCallableSymbol<*>) {
        val loopTail = computingSymbolsStack.takeLastWhile { it != symbol }.takeIf { it.isNotEmpty() } ?: return

        nonTrivialLoops.addAll(buildSet {
            add(symbol)
            addAll(loopTail)
        })
    }

    /**
     * Returns `true` if only ths [symbol] belongs to a nontrivial loop of length > 1
     */
    fun belongToSomeNonTrivialLoop(symbol: FirCallableSymbol<*>): Boolean {
        return nonTrivialLoops.contains(symbol)
    }
}

internal sealed class ImplicitBodyResolveComputationStatus {
    object NotComputed : ImplicitBodyResolveComputationStatus()

    /**
     * @param owner the thread which computes the declaration; `null` in a session which is not concurrent
     * @param isClaimForJump whether the owner has only claimed the declaration and is on its way to it
     */
    class Computing(val owner: Thread?, var isClaimForJump: Boolean) : ImplicitBodyResolveComputationStatus() {
        private val finished: CountDownLatch? = owner?.let { CountDownLatch(1) }

        val isOwnedByCurrentThread: Boolean
            get() = owner == null || owner === Thread.currentThread()

        /** Is called by the owner when the declaration is computed or the computation is given up. */
        fun finish() {
            finished?.countDown()
        }

        fun await() {
            finished?.await()
        }

        val isFinished: Boolean
            get() = finished?.count == 0L

        companion object {
            val Sequential: Computing = Computing(owner = null, isClaimForJump = false)
        }
    }

    class Computed(
        val resolvedTypeRef: FirResolvedTypeRef,
        val transformedDeclaration: FirCallableDeclaration
    ) : ImplicitBodyResolveComputationStatus()
}
