/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.fir.declarations.FirImport
import org.jetbrains.kotlin.syntax.SyntaxService
import org.jetbrains.kotlin.syntax.KotlinSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.SyntaxIdSet
import org.jetbrains.kotlin.syntax.getChild

private val IMPORT_PARENT_TOKEN_TYPES =
    SyntaxIdSet.of(KotlinSyntaxNodeTypeIds.DOT_QUALIFIED_EXPRESSION, KotlinSyntaxNodeTypeIds.REFERENCE_EXPRESSION)

/**
 * Returns a source element for the import segment that is [indexFromLast]th from last.
 */
context(syntax: SyntaxService<*>)
fun FirImport.getSourceForImportSegment(indexFromLast: Int): KtSourceElement? {
    var segmentSource: KtSourceElement = source ?: return null

    repeat(indexFromLast + 1) {
        segmentSource = segmentSource.getChild(IMPORT_PARENT_TOKEN_TYPES, depth = 1) ?: return null
    }

    return segmentSource.takeIf { it.syntaxId == KotlinSyntaxNodeTypeIds.REFERENCE_EXPRESSION }
        ?: segmentSource.getChild(KotlinSyntaxNodeTypeIds.REFERENCE_EXPRESSION, depth = 1, reverse = true)
}
