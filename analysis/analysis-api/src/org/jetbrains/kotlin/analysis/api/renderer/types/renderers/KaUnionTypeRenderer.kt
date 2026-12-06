/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.renderer.types.renderers

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.KaSpi
import org.jetbrains.kotlin.analysis.api.renderer.types.KaTypeRenderer
import org.jetbrains.kotlin.analysis.api.types.KaFunctionType
import org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.KaUnionType
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.analysis.api.types.isMarkedNullable
import org.jetbrains.kotlin.analysis.utils.printer.PrettyPrinter

/**
 * A renderer of [union types][KaUnionType] for [KaTypeRenderer].
 */
@KaSpi
@KaExperimentalApi
public interface KaUnionTypeRenderer {
    /**
     * Renders the union [type] into the [printer].
     */
    public fun renderType(
        analysisSession: KaSession,
        type: KaUnionType,
        typeRenderer: KaTypeRenderer,
        printer: PrettyPrinter,
    )

    /**
     * Renders a union type with its components separated by `|`, e.g. `String | NotFound`. A [primary type][KaUnionType.primaryType]
     * of `Nothing` without annotations is omitted, e.g. `NotFound | AccessDenied`.
     */
    @KaExperimentalApi
    public object AS_UNION : KaUnionTypeRenderer {
        override fun renderType(
            analysisSession: KaSession,
            type: KaUnionType,
            typeRenderer: KaTypeRenderer,
            printer: PrettyPrinter,
        ): Unit = context(analysisSession) {
            printer {
                // Without parentheses, the annotations would belong to the first component
                val annotationsRendered = checkIfPrinted {
                    typeRenderer.annotationsRenderer.renderAnnotations(analysisSession, type, this)
                }

                if (annotationsRendered) append(" (")
                printCollection(type.renderedComponents, separator = " | ") { component ->
                    // Without parentheses, `() -> A | E` is a function type returning `A | E`
                    val parenthesized = component is KaFunctionType && !component.isMarkedNullable
                    if (parenthesized) append("(")
                    typeRenderer.renderType(analysisSession, component, this)
                    if (parenthesized) append(")")
                }

                if (annotationsRendered) append(")")
            }
        }

        context(_: KaSession)
        private val KaUnionType.renderedComponents: List<KaType>
            get() {
                val primaryType = primaryType
                val isOmittedPrimaryType = primaryType.classId == KaStandardTypeClassIds.NOTHING &&
                        !primaryType.isMarkedNullable &&
                        primaryType.annotations.isEmpty()
                return if (isOmittedPrimaryType) errorTypes else listOf(primaryType) + errorTypes
            }
    }
}
