/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.utils

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.scopes.combinedMemberScope
import org.jetbrains.kotlin.analysis.api.scopes.staticMemberScope
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.symbol
import org.jetbrains.kotlin.analysis.api.visibility.isVisibleInClass
import org.jetbrains.kotlin.documentation.KdVisibility
import org.jetbrains.kotlin.documentation.analyzer.KdAnalyzerFilters
import org.jetbrains.kotlin.documentation.analyzer.internal.DeclarationsMatcher

context(_: KaSession)
internal fun <T : KaType> Sequence<T>.filterTypes(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Sequence<T> = filter { it.symbol?.isNotFiltered(filters, parentSymbol) == true }

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterOverridenSymbols(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Sequence<T> = filter { it.containingDeclaration?.isNotFiltered(filters, parentSymbol) == true }
    .filterSymbols(filters, parentSymbol)

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterSymbols(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Sequence<T> = filterSymbolsByVisibility(filters.visibilities, parentSymbol)
    .filterExcludedSymbols(filters, parentSymbol)
    .filterIncludedSymbols(filters, parentSymbol)

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> T.isNotFiltered(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Boolean = sequenceOf(this).filterSymbols(filters, parentSymbol).any()

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterSymbolsByVisibility(
    visibilities: Set<KdVisibility>,
    parentSymbol: KaDeclarationSymbol?,
): Sequence<T> = filter { symbol ->
    val declaringSymbol = symbol.containingDeclaration
    val visibility = symbol.kdVisibility()
    @OptIn(KaExperimentalApi::class)
    visibility in visibilities && when (parentSymbol) {
        // `isVisibileInClass` returns `false` by default for all private symbols,
        // even if they are declared in the same class
        declaringSymbol -> true
        is KaClassSymbol if symbol is KaCallableSymbol -> symbol.isVisibleInClass(parentSymbol)
        else -> true
    }
}

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterExcludedSymbols(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Sequence<T> {
    val matcher = filters.excludedDeclarationsMatcher
    return when {
        matcher.isEmpty -> this
        else -> filterNot { it.isMatchedInHierarchy(matcher, parentSymbol, stopAt = parentSymbol) }
    }
}

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterIncludedSymbols(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Sequence<T> {
    val matcher = filters.includedDeclarationsMatcher
    return when {
        matcher.isEmpty -> this
        parentSymbol?.isMatchedBy(matcher) == true -> this
        else -> filter { symbol ->
            symbol.isMatchedInHierarchy(matcher, parentSymbol) ||
                    (symbol as? KaClassSymbol)?.hasIncludedDeclaration(filters) == true
        }
    }
}

context(_: KaSession)
private fun KaDeclarationSymbol.isMatchedInHierarchy(
    matcher: DeclarationsMatcher,
    parentSymbol: KaDeclarationSymbol?,
    stopAt: KaDeclarationSymbol? = null,
): Boolean = (sequenceOf(this) + containers(parentSymbol))
    .takeWhile { it != stopAt }
    .any { it.isMatchedBy(matcher) }

context(_: KaSession)
private fun KaDeclarationSymbol.containers(parentSymbol: KaDeclarationSymbol?): Sequence<KaDeclarationSymbol> {
    val first = if (this is KaCallableSymbol && parentSymbol is KaClassSymbol) parentSymbol else containingDeclaration
    return generateSequence(first) { it.containingDeclaration }
}

context(_: KaSession)
private fun KaDeclarationSymbol.isMatchedBy(matcher: DeclarationsMatcher): Boolean {
    if (matcher.matchesAnnotations(annotations.asSequence().mapNotNull { it.classId?.asFqNameString() })) return true
    if (this !is KaClassLikeSymbol && containingDeclaration != null) return false
    val name = fqNameString() ?: return false
    return matcher.matchesDeclaration(name)
}

context(_: KaSession)
private fun KaClassSymbol.hasIncludedDeclaration(filters: KdAnalyzerFilters): Boolean {
    val scope = combinedMemberScope
    return (scope.callables + scope.constructors + staticMemberScope.classifiers)
        .filterSymbols(filters, this)
        .any()
}
