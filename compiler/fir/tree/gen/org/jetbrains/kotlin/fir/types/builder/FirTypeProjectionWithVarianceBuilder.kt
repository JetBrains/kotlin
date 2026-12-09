/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// This file was generated automatically. See compiler/fir/tree/tree-generator/Readme.md.
// DO NOT MODIFY IT MANUALLY.

@file:Suppress("DuplicatedCode", "unused")

package org.jetbrains.kotlin.fir.types.builder

import kotlin.contracts.*
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.fir.builder.FirBuilderDsl
import org.jetbrains.kotlin.fir.types.FirTypeProjectionWithVariance
import org.jetbrains.kotlin.fir.types.FirTypeRef
import org.jetbrains.kotlin.fir.types.impl.FirTypeProjectionWithVarianceImpl
import org.jetbrains.kotlin.types.Variance

@FirBuilderDsl
class FirTypeProjectionWithVarianceBuilder {
    var source: KtSourceElement? = null
    lateinit var typeRef: FirTypeRef
    lateinit var variance: Variance

    fun build(): FirTypeProjectionWithVariance {
        return FirTypeProjectionWithVarianceImpl(
            source,
            typeRef,
            variance,
        )
    }

}

@OptIn(ExperimentalContracts::class)
inline fun buildTypeProjectionWithVariance(init: FirTypeProjectionWithVarianceBuilder.() -> Unit): FirTypeProjectionWithVariance {
    contract {
        callsInPlace(init, InvocationKind.EXACTLY_ONCE)
    }
    return FirTypeProjectionWithVarianceBuilder().apply(init).build()
}

@OptIn(ExperimentalContracts::class)
inline fun buildTypeProjectionWithVarianceCopy(original: FirTypeProjectionWithVariance, init: FirTypeProjectionWithVarianceBuilder.() -> Unit): FirTypeProjectionWithVariance {
    contract {
        callsInPlace(init, InvocationKind.EXACTLY_ONCE)
    }
    val copyBuilder = FirTypeProjectionWithVarianceBuilder()
    copyBuilder.source = original.source
    copyBuilder.typeRef = original.typeRef
    copyBuilder.variance = original.variance
    return copyBuilder.apply(init).build()
}
