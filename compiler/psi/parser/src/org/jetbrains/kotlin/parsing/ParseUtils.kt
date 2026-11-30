/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.parsing

import com.intellij.psi.tree.IElementType
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.utils.hasIllegallyPositionedUnderscore
import org.jetbrains.kotlin.psi.utils.hasLongNumericLiteralSuffix
import org.jetbrains.kotlin.psi.utils.hasUnsignedLongNumericLiteralSuffix
import org.jetbrains.kotlin.psi.utils.hasUnsignedNumericLiteralSuffix
import org.jetbrains.kotlin.psi.utils.parseBooleanLiteral
import org.jetbrains.kotlin.psi.utils.parseNumericLiteral

@KtImplementationDetail
fun hasIllegalUnderscore(text: String, elementType: IElementType): Boolean {
    return when {
        elementType === KtNodeTypes.INTEGER_CONSTANT -> hasIllegallyPositionedUnderscore(text, isFloatingPoint = false)
        else -> hasIllegallyPositionedUnderscore(text, isFloatingPoint = true)
    }
}

@KtImplementationDetail
fun hasLongSuffix(text: String) = hasLongNumericLiteralSuffix(text)
@KtImplementationDetail
fun hasUnsignedSuffix(text: String) = hasUnsignedNumericLiteralSuffix(text)
@KtImplementationDetail
fun hasUnsignedLongSuffix(text: String) = hasUnsignedLongNumericLiteralSuffix(text)

@OptIn(KtImplementationDetail::class)
fun parseNumericLiteral(text: String, type: IElementType): Number? {
    return when (type) {
        KtNodeTypes.INTEGER_CONSTANT -> parseNumericLiteral(text, isFloatingPointLiteral = false)
        KtNodeTypes.FLOAT_CONSTANT -> parseNumericLiteral(text, isFloatingPointLiteral = true)
        else -> null
    }
}

@OptIn(KtImplementationDetail::class)
fun parseBoolean(text: String): Boolean = parseBooleanLiteral(text)