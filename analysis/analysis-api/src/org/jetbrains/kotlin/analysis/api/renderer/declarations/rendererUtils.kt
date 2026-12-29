/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.renderer.declarations

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotated
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.utils.printer.PrettyPrinter
import org.jetbrains.kotlin.lexer.KtKeywordToken

/**
 * Renders the context parameters, annotations, and modifiers of [symbol], followed by the given [keyword].
 *
 * @since Kotlin 2.5.20 and IntelliJ IDEA 2027.1
 */
@KaExperimentalApi
public fun <S> renderAnnotationsModifiersAndContextParameters(
    analysisSession: KaSession,
    symbol: S,
    declarationRenderer: KaDeclarationRenderer,
    printer: PrettyPrinter,
    keyword: KtKeywordToken,
): Unit where S : KaAnnotated, S : KaDeclarationSymbol = printer {
    renderAnnotationsModifiersAndContextParameters(analysisSession, symbol, declarationRenderer, printer, listOf(keyword))
}

/**
 * Renders the context parameters, annotations, and modifiers of [symbol], followed by the given [keywords].
 *
 * @since Kotlin 2.5.20 and IntelliJ IDEA 2027.1
 */
@KaExperimentalApi
public fun <S> renderAnnotationsModifiersAndContextParameters(
    analysisSession: KaSession,
    symbol: S,
    declarationRenderer: KaDeclarationRenderer,
    printer: PrettyPrinter,
    keywords: List<KtKeywordToken>,
) where S : KaAnnotated, S : KaDeclarationSymbol {
    printer {
        renderContextParameters(analysisSession, symbol, declarationRenderer, printer)

        val annotationsRendered: Boolean
        val modifiersRendered: Boolean
        declarationRenderer.codeStyle.getSeparatorBetweenAnnotationAndOwner(analysisSession, symbol).separated(
            { annotationsRendered = checkIfPrinted { declarationRenderer.annotationRenderer.renderAnnotations(analysisSession, symbol, printer) } },
            { modifiersRendered = checkIfPrinted { declarationRenderer.modifiersRenderer.renderDeclarationModifiers(analysisSession, symbol, printer) } }
        )
        val separator = when {
            annotationsRendered && !modifiersRendered -> declarationRenderer.codeStyle.getSeparatorBetweenAnnotationAndOwner(analysisSession, symbol)
            annotationsRendered || modifiersRendered -> declarationRenderer.codeStyle.getSeparatorBetweenModifiers(analysisSession)
            else -> ""
        }

        withPrefix(separator) {
            declarationRenderer.keywordsRenderer.renderKeywords(analysisSession, keywords, symbol, printer)
        }
    }
}

/**
 * Renders the context parameters, annotations, and modifiers of [symbol].
 *
 * @since Kotlin 2.5.20 and IntelliJ IDEA 2027.1
 */
@KaExperimentalApi
public fun <S> renderAnnotationsModifiersAndContextParameters(
    analysisSession: KaSession,
    symbol: S,
    declarationRenderer: KaDeclarationRenderer,
    printer: PrettyPrinter,
): Unit where S : KaAnnotated, S : KaDeclarationSymbol = printer {
    renderContextParameters(analysisSession, symbol, declarationRenderer, printer)
    declarationRenderer.codeStyle.getSeparatorBetweenAnnotationAndOwner(analysisSession, symbol).separated(
        { declarationRenderer.annotationRenderer.renderAnnotations(analysisSession, symbol, printer) },
        { declarationRenderer.modifiersRenderer.renderDeclarationModifiers(analysisSession, symbol, printer) }
    )
}

@KaExperimentalApi
private fun renderContextParameters(
    analysisSession: KaSession,
    symbol: KaDeclarationSymbol,
    declarationRenderer: KaDeclarationRenderer,
    printer: PrettyPrinter,
): Unit = printer {
    if (symbol !is KaCallableSymbol) return

    withSuffix(declarationRenderer.codeStyle.getSeparatorAfterContextParameters(analysisSession)) {
        printCollectionIfNotEmpty(symbol.contextParameters, prefix = "context(", postfix = ")") { contextParameter ->
            declarationRenderer.contextParameterRenderer.renderSymbol(analysisSession, contextParameter, declarationRenderer, printer)
        }
    }
}
