/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.diagnostics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KmpPositioningStrategiesRegistrationTest {
    /** The kinds in the order of their declaration in [PositioningStrategyKinds]. */
    private val standardStrategies: List<PositioningStrategyKind> =
        PositioningStrategyKinds::class.nestedClasses.mapNotNull { it.objectInstance as? PositioningStrategyKind }

    /**
     * The strategies must be registered in the order in which their kinds are declared in [PositioningStrategyKinds],
     * and nothing else must be registered. It keeps the implementations of different parse trees easy to compare.
     */
    @Test
    fun strategiesAreRegisteredForKmpInDeclarationOrder() {
        assertEquals(
            standardStrategies.map { it::class.simpleName },
            KmpPositioningStrategies.kindToStrategy.keys.map { it::class.simpleName },
            "The order of `PositioningStrategyKinds` and the order of the registrations in `KmpPositioningStrategies` differ"
        )
    }

    /** Guards the order of [standardStrategies] itself: reflection doesn't guarantee the declaration order. */
    @Test
    fun standardStrategiesAreInDeclarationOrder() {
        assertEquals(
            listOf("DEFAULT", "SYNTAX_ERROR", "VAL_OR_VAR_NODE"), standardStrategies.take(3).map { it::class.simpleName },
            "Reflection didn't return the standard strategies in the declaration order"
        )
    }
}
