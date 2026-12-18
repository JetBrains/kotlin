/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.symbols

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.impl.base.util.withPsiEntry
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.getResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.LLFirResolvableModuleSession
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.LLFirSession
import org.jetbrains.kotlin.analysis.low.level.api.fir.symbols.id.checkDeclarationSymbolIdRestoration
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.findCompiledFirSymbol
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.findSourceNonLocalFirSymbol
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.nonLocalContainerForFirLookup
import org.jetbrains.kotlin.fir.declarations.FirCallableDeclaration
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.utils.exceptions.checkWithAttachment
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment

/**
 * Whether [restoreSymbol] can restore the symbol of a declaration with this [PsiElement] as its source.
 *
 * The supported PSI elements must be kept in sync with the cases handled by [restoreSymbol]. [checkDeclarationSymbolIdRestoration]
 * partially covers this in tests.
 */
internal val PsiElement.isSymbolRestorationSupported: Boolean
    get() = when (this) {
        is KtDeclaration, is KtFile -> true
        is KtTypeReference -> isReceiverTypeReference

        // TODO KT-87715: Support `PsiClass` and Java members so that we can restore Java symbols.
        else -> false
    }

/**
 * Restores the symbol of the declaration with the given [psi] element as its source, in exactly this session.
 *
 * The restored symbol is not additionally resolved, but it might be in any [FirResolvePhase].
 *
 * The session must be valid: when a session is invalidated, all objects which might reference its symbols should be invalidated as well,
 * so restoring a symbol in an invalidated session indicates a bug.
 *
 * The [psi] element must be in the content scope of the session's [ktModule]. This is not checked by the function for performance reasons
 * and should be ensured at the call site.
 *
 * In contrast to [LLResolutionFacade.resolveToFirSymbol], [restoreSymbol] has two advantages:
 *
 * - **Specificity:** The restored symbol always belongs to this session. This is ideal for symbol IDs, which are bound to specific
 *   sessions. Without this guarantee, in case of inconsistent state or duplicate sessions, a symbol ID might restore into the wrong session
 *   without any notice.
 * - **Performance:** The function operates on an already known session, so it does not need to retrieve the module first. This avoids
 *   costly module lookup.
 *
 * The handled PSI elements must be kept in sync with [isSymbolRestorationSupported].
 */
internal fun LLFirSession.restoreSymbol(psi: PsiElement): FirBasedSymbol<*> {
    checkWithAttachment(isValid, { "Cannot restore a symbol in an invalidated session." }) {
        withPsiEntry("psi", psi, this@restoreSymbol.ktModule)
        withEntry("session", this@restoreSymbol.toString())
    }

    return when (psi) {
        is KtFile -> resolvableSession(psi).moduleComponents.firFileBuilder.buildRawFirFileWithCaching(psi).symbol
        is KtDeclaration -> restoreDeclarationSymbol(psi)
        is KtTypeReference if psi.isReceiverTypeReference -> restoreReceiverParameterSymbol(psi, psi.parent as KtCallableDeclaration)
        else -> restorationError("Restoring a symbol is not supported for this PSI element.", psi)
    }
}

private fun LLFirSession.restoreDeclarationSymbol(declaration: KtDeclaration): FirBasedSymbol<*> {
    // Restoration has to find the symbol in the same way as the session originally created it. `LLResolutionFacade.resolveToFirSymbol`
    // decides by the module's resolution strategy, which depends on the use-site module. The session already reflects this decision: a
    // resolvable session builds raw FIR from its files, even from compiled files when a binary library is the use-site module, while a
    // binary session deserializes the symbols of compiled declarations. So we decide by the session and not by the file.
    //
    // Binary sessions don't create source-based symbol IDs yet (KT-87714), so they currently don't restore any symbols.
    if (this !is LLFirResolvableModuleSession) {
        return findCompiledFirSymbol(declaration)
    }

    if (declaration.nonLocalContainerForFirLookup(moduleComponents.nonLocalContainerCache) == declaration) {
        return findSourceNonLocalFirSymbol(declaration)
    }

    // Local declarations require body resolution of their non-local container, which is only available through the resolution facade.
    val symbol = ktModule.getResolutionFacade(ktModule.project).resolveToFirSymbol(declaration, FirResolvePhase.RAW_FIR)
    checkWithAttachment(
        symbol.moduleData.session == this,
        { "The restored symbol of a local declaration belongs to a different session." },
    ) {
        withPsiEntry("declaration", declaration, this@restoreDeclarationSymbol.ktModule)
        withEntry("session", this@restoreDeclarationSymbol.toString())
        withEntry("symbolSession", symbol.moduleData.session.toString())
    }
    return symbol
}

private fun LLFirSession.restoreReceiverParameterSymbol(
    receiverTypeReference: KtTypeReference,
    owner: KtCallableDeclaration,
): FirBasedSymbol<*> {
    val ownerFir = restoreDeclarationSymbol(owner).fir as? FirCallableDeclaration
    return ownerFir?.receiverParameter?.symbol
        ?: restorationError("The owner of a receiver type reference has no receiver parameter.", receiverTypeReference)
}

private fun LLFirSession.resolvableSession(psi: PsiElement): LLFirResolvableModuleSession =
    this as? LLFirResolvableModuleSession ?: restorationError("Restoring a source symbol requires a resolvable session.", psi)

private fun LLFirSession.restorationError(message: String, psi: PsiElement): Nothing {
    errorWithAttachment(message) {
        withPsiEntry("psi", psi, this@restorationError.ktModule)
        withEntry("session", this@restorationError.toString())
    }
}

private val KtTypeReference.isReceiverTypeReference: Boolean
    get() = (parent as? KtCallableDeclaration)?.receiverTypeReference == this
