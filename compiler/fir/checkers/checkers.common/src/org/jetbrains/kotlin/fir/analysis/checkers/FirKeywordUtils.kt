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
import org.jetbrains.kotlin.syntax.SourceModifierProcessor
import org.jetbrains.kotlin.syntax.SyntaxIdPredicate
import org.jetbrains.kotlin.syntax.SyntaxService
import org.jetbrains.kotlin.fir.syntax.withSyntax
import org.jetbrains.kotlin.syntax.KotlinSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds
import org.jetbrains.kotlin.syntax.SyntaxId

private fun SyntaxId.toVisibility(): Visibility? = when (this) {
    KotlinSyntaxTokenIds.PUBLIC_MODIFIER -> Visibilities.Public
    KotlinSyntaxTokenIds.PRIVATE_MODIFIER -> Visibilities.Private
    KotlinSyntaxTokenIds.PROTECTED_MODIFIER -> Visibilities.Protected
    KotlinSyntaxTokenIds.INTERNAL_MODIFIER -> Visibilities.Internal
    else -> null
}

/**
 * The visibility declared by the first visibility modifier in this list, or `null` if there is none.
 */
val SourceModifierList.visibility: Visibility?
    get() = modifiers.firstNotNullOfOrNull { it.tokenId.toVisibility() }

/**
 * The visibility declared by the first visibility modifier of the element, or `null` if there is none.
 */
context(sessionHolder: SessionHolder)
val KtSourceElement.explicitVisibility: Visibility?
    get() {
        var visibility: Visibility? = null
        forEachExplicitModifier { tokenId, _ ->
            visibility = tokenId.toVisibility()
            visibility == null
        }
        return visibility
    }

context(sessionHolder: SessionHolder)
val SourceModifier.tokenName: String
    get() = tokenId.modifierName

/**
 * The text of the modifier keyword with this ID, e.g., `private`.
 */
context(sessionHolder: SessionHolder)
val SyntaxId.modifierName: String
    get() = withSyntax { name }

/**
 * Returns the modifier keywords and the annotation entries of the element.
 *
 * It creates the sources of all of them, so prefer [hasExplicitModifier], [hasExplicitModifierMatching],
 * [findExplicitModifierSource], [forEachExplicitModifier] and [collectExplicitModifiers] when they are enough.
 */
context(sessionHolder: SessionHolder)
fun KtSourceElement?.extractModifierList(): SourceModifierList? = this?.let { withSyntax { it.extractModifierList() } }

/**
 * Returns whether the element has the modifier keyword with the given [tokenId].
 */
context(sessionHolder: SessionHolder)
fun KtSourceElement?.hasExplicitModifier(tokenId: SyntaxId): Boolean {
    val source = this ?: return false
    return withSyntax { source.hasExplicitModifier(tokenId) }
}

/**
 * Returns whether the element has a modifier keyword whose ID satisfies [isTargetModifier].
 */
context(sessionHolder: SessionHolder)
fun KtSourceElement?.hasExplicitModifierMatching(isTargetModifier: SyntaxIdPredicate): Boolean {
    val source = this ?: return false
    return withSyntax { source.hasExplicitModifierMatching(isTargetModifier) }
}

/**
 * Returns the source of the first modifier keyword with the given [tokenId], or `null` if the element doesn't have it.
 */
context(sessionHolder: SessionHolder)
fun KtSourceElement?.findExplicitModifierSource(tokenId: SyntaxId): KtSourceElement? {
    val source = this ?: return null
    return withSyntax { source.findExplicitModifierSource(tokenId) }
}

/**
 * Iterates over the modifier keywords of the element in source order until [process] returns `false`.
 */
context(sessionHolder: SessionHolder)
fun KtSourceElement.forEachExplicitModifier(process: SourceModifierProcessor<KtSourceElement>) {
    val source = this
    withSyntax { source.forEachExplicitModifier(process) }
}

/**
 * Returns the modifier keywords of the element in source order.
 */
context(sessionHolder: SessionHolder)
fun KtSourceElement.collectExplicitModifiers(): List<SourceModifier> {
    var modifiers: MutableList<SourceModifier>? = null
    forEachExplicitModifier { tokenId, source ->
        val list = modifiers ?: mutableListOf<SourceModifier>().also { modifiers = it }
        list += SourceModifier(tokenId, source)
        true
    }
    return modifiers ?: emptyList()
}

/**
 * The source to look for the modifiers of the element in, or `null` if its source belongs to another declaration:
 * a delegated property accessor without its own syntax node has the source of the property.
 */
private val FirElement.sourceWithModifiers: KtSourceElement?
    get() = source?.takeUnless {
        it.kind is KtFakeSourceElementKind.DelegatedPropertyAccessor && it.syntaxId != KotlinSyntaxNodeTypeIds.PROPERTY_ACCESSOR
    }

context(sessionHolder: SessionHolder)
fun FirElement.getExplicitModifier(tokenId: SyntaxId): SourceModifier? =
    sourceWithModifiers.findExplicitModifierSource(tokenId)?.let { SourceModifier(tokenId, it) }

context(sessionHolder: SessionHolder)
fun FirElement.hasExplicitModifier(tokenId: SyntaxId): Boolean = sourceWithModifiers.hasExplicitModifier(tokenId)

@OptIn(SymbolInternals::class)
context(sessionHolder: SessionHolder)
fun FirBasedSymbol<*>.hasExplicitModifier(tokenId: SyntaxId): Boolean = fir.hasExplicitModifier(tokenId)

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
