/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.utils

import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolVisibility
import org.jetbrains.kotlin.documentation.KdVisibility
import org.jetbrains.kotlin.documentation.KdVisibility.INTERNAL
import org.jetbrains.kotlin.documentation.KdVisibility.PACKAGE_PRIVATE
import org.jetbrains.kotlin.documentation.KdVisibility.PACKAGE_PROTECTED
import org.jetbrains.kotlin.documentation.KdVisibility.PRIVATE
import org.jetbrains.kotlin.documentation.KdVisibility.PROTECTED
import org.jetbrains.kotlin.documentation.KdVisibility.PUBLIC
import org.jetbrains.kotlin.name.FqName

internal fun KaDeclarationSymbol?.packageFqName(): FqName? = when (this) {
    is KaClassLikeSymbol -> classId?.packageFqName
    is KaCallableSymbol -> callableId?.packageName
    else -> null
}

/**
 * Determines visibility for a symbol based on the documented class context.
 * [isJavaContext] should reflect whether the **documented class** is a Java source,
 * not the declaring class. This ensures Java members inherited into Kotlin classes
 * use Kotlin visibility (matching how Kotlin developers see them).
 */
internal fun KaDeclarationSymbol.kdVisibility(isJavaContext: Boolean = false): KdVisibility = visibility.toKdVisibility(isJavaContext)

internal fun KaSymbolVisibility.toKdVisibility(isJavaContext: Boolean = false): KdVisibility = when (this) {
    KaSymbolVisibility.PUBLIC -> PUBLIC
    KaSymbolVisibility.PROTECTED -> if (isJavaContext) PACKAGE_PROTECTED else PROTECTED
    KaSymbolVisibility.INTERNAL -> INTERNAL
    KaSymbolVisibility.PRIVATE -> PRIVATE
    KaSymbolVisibility.PACKAGE_PROTECTED -> if (isJavaContext) PACKAGE_PROTECTED else PROTECTED
    KaSymbolVisibility.PACKAGE_PRIVATE -> PACKAGE_PRIVATE
    KaSymbolVisibility.UNKNOWN, KaSymbolVisibility.LOCAL -> PUBLIC
}

internal fun KaSymbol.isJavaSource() = origin == KaSymbolOrigin.JAVA_SOURCE || origin == KaSymbolOrigin.JAVA_LIBRARY
