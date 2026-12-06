/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.renderer.types.renderers

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.KaSpi
import org.jetbrains.kotlin.analysis.api.renderer.types.KaTypeRenderer
import org.jetbrains.kotlin.analysis.api.types.KaIntersectionType
import org.jetbrains.kotlin.analysis.api.types.KaUnionType
import org.jetbrains.kotlin.analysis.utils.printer.PrettyPrinter

@KaSpi
@KaExperimentalApi
public interface KaIntersectionTypeRenderer {
    public fun renderType(
        analysisSession: KaSession,
        type: KaIntersectionType,
        typeRenderer: KaTypeRenderer,
        printer: PrettyPrinter,
    )

    @KaExperimentalApi
    public object AS_INTERSECTION : KaIntersectionTypeRenderer {
        override fun renderType(
            analysisSession: KaSession,
            type: KaIntersectionType,
            typeRenderer: KaTypeRenderer,
            printer: PrettyPrinter,
        ) {
            printer {
                printCollection(type.conjuncts, separator = " & ") {
                    // `&` binds tighter than `|`
                    val parenthesized = it is KaUnionType
                    if (parenthesized) append("(")
                    typeRenderer.renderType(analysisSession, it, printer)
                    if (parenthesized) append(")")
                }
            }
        }
    }
}
