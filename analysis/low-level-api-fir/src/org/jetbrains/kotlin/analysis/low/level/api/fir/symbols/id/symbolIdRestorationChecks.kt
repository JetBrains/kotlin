/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.symbols.id

import com.intellij.psi.PsiElement
import org.jetbrains.annotations.TestOnly
import org.jetbrains.kotlin.analysis.low.level.api.fir.symbols.isSymbolRestorationSupported
import org.jetbrains.kotlin.analysis.low.level.api.fir.symbols.restoreSymbol
import org.jetbrains.kotlin.analysis.low.level.api.fir.element.builder.LLNonLocalContainerCache
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.llFirResolvableSession
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.nonLocalContainerForFirLookup
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.symbols.id.FirUniqueSymbolId
import org.jetbrains.kotlin.fir.symbols.symbolId
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.util.toDebugLocationDescription

/**
 * Checks that each [LLRealPsiSymbolId] of a non-local declaration in the given [roots] restores exactly its original symbol with
 * [restoreSymbol].
 *
 * The check visits the declarations in [roots]. Since all such declarations are still alive, the check only covers symbol IDs which still
 * have a reference to their symbol, not symbol IDs of discarded symbols with potential `null` referents. In particular, it does not check
 * the restorability of cross-referencing symbol IDs.
 *
 * The check also detects PSI elements which [isSymbolRestorationSupported] accepts, but which [restoreSymbol] cannot handle. This only
 * works for PSI elements which occur as sources of non-local declarations in the test data.
 *
 * Other kinds of symbol IDs are not checked because they never restore their symbols: [FirUniqueSymbolId] and [LLFakePsiSymbolId]
 * reference their symbols strongly. Restoration from fake PSI source elements is tracked by KT-90475.
 *
 * Due to its heaviness, the function should not be used in production. It is intended for usage in tests and assertions. It may be
 * temporarily used from a production location (e.g., via a flag), hence its placement in production sources.
 */
@TestOnly
internal fun checkDeclarationSymbolIdRestoration(
    roots: List<FirElement>,
    lazyErrorTitle: () -> String = { "Symbol ID restoration failure" },
) {
    val visitor = object : FirVisitorVoid() {
        override fun visitElement(element: FirElement) {
            if (element is FirDeclaration) {
                checkDeclaration(element)
            }

            element.acceptChildren(this)
        }

        private fun checkDeclaration(declaration: FirDeclaration) {
            val symbol = declaration.symbol
            val symbolId = symbol.symbolId as? LLRealPsiSymbolId<*> ?: return

            // TODO KT-90512: Check the restoration of local declarations as well.
            // A binary session restores every declaration as a non-local one
            val cache = declaration.llFirResolvableSession?.moduleComponents?.nonLocalContainerCache
            if (cache != null && symbolId.psi.isLocalForRestoration(cache)) return

            // We restore the symbol directly instead of discarding it first, which would be a destructive operation. Since the original
            // symbol is still alive, a correct restoration finds exactly this symbol.
            val restoredSymbol = try {
                symbolId.session.restoreSymbol(symbolId.psi)
            } catch (e: Exception) {
                throw IllegalStateException(
                    "${lazyErrorTitle()} (exception during restoration):\n" +
                            "  Original symbol: $symbol at ${symbol.source.toDebugLocationDescription()}",
                    e,
                )
            }

            if (restoredSymbol !== symbol) {
                error(
                    "${lazyErrorTitle()} (different restored symbol):\n" +
                            "  Expected the original symbol to be restored, but found a different symbol.\n" +
                            "  Original symbol: $symbol at ${symbol.source.toDebugLocationDescription()}\n" +
                            "  Restored symbol: $restoredSymbol at ${restoredSymbol.source.toDebugLocationDescription()}"
                )
            }
        }
    }

    roots.forEach { it.accept(visitor) }
}

/**
 * Whether [restoreSymbol] restores the symbol of this PSI element as a local declaration, which requires body resolution of its non-local
 * container.
 */
private fun PsiElement.isLocalForRestoration(cache: LLNonLocalContainerCache): Boolean = when (this) {
    is KtDeclaration -> nonLocalContainerForFirLookup(cache) != this

    // Receiver type references are restored through their owner.
    is KtTypeReference -> (parent as? KtDeclaration)?.isLocalForRestoration(cache) == true

    else -> false
}
