/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.lazy.resolve

import org.jetbrains.kotlin.analysis.low.level.api.fir.api.targets.partialBodyAnalysisState
import org.jetbrains.kotlin.analysis.low.level.api.fir.transformers.unwrapSymbolToPostpone
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.body
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirElementWithResolveState
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.expressions.FirAnnotationCall
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirScriptSymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid

internal object LLFirPhaseUpdater {
    fun updateDeclarationContent(target: FirElementWithResolveState, newPhase: FirResolvePhase) {
        updatePhaseForNonLocals(target, newPhase, isTargetDeclaration = true)

        if (newPhase == FirResolvePhase.ANNOTATION_ARGUMENTS && target is FirDeclaration) {
            // Local elements inside annotation arguments (e.g., lambdas in invalid code) are fully resolved on this phase
            target.accept(AnnotationArgumentsPhaseUpdatingVisitor, target.symbol)
        }

        if (newPhase == FirResolvePhase.BODY_RESOLVE) {
            updateDeclarationSignatureBody(target)

            when (target) {
                is FirVariable -> {
                    target.initializer?.accept(LocalElementPhaseUpdatingTransformer)
                    target.delegate?.accept(LocalElementPhaseUpdatingTransformer)
                    target.getter?.let(::updateFunctionBody)
                    target.setter?.let(::updateFunctionBody)
                    target.backingField?.initializer?.accept(LocalElementPhaseUpdatingTransformer)
                }

                is FirFunction -> {
                    if (!target.isBodyUpdatedByPartialAnalysis) {
                        updateFunctionBody(target)
                    }
                }

                is FirAnonymousInitializer -> {
                    if (!target.isBodyUpdatedByPartialAnalysis) {
                        target.body?.accept(LocalElementPhaseUpdatingTransformer)
                    }
                }

                is FirCodeFragment -> target.block.accept(LocalElementPhaseUpdatingTransformer)
                is FirDanglingModifierList -> target.acceptChildren(LocalElementPhaseUpdatingTransformer)
            }
        }
    }

    /**
     * Updates the state of the [target] declaration with a partially analyzed body.
     */
    fun updatePartiallyAnalyzedDeclarationContent(target: FirDeclaration, updateSignatureBody: Boolean, statementRange: IntRange) {
        if (updateSignatureBody) {
            updateDeclarationSignatureBody(target)
        }

        if (!statementRange.isEmpty()) {
            val statements = target.body?.statements.orEmpty()
            require(statements.size > statementRange.last)

            val statementsToUpdate = statements.subList(statementRange.first, statementRange.last + 1)
            statementsToUpdate.forEach { it.accept(LocalElementPhaseUpdatingTransformer) }
        }
    }

    /**
     * Whether the body was completed by partial body analysis.
     * Then all its content is already updated by [updatePartiallyAnalyzedDeclarationContent], step by step.
     */
    private val FirDeclaration.isBodyUpdatedByPartialAnalysis: Boolean
        get() = partialBodyAnalysisState?.isFullyAnalyzed == true

    private fun updateDeclarationSignatureBody(target: FirElementWithResolveState) {
        when (target) {
            is FirConstructor -> {
                target.delegatedConstructor?.accept(LocalElementPhaseUpdatingTransformer)
                updateFunctionSignatureBody(target)
            }

            is FirFunction -> {
                updateFunctionSignatureBody(target)
            }

            is FirVariable -> {
                target.getter?.let(::updateFunctionSignatureBody)
                target.setter?.let(::updateFunctionSignatureBody)
            }
        }
    }

    private fun updateFunctionBody(target: FirFunction) {
        target.body?.accept(LocalElementPhaseUpdatingTransformer)
    }

    private fun updateFunctionSignatureBody(target: FirFunction) {
        target.valueParameters.forEach { it.defaultValue?.accept(LocalElementPhaseUpdatingTransformer) }
    }

    private fun updatePhaseForNonLocals(element: FirElementWithResolveState, newPhase: FirResolvePhase, isTargetDeclaration: Boolean) {
        if (element.resolvePhase >= newPhase) return
        if (!isTargetDeclaration) {
            // phase update for target declaration happens as a declaration publication event after resolve is finished
            @OptIn(ResolveStateAccess::class)
            element.resolveState = newPhase.asResolveState()
        }

        if (element is FirTypeParameterRefsOwner) {
            element.typeParameters.forEach { typeParameter ->
                // if it is not a type parameter of outer declaration
                if (typeParameter is FirTypeParameter) {
                    updatePhaseForNonLocals(typeParameter, newPhase, isTargetDeclaration = false)
                }
            }
        }

        when (element) {
            is FirScript -> {
                element.receivers.forEach { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
            }
            is FirFunction -> {
                element.valueParameters.forEach { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
                element.receiverParameter?.let { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
                element.contextParameters.forEach { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
            }
            is FirProperty -> {
                element.getter?.let { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
                element.setter?.let { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
                element.backingField?.let { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
                element.receiverParameter?.let { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
                element.contextParameters.forEach { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
            }
            is FirDanglingModifierList -> {
                element.contextParameters.forEach { updatePhaseForNonLocals(it, newPhase, isTargetDeclaration = false) }
            }
            else -> {}
        }
    }
}

/**
 * Updates local elements inside annotations owned by the target declaration, whose symbol is passed as `data`.
 *
 * Foreign annotations (e.g., type annotations from an implicit return type) are skipped, as their owners update them
 * under their own locks.
 * The owner is determined in the same way as for [postponed symbols][org.jetbrains.kotlin.analysis.low.level.api.fir.transformers.postponedSymbolsForAnnotationResolution].
 */
private object AnnotationArgumentsPhaseUpdatingVisitor : NonLocalAnnotationVisitor<FirBasedSymbol<*>>() {
    override fun processAnnotation(annotation: FirAnnotation, data: FirBasedSymbol<*>) {
        if (annotation !is FirAnnotationCall || !annotation.isOwnedBy(data)) return

        annotation.acceptChildren(LocalElementPhaseUpdatingTransformer)
    }

    private fun FirAnnotationCall.isOwnedBy(symbol: FirBasedSymbol<*>): Boolean {
        val owner = containingDeclarationSymbol.unwrapSymbolToPostpone()
        if (owner == symbol) return true

        // Annotations of a script top-level destructuring declaration are created with the script as their owner
        return symbol.origin == FirDeclarationOrigin.Synthetic.DestructuringDeclarationContainer && owner is FirScriptSymbol
    }
}

private object LocalElementPhaseUpdatingTransformer : FirVisitorVoid() {
    override fun visitElement(element: FirElement) {
        if (element is FirElementWithResolveState) {
            @OptIn(ResolveStateAccess::class)
            element.resolveState = FirResolvePhase.BODY_RESOLVE.asResolveState()
        }

        element.acceptChildren(this)
    }
}
