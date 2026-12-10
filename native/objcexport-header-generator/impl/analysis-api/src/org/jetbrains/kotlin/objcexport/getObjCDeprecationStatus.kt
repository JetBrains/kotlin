/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.objcexport

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaAnnotatedSymbol
import org.jetbrains.kotlin.name.StandardClassIds

/**
 * Returns `deprecated`, `unavailable` or null
 *
 * Objective-C method, property or constructor may have two attributes
 * - `deprecated` which is returned when [KaSymbol] is `@Deprecated` and has level [KaDeprecation.Level.WARNING]
 * - `unavailable` which is returned when [KaSymbol] is `@Deprecated` and has level [KaDeprecation.Level.WARNING] or [KaDeprecation.Level.HIDDEN]
 *
 * Edge case when [KaSymbol] is constructor, then [getObjCDeprecationStatus] is called on containing symbol.
 *
 * See K1 [org.jetbrains.kotlin.backend.konan.objcexport.ObjCExportMapper.getDeprecation]
 */
@OptIn(KaExperimentalApi::class)
context(session: KaSession)
internal fun getObjCDeprecationStatus(symbol: KaSymbol): String? {
    return symbol.deprecation?.toDeprecationAttribute(symbol) ?: if (symbol.isConstructor) {
        symbol.containingDeclaration?.let { it.deprecation?.toDeprecationAttribute(it) }
    } else null
}

@KaExperimentalApi
context(session: KaSession)
private fun KaDeprecation.toDeprecationAttribute(symbol: KaSymbol): String? {
    val attribute = when (level) {
        KaDeprecationLevel.WARNING -> "deprecated"
        KaDeprecationLevel.ERROR, KaDeprecationLevel.HIDDEN -> "unavailable"
        else -> return null
    }

    // TODO: consider avoiding code generation for unavailable.
    val message = symbol.findDeprecatedMessage()
        ?: (symbol as? KaPropertyAccessorSymbol)?.containingDeclaration?.findDeprecatedMessage()
        ?: ""

    return renderDeprecationAttribute(attribute, message)
}

private fun KaSymbol.findDeprecatedMessage(): String? {
    val annotatedSymbol = this as? KaAnnotatedSymbol ?: return null
    val annotation = annotatedSymbol.annotations[StandardClassIds.Annotations.Deprecated].firstOrNull() ?: return null
    return annotation
        .findArgument(StandardClassIds.Annotations.ParameterNames.deprecatedMessage.identifier)
        ?.resolveStringConstantValue()
}

private fun renderDeprecationAttribute(attribute: String, message: String) = "$attribute(${quoteAsCStringLiteral(message)})"

private fun quoteAsCStringLiteral(str: String): String = buildString {
    append('"')
    for (c in str) {
        when (c) {
            '\n' -> append("\\n")

            '\r' -> append("\\r")

            '"', '\\' -> append('\\').append(c)

            // TODO: handle more special cases.
            else -> append(c)
        }
    }
    append('"')
}
