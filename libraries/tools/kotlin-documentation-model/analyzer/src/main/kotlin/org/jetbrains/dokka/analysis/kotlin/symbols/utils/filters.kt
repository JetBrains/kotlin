/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.utils

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration
import org.jetbrains.kotlin.analysis.api.symbols.containingModule
import org.jetbrains.kotlin.documentation.KdVisibility
import org.jetbrains.kotlin.documentation.KdVisibility.INTERNAL
import org.jetbrains.kotlin.documentation.KdVisibility.PACKAGE_PRIVATE
import org.jetbrains.kotlin.documentation.KdVisibility.PACKAGE_PROTECTED
import org.jetbrains.kotlin.documentation.KdVisibility.PRIVATE
import org.jetbrains.kotlin.documentation.KdVisibility.PROTECTED
import org.jetbrains.kotlin.documentation.KdVisibility.PUBLIC
import org.jetbrains.kotlin.documentation.analyzer.KdAnalyzerFilters

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterSymbols(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
    isJavaContext: Boolean? = null,
): Sequence<T> = filterSymbolsByVisibility(filters.visibilities, parentSymbol, isJavaContext)

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> T.isNotFiltered(
    filters: KdAnalyzerFilters,
    parentSymbol: KaDeclarationSymbol? = null,
    isJavaContext: Boolean? = null
): Boolean = sequenceOf(this).filterSymbols(filters, parentSymbol, isJavaContext).count() > 0

context(_: KaSession)
internal fun <T : KaDeclarationSymbol> Sequence<T>.filterSymbolsByVisibility(
    visibilities: Set<KdVisibility>,
    parentSymbol: KaDeclarationSymbol?,
    isJavaContext: Boolean?,
): Sequence<T> = filter { symbol ->
    val declaringSymbol = symbol.containingDeclaration
    val visibility = symbol.kdVisibility(isJavaContext ?: symbol.isJavaSource())
    when (visibility) {
        PUBLIC -> visibility in visibilities
        PROTECTED -> visibility in visibilities
        PRIVATE -> parentSymbol == declaringSymbol && visibility in visibilities
        INTERNAL -> declaringSymbol?.containingModule == parentSymbol?.containingModule && visibility in visibilities
        PACKAGE_PROTECTED -> visibility in visibilities
        PACKAGE_PRIVATE -> parentSymbol?.packageFqName() == declaringSymbol?.packageFqName() && visibility in visibilities
    }
}

