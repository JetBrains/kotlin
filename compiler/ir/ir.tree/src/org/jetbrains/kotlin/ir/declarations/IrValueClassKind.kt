/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.declarations

enum class IrValueClassKind {
    /**
     * Not a value class.
     */
    NON_VALUE,

    /**
     * An inline value class: `inline value class`, `@JvmInline value class`, or a legacy `inline class`.
     * A plain `value class` is an inline value class too when the `FullValueClasses` language feature is disabled.
     */
    INLINE,

    /**
     * A full value class: a `value class` which is not inline.
     */
    FULL,
}

internal fun IrValueClassKind.withIsValue(isValue: Boolean): IrValueClassKind =
    when {
        !isValue -> IrValueClassKind.NON_VALUE
        this == IrValueClassKind.NON_VALUE -> IrValueClassKind.INLINE
        else -> this
    }
