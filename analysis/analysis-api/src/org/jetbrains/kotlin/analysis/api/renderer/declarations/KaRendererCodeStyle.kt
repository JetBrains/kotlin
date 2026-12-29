/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.renderer.declarations

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.KaSpi
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotated
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaEnumEntrySymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaParameterSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaTypeParameterSymbol
import org.jetbrains.kotlin.analysis.api.types.KaType

/**
 * The code style of rendered declarations: the indentation and the separators between annotations, modifiers, and members.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaSpi
@KaExperimentalApi
public interface KaRendererCodeStyle {
    public fun getIndentSize(analysisSession: KaSession): Int

    /**
     * The separator between the context parameters of a declaration and the rest of it.
     *
     * @since Kotlin 2.5.20 and IntelliJ IDEA 2027.1
     */
    public fun getSeparatorAfterContextParameters(analysisSession: KaSession): String

    public fun getSeparatorBetweenAnnotationAndOwner(analysisSession: KaSession, symbol: KaAnnotated): String

    public fun getSeparatorBetweenAnnotations(analysisSession: KaSession, symbol: KaAnnotated): String

    public fun getSeparatorBetweenModifiers(analysisSession: KaSession): String

    public fun getSeparatorBetweenMembers(
        analysisSession: KaSession,
        first: KaDeclarationSymbol,
        second: KaDeclarationSymbol,
    ): String
}

/**
 * The code style recommended for rendering declarations.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaExperimentalApi
public object KaRecommendedRendererCodeStyle : KaRendererCodeStyle {
    override fun getIndentSize(analysisSession: KaSession): Int = 4

    override fun getSeparatorAfterContextParameters(analysisSession: KaSession): String = "\n"

    override fun getSeparatorBetweenAnnotationAndOwner(analysisSession: KaSession, symbol: KaAnnotated): String = when (symbol) {
        is KaType -> " "
        is KaTypeParameterSymbol -> " "
        is KaParameterSymbol -> " "
        else -> "\n"
    }

    override fun getSeparatorBetweenAnnotations(analysisSession: KaSession, symbol: KaAnnotated): String = when (symbol) {
        is KaType -> " "
        is KaTypeParameterSymbol -> " "
        is KaParameterSymbol -> " "
        else -> "\n"
    }

    override fun getSeparatorBetweenModifiers(analysisSession: KaSession): String = " "

    override fun getSeparatorBetweenMembers(analysisSession: KaSession, first: KaDeclarationSymbol, second: KaDeclarationSymbol): String {
        return when {
            first is KaEnumEntrySymbol && second is KaEnumEntrySymbol -> ",\n"
            first is KaEnumEntrySymbol && second !is KaEnumEntrySymbol -> ";\n\n"
            else -> "\n\n"
        }
    }
}
