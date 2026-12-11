/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.syntax

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.KtSourceElementKind
import org.jetbrains.kotlin.fir.NoMutableState
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.KmpSourceElement
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.syntax.SyntaxId

/**
 * Must not depend on the IntelliJ platform.
 */
@NoMutableState
object FirKmpSyntaxComponent : FirSyntaxComponent<KmpSourceElement>() {
    override val parseTreeKind: ParseTreeKind
        get() = KmpParseTreeKind

    override fun KtSourceElement.unwrap(): KmpSourceElement {
        return this as? KmpSourceElement ?: unwrapError(this)
    }

    override val SyntaxId.name: String
        get() = KotlinSyntaxElementTypes.getElementType(this).toString()

    override fun KtSourceElement.forEachChildMatching(
        depth: Int,
        reverse: Boolean,
        isTargetType: SyntaxIdPredicate,
        processChild: (KmpSourceElement) -> Boolean,
    ) {
        notYetImplemented()
    }

    override fun KtSourceElement.extractModifierList(): FirModifierList? {
        notYetImplemented()
    }

    override fun KtSourceElement.findContextParameterListSources(): List<KmpSourceElement> {
        notYetImplemented()
    }

    override fun KtSourceElement.findFunctionTypeContextParameterListSource(): KmpSourceElement? {
        notYetImplemented()
    }

    override fun KtSourceElement.findDefaultValueSource(): KmpSourceElement? {
        notYetImplemented()
    }

    override fun KtSourceElement.findValOrVarKeywordSource(): KmpSourceElement? {
        notYetImplemented()
    }

    override fun KtSourceElement.findExplicitReceiverOfDotQualifiedSource(): KmpSourceElement? {
        notYetImplemented()
    }

    override fun KtSourceElement.findSelectorOfQualifiedSource(): KmpSourceElement? {
        notYetImplemented()
    }

    override fun KtSourceElement.findParentSource(newKind: KtSourceElementKind): KmpSourceElement? {
        notYetImplemented()
    }

    override fun KtSourceElement.findOperationReferenceSource(newKind: KtSourceElementKind): KmpSourceElement? {
        notYetImplemented()
    }

    override fun KtSourceElement.hasUnwrappableAsAssignmentLhs(): Boolean {
        notYetImplemented()
    }

    override fun KtSourceElement.findParameterNameSource(name: Name): KmpSourceElement? {
        notYetImplemented()
    }

    override fun KtSourceElement.getContainingStringTemplateEntriesCount(): Int? {
        notYetImplemented()
    }

    override fun KtSourceElement.isTrailingLambdaOnNewLine(): Boolean {
        notYetImplemented()
    }

    override fun KtSourceElement.isInConstructorCallee(): Boolean {
        notYetImplemented()
    }

    override fun KtSourceElement.isInTypeConstraint(): Boolean {
        notYetImplemented()
    }

    override fun KtSourceElement.getRawIdentifier(): CharSequence? {
        notYetImplemented()
    }

    override fun KtSourceElement.getRawName(): String? {
        notYetImplemented()
    }

    override fun KtSourceElement.isRedundantNullable(): Boolean {
        notYetImplemented()
    }

    override fun KtSourceElement.hasEnumEntryBody(): Boolean {
        notYetImplemented()
    }

    override fun KtSourceElement.hasEnumEntryInitializer(): Boolean {
        notYetImplemented()
    }

    override fun KtSourceElement.isAnnotatedBinaryExpressionStatement(): Boolean {
        notYetImplemented()
    }

    override fun KtSourceElement.findDelegatedSuperTypeEntrySource(): KmpSourceElement? {
        notYetImplemented()
    }

    override fun KtSourceElement.forEachWhenConditionOperation(process: (expression: KmpSourceElement, operation: SyntaxId) -> Unit) {
        notYetImplemented()
    }

    override fun KtSourceElement.isChildOfForLoop(): Boolean {
        notYetImplemented()
    }

    override fun KtSourceElement.getStartOffsetSkippingComments(): Int {
        notYetImplemented()
    }

    override fun KtSourceElement.findUnderscoreTypeArgumentAnnotationSources(typeArgument: KtSourceElement): List<KmpSourceElement> {
        notYetImplemented()
    }

    override fun KtSourceElement.findProhibitedLiteralPrefixSource(): KmpSourceElement? = null

    override fun KtSourceElement.findProhibitedLiteralSuffixSource(): KmpSourceElement? = null

    private fun notYetImplemented(): Nothing = TODO("Not yet implemented: KT-91322")
}
