/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.components

import org.jetbrains.kotlin.analysis.api.expressions.KaWhenMissingCase
import org.jetbrains.kotlin.diagnostics.WhenMissingCase

internal fun WhenMissingCase.toKaWhenMissingCase(): KaWhenMissingCase = when (this) {
    // Neither case describes the missing branch
    is WhenMissingCase.Unknown, is WhenMissingCase.ConditionTypeIsExpect -> KaWhenMissingCase.UnknownCase
    is WhenMissingCase.NullIsMissing -> KaWhenMissingCase.NullCase
    is WhenMissingCase.BooleanIsMissing.TrueIsMissing -> KaWhenMissingCase.BooleanCase(true)
    is WhenMissingCase.BooleanIsMissing.FalseIsMissing -> KaWhenMissingCase.BooleanCase(false)
    is WhenMissingCase.IsTypeCheckIsMissing -> KaWhenMissingCase.TypeCase(classId, isSingleton, ownTypeParametersCount)
    is WhenMissingCase.EnumCheckIsMissing -> KaWhenMissingCase.EnumEntryCase(callableId)
}
