/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.impl

import org.jetbrains.kotlin.psi.KtImplementationDetail

/**
 * What the name of a [KotlinNameReferenceExpressionStubImpl] stands for.
 */
@KtImplementationDetail
enum class KotlinNameReferenceKind {
    // The order of entries is important, as an entry's ordinal is used to serialize/deserialize it.

    /**
     * The stub does not know what the name stands for.
     * It is the kind of all names of source stubs, which are not resolved, and of the names in expressions of compiled stubs.
     */
    UNKNOWN,

    /**
     * A package, in the name of a class type or in a package directive.
     */
    PACKAGE,

    /**
     * A class in the name of a class type.
     */
    CLASS,

    /**
     * A type parameter, as the name of a type parameter type or as the subject of a type constraint.
     */
    TYPE_PARAMETER,
}
