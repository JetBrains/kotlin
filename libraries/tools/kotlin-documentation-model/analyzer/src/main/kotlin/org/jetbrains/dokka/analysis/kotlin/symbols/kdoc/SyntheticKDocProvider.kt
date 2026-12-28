/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.kdoc

import org.jetbrains.dokka.analysis.kotlin.symbols.plugin.SymbolsAnalysisPlugin
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.builtins.StandardNames

private const val ENUM_ENTRIES_TEMPLATE_PATH = "/dokka/docs/kdoc/EnumEntries.kt.template"
private const val ENUM_VALUEOF_TEMPLATE_PATH = "/dokka/docs/kdoc/EnumValueOf.kt.template"
private const val ENUM_VALUES_TEMPLATE_PATH = "/dokka/docs/kdoc/EnumValues.kt.template"

context(_: KaSession)
internal fun hasGeneratedKDocDocumentation(symbol: KaSymbol): Boolean =
    getDocumentationTemplatePath(symbol) != null

context(_: KaSession)
private fun getDocumentationTemplatePath(symbol: KaSymbol): String? =
    when (symbol) {
        is KaPropertySymbol -> if (isEnumEntriesProperty(symbol)) ENUM_ENTRIES_TEMPLATE_PATH else null
        is KaNamedFunctionSymbol -> {
            when {
                isEnumValuesMethod(symbol) -> ENUM_VALUES_TEMPLATE_PATH
                isEnumValueOfMethod(symbol) -> ENUM_VALUEOF_TEMPLATE_PATH
                else -> null
            }
        }

        else -> null
    }

context(_: KaSession)
private fun isEnumSpecialMember(symbol: KaSymbol): Boolean =
    symbol.origin == KaSymbolOrigin.SOURCE_MEMBER_GENERATED
            && (symbol.containingSymbol as? KaClassSymbol)?.classKind == KaClassKind.ENUM_CLASS

context(_: KaSession)
internal fun isEnumEntriesProperty(symbol: KaPropertySymbol): Boolean =
    symbol.name == StandardNames.ENUM_ENTRIES && isEnumSpecialMember(symbol)

context(_: KaSession)
internal fun isEnumValuesMethod(symbol: KaNamedFunctionSymbol): Boolean =
    symbol.name == StandardNames.ENUM_VALUES && isEnumSpecialMember(symbol)

context(_: KaSession)
internal fun isEnumValueOfMethod(symbol: KaNamedFunctionSymbol): Boolean =
    symbol.name == StandardNames.ENUM_VALUE_OF && isEnumSpecialMember(symbol)

/**
 * The raw Markdown text of the KDoc template for a generated declaration (e.g. `values`,
 * `valueOf` or `entries` of an enum), for building the KDM documentation model.
 */
context(_: KaSession)
internal fun getGeneratedKDocRawTextFrom(symbol: KaSymbol): String? =
    getDocumentationTemplatePath(symbol)?.let { loadContent(it) }

private fun loadContent(filePath: String): String? =
    SymbolsAnalysisPlugin::class.java.getResource(filePath)?.readText()
