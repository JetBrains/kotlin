/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.api

import com.intellij.openapi.project.Project
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLResolutionFacadeService
import org.jetbrains.kotlin.analysis.low.level.api.fir.symbolProviders.LLModuleWithDependenciesSymbolProvider
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.extensions.FirSwitchableExtensionDeclarationsSymbolProvider
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile

/**
 * Returns [LLResolutionFacade] which corresponds to containing module
 */
@KaImplementationDetail
fun KaModule.getResolutionFacade(project: Project): LLResolutionFacade =
    LLResolutionFacadeService.getInstance(project).getResolutionFacade(this)

/**
 * Resolves this [KtDeclaration] to a [FirBasedSymbol].
 *
 * The underlying [FirDeclaration][org.jetbrains.kotlin.fir.declarations.FirDeclaration] will be resolved at least to [phase].
 */
@KaImplementationDetail
fun KtDeclaration.resolveToFirSymbol(
    resolutionFacade: LLResolutionFacade,
    phase: FirResolvePhase = FirResolvePhase.RAW_FIR,
): FirBasedSymbol<*> {
    return resolutionFacade.resolveToFirSymbol(this, phase)
}

/**
 * Resolves this [KtDeclaration] to a [FirBasedSymbol]. If the resulting [FirBasedSymbol] is not subtype of [S],
 * [InvalidFirElementTypeException] is thrown.
 *
 * The underlying [FirDeclaration][org.jetbrains.kotlin.fir.declarations.FirDeclaration] will be resolved at least to [phase].
 */
@KaImplementationDetail
@Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")
inline fun <reified S : FirBasedSymbol<*>> KtDeclaration.resolveToFirSymbolOfType(
    resolutionFacade: LLResolutionFacade,
    phase: FirResolvePhase = FirResolvePhase.RAW_FIR,
): @kotlin.internal.NoInfer S {
    val symbol = resolveToFirSymbol(resolutionFacade, phase)
    if (symbol !is S) {
        throwUnexpectedFirElementError(symbol, this, S::class)
    }
    return symbol
}

/**
 * Resolves this [KtDeclaration] to a [FirBasedSymbol]. If the resulting [FirBasedSymbol] is not subtype of [S], returns `null`.
 *
 * The underlying [FirDeclaration][org.jetbrains.kotlin.fir.declarations.FirDeclaration] will be resolved at least to [phase].
 */
@KaImplementationDetail
@Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")
inline fun <reified S : FirBasedSymbol<*>> KtDeclaration.resolveToFirSymbolOfTypeSafe(
    resolutionFacade: LLResolutionFacade,
    phase: FirResolvePhase = FirResolvePhase.RAW_FIR,
): @kotlin.internal.NoInfer S? {
    return resolveToFirSymbol(resolutionFacade, phase) as? S
}

/**
 * Resolve a **non-Kotlin** [PsiClass] to a [FirRegularClassSymbol]
 */
@KaImplementationDetail
fun PsiClass.resolveToFirSymbol(resolutionFacade: LLResolutionFacade): FirRegularClassSymbol =
    resolutionFacade.resolveToFirSymbol(this)

/**
 * Returns the closest non-local declaration among this element and its parents up to the file which matches [predicate], or `null` if
 * there is none.
 *
 * A non-local element which is not a declaration, such as a non-local dangling [KtModifierList][org.jetbrains.kotlin.psi.KtModifierList]
 * or a [KtFile], is passed to [predicate] as well. For example, the non-local container of an element inside a class-level dangling
 * modifier list is the modifier list, not the class, so the result is `null` for this element unless [predicate] skips the modifier list
 * with `it is KtDeclaration`.
 *
 * @see org.jetbrains.kotlin.analysis.low.level.api.fir.element.builder.LLNonLocalContainerCache
 */
@KaImplementationDetail
fun PsiElement.getNonLocalContainingOrThisDeclaration(
    resolutionFacade: LLResolutionFacade,
    predicate: (KtElement) -> Boolean,
): KtDeclaration? = resolutionFacade.getNonLocalContainingOrThisElement(this, predicate) as? KtDeclaration

/**
 * Returns a sequence of diagnostics which the compiler reports on the given [PsiElement], and, if [isRecursive] is `true`, on all its
 * children as well (which is the default). The sequence is empty if the element is not inside a [KtFile].
 *
 * This operation could be performance affective because it create FIleStructureElement and resolve non-local declaration into BODY phase
 */
@KaImplementationDetail
fun PsiElement.diagnostics(
    resolutionFacade: LLResolutionFacade,
    filter: DiagnosticCheckerFilter,
    isRecursive: Boolean = true,
): Sequence<LLDiagnostic> = resolutionFacade.diagnostics(this, filter, isRecursive)

/**
 * Build [FirElement] node in its final resolved state for a requested element.
 *
 * Note: that it isn't always [BODY_RESOLVE][FirResolvePhase.BODY_RESOLVE]
 * as not all declarations have types/bodies/etc. to resolve.
 *
 * This operation could be time-consuming because it creates
 * [FileStructureElement][org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.FileStructureElement]
 * and may resolve non-local declarations into [BODY_RESOLVE][FirResolvePhase.BODY_RESOLVE] phase.
 *
 * Please use [getOrBuildFirFile] to get [FirFile] in undefined phase.
 *
 * @return associated [FirElement] in final resolved state if it exists.
 *
 * @see getOrBuildFirFile
 * @see LLResolutionFacade.getOrBuildFirFor
 */
@KaImplementationDetail
fun KtElement.getOrBuildFir(resolutionFacade: LLResolutionFacade): FirElement? =
    resolutionFacade.getOrBuildFirFor(this)

/**
 * Get a [FirElement] which was created by [KtElement], but only if it is subtype of [E], `null` otherwise
 * Returned [FirElement] is guaranteed to be resolved to [FirResolvePhase.BODY_RESOLVE] phase
 * This operation could be performance affective because it create FIleStructureElement and resolve non-local declaration into BODY phase
 */
@KaImplementationDetail
inline fun <reified E : FirElement> KtElement.getOrBuildFirSafe(resolutionFacade: LLResolutionFacade) =
    getOrBuildFir(resolutionFacade) as? E

/**
 * Get a [FirElement] which was created by [KtElement], but only if it is subtype of [E], throws [InvalidFirElementTypeException] otherwise
 * Returned [FirElement] is guaranteed to be resolved to [FirResolvePhase.BODY_RESOLVE] phase
 * This operation could be performance affective because it create FIleStructureElement and resolve non-local declaration into BODY phase
 */
@KaImplementationDetail
inline fun <reified E : FirElement> KtElement.getOrBuildFirOfType(resolutionFacade: LLResolutionFacade): E {
    val fir = getOrBuildFir(resolutionFacade)
    if (fir is E) return fir
    throwUnexpectedFirElementError(fir, this, E::class)
}

/**
 * Get a [FirFile] which was created by [KtElement]
 * Returned [FirFile] can be resolved to any phase from [FirResolvePhase.RAW_FIR] to [FirResolvePhase.BODY_RESOLVE]
 */
@KaImplementationDetail
fun KtFile.getOrBuildFirFile(resolutionFacade: LLResolutionFacade): FirFile =
    resolutionFacade.getOrBuildFirFile(this)

/**
 * Returns the symbol providers for the compiler plugin-generated declarations of the dependencies of [session].
 *
 * The result does not contain the provider of [session] itself. For a dangling file session, the result contains the provider of the
 * context session.
 */
@KaImplementationDetail
fun getDependencyGeneratedDeclarationsSymbolProviders(session: FirSession): List<FirSwitchableExtensionDeclarationsSymbolProvider> {
    val symbolProvider = session.symbolProvider as? LLModuleWithDependenciesSymbolProvider ?: return emptyList()
    return symbolProvider.dependencyProvider.providers.filterIsInstance<FirSwitchableExtensionDeclarationsSymbolProvider>()
}
