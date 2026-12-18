/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.utils

import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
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

internal fun KaDeclarationSymbol?.fqNameString(): String? = when (this) {
    is KaClassLikeSymbol -> classId?.asFqNameString()
    is KaConstructorSymbol -> containingClassId?.asFqNameString()
    is KaCallableSymbol -> callableId?.asSingleFqName()?.asString()
    else -> null
}

internal fun KaDeclarationSymbol.kdVisibility(): KdVisibility = visibility.toKdVisibility()

internal fun KaSymbolVisibility.toKdVisibility(): KdVisibility = when (this) {
    KaSymbolVisibility.PUBLIC -> PUBLIC
    KaSymbolVisibility.PROTECTED -> PROTECTED
    KaSymbolVisibility.INTERNAL -> INTERNAL
    KaSymbolVisibility.PRIVATE -> PRIVATE
    KaSymbolVisibility.PACKAGE_PROTECTED -> PACKAGE_PROTECTED
    KaSymbolVisibility.PACKAGE_PRIVATE -> PACKAGE_PRIVATE
    KaSymbolVisibility.UNKNOWN, KaSymbolVisibility.LOCAL -> PUBLIC
}

internal fun KaSymbol.isJavaSource() = origin == KaSymbolOrigin.JAVA_SOURCE || origin == KaSymbolOrigin.JAVA_LIBRARY
