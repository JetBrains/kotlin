/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer.ids

import org.jetbrains.kotlin.documentation.KdElementId
import java.net.URLDecoder


internal val MODULE_DECLARATION_ID = KdElementId("<MODULE>")

internal fun ownerDeclarationIdOf(declarationId: KdElementId): KdElementId =
    KdElementId(declarationId.value.substringBefore('#'))


internal fun reownDeclarationId(declarationId: KdElementId, newOwner: KdElementId): KdElementId {
    val parts = declarationId.value.split('#')
    require(parts.size >= 3) { "Not a callable declaration ID: $declarationId" }
    return KdElementId((listOf(newOwner.value) + parts.drop(1)).joinToString("#"))
}

internal fun unescapeName(name: String): String = URLDecoder.decode(name, Charsets.UTF_8.name())

