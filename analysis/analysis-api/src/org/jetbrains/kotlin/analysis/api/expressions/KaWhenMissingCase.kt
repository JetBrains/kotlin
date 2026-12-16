/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.expressions

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId

/**
 * Represents a missing case in a `when` expression.
 *
 * @see missingCases
 */
@KaExperimentalApi
public sealed class KaWhenMissingCase {
    /**
     * Represents a missing `null` check.
     */
    @KaExperimentalApi
    public object NullCase : KaWhenMissingCase()

    /**
     * Represents a missing boolean check.
     *
     * @property value the boolean value that is missing.
     */
    @KaExperimentalApi
    public class BooleanCase(public val value: Boolean) : KaWhenMissingCase()

    /**
     * Represents a missing type check.
     *
     * @property classId the class id of the type that is missing.
     * @property isObject whether the type is an object. For objects, the `is` keyword is redundant.
     * @property ownTypeParameterCount the number of type parameters of the type that is missing.
     */
    @KaExperimentalApi
    public class TypeCase(
        public val classId: ClassId,
        public val isObject: Boolean,
        public val ownTypeParameterCount: Int,
    ) : KaWhenMissingCase()

    /**
     * Represents a missing enum entry check.
     *
     * @property callableId the callable id of the enum entry that is missing.
     */
    @KaExperimentalApi
    public class EnumEntryCase(public val callableId: CallableId) : KaWhenMissingCase()

    /**
     * Represents a missing case that the other classes cannot describe. Only an `else` branch can be suggested for it.
     */
    @KaExperimentalApi
    public object UnknownCase : KaWhenMissingCase()

    /**
     * Exists only to keep `when` expressions over [KaWhenMissingCase] non-exhaustive,
     * so that new cases can be added later without breaking clients.
     * This case is never reported.
     */
    @Suppress("unused")
    @KaExperimentalApi
    private data object FutureCase : KaWhenMissingCase()
}
