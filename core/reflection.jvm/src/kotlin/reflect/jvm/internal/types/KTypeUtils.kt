/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.reflect.jvm.internal.types

import org.jetbrains.kotlin.types.AbstractTypeChecker
import org.jetbrains.kotlin.types.AbstractTypePreparator
import org.jetbrains.kotlin.types.AbstractTypeRefiner
import org.jetbrains.kotlin.types.TypeCheckerState
import kotlin.reflect.KType
import kotlin.reflect.full.isSubtypeOf
import kotlin.reflect.jvm.internal.useK1Implementation

internal fun areEqualKTypes(a: KType, b: KType): Boolean {
    if (useK1Implementation) {
        return a.isSubtypeOf(b) && b.isSubtypeOf(a)
    }
    val state = TypeCheckerState(
        isErrorTypeEqualsToAnything = false,
        isStubTypeEqualsToAnything = false,
        isDnnTypesEqualToFlexible = false,
        allowedTypeVariable = false,
        typeSystemContext = ReflectTypeSystemContext,
        kotlinTypePreparator = AbstractTypePreparator.Default,
        kotlinTypeRefiner = AbstractTypeRefiner.Default,
    )
    return AbstractTypeChecker.equalTypes(state, a as AbstractKType, b as AbstractKType)
}
