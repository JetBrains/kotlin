/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.contracts.description.booleans

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.contracts.description.KaContractParameterValue
import org.jetbrains.kotlin.analysis.api.types.KaType

/**
 * See: [KaContractBooleanExpression].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaContractIsInstancePredicateExpression : KaContractBooleanExpression {
    public val argument: KaContractParameterValue

    public val type: KaType

    public val isNegated: Boolean

    public fun negated(): KaContractIsInstancePredicateExpression
}

/**
 * See: [KaContractBooleanExpression].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaContractIsNullPredicateExpression : KaContractBooleanExpression {
    public val argument: KaContractParameterValue

    public val isNegated: Boolean

    public fun negated(): KaContractIsNullPredicateExpression
}
