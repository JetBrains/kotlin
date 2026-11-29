/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.kdoc

import org.jetbrains.dokka.analysis.java.SyntheticElementDocumentationProvider
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.projectStructure.contextModule
import org.jetbrains.kotlin.analysis.api.session.useSiteModule
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.documentation.KdDocumentation
import org.jetbrains.kotlin.kdoc.psi.api.KDoc
import org.jetbrains.kotlin.psi.KtPsiFactory

/** The KDM documentation built from a built-in KDoc template of a generated declaration. */
context(_: KaSession)
internal fun getGeneratedKDocKdDocumentationFrom(symbol: KaDeclarationSymbol): KdDocumentation? {
    val rawText = getGeneratedKDocRawTextFrom(symbol) ?: return null
    val kdoc = createSyntheticKDoc(rawText) ?: return null
    return buildKdDocumentationFromSections(kdoc.getDefaultSection(), kdoc.getAllSections().drop(1))
}

/**
 * Creates a standalone KDoc PSI comment from [rawText].
 *
 * The synthetic file is attached to the current source module, so KDoc links from the template
 * can be resolved in the same way as links from a source comment.
 */
context(_: KaSession)
private fun createSyntheticKDoc(rawText: String): KDoc? {
    val currentModule = useSiteModule as? KaSourceModule ?: return null
    val fileText = buildString {
        appendLine("/**")
        rawText.lines().forEach { line -> appendLine(" * $line") }
        appendLine(" */")
    }

    val file = KtPsiFactory(currentModule.project).createFile(fileText)
    @OptIn(KaExperimentalApi::class)
    file.contextModule = currentModule
    return file.children.filterIsInstance<KDoc>().singleOrNull()
}

/** The KDM documentation built from a built-in JavaDoc template of a generated declaration. */
context(_: KaSession)
internal fun getGeneratedJavadocKdDocumentationFrom(
    symbol: KaDeclarationSymbol,
    syntheticJavaDocProvider: SyntheticElementDocumentationProvider?,
): KdDocumentation? {
    if (symbol !is KaNamedFunctionSymbol || syntheticJavaDocProvider == null) return null

    return when {
        isEnumValuesMethod(symbol) ->
            syntheticJavaDocProvider.getRawDocCommentForEnumValuesMethod()?.toKdDocumentation()
        isEnumValueOfMethod(symbol) ->
            syntheticJavaDocProvider.getRawDocCommentForEnumValueOfMethod()?.toKdDocumentation()
        else -> null
    }
}
