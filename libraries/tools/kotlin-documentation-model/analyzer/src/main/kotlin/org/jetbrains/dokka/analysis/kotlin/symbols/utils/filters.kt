/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.utils

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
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
    .filterSymbolsByVisibility(filters.visibilities, parentSymbol)

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterSymbols(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Sequence<T> = filterSymbolsByVisibility(filters.visibilities, parentSymbol)
    .filterExcludedSymbols(filters.excludedDeclarationsMatcher)
    .filterIncludedSymbols(filters.includedDeclarationsMatcher)

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> T.isNotFiltered(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
): Boolean = sequenceOf(this).filterSymbols(filters, parentSymbol).count() > 0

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
    matcher: DeclarationsMatcher,
): Sequence<T> = when {
    matcher.isEmpty -> this
    else -> filterNot { symbol ->
        val name = symbol.fqNameString() ?: return@filterNot false
        val annotationNames = symbol.annotations.mapNotNullTo(mutableSetOf()) {
            it.constructorSymbol?.containingDeclaration?.fqNameString()
        }
        matcher.matches(name, annotationNames, ifEmpty = true)
    }
}

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterIncludedSymbols(
    matcher: DeclarationsMatcher,
): Sequence<T> = when {
    matcher.isEmpty -> this
    else -> filter { symbol ->
        val name = symbol.fqNameString() ?: return@filter true
        val annotationNames = symbol.annotations.mapNotNullTo(mutableSetOf()) {
            it.constructorSymbol?.containingDeclaration?.fqNameString()
        }
        matcher.matches(name, annotationNames, ifEmpty = false)
    }
}
