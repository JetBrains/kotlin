/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.kdoc

import org.jetbrains.dokka.analysis.java.SyntheticElementDocumentationProvider
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol

/** The KDM documentation built from a built-in KDoc template of a generated declaration. */
context(_: KaSession)
internal fun getGeneratedKDocKdDocumentationFrom(symbol: KaDeclarationSymbol): KdParsedDocumentation? {
    val rawText = getGeneratedKDocRawTextFrom(symbol) ?: return null
    return buildKdDocumentationFromRawKDoc(rawText)
}

/** The KDM documentation built from a built-in JavaDoc template of a generated declaration. */
context(_: KaSession)
internal fun getGeneratedJavadocKdDocumentationFrom(
    symbol: KaDeclarationSymbol,
    syntheticJavaDocProvider: SyntheticElementDocumentationProvider?,
): KdParsedDocumentation? {
    if (symbol !is KaNamedFunctionSymbol || syntheticJavaDocProvider == null) return null

    return when {
        isEnumValuesMethod(symbol) ->
            syntheticJavaDocProvider.getRawDocCommentForEnumValuesMethod()?.toKdDocumentation()
        isEnumValueOfMethod(symbol) ->
            syntheticJavaDocProvider.getRawDocCommentForEnumValueOfMethod()?.toKdDocumentation()
        else -> null
    }
}
