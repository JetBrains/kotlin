/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.calls.candidate

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.expressions.builder.buildArgumentList
import org.jetbrains.kotlin.fir.expressions.impl.FirResolvedArgumentList
import org.jetbrains.kotlin.fir.resolve.CallableReferenceLhsAsType
import org.jetbrains.kotlin.fir.resolve.ResolutionMode
import org.jetbrains.kotlin.fir.resolve.calls.AbstractCallInfo
import org.jetbrains.kotlin.fir.resolve.calls.ConeResolutionAtom
import org.jetbrains.kotlin.fir.resolve.calls.ConeResolutionAtom.Companion.createRawAtom
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.FirTypeProjection
import org.jetbrains.kotlin.name.Name

enum class ImplicitInvokeMode {
    // Supposed to be the most regular situation: we're just resolving to simple functions or properties
    None,

    // For `f(..)`, we've found some property named `f` and looking to resolve `f.invoke(..)` without any additional magic
    Regular,

    // For `f()`, we've found some property named `f` which types with a function type with extension receiver.
    // Also, we've found a receiver candidate (implicit or explicit), and now we're going to resolve the `invoke` call with
    // the receiver bound as a first argument `f.invoke(receiver,...)`
    ReceiverAsArgument,
}

open class CallInfo(
    final override val callSite: FirElement,
    val callKind: CallKind,
    override val name: Name,

    override val explicitReceiver: FirExpression?,
    override val argumentList: FirArgumentList,
    val isUsedAsGetClassReceiver: Boolean,

    val typeArguments: List<FirTypeProjection>,
    val session: FirSession,
    override val containingFile: FirFile,
    override val containingDeclarations: List<FirDeclaration>,

    val candidateForCommonInvokeReceiver: Candidate? = null,

    val resolutionMode: ResolutionMode,
    val origin: FirFunctionCallOrigin = FirFunctionCallOrigin.Regular,
    val implicitInvokeMode: ImplicitInvokeMode,

    val containingCandidateForCollectionLiteral: Candidate? = null,
    val isImplicitInvokeReceiver: Boolean = false,
) : AbstractCallInfo() {
    // non-trivial means that it is resolved with expected type / in dependent mode where
    // we don't fallback right away
    val isNonTrivialCollectionLiteralCall: Boolean
        get() = containingCandidateForCollectionLiteral != null

    override val isImplicitInvoke: Boolean
        get() = implicitInvokeMode != ImplicitInvokeMode.None

    /**
     * If [argumentList] is a [FirResolvedArgumentList],
     * returns the [FirArgumentList.arguments] of the [FirResolvedArgumentList.originalArgumentList].
     * This means the result still contains [FirNamedArgumentExpression]s that are removed from the
     * [FirResolvedArgumentList] during completion.
     *
     * This is important for Analysis API because it will trigger resolution on already resolved expressions,
     * and we wouldn't otherwise have access to named arguments.
     *
     * @see org.jetbrains.kotlin.fir.resolve.calls.FirCallResolver.collectAllCandidates
     */
    val arguments: List<FirExpression>
        get() = (argumentList as? FirResolvedArgumentList)?.originalArgumentList?.arguments ?: argumentList.arguments
    val argumentAtoms: List<ConeResolutionAtom> = arguments.let { expressions ->
        if (expressions.isEmpty()) emptyList() else expressions.map { createRawAtom(it) }
    }

    fun asImplicitInvokeReceiver(): CallInfo =
        copy(
            callKind = CallKind.VariableAccess,
            typeArguments = emptyList(),
            argumentList = FirEmptyArgumentList,
            isImplicitInvokeReceiver = true
        )

    fun replaceExplicitReceiver(explicitReceiver: FirExpression?): CallInfo =
        copy(explicitReceiver = explicitReceiver)

    fun withReceiverAsArgument(receiverExpression: FirExpression): CallInfo =
        copy(
            argumentList = buildArgumentList {
                arguments += receiverExpression
                arguments += argumentList.arguments
            },
            implicitInvokeMode = ImplicitInvokeMode.ReceiverAsArgument
        )

    open fun copy(
        callKind: CallKind = this.callKind,
        typeArguments: List<FirTypeProjection> = this.typeArguments,
        argumentList: FirArgumentList = this.argumentList,
        explicitReceiver: FirExpression? = this.explicitReceiver,
        name: Name = this.name,
        implicitInvokeMode: ImplicitInvokeMode = this.implicitInvokeMode,
        candidateForCommonInvokeReceiver: Candidate? = this.candidateForCommonInvokeReceiver,
        containingCandidateForCollectionLiteral: Candidate? = this.containingCandidateForCollectionLiteral,
        isImplicitInvokeReceiver: Boolean = this.isImplicitInvokeReceiver,
    ): CallInfo = CallInfo(
        callSite, callKind, name, explicitReceiver, argumentList,
        isUsedAsGetClassReceiver, typeArguments,
        session, containingFile, containingDeclarations,
        candidateForCommonInvokeReceiver, resolutionMode, origin, implicitInvokeMode,
        containingCandidateForCollectionLiteral,
        isImplicitInvokeReceiver,
    )
}

class CallableReferenceInfo(
    callSite: FirElement,
    name: Name,
    explicitReceiver: FirExpression?,
    session: FirSession,
    containingFile: FirFile,
    containingDeclarations: List<FirDeclaration>,

    val expectedType: ConeKotlinType?,
    val lhsAsType: CallableReferenceLhsAsType?,
    val hasSyntheticOuterCall: Boolean,

    origin: FirFunctionCallOrigin = FirFunctionCallOrigin.Regular,
    callKind: CallKind = CallKind.CallableReference
) : CallInfo(
    callSite, callKind, name, explicitReceiver, FirEmptyArgumentList,
    isUsedAsGetClassReceiver = false, typeArguments = emptyList(),
    session, containingFile, containingDeclarations,
    candidateForCommonInvokeReceiver = null, resolutionMode = ResolutionMode.ContextIndependent, origin,
    implicitInvokeMode = ImplicitInvokeMode.None,
    containingCandidateForCollectionLiteral = null,
) {
    override fun copy(
        callKind: CallKind,
        typeArguments: List<FirTypeProjection>,
        argumentList: FirArgumentList,
        explicitReceiver: FirExpression?,
        name: Name,
        implicitInvokeMode: ImplicitInvokeMode,
        candidateForCommonInvokeReceiver: Candidate?,
        containingCandidateForCollectionLiteral: Candidate?,
        isImplicitInvokeReceiver: Boolean,
    ): CallableReferenceInfo {
        require(!isImplicitInvokeReceiver) { "CallableReferenceInfo cannot be an implicit invoke receiver" }

        return CallableReferenceInfo(
            callSite, name, explicitReceiver,
            session, containingFile, containingDeclarations,
            expectedType, lhsAsType, hasSyntheticOuterCall, origin, callKind
        )
    }
}
