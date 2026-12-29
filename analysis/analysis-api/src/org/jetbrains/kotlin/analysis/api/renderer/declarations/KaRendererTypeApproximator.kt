/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.renderer.declarations

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.KaSpi
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSubtypeOrSelf
import org.jetbrains.kotlin.analysis.api.types.approximateToDenotableSupertypeOrSelf
import org.jetbrains.kotlin.analysis.api.types.augmentedByWarningLevelAnnotations
import org.jetbrains.kotlin.types.Variance

/**
 * Approximates types before rendering, for example to denotable types.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaSpi
@KaExperimentalApi
public interface KaRendererTypeApproximator {
    public fun approximateType(analysisSession: KaSession, type: KaType, position: Variance): KaType

    @KaExperimentalApi
    public object TO_DENOTABLE : KaRendererTypeApproximator {
        @OptIn(KaExperimentalApi::class)
        override fun approximateType(analysisSession: KaSession, type: KaType, position: Variance): KaType {
            context(analysisSession) {
                val effectiveType = type.augmentedByWarningLevelAnnotations

                return when (position) {
                    Variance.INVARIANT -> effectiveType
                    Variance.IN_VARIANCE -> effectiveType.approximateToDenotableSubtypeOrSelf()
                    Variance.OUT_VARIANCE -> effectiveType.approximateToDenotableSupertypeOrSelf(allowLocalDenotableTypes = true)
                }
            }
        }
    }

    @KaExperimentalApi
    public object NO_APPROXIMATION : KaRendererTypeApproximator {
        override fun approximateType(analysisSession: KaSession, type: KaType, position: Variance): KaType {
            return type
        }
    }
}
