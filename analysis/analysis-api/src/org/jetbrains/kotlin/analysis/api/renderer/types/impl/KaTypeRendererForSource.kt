/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.renderer.types.impl

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.renderer.base.KaKeywordsRenderer
import org.jetbrains.kotlin.analysis.api.renderer.base.annotations.KaAnnotationRendererForSource
import org.jetbrains.kotlin.analysis.api.renderer.declarations.KaRendererTypeApproximator
import org.jetbrains.kotlin.analysis.api.renderer.types.KaExpandedTypeRenderingMode
import org.jetbrains.kotlin.analysis.api.renderer.types.KaTypeRenderer
import org.jetbrains.kotlin.analysis.api.renderer.types.renderers.*

/**
 * The [KaTypeRenderer]s which render types as in source code, with [qualified][WITH_QUALIFIED_NAMES] or [short][WITH_SHORT_NAMES] names.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaExperimentalApi
public object KaTypeRendererForSource {
    public val WITH_QUALIFIED_NAMES: KaTypeRenderer = KaTypeRenderer {
        expandedTypeRenderingMode = KaExpandedTypeRenderingMode.RENDER_ABBREVIATED_TYPE
        capturedTypeRenderer = KaCapturedTypeRenderer.AS_PROJECTION
        definitelyNotNullTypeRenderer = KaDefinitelyNotNullTypeRenderer.AS_TYPE_INTERSECTION
        dynamicTypeRenderer = KaDynamicTypeRenderer.AS_DYNAMIC_WORD
        flexibleTypeRenderer = KaFlexibleTypeRenderer.AS_SHORT
        functionalTypeRenderer = KaFunctionalTypeRenderer.AS_CLASS_TYPE_FOR_REFLECTION_TYPES_WITH_PARAMETER_NAMES
        intersectionTypeRenderer = KaIntersectionTypeRenderer.AS_INTERSECTION
        errorTypeRenderer = KaErrorTypeRenderer.AS_CODE_IF_POSSIBLE
        typeParameterTypeRenderer = KaTypeParameterTypeRenderer.AS_SOURCE
        unresolvedClassErrorTypeRenderer = KaUnresolvedClassErrorTypeRenderer.UNRESOLVED_QUALIFIER
        usualClassTypeRenderer = KaUsualClassTypeRenderer.AS_CLASS_TYPE_WITH_TYPE_ARGUMENTS
        classIdRenderer = KaClassTypeQualifierRenderer.WITH_QUALIFIED_NAMES
        typeNameRenderer = KaTypeNameRenderer.QUOTED
        typeApproximator = KaRendererTypeApproximator.TO_DENOTABLE
        typeProjectionRenderer = KaTypeProjectionRenderer.WITH_VARIANCE
        annotationsRenderer = KaAnnotationRendererForSource.WITH_QUALIFIED_NAMES
        keywordsRenderer = KaKeywordsRenderer.AS_WORD
    }

    /**
     * [WITH_QUALIFIED_NAMES] without the parameter names of function types.
     *
     * @since Kotlin 2.2.20 and IntelliJ IDEA 2025.2
     */
    public val WITH_QUALIFIED_NAMES_WITHOUT_PARAMETER_NAMES: KaTypeRenderer = WITH_QUALIFIED_NAMES.with {
        functionalTypeRenderer = KaFunctionalTypeRenderer.AS_CLASS_TYPE_FOR_REFLECTION_TYPES
    }

    public val WITH_SHORT_NAMES: KaTypeRenderer = WITH_QUALIFIED_NAMES.with {
        classIdRenderer = KaClassTypeQualifierRenderer.WITH_SHORT_NAMES_WITH_NESTED_CLASSIFIERS
        annotationsRenderer = KaAnnotationRendererForSource.WITH_SHORT_NAMES
    }

    /**
     * [WITH_SHORT_NAMES] without the parameter names of function types.
     *
     * @since Kotlin 2.2.20 and IntelliJ IDEA 2025.2
     */
    public val WITH_SHORT_NAMES_WITHOUT_PARAMETER_NAMES: KaTypeRenderer = WITH_SHORT_NAMES.with {
        functionalTypeRenderer = KaFunctionalTypeRenderer.AS_CLASS_TYPE_FOR_REFLECTION_TYPES
    }
}
