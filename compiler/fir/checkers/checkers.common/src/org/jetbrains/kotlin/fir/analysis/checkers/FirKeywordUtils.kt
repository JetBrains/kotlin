/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.checkers

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.SessionHolder
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.syntax.SourceModifier
import org.jetbrains.kotlin.syntax.SourceModifierList
import org.jetbrains.kotlin.syntax.SyntaxService
import org.jetbrains.kotlin.fir.syntax.withSyntax
import org.jetbrains.kotlin.syntax.KotlinSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds
import org.jetbrains.kotlin.syntax.SyntaxId

operator fun SourceModifierList?.contains(tokenId: SyntaxId): Boolean = this?.contains(tokenId) == true

/**
 * The visibility declared by the first visibility modifier in this list, or `null` if there is none.
 */
val SourceModifierList.visibility: Visibility?
    get() = modifiers.firstNotNullOfOrNull {
        when (it.tokenId) {
            KotlinSyntaxTokenIds.PUBLIC_MODIFIER -> Visibilities.Public
            KotlinSyntaxTokenIds.PRIVATE_MODIFIER -> Visibilities.Private
            KotlinSyntaxTokenIds.PROTECTED_MODIFIER -> Visibilities.Protected
            KotlinSyntaxTokenIds.INTERNAL_MODIFIER -> Visibilities.Internal
            else -> null
        }
    }

context(sessionHolder: SessionHolder)
val SourceModifier.tokenName: String
    get() = withSyntax { tokenId.name }

context(sessionHolder: SessionHolder)
fun KtSourceElement?.extractModifierList(): SourceModifierList? = this?.let { withSyntax { it.extractModifierList() } }

context(sessionHolder: SessionHolder)
fun FirElement.extractModifierList(): SourceModifierList? = when {
    source?.kind is KtFakeSourceElementKind.DelegatedPropertyAccessor && source?.syntaxId != KotlinSyntaxNodeTypeIds.PROPERTY_ACCESSOR -> null
    else -> source.extractModifierList()
}

context(sessionHolder: SessionHolder)
fun FirElement.getModifier(tokenId: SyntaxId): SourceModifier? = extractModifierList()?.get(tokenId)

context(sessionHolder: SessionHolder)
fun FirElement.hasModifier(tokenId: SyntaxId): Boolean = tokenId in extractModifierList()

@OptIn(SymbolInternals::class)
context(sessionHolder: SessionHolder)
fun FirBasedSymbol<*>.hasModifier(tokenId: SyntaxId): Boolean = fir.hasModifier(tokenId)

internal enum class ValOrVarKeyword(val keyword: String) {
    VAL("val"),
    VAR("var")
}

context(syntax: SyntaxService<*>)
internal val KtSourceElement?.valOrVarKeyword: ValOrVarKeyword?
    get() = when (with(syntax) { this@valOrVarKeyword?.findValOrVarKeywordSource() }?.syntaxId) {
        KotlinSyntaxTokenIds.VAL_KEYWORD -> ValOrVarKeyword.VAL
        KotlinSyntaxTokenIds.VAR_KEYWORD -> ValOrVarKeyword.VAR
        else -> null
    }

/**
 * Returns whether the element (e.g., a parameter) has the `val` or `var` keyword among its direct children.
 */
context(syntax: SyntaxService<*>)
fun KtSourceElement.hasValOrVar(): Boolean = valOrVarKeyword != null
